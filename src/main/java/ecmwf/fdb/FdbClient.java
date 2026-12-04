// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import ecmwf.fdb.internal.Connection;
import ecmwf.fdb.internal.Frame;
import ecmwf.fdb.internal.Location;
import ecmwf.fdb.internal.Schema;
import ecmwf.fdb.internal.Wire;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Serialized operations for the pinned remote protocol, not full native-client parity. */
public final class FdbClient implements AutoCloseable {
    private record Route(String canonical, Endpoint reachable) {
    }

    private final Connection catalogue;
    private final int discoveryClient;
    private final Schema schema;
    private final Duration timeout;
    private final int mode;
    private final List<Route> routes = new ArrayList<>();
    private final Map<Endpoint, Connection> stores = new LinkedHashMap<>();
    private final Map<Key, Cycle> cycles = new LinkedHashMap<>();
    private IOException archiveFailure;
    private long queuedLocationBytes;
    private boolean closed;

    private static final class Cycle {
        final int catalogueClient;
        final Connection store;
        final int storeClient;
        final Route route;
        final List<byte[]> locations = new ArrayList<>();
        long count;

        Cycle(int catalogueClient, Connection store, int storeClient, Route route) {
            this.catalogueClient = catalogueClient;
            this.store = store;
            this.storeClient = storeClient;
            this.route = route;
        }
    }

    public FdbClient(Endpoint endpoint, int connections) throws IOException {
        this(endpoint, connections, Duration.ofSeconds(30));
    }

    public FdbClient(Endpoint endpoint, int connections, Duration timeout) throws IOException {
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofMinutes(5)) > 0) {
            throw new IllegalArgumentException("Timeout must be positive and at most five minutes");
        }
        this.timeout = timeout;
        this.mode = connections;
        catalogue = new Connection(endpoint, connections, timeout);
        try {
            discoveryClient = catalogue.client();
            Wire.Reader in = new Wire.Reader(catalogue.call(4, discoveryClient, new byte[0]));
            int count = in.count();
            if (count == 0 || count > 32)
                throw Wire.protocol("Expected one to 32 stores");
            for (int i = 0; i < count; i++) {
                String canonical = in.string();
                int aliases = in.count();
                if (aliases == 0) {
                    if (canonical.isEmpty())
                        throw Wire.protocol("Local store is missing a reachable endpoint");
                    routes.add(new Route(canonical, Endpoint.parse(canonical)));
                } else {
                    if (aliases > 32)
                        throw Wire.protocol("Too many store aliases");
                    Endpoint selected = null;
                    for (int j = 0; j < aliases; j++) {
                        Endpoint alias = in.endpoint();
                        if (selected == null)
                            selected = alias;
                    }
                    routes.add(new Route(canonical, selected));
                }
            }
            in.finish();
            schema = Schema.read(catalogue.call(5, discoveryClient, new byte[0]));
        } catch (IOException | RuntimeException ex) {
            catalogue.close();
            throw ex;
        }
    }

    private void open() throws IOException {
        if (closed)
            throw new FdbException(FdbException.Kind.CONNECTION, "FDB client is closed");
    }

    private Connection store(Route route) throws IOException {
        Connection connection = stores.get(route.reachable);
        if (connection == null) {
            connection = new Connection(route.reachable, mode, timeout);
            stores.put(route.reachable, connection);
        }
        return connection;
    }

    private Route route(Location location) throws IOException {
        String canonical = location.scheme().equals("fdb") ? new Endpoint(location.host(), location.port()).toString()
                : "";
        for (Route route : routes)
            if (canonical.equals(route.canonical))
                return route;
        throw Wire.protocol("No advertised store serves this location");
    }

    public synchronized List<Field> list(Request request) throws IOException {
        return list(request, ListMode.FULL);
    }

    /** Filters native listing order: first occurrences, or every occurrence after the first. */
    public synchronized List<Field> list(Request request, ListMode mode) throws IOException {
        java.util.Objects.requireNonNull(mode, "mode");
        return select(request, false, mode);
    }

    public synchronized List<Field> inspect(Request request) throws IOException {
        return select(request, true, ListMode.FULL);
    }

    private List<Field> select(Request selection, boolean inspect, ListMode mode) throws IOException {
        open();
        Wire.Writer payload = new Wire.Writer().request(selection, true);
        if (!inspect)
            payload.integer(3);
        List<Field> result = new ArrayList<>();
        var seen = new java.util.HashSet<List<String>>();
        int received = 0;
        try (Connection.Pending request = catalogue.reserve(discoveryClient)) {
            request.start(inspect ? 110 : 103, payload.bytes());
            for (;;) {
                Frame frame = request.next();
                if (frame.message() == 201) {
                    if (frame.payload().length != 0)
                        throw Wire.protocol("Nonempty completion");
                    request.completed();
                    return List.copyOf(result);
                }
                if (frame.message() != 300)
                    throw Wire.protocol("Expected list-result blob");
                Wire.Reader in = new Wire.Reader(frame.payload());
                Field field = Field.read(in);
                in.finish();
                route(field.location());
                if (++received > 10_000)
                    throw Wire.protocol("Selection exceeds 10000-field limit");
                if (mode.include(field, seen))
                    result.add(field);
            }
        } catch (IOException ex) {
            catalogue.close();
            throw ex;
        }
    }

    /**
     * Streams native Inspect results in their returned order without closing or flushing output. Returns zero for an
     * empty selection. Missing requested combinations are not an error. Failure leaves any already-written prefix in
     * output; no automatic retry is attempted.
     */
    public synchronized long retrieve(Request request, OutputStream output) throws IOException {
        java.util.Objects.requireNonNull(output, "output");
        List<Field> fields = inspect(request);
        long length = 0;
        for (Field field : fields) {
            if (field.length() > Long.MAX_VALUE - length)
                throw Wire.protocol("Selection length exceeds client bound");
            length += field.length();
        }
        for (Field field : fields)
            retrieve(field, output);
        return length;
    }

    /** Streams a full, length-checked field; failure leaves the caller's output partial, never successful. */
    public synchronized void retrieve(Field field, OutputStream output) throws IOException {
        open();
        Route route = route(field.location());
        Connection connection = store(route);
        Wire.Writer payload = new Wire.Writer();
        field.location().internal().write(payload);
        payload.key(Key.empty());
        long received = 0;
        try (Connection.Pending request = connection.reserve(connection.client())) {
            request.start(111, payload.bytes());
            for (;;) {
                Frame frame = request.next();
                if (frame.message() == 201) {
                    if (received != field.length() || frame.payload().length != 0) {
                        throw request.abort(Wire.protocol("Incomplete field retrieval"));
                    }
                    request.completed();
                    return;
                }
                if (frame.message() != 300 || frame.payload().length == 0
                        || frame.payload().length > field.length() - received) {
                    throw request.abort(Wire.protocol("Invalid field data"));
                }
                received += frame.payload().length;
                try {
                    output.write(frame.payload());
                } catch (IOException ex) {
                    // This isolated store connection is discarded rather than leaving an abandoned read queued.
                    throw request.abort(ex);
                }
            }
        } catch (IOException ex) {
            stores.remove(route.reachable, connection);
            connection.close();
            throw ex;
        }
    }

    /** Accepts one already-canonical, explicitly keyed opaque field. Success still requires flush(). */
    public synchronized void archive(Key key, byte[] bytes) throws IOException {
        open();
        if (archiveFailure != null)
            throw archiveFailure;
        if (bytes.length == 0 || bytes.length > Frame.MAX_PAYLOAD) {
            throw new FdbException(FdbException.Kind.VALIDATION, "Archive field must fit one bounded, nonempty frame");
        }

        Schema.Parts parts = schema.partition(key);
        byte[] payload = new Wire.Writer().key(parts.database()).key(key).raw(bytes).bytes();
        if (payload.length > Frame.MAX_PAYLOAD) {
            throw new FdbException(FdbException.Kind.VALIDATION, "Field exceeds the bounded archive frame size");
        }
        try {
            Cycle cycle = cycles.get(parts.database());
            if (cycle == null) {
                if (cycles.size() >= 256)
                    throw new FdbException(FdbException.Kind.VALIDATION, "Too many open databases");
                Route route = routes.get(cycles.size() % routes.size());
                Connection store = store(route);
                int catalogueClient = catalogue.client();
                Schema.read(catalogue.call(5, catalogueClient, new Wire.Writer().key(parts.database()).bytes()));
                cycle = new Cycle(catalogueClient, store, store.client(), route);
                cycles.put(parts.database(), cycle);
            }
            try (Connection.Pending request = cycle.store.reserve(cycle.storeClient)) {
                if (cycle.count == 0)
                    request.start(113, new byte[0]);
                request.blob(payload);
                Frame reply = request.next();
                if (reply.message() != 113)
                    throw Wire.protocol("Expected store location, not an acknowledgment");
                Wire.Reader in = new Wire.Reader(reply.payload());
                Location location = Location.read(in);
                in.finish();
                if (location.length() != bytes.length)
                    throw Wire.protocol("Stored field length does not match");
                if (!cycle.route.canonical.isEmpty())
                    location = location.remote(Endpoint.parse(cycle.route.canonical));
                Wire.Writer archived = new Wire.Writer().key(parts.index()).key(parts.datum());
                location.write(archived);
                byte[] metadata = archived.bytes();
                if (metadata.length > Frame.MAX_PAYLOAD - queuedLocationBytes) {
                    throw new FdbException(FdbException.Kind.VALIDATION, "Pending location limit exceeded");
                }
                cycle.locations.add(metadata);
                queuedLocationBytes += metadata.length;
                request.completed();
                cycle.count++;
            }
        } catch (IOException ex) {
            archiveFailure = new FdbException(FdbException.Kind.UNCERTAIN_ARCHIVE_OUTCOME,
                    "Archive was not confirmed flushed; reconcile before retrying", ex);
            throw archiveFailure;
        }
    }

    /**
     * Archives a GRIB stream using derived metadata; does not close input or flush. A failure after a field was sent
     * poisons this archive cycle: reconcile rather than replay.
     */
    public synchronized long archive(InputStream input) throws IOException {
        open();
        if (archiveFailure != null)
            throw archiveFailure;
        long count = 0;
        try {
            GribReader reader = new GribReader(input);
            GribReader.Message message;
            while ((message = reader.next()) != null) {
                archive(schema.canonicalize(message.metadata()), message.bytes());
                count++;
            }
            return count;
        } catch (IOException ex) {
            if (count != 0 && archiveFailure == null) {
                archiveFailure = new FdbException(FdbException.Kind.UNCERTAIN_ARCHIVE_OUTCOME,
                        "GRIB stream failed after fields were sent; reconcile before retrying", ex);
            }
            throw archiveFailure == null ? ex : archiveFailure;
        }
    }

    /** Confirms each store before its catalogue; no rollback or exactly-once guarantee is implied. */
    public synchronized void flush() throws IOException {
        open();
        if (archiveFailure != null)
            throw archiveFailure;
        try {
            for (Cycle cycle : cycles.values()) {
                if (cycle.count == 0)
                    continue;
                byte[] count = new Wire.Writer().size(cycle.count).bytes();
                cycle.store.call(100, cycle.storeClient, count);
                // A catalogue may persist on disconnect. Never publish locations before their store has flushed.
                boolean first = true;
                for (byte[] location : cycle.locations) {
                    try (Connection.Pending index = catalogue.reserve(cycle.catalogueClient)) {
                        if (first)
                            index.start(101, new byte[0]);
                        index.blob(location);
                        index.completed();
                        first = false;
                    }
                }
                catalogue.call(100, cycle.catalogueClient, count);
                queuedLocationBytes -= cycle.locations.stream().mapToLong(bytes -> bytes.length).sum();
                cycle.locations.clear();
                cycle.count = 0;
            }
        } catch (IOException ex) {
            archiveFailure = new FdbException(FdbException.Kind.UNCERTAIN_ARCHIVE_OUTCOME,
                    "Flush outcome is uncertain; reconcile before retrying", ex);
            throw archiveFailure;
        }
    }

    /** Close never silently flushes. Unflushed writes are reported, even while transports are released. */
    @Override
    public synchronized void close() throws IOException {
        if (closed)
            return;
        closed = true;
        catalogue.close();
        stores.values().forEach(Connection::close);
        if (archiveFailure != null) {
            throw new FdbException(FdbException.Kind.UNCERTAIN_ARCHIVE_OUTCOME,
                    "Client closed after an unconfirmed archive operation", archiveFailure);
        }
        if (cycles.values().stream().anyMatch(cycle -> cycle.count != 0)) {
            throw new FdbException(FdbException.Kind.UNCERTAIN_ARCHIVE_OUTCOME,
                    "Client closed with unflushed writes; their durability is not confirmed");
        }
    }
}
