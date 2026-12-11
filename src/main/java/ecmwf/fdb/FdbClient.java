// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import ecmwf.common.grib.GribException;
import ecmwf.common.grib.GribReader;
import ecmwf.fdb.internal.Connection;
import ecmwf.fdb.internal.Frame;
import ecmwf.fdb.internal.Location;
import ecmwf.fdb.internal.Schema;
import ecmwf.fdb.internal.Wire;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** Serialized operations for the pinned remote protocol, not full native-client parity. */
public final class FdbClient implements AutoCloseable {
    private record Route(String canonical, Endpoint reachable) {
    }

    private record ArchivePayload(Schema.Parts parts, byte[] bytes) {
    }

    private final Endpoint endpoint;
    private final Connection catalogue;
    private final int discoveryClient;
    private final Schema schema;
    private final Duration timeout;
    private final int mode;
    private final int maxFields;
    private final SocketLifecycle sockets;
    private final List<Route> routes = new ArrayList<>();
    private final Map<Endpoint, Connection> stores = new ConcurrentHashMap<>();
    private final Map<Key, Cycle> cycles = new LinkedHashMap<>();
    private IOException archiveFailure;
    private long queuedLocationBytes;
    private boolean closed;
    private volatile boolean cancelled;
    private volatile FdbClient verificationClient;
    private volatile ParallelRetrieval parallelRetrieval;
    private final Object startupLock = new Object();
    private Thread storeStartup;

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
        this(endpoint, connections, timeout, 10_000);
    }

    /** Bounds raw List/Inspect results, including occurrences discarded by listing filters. */
    public FdbClient(Endpoint endpoint, int connections, Duration timeout, int maxFields) throws IOException {
        this(endpoint, connections, timeout, maxFields, SocketLifecycle.NONE);
    }

    public FdbClient(Endpoint endpoint, int connections, Duration timeout, int maxFields, SocketLifecycle sockets)
            throws IOException {
        if (maxFields < 1 || maxFields > 1_000_000)
            throw new IllegalArgumentException("Maximum fields must be between one and 1000000");
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofMinutes(5)) > 0) {
            throw new IllegalArgumentException("Timeout must be positive and at most five minutes");
        }
        this.endpoint = endpoint;
        this.timeout = timeout;
        this.mode = connections;
        this.maxFields = maxFields;
        this.sockets = java.util.Objects.requireNonNull(sockets);
        catalogue = new Connection(endpoint, connections, timeout, sockets);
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
        if (closed || cancelled)
            throw new FdbException(FdbException.Kind.CONNECTION, "FDB client is closed");
    }

    private Connection store(Route route) throws IOException {
        Connection connection = stores.get(route.reachable);
        if (connection == null) {
            synchronized (startupLock) {
                open();
                storeStartup = Thread.currentThread();
            }
            try {
                connection = new Connection(route.reachable, mode, timeout, sockets);
                stores.put(route.reachable, connection);
                synchronized (startupLock) {
                    storeStartup = null;
                    if (cancelled) {
                        connection.cancel();
                        open();
                    }
                }
            } finally {
                synchronized (startupLock) {
                    storeStartup = null;
                }
            }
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
                if (++received > maxFields)
                    throw Wire.protocol("Selection exceeds " + maxFields + "-field limit");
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
     * empty selection. Missing requested combinations are not an error. The selection is inspected again after
     * retrieval using a fresh remote client; a changed result fails the operation, although bytes already written to
     * output cannot be undone. This check does not provide a snapshot, guarantee completeness, or detect content
     * changes at an unchanged location. No automatic retry is attempted.
     */
    public synchronized long retrieve(Request request, OutputStream output) throws IOException {
        java.util.Objects.requireNonNull(output, "output");
        return retrieveSelection(request, inspect(request), output);
    }

    /**
     * Retrieves only if the initial inspection matches the expected ordered selection, then checks again using a fresh
     * client. A post-retrieval failure can leave bytes in output. The checks do not provide a snapshot or guarantee
     * completeness.
     */
    public synchronized long retrieve(Request request, List<Field> expectedFields, OutputStream output)
            throws IOException {
        java.util.Objects.requireNonNull(output, "output");
        List<Field> expected = List.copyOf(expectedFields);
        List<Field> fields = inspect(request);
        ensureSelectionUnchanged(expected, fields);
        return retrieveSelection(request, fields, output);
    }

    private long retrieveSelection(Request request, List<Field> fields, OutputStream output) throws IOException {
        long length = 0;
        for (Field field : fields) {
            if (field.length() > Long.MAX_VALUE - length)
                throw Wire.protocol("Selection length exceeds client bound");
            length += field.length();
        }
        for (Field field : fields)
            retrieve(field, output);
        verifySelection(request, fields);
        return length;
    }

    private void verifySelection(Request request, List<Field> fields) throws IOException {
        try (FdbClient verification = new FdbClient(endpoint, mode, timeout, maxFields, sockets)) {
            verificationClient = verification;
            try {
                if (cancelled) {
                    verification.cancel();
                    open();
                }
                ensureSelectionUnchanged(fields, verification.inspect(request));
            } finally {
                verificationClient = null;
            }
        }
    }

    /**
     * Assembles fields at positional offsets starting at output.position(), preserving Inspect order even when
     * transfers complete out of order. Uses at most eight independent clients, never splits the request, and checks the
     * descriptors again on a fresh client after every field succeeds. This is not a snapshot. Failure may leave partial
     * staging bytes, but never returns success; the caller must discard failed staging. The channel is not closed or
     * flushed. Its position advances only after successful verification.
     */
    public synchronized long retrieve(Request request, List<Field> expectedFields, FileChannel output, int parallelism)
            throws IOException {
        java.util.Objects.requireNonNull(output, "output");
        if (parallelism < 1 || parallelism > 8)
            throw new IllegalArgumentException("Parallelism must be between one and eight");
        List<Field> expected = List.copyOf(expectedFields);
        List<Field> fields = inspect(request);
        ensureSelectionUnchanged(expected, fields);
        long start = output.position();
        long end = start;
        long[] offsets = new long[fields.size()];
        for (int i = 0; i < fields.size(); i++) {
            long length = fields.get(i).length();
            if (length < 0 || length > Long.MAX_VALUE - end)
                throw Wire.protocol("Selection length exceeds client bound");
            offsets[i] = end;
            end += length;
        }
        ParallelRetrieval group = new ParallelRetrieval();
        parallelRetrieval = group;
        boolean interrupted = false;
        try (ExecutorService executor = Executors
                .newFixedThreadPool(Math.min(parallelism, Math.max(1, fields.size())))) {
            group.executor = executor;
            var completed = new ExecutorCompletionService<Void>(executor);
            AtomicInteger next = new AtomicInteger();
            int workers = Math.min(parallelism, fields.size());
            try {
                if (cancelled)
                    group.cancel();
                open();
                for (int i = 0; i < workers; i++) {
                    completed.submit(() -> {
                        try {
                            group.withClient(client -> {
                                for (int index; (index = next.getAndIncrement()) < fields.size();) {
                                    group.check();
                                    Field field = fields.get(index);
                                    client.retrieve(field,
                                            new PositionalOutput(output, offsets[index], field.length()));
                                }
                            });
                            return null;
                        } catch (Exception | Error ex) {
                            group.fail(ex);
                            throw ex;
                        }
                    });
                }
                for (int i = 0; i < workers; i++)
                    completed.take().get();
                group.check();
                completed.submit(() -> {
                    try {
                        group.withClient(client -> ensureSelectionUnchanged(fields, client.inspect(request)));
                        return null;
                    } catch (Exception | Error ex) {
                        group.fail(ex);
                        throw ex;
                    }
                });
                completed.take().get();
                group.check();
                open();
                output.position(end);
                return end - start;
            } catch (InterruptedException ex) {
                interrupted = true;
                IOException failure = new IOException("FDB parallel retrieval interrupted", ex);
                group.fail(failure);
                return throwParallelFailure(group.failure);
            } catch (ExecutionException | RejectedExecutionException ex) {
                if (group.failure == null)
                    group.fail(new IOException("FDB parallel retrieval failed", ex));
                return throwParallelFailure(group.failure);
            } catch (IOException | RuntimeException | Error ex) {
                group.fail(ex);
                return throwParallelFailure(group.failure);
            } finally {
                // Close sockets before ExecutorService.close joins, including clients racing startup.
                group.cancel();
                interrupted |= Thread.interrupted();
            }
        } finally {
            parallelRetrieval = null;
            if (interrupted)
                Thread.currentThread().interrupt();
        }
    }

    private static long throwParallelFailure(Throwable failure) throws IOException {
        if (failure instanceof IOException io)
            throw io;
        if (failure instanceof RuntimeException runtime)
            throw runtime;
        if (failure instanceof Error error)
            throw error;
        throw new IOException("FDB parallel retrieval failed", failure);
    }

    @FunctionalInterface
    private interface ClientAction {
        void run(FdbClient client) throws IOException;
    }

    private final class ParallelRetrieval {
        private final Set<FdbClient> clients = new HashSet<>();
        private final Set<Thread> starting = new HashSet<>();
        private volatile ExecutorService executor;
        private boolean stopped;
        private volatile Throwable failure;

        synchronized void check() throws IOException {
            if (stopped || cancelled)
                throw new IOException("FDB parallel retrieval cancelled");
        }

        void withClient(ClientAction action) throws IOException {
            Thread thread = Thread.currentThread();
            synchronized (this) {
                check();
                starting.add(thread);
            }
            try (FdbClient client = new FdbClient(endpoint, mode, timeout, maxFields, sockets)) {
                synchronized (this) {
                    starting.remove(thread);
                    clients.add(client);
                    if (stopped || cancelled)
                        client.cancel();
                }
                try {
                    check();
                    action.run(client);
                } finally {
                    client.cancel();
                }
            } finally {
                synchronized (this) {
                    starting.remove(thread);
                }
            }
        }

        synchronized void fail(Throwable ex) {
            if (failure == null)
                failure = ex;
            else if (failure != ex)
                failure.addSuppressed(ex);
            cancel();
        }

        synchronized void cancel() {
            stopped = true;
            clients.forEach(FdbClient::cancel);
            // Interrupt startup only: interrupting a positional write would close the caller's FileChannel.
            starting.forEach(Thread::interrupt);
            ExecutorService pool = executor;
            if (pool != null)
                pool.shutdown();
        }
    }

    private static final class PositionalOutput extends OutputStream {
        private final FileChannel output;
        private long position;
        private long remaining;

        PositionalOutput(FileChannel output, long position, long length) {
            this.output = output;
            this.position = position;
            this.remaining = length;
        }

        @Override
        public void write(int value) throws IOException {
            write(new byte[] { (byte) value }, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
            if (length > remaining)
                throw Wire.protocol("Field output exceeds its assigned extent");
            ByteBuffer buffer = ByteBuffer.wrap(bytes, offset, length);
            while (buffer.hasRemaining()) {
                int count = output.write(buffer, position);
                if (count <= 0)
                    throw new IOException("FDB staging channel made no write progress");
                position += count;
                remaining -= count;
            }
        }
    }

    static void ensureSelectionUnchanged(List<Field> before, List<Field> after) throws IOException {
        if (!before.equals(after))
            throw new IOException("FDB selection changed during retrieval; output is not verified");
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
        ArchivePayload prepared = prepareArchive(schema, key, bytes);
        Schema.Parts parts = prepared.parts();
        byte[] payload = prepared.bytes();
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

    private static ArchivePayload prepareArchive(Schema schema, Key key, byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > Frame.MAX_PAYLOAD) {
            throw new FdbException(FdbException.Kind.VALIDATION, "Archive field must fit one bounded, nonempty frame");
        }

        Schema.Parts parts = schema.partition(key);
        byte[] payload = new Wire.Writer().key(parts.database()).key(key).raw(bytes).bytes();
        if (payload.length > Frame.MAX_PAYLOAD) {
            throw new FdbException(FdbException.Kind.VALIDATION, "Field exceeds the bounded archive frame size");
        }
        return new ArchivePayload(parts, payload);
    }

    static List<Key> prepareArchiveRecords(Schema schema, List<GribReader.Message> messages) throws IOException {
        List<Key> keys = new ArrayList<>(messages.size());
        Set<List<String>> identities = new HashSet<>();
        for (var message : messages) {
            Key key = schema.canonicalize(new Key(message.metadata()));
            Schema.Parts parts = prepareArchive(schema, key, message.bytes()).parts();
            List<String> identity = List.of(String.join(":", parts.database().values().values()),
                    String.join(":", parts.index().values().values()),
                    String.join(":", parts.datum().values().values()));
            if (!identities.add(identity)) {
                throw new FdbException(FdbException.Kind.VALIDATION,
                        "GRIB fields in one message resolve to the same FDB key");
            }
            keys.add(key);
        }
        return keys;
    }

    /**
     * Validates every derived GRIB archive record against the connected schema and archive frame bounds without sending
     * data or closing the input. Returns the number of records, or zero for an empty stream. This does not guarantee
     * server acceptance or successful delivery.
     */
    public synchronized long validateArchive(InputStream input) throws IOException {
        open();
        if (archiveFailure != null)
            throw archiveFailure;
        return validateArchive(schema, input);
    }

    static long validateArchive(Schema schema, InputStream input) throws IOException {
        GribReader reader = new GribReader(input);
        long count = 0;
        List<GribReader.Message> messages;
        while ((messages = nextArchiveBatch(reader)) != null) {
            prepareArchiveRecords(schema, messages);
            count += messages.size();
        }
        return count;
    }

    /**
     * Archives a GRIB stream using derived metadata and returns the number of records; does not close input or flush. A
     * failure after a record was sent poisons this archive cycle: reconcile rather than replay.
     */
    public synchronized long archive(InputStream input) throws IOException {
        open();
        if (archiveFailure != null)
            throw archiveFailure;
        long count = 0;
        try {
            GribReader reader = new GribReader(input);
            List<GribReader.Message> messages;
            while ((messages = nextArchiveBatch(reader)) != null) {
                List<Key> keys = prepareArchiveRecords(schema, messages);
                for (int i = 0; i < messages.size(); i++) {
                    archive(keys.get(i), messages.get(i).bytes());
                    count++;
                }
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

    private static List<GribReader.Message> nextArchiveBatch(GribReader reader) throws IOException {
        try {
            return reader.nextBatch();
        } catch (GribException ex) {
            FdbException.Kind kind = switch (ex.kind()) {
            case VALIDATION, WARNING -> FdbException.Kind.VALIDATION;
            case UNSUPPORTED -> FdbException.Kind.UNSUPPORTED;
            };
            throw new FdbException(kind, ex.getMessage(), ex);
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

    /** Interrupts active transports and parallel startup without closing caller-owned output. */
    public void cancel() {
        cancelled = true;
        synchronized (startupLock) {
            if (storeStartup != null)
                storeStartup.interrupt();
        }
        catalogue.cancel();
        stores.values().forEach(Connection::cancel);
        FdbClient verification = verificationClient;
        if (verification != null)
            verification.cancel();
        ParallelRetrieval parallel = parallelRetrieval;
        if (parallel != null)
            parallel.cancel();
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
