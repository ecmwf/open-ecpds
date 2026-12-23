/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.common.ectrans.module;

import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_CONNECTIONS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TRACE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_EXPECTED_KEYS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_MAX_STAGING_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_MAX_FIELDS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_RETRIEVAL_THREADS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_REQUESTS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_EXPECTED_KEYS_BY_SELECTION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_PORT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_TIMEOUT;

import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.Socket;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.channels.Channels;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import java.util.zip.DataFormatException;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.ectrans.DeliveryTrace;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.rmi.ClientSocketStatistics;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.text.Format;
import ecmwf.fdb.Endpoint;
import ecmwf.fdb.FdbClient;
import ecmwf.fdb.Field;
import ecmwf.fdb.Key;
import ecmwf.fdb.Request;
import ecmwf.fdb.SocketLifecycle;

/**
 * FDB GRIB archive/retrieve adapter. Names for GET and SIZE are FDB selections, not filenames; selections need not be
 * complete.
 */
public final class FdbModule extends TransferModule {
    private static final Logger _log = LogManager.getLogger(FdbModule.class);
    private static final String ACQUISITION_PREFIX = "/_fdb/";
    private static final String ACQUISITION_SUFFIX = ".grib";
    private static final String COMPRESSED_PREFIX = "/_fdbz/";
    private static final String NAMED_PREFIX = "/_fdbn/";
    private static final int MAX_SOURCE_LENGTH = 232;
    private static final int MAX_REQUEST_BYTES = 65_536;
    private volatile FdbClient client;
    private boolean closed;
    private boolean putActive;
    private final Object putStateLock = new Object();
    private volatile boolean putAborted;
    private long maxStagingSize;
    private Set<Key> expectedKeys;
    private Map<String, Set<Key>> expectedKeysBySelection = Map.of();
    private Map<String, String> requests = Map.of();
    private int retrievalThreads = 1;
    private volatile OutputStream activePut;
    private volatile boolean getActive;
    private volatile boolean closeRequested;
    private volatile String status = "INIT";
    private volatile ClientSocketStatistics statistics;
    private final Map<Socket, Long> socketStarts = new ConcurrentHashMap<>();

    @Override
    public String getStatus() {
        return status;
    }

    @Override
    public int getPort(final ECtransSetup setup) throws IOException {
        try {
            return Integer.parseInt(setup.get(HOST_FDB_PORT, Integer.toString(Cnf.at("FdbModule", "port", 9000))));
        } catch (final NumberFormatException ex) {
            throw new IOException("Invalid FDB catalogue port", ex);
        }
    }

    static Endpoint endpoint(final String location, final int defaultPort) throws IOException {
        try {
            if (location == null || location.isBlank()) {
                throw new IllegalArgumentException("Missing FDB location");
            }
            final var uri = new URI(location.contains("://") ? location : "fdb://" + location);
            if (!"fdb".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || (uri.getRawPath() != null && !uri.getRawPath().isEmpty() && !"/".equals(uri.getRawPath()))
                    || uri.getRawAuthority().endsWith(":")) {
                throw new IllegalArgumentException("Expected fdb://host[:port] or host[:port]");
            }
            String host = uri.getHost();
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            return new Endpoint(host, uri.getPort() == -1 ? defaultPort : uri.getPort());
        } catch (final IllegalArgumentException | URISyntaxException ex) {
            throw new IOException("Invalid FDB location: " + location, ex);
        }
    }

    @Override
    public synchronized void connect(final String location, final ECtransSetup setup) throws IOException {
        if (closed || client != null) {
            throw failure("FDB module is closed or already connected");
        }
        if (setup == null) {
            throw failure("FDB setup is required");
        }
        final var trace = new DeliveryTrace("fdb", DeliveryTrace.Mode.of(setup.getString(HOST_ECTRANS_TRACE)));
        if (trace.getMode() != DeliveryTrace.Mode.OFF) {
            deliveryTrace = trace;
            setAttribute(trace);
        }
        setStatus("CONNECT");
        try {
            final var endpoint = endpoint(location, getPort(setup));
            final int connections = Integer
                    .parseInt(setup.get(HOST_FDB_CONNECTIONS, Integer.toString(Cnf.at("FdbModule", "connections", 2))));
            final Duration timeout = setup.get(HOST_FDB_TIMEOUT,
                    Duration.ofSeconds(Cnf.at("FdbModule", "timeoutSeconds", 30)));
            if ((connections != 1 && connections != 2) || timeout.isZero() || timeout.isNegative()
                    || timeout.compareTo(Duration.ofMinutes(5)) > 0) {
                throw new IllegalArgumentException("FDB requires 1 or 2 connections and timeout > 0 and <= 5 minutes");
            }
            expectedKeys = expectedKeys(setup.get(HOST_FDB_EXPECTED_KEYS, ""));
            expectedKeysBySelection = expectedKeysBySelection(setup.get(HOST_FDB_EXPECTED_KEYS_BY_SELECTION, ""));
            requests = requests(setup.get(HOST_FDB_REQUESTS, ""));
            retrievalThreads = setup.getInteger(HOST_FDB_RETRIEVAL_THREADS);
            if (retrievalThreads < 1 || retrievalThreads > 8)
                throw new IllegalArgumentException("fdb.retrievalThreads must be between 1 and 8");
            maxStagingSize = stagingLimit(setup);
            trace.line("connect " + endpoint.host() + ":" + endpoint.port() + " connections=" + connections
                    + " timeout=" + timeout.toSeconds() + "s retrievalThreads=" + retrievalThreads + " maxStagingSize="
                    + maxStagingSize + " maxFields=" + setup.getInteger(HOST_FDB_MAX_FIELDS));
            client = new FdbClient(endpoint, connections, timeout, setup.getInteger(HOST_FDB_MAX_FIELDS),
                    socketLifecycle(setup));
            setAttribute("remote.hostName", endpoint.host());
        } catch (final IOException | IllegalArgumentException ex) {
            trace.line("connect failed: " + DeliveryTrace.describe(ex));
            setStatus("ERROR");
            throw new IOException("FDB connect failed: " + ex.getMessage(), ex);
        }
    }

    private SocketLifecycle socketLifecycle(final ECtransSetup setup) {
        statistics = null;
        removeAttribute(ClientSocketStatistics.class.getName());
        if (setup.getBoolean(ECtransOptions.HOST_ECTRANS_SOCKET_STATISTICS) && getAttribute("connectOptions") != null) {
            statistics = new ClientSocketStatistics();
            setAttribute(statistics);
        }
        final var collector = statistics;
        final var config = new SocketConfig(statistics, "FDBSocketConfig", getDebug());
        setup.setBooleanIfPresent(ECtransOptions.HOST_ECTRANS_TCP_NO_DELAY, config::setTcpNoDelay);
        setup.setBooleanIfPresent(ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE, config::setKeepAlive);
        setup.setBooleanIfPresent(ECtransOptions.HOST_ECTRANS_TCP_TIME_STAMP, config::setTCPTimeStamp);
        setup.setBooleanIfPresent(ECtransOptions.HOST_ECTRANS_TCP_QUICK_ACK, config::setTCPQuickAck);
        setup.setStringIfPresent(ECtransOptions.HOST_ECTRANS_TCP_CONGESTION_CONTROL, config::setTCPCongestion);
        setup.setByteSizeIfPresent(ECtransOptions.HOST_ECTRANS_SO_MAX_PACING_RATE, config::setSOMaxPacingRate);
        setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_MAX_SEGMENT, config::setTCPMaxSegment);
        setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_WINDOW_CLAMP, config::setTCPWindowClamp);
        setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE_TIME, config::setTCPKeepAliveTime);
        setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE_INTERVAL, config::setTCPKeepAliveInterval);
        setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE_PROBES, config::setTCPKeepAliveProbes);
        setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_USER_TIMEOUT, config::setTCPUserTimeout);
        setup.setBooleanIfPresent(ECtransOptions.HOST_ECTRANS_TCP_LINGER_ENABLE,
                enable -> setup.setIntegerIfPresent(ECtransOptions.HOST_ECTRANS_TCP_LINGER_TIME,
                        time -> config.setTCPLinger(enable, time)));
        return new SocketLifecycle() {
            @Override
            public void connected(final Socket socket) throws IOException {
                config.configureSocket(socket);
                if (collector != null)
                    socketStarts.put(socket, System.currentTimeMillis());
            }

            @Override
            public void closing(final Socket socket) {
                synchronized (socket) {
                    final var start = socketStarts.remove(socket);
                    if (start != null) {
                        try {
                            collector.add(socket, start);
                        } catch (final IOException | RuntimeException ex) {
                            _log.warn("Unable to collect closing FDB socket statistics", ex);
                        }
                    }
                }
            }

            @Override
            public void closed(final Socket socket) {
                socketStarts.remove(socket);
            }
        };
    }

    @Override
    public void updateSocketStatistics() throws IOException {
        for (final var entry : socketStarts.entrySet()) {
            final var socket = entry.getKey();
            synchronized (socket) {
                if (socketStarts.containsKey(socket))
                    statistics.add(socket, entry.getValue());
            }
        }
    }

    static long stagingLimit(final ECtransSetup setup) {
        if (!setup.getConfiguredParameterNames().contains(HOST_FDB_MAX_STAGING_SIZE.getParameter()))
            throw new IllegalArgumentException(
                    "Missing fdb.maxStagingSize: set a positive per-transfer byte size on the FDB Host");
        try {
            final long size = ByteSize.parse(setup.get(HOST_FDB_MAX_STAGING_SIZE, "")).size();
            if (size <= 0)
                throw new IllegalArgumentException("size must be positive");
            return size;
        } catch (final RuntimeException ex) {
            throw new IllegalArgumentException(
                    "Invalid fdb.maxStagingSize: set a positive per-transfer byte size on the FDB Host", ex);
        }
    }

    /** What happened during this attempt, published to the Mover for the failed attempts. */
    private volatile DeliveryTrace deliveryTrace;

    private void setStatus(final String value) {
        status = value;
        final var trace = deliveryTrace;
        if (trace != null) {
            trace.step(value);
        }
    }

    private void traceLine(final String text) {
        final var trace = deliveryTrace;
        if (trace != null) {
            trace.line(text);
        }
    }

    private void traceFailure(final String operation, final Throwable error) {
        traceLine(operation + " failed: " + DeliveryTrace.describe(error));
    }

    private static long millis(final long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private IOException failure(final String message) {
        setStatus("ERROR");
        return new IOException(message);
    }

    private FdbClient connected() throws IOException {
        if (closed || client == null) {
            throw failure("FDB module is not connected or is closed");
        }
        return client;
    }

    private void position(final long posn) throws IOException {
        if (posn != 0) {
            throw failure("FDB does not support resumed transfers");
        }
    }

    private Request request(final String name) throws IOException {
        try {
            final var text = selection(name);
            if (text != null && text.startsWith("@")) {
                final var resolved = requests.get(text.substring(1));
                if (resolved == null)
                    throw new IllegalArgumentException("Unknown FDB named selection");
                if (name.startsWith(NAMED_PREFIX) && name.contains("~") && !namedSource(text, resolved).equals(name))
                    throw new IOException("FDB named selection configuration changed since discovery");
                return Request.parse(resolved);
            }
            return Request.parse(text);
        } catch (final IllegalArgumentException | NullPointerException ex) {
            setStatus("ERROR");
            throw new IOException("Invalid FDB selection: " + ex.getMessage(), ex);
        }
    }

    static String namedSource(final String name, final String request) throws IOException {
        if (name == null || !name.startsWith("@"))
            throw new IOException("FDB named selection must start with @");
        acquisitionSource(name);
        try {
            final var digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(request.getBytes(StandardCharsets.UTF_8));
            return NAMED_PREFIX + name.substring(1) + "~" + java.util.HexFormat.of().formatHex(digest)
                    + ACQUISITION_SUFFIX;
        } catch (final java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String acquisitionSource(final String selection) throws IOException {
        try {
            if (selection != null && selection.startsWith("@")) {
                final var name = selection.substring(1);
                if (!name.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}"))
                    throw new IllegalArgumentException("Invalid FDB selection name");
                return NAMED_PREFIX + name + ACQUISITION_SUFFIX;
            }
            Request.parse(selection);
            final byte[] bytes = selection.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_REQUEST_BYTES)
                throw new IOException("FDB acquisition request exceeds 65536 UTF-8 bytes");
            final var encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            final var source = ACQUISITION_PREFIX + encoded + ACQUISITION_SUFFIX;
            if (source.length() <= MAX_SOURCE_LENGTH)
                return source;
            final var deflater = new Deflater(Deflater.BEST_COMPRESSION);
            final var compressed = new ByteArrayOutputStream();
            try {
                deflater.setInput(bytes);
                deflater.finish();
                final byte[] buffer = new byte[1024];
                while (!deflater.finished())
                    compressed.write(buffer, 0, deflater.deflate(buffer));
            } finally {
                deflater.end();
            }
            final var compact = COMPRESSED_PREFIX
                    + Base64.getUrlEncoder().withoutPadding().encodeToString(compressed.toByteArray())
                    + ACQUISITION_SUFFIX;
            if (compact.length() > MAX_SOURCE_LENGTH)
                throw new IOException(
                        "FDB acquisition request cannot fit its source name; configure fdb.requests and use @name");
            return compact;
        } catch (final IllegalArgumentException | NullPointerException ex) {
            throw new IOException("Invalid FDB selection: " + ex.getMessage(), ex);
        }
    }

    private static ObjectMapper jsonMapper() {
        return new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    static Map<String, String> requests(final String text) {
        if (text == null || text.isBlank())
            return Map.of();
        try {
            if (text.length() > 4_000_000)
                throw new IllegalArgumentException("value is too large");
            final var root = jsonMapper().readTree(text);
            if (root == null || !root.isObject() || root.size() > 1000)
                throw new IllegalArgumentException("expected an object of at most 1000 named selections");
            final Map<String, String> result = new LinkedHashMap<>();
            final var entries = root.fields();
            while (entries.hasNext()) {
                final var entry = entries.next();
                if (!entry.getKey().matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}") || !entry.getValue().isTextual())
                    throw new IllegalArgumentException("invalid selection name or request");
                final var request = entry.getValue().textValue();
                if (request.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES)
                    throw new IllegalArgumentException("request exceeds 65536 UTF-8 bytes");
                Request.parse(request);
                result.put(entry.getKey(), request);
            }
            return Map.copyOf(result);
        } catch (final IOException | IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid fdb.requests: " + ex.getMessage(), ex);
        }
    }

    static Map<String, Set<Key>> expectedKeysBySelection(final String text) {
        if (text == null || text.isBlank())
            return Map.of();
        try {
            if (text.length() > 4_000_000)
                throw new IllegalArgumentException("value is too large");
            final var root = jsonMapper().readTree(text);
            if (root == null || !root.isObject() || root.size() > 1000)
                throw new IllegalArgumentException("expected an object of at most 1000 selections");
            final Map<String, Set<Key>> result = new LinkedHashMap<>();
            final var entries = root.fields();
            while (entries.hasNext()) {
                final var entry = entries.next();
                if (entry.getKey().startsWith("@"))
                    acquisitionSource(entry.getKey());
                else {
                    Request.parse(entry.getKey());
                    if (entry.getKey().getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES)
                        throw new IllegalArgumentException("request exceeds 65536 UTF-8 bytes");
                }
                result.put(entry.getKey(), expectedKeys(entry.getValue().toString()));
            }
            return Map.copyOf(result);
        } catch (final IOException | IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid fdb.expectedKeysBySelection: " + ex.getMessage(), ex);
        }
    }

    private Set<Key> expectedFor(final String name) throws IOException {
        return expectedKeysBySelection.getOrDefault(selection(name), expectedKeys);
    }

    static Set<Key> expectedKeys(final String text) {
        if (text == null || text.isBlank())
            return null;
        try {
            if (text.length() > 4_000_000)
                throw new IllegalArgumentException("value is too large");
            final var mapper = jsonMapper();
            final var root = mapper.readTree(text);
            if (root == null || !root.isArray() || root.isEmpty() || root.size() > 10_000)
                throw new IllegalArgumentException("expected a nonempty array of at most 10000 field keys");
            final Set<Key> keys = new HashSet<>();
            for (final var node : root) {
                if (!node.isObject() || node.isEmpty())
                    throw new IllegalArgumentException("each field key must be a nonempty object");
                final var values = new LinkedHashMap<String, String>();
                final var entries = node.fields();
                while (entries.hasNext()) {
                    final var entry = entries.next();
                    if (!entry.getValue().isTextual())
                        throw new IllegalArgumentException("field values must be strings");
                    values.put(entry.getKey(), entry.getValue().textValue());
                }
                if (!keys.add(new Key(values)))
                    throw new IllegalArgumentException("duplicate expected field key");
            }
            return Set.copyOf(keys);
        } catch (final IOException | IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid fdb.expectedKeys: " + ex.getMessage(), ex);
        }
    }

    static void checkExpectedKeys(final Set<Key> expected, final List<Field> fields) throws IOException {
        if (expected == null)
            return;
        final Set<Key> found = new HashSet<>();
        for (final var field : fields) {
            final Set<String> names = new HashSet<>();
            for (final var part : field.parts()) {
                for (final var name : part.values().keySet()) {
                    if (!names.add(name))
                        throw new IOException("FDB field contains duplicate metadata keyword: " + name);
                }
            }
            if (!found.add(field.key()))
                throw new IOException("FDB selection contains duplicate field keys");
        }
        if (!found.equals(expected))
            throw new IOException("FDB selection does not match fdb.expectedKeys (expected " + expected.size()
                    + " fields, found " + found.size() + "; missing " + difference(expected, found) + ", unexpected "
                    + difference(found, expected) + ")");
    }

    private static int difference(final Set<Key> left, final Set<Key> right) {
        int count = 0;
        for (final var key : left)
            if (!right.contains(key))
                count++;
        return count;
    }

    private void checkStagingSize(final long size) throws IOException {
        if (size > maxStagingSize)
            throw new IOException("FDB staging requires " + size + " bytes, exceeding fdb.maxStagingSize ("
                    + maxStagingSize + " bytes)");
    }

    static OutputStream boundedOutput(final OutputStream output, final long limit) {
        return new FilterOutputStream(output) {
            private long count;

            @Override
            public void write(final int value) throws IOException {
                if (count >= limit)
                    throw new IOException("FDB staged data exceeds allowed size of " + limit
                            + " bytes (fdb.maxStagingSize or expected input size)");
                out.write(value);
                count++;
            }

            @Override
            public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
                if (length > limit - count)
                    throw new IOException("FDB staged data exceeds allowed size of " + limit
                            + " bytes (fdb.maxStagingSize or expected input size)");
                out.write(bytes, offset, length);
                count += length;
            }
        };
    }

    private static final class Staging implements AutoCloseable {
        private final SecureDirectoryStream<Path> parent;
        private SecureDirectoryStream<Path> directory;
        private SeekableByteChannel channel;
        private Path name;
        private Object fileKey;
        private boolean done;

        Staging(final String prefix) throws IOException {
            final Path root = Path.of(System.getProperty("java.io.tmpdir"));
            if (!root.getFileSystem().supportedFileAttributeViews().contains("posix"))
                throw new IOException("FDB staging requires POSIX private directory permissions");
            if (!Files.readAttributes(root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isDirectory())
                throw new IOException("FDB staging root must be a directory, not a symbolic link");
            final int mode;
            try {
                mode = (Integer) Files.getAttribute(root, "unix:mode", LinkOption.NOFOLLOW_LINKS);
            } catch (final UnsupportedOperationException ex) {
                throw new IOException("FDB staging requires Unix directory security attributes", ex);
            }
            if ((mode & 0022) != 0 && (mode & 01000) == 0)
                throw new IOException("FDB staging root must not be writable by others without the sticky bit");
            final var parentStream = Files.newDirectoryStream(root);
            if (!(parentStream instanceof SecureDirectoryStream<?>)) {
                parentStream.close();
                throw new IOException("FDB staging requires secure directory streams");
            }
            @SuppressWarnings("unchecked")
            final var secureParent = (SecureDirectoryStream<Path>) parentStream;
            parent = secureParent;
            try {
                final var permissions = java.nio.file.attribute.PosixFilePermissions
                        .asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
                name = Files.createTempDirectory(root, prefix, permissions).getFileName();
                final BasicFileAttributes created = attributes();
                if (!created.isDirectory() || created.fileKey() == null)
                    throw new IOException("Cannot verify FDB staging directory identity");
                fileKey = created.fileKey();
                directory = parent.newDirectoryStream(name, LinkOption.NOFOLLOW_LINKS);
                final var opened = directory.getFileAttributeView(BasicFileAttributeView.class).readAttributes();
                if (!fileKey.equals(opened.fileKey()))
                    throw new IOException("FDB staging directory was replaced");
                final Set<OpenOption> options = Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.READ,
                        StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE, LinkOption.NOFOLLOW_LINKS);
                final var filePermissions = java.nio.file.attribute.PosixFilePermissions
                        .asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
                channel = directory.newByteChannel(Path.of("data.grib"), options, filePermissions);
            } catch (final IOException | RuntimeException ex) {
                try {
                    close();
                } catch (final IOException cleanup) {
                    ex.addSuppressed(cleanup);
                }
                throw ex;
            }
        }

        private BasicFileAttributes attributes() throws IOException {
            return parent.getFileAttributeView(name, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)
                    .readAttributes();
        }

        OutputStream output() {
            return new FilterOutputStream(Channels.newOutputStream(channel)) {
                @Override
                public void close() throws IOException {
                    flush();
                }
            };
        }

        InputStream input() throws IOException {
            channel.position(0);
            return new FilterInputStream(Channels.newInputStream(channel)) {
                @Override
                public void close() {
                    // The staging object owns the channel.
                }
            };
        }

        @Override
        public synchronized void close() throws IOException {
            if (done)
                return;
            done = true;
            IOException error = null;
            try {
                if (channel != null)
                    channel.close();
            } catch (final IOException ex) {
                error = ex;
            }
            try {
                if (directory != null)
                    directory.close();
            } catch (final IOException ex) {
                if (error == null)
                    error = ex;
                else
                    error.addSuppressed(ex);
            }
            try {
                if (name != null && fileKey != null) {
                    final var current = attributes();
                    if (!current.isDirectory() || !fileKey.equals(current.fileKey()))
                        throw new IOException("FDB staging directory was replaced; not removing it");
                    parent.deleteDirectory(name);
                }
            } catch (final IOException ex) {
                if (error == null)
                    error = ex;
                else
                    error.addSuppressed(ex);
            }
            try {
                parent.close();
            } catch (final IOException ex) {
                if (error == null)
                    error = ex;
                else
                    error.addSuppressed(ex);
            }
            if (error != null)
                throw error;
        }
    }

    static String selection(final String name) throws IOException {
        if (name != null && name.startsWith(NAMED_PREFIX)) {
            if (!name.endsWith(ACQUISITION_SUFFIX))
                throw new IOException("Invalid FDB acquisition source");
            final var token = name.substring(NAMED_PREFIX.length(), name.length() - ACQUISITION_SUFFIX.length());
            final int separator = token.indexOf('~');
            final var text = "@" + (separator < 0 ? token : token.substring(0, separator));
            if (separator >= 0 && !token.substring(separator + 1).matches("[a-f0-9]{64}"))
                throw new IOException("Invalid FDB acquisition source");
            if (separator < 0 && !acquisitionSource(text).equals(name))
                throw new IOException("Invalid FDB acquisition source");
            acquisitionSource(text);
            return text;
        }
        if (name != null && name.startsWith(COMPRESSED_PREFIX)) {
            if (!name.endsWith(ACQUISITION_SUFFIX) || name.length() > MAX_SOURCE_LENGTH)
                throw new IOException("Invalid FDB acquisition source");
            final var inflater = new Inflater();
            try {
                final var token = name.substring(COMPRESSED_PREFIX.length(),
                        name.length() - ACQUISITION_SUFFIX.length());
                inflater.setInput(Base64.getUrlDecoder().decode(token));
                final var output = new ByteArrayOutputStream();
                final byte[] buffer = new byte[1024];
                while (!inflater.finished()) {
                    final int count = inflater.inflate(buffer);
                    if (count == 0 || count > MAX_REQUEST_BYTES - output.size())
                        throw new IOException("Invalid or excessive compressed FDB selection");
                    output.write(buffer, 0, count);
                }
                if (inflater.getRemaining() != 0)
                    throw new IOException("Trailing compressed FDB selection data");
                final var text = output.toString(StandardCharsets.UTF_8);
                if (!acquisitionSource(text).equals(name))
                    throw new IOException("Invalid FDB acquisition source");
                return text;
            } catch (final DataFormatException | IllegalArgumentException ex) {
                throw new IOException("Invalid FDB acquisition source", ex);
            } finally {
                inflater.end();
            }
        }
        if (name == null || !name.startsWith(ACQUISITION_PREFIX))
            return name;
        if (!name.endsWith(ACQUISITION_SUFFIX) || name.length() > MAX_SOURCE_LENGTH)
            throw new IOException("Invalid FDB acquisition source");
        try {
            final var token = name.substring(ACQUISITION_PREFIX.length(), name.length() - ACQUISITION_SUFFIX.length());
            final var text = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
            if (!acquisitionSource(text).equals(name))
                throw new IOException("Invalid FDB acquisition source");
            return text;
        } catch (final IllegalArgumentException ex) {
            throw new IOException("Invalid FDB acquisition source", ex);
        }
    }

    static String[] acquisitionListing(final String source, final String pattern, final List<Field> fields)
            throws IOException {
        if (fields.isEmpty())
            return new String[0];
        try {
            if (pattern != null && !pattern.isEmpty() && !Pattern.compile(pattern).matcher(source).matches())
                return new String[0];
            long total = 0;
            long newest = 0;
            for (final var field : fields) {
                total = Math.addExact(total, field.length());
                newest = Math.max(newest, field.timestamp());
            }
            if (total <= 0)
                throw new IOException("FDB selection has no readable field data");
            final long timestamp = newest > 0 ? Math.multiplyExact(newest, 1000) : 946684800000L;
            return new String[] { "-rw-r--r-- 1 fdb fdb " + total + " " + Format.formatTime(timestamp) + " " + source };
        } catch (final ArithmeticException | PatternSyntaxException ex) {
            throw new IOException("Invalid FDB acquisition listing", ex);
        }
    }

    @Override
    public synchronized String[] listAsStringArray(final String directory, final String pattern) throws IOException {
        final var current = connected();
        setStatus("LIST");
        try {
            final var selection = request(directory);
            final var source = directory.startsWith("@") ? namedSource(directory, requests.get(directory.substring(1)))
                    : acquisitionSource(directory);
            final var started = System.nanoTime();
            final var fields = current.inspect(selection);
            traceLine("inspect: " + fields.size() + " fields in " + millis(started) + "ms");
            checkExpectedKeys(expectedFor(directory), fields);
            return acquisitionListing(source, pattern, fields);
        } catch (final IOException ex) {
            traceFailure("list", ex);
            setStatus("ERROR");
            throw ex;
        }
    }

    private void remoteName(final String name) throws IOException {
        if (name == null)
            throw failure("FDB name is required");
        setAttribute("remote.fileName", name);
    }

    @Override
    public synchronized OutputStream put(final String name, final long posn, final long size) throws IOException {
        beginPut();
        try {
            return createPut(name, posn, size);
        } catch (final IOException | RuntimeException ex) {
            synchronized (putStateLock) {
                putActive = false;
            }
            throw ex;
        }
    }

    private void beginPut() throws IOException {
        synchronized (putStateLock) {
            if (putActive)
                throw failure("An FDB archive stream is already open");
            putActive = true;
            putAborted = false;
        }
    }

    private OutputStream createPut(final String name, final long posn, final long size) throws IOException {
        position(posn);
        if (size < 0) {
            throw failure("FDB archive requires a known input size");
        }
        try {
            checkStagingSize(size);
        } catch (final IOException ex) {
            setStatus("ERROR");
            throw ex;
        }
        connected();
        setStatus("PUT");
        remoteName(name);
        try {
            final Staging staging = new Staging("ecpds-fdb-put-");
            try {
                final OutputStream output = boundedOutput(staging.output(), size);
                activePut = archiveStream(output, size, () -> staging.channel.size(), staging::close, () -> {
                    synchronized (FdbModule.this) {
                        final var current = connected();
                        try {
                            final var started = System.nanoTime();
                            try (InputStream input = staging.input()) {
                                final var fields = current.validateArchive(input);
                                traceLine("validate archive: " + fields + " fields in " + millis(started) + "ms");
                                if (fields == 0) {
                                    throw new IOException("FDB archive requires at least one GRIB field");
                                }
                            }
                            final var archiveStarted = System.nanoTime();
                            try (InputStream input = staging.input()) {
                                current.archive(input);
                            }
                            traceLine("archive done in " + millis(archiveStarted) + "ms");
                            setStatus("FLUSH");
                            final var flushStarted = System.nanoTime();
                            current.flush();
                            traceLine("flush done in " + millis(flushStarted) + "ms");
                        } catch (final IOException | RuntimeException ex) {
                            traceFailure("archive", ex);
                            throw ex;
                        }
                    }
                }, () -> {
                    synchronized (FdbModule.this) {
                        setStatus("ERROR");
                    }
                }, () -> {
                    synchronized (FdbModule.this) {
                        synchronized (putStateLock) {
                            putActive = false;
                            activePut = null;
                        }
                    }
                });
                return activePut;
            } catch (final RuntimeException ex) {
                try {
                    staging.close();
                } catch (final IOException cleanup) {
                    ex.addSuppressed(cleanup);
                }
                throw ex;
            }
        } catch (final IOException ex) {
            traceFailure("put", ex);
            setStatus("ERROR");
            throw ex;
        }
    }

    @FunctionalInterface
    interface ArchiveAction {
        void run() throws IOException;
    }

    @Override
    public void abortPut() {
        final FdbClient current;
        synchronized (putStateLock) {
            putAborted = true;
            current = putActive ? client : null;
        }
        if (current != null)
            current.cancel();
    }

    @Override
    public void abortOnReset() {
        abortPut();
    }

    @Override
    public boolean closeInputBeforePutOutput() {
        return true;
    }

    OutputStream archiveStream(final Path path, final OutputStream output, final long expectedSize,
            final ArchiveAction archive, final Runnable failed, final Runnable finished) {
        return archiveStream(output, expectedSize, () -> Files.size(path), () -> Files.deleteIfExists(path), archive,
                failed, finished);
    }

    @FunctionalInterface
    interface StagingSize {
        long get() throws IOException;
    }

    private OutputStream archiveStream(final OutputStream output, final long expectedSize, final StagingSize size,
            final ArchiveAction cleanup, final ArchiveAction archive, final Runnable failed, final Runnable finished) {
        return new FilterOutputStream(output) {
            private IOException error;
            private boolean done;

            private void writable() throws IOException {
                if (error != null)
                    throw error;
                if (done)
                    throw new IOException("FDB archive stream is closed");
            }

            @Override
            public void write(final int value) throws IOException {
                synchronized (FdbModule.this) {
                    writable();
                    try {
                        out.write(value);
                    } catch (final IOException ex) {
                        error = ex;
                        failed.run();
                        throw ex;
                    }
                }
            }

            @Override
            public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                synchronized (FdbModule.this) {
                    writable();
                    try {
                        out.write(bytes, offset, length);
                    } catch (final IOException ex) {
                        error = ex;
                        failed.run();
                        throw ex;
                    }
                }
            }

            @Override
            public void flush() throws IOException {
                synchronized (FdbModule.this) {
                    writable();
                    try {
                        out.flush();
                    } catch (final IOException ex) {
                        error = ex;
                        failed.run();
                        throw ex;
                    }
                }
            }

            @Override
            public void close() throws IOException {
                synchronized (FdbModule.this) {
                    if (done) {
                        if (error != null)
                            throw error;
                        return;
                    }
                    done = true;
                    try {
                        try {
                            out.close();
                        } catch (final IOException ex) {
                            if (error == null)
                                error = ex;
                            else if (error != ex)
                                error.addSuppressed(ex);
                        }
                        if (error != null)
                            throw error;
                        if (size.get() != expectedSize)
                            throw new IOException("FDB staged input size does not match expected size");
                        if (putAborted)
                            throw new IOException("FDB archive was aborted before completion");
                        archive.run();
                        synchronized (putStateLock) {
                            if (putAborted)
                                throw new IOException("FDB archive was aborted; archive outcome may be uncertain");
                            putActive = false;
                        }
                    } catch (final IOException ex) {
                        error = ex;
                        failed.run();
                    } catch (final RuntimeException ex) {
                        failed.run();
                        throw ex;
                    } finally {
                        try {
                            cleanup.run();
                        } catch (final IOException ex) {
                            if (error == null)
                                error = ex;
                            else if (error != ex)
                                error.addSuppressed(ex);
                            failed.run();
                        } finally {
                            finished.run();
                        }
                    }
                    if (error != null)
                        throw error;
                }
            }
        };
    }

    @Override
    public synchronized InputStream get(final String name, final long posn) throws IOException {
        position(posn);
        final var current = connected();
        setStatus("GET");
        remoteName(name);
        final var selection = request(name);
        Staging staging = null;
        getActive = true;
        try {
            if (closeRequested) {
                current.cancel();
                throw new IOException("FDB module is closing");
            }
            final var inspectStarted = System.nanoTime();
            final List<Field> fields = current.inspect(selection);
            traceLine("inspect: " + fields.size() + " fields in " + millis(inspectStarted) + "ms");
            checkExpectedKeys(expectedFor(name), fields);
            long total = 0;
            try {
                for (final var field : fields)
                    total = Math.addExact(total, field.length());
            } catch (final ArithmeticException ex) {
                throw new IOException("FDB selection exceeds the supported staging size", ex);
            }
            checkStagingSize(total);
            traceLine("selection: " + total + " bytes, retrieving with " + retrievalThreads + " thread(s)");
            final var retrieveStarted = System.nanoTime();
            staging = new Staging("ecpds-fdb-get-");
            if (retrievalThreads == 1) {
                try (OutputStream output = boundedOutput(staging.output(), maxStagingSize)) {
                    current.retrieve(selection, fields, output);
                }
            } else {
                if (!(staging.channel instanceof java.nio.channels.FileChannel fileChannel))
                    throw new IOException("Parallel FDB retrieval requires a file channel");
                current.retrieve(selection, fields, fileChannel, retrievalThreads);
            }
            traceLine("retrieve done in " + millis(retrieveStarted) + "ms");
            final Staging owned = staging;
            return new FilterInputStream(owned.input()) {
                @Override
                public void close() throws IOException {
                    owned.close();
                }
            };
        } catch (final IOException | RuntimeException ex) {
            traceFailure("get", ex);
            setStatus("ERROR");
            if (staging != null) {
                try {
                    staging.close();
                } catch (final IOException cleanup) {
                    ex.addSuppressed(cleanup);
                }
            }
            throw ex;
        } finally {
            getActive = false;
        }
    }

    static InputStream stagedInput(final Path path) throws IOException {
        return new FilterInputStream(Files.newInputStream(path)) {
            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    Files.deleteIfExists(path);
                }
            }
        };
    }

    /** Returns the sum of returned fields, not proof that the selection is complete. */
    @Override
    public synchronized long size(final String name) throws IOException {
        final var current = connected();
        setStatus("SIZE");
        remoteName(name);
        try {
            long total = 0;
            final var started = System.nanoTime();
            final var fields = current.inspect(request(name));
            traceLine("inspect: " + fields.size() + " fields in " + millis(started) + "ms");
            checkExpectedKeys(expectedFor(name), fields);
            for (final Field field : fields) {
                total = Math.addExact(total, field.length());
            }
            return total;
        } catch (final ArithmeticException ex) {
            setStatus("ERROR");
            throw new IOException("FDB selection length overflow", ex);
        } catch (final IOException ex) {
            traceFailure("size", ex);
            setStatus("ERROR");
            throw ex;
        }
    }

    private IOException unsupported(final String operation) {
        setStatus("ERROR");
        return new IOException("FDB " + operation + " is unsupported");
    }

    @Override
    public void del(final String name) throws IOException {
        setStatus("DEL");
        throw unsupported("delete");
    }

    @Override
    public void copy(final String source, final String target, final long posn, final long size) throws IOException {
        throw unsupported("copy");
    }

    @Override
    public void move(final String source, final String target) throws IOException {
        throw unsupported("move");
    }

    @Override
    public void mkdir(final String dir) throws IOException {
        throw unsupported("mkdir");
    }

    @Override
    public void rmdir(final String dir) throws IOException {
        throw unsupported("rmdir");
    }

    @Override
    public void close() throws IOException {
        closeRequested = true;
        if (activePut != null)
            abortPut();
        else if (getActive) {
            final var current = client;
            if (current != null)
                current.cancel();
        }
        synchronized (this) {
            closeLocked();
        }
    }

    private void closeLocked() throws IOException {
        if (closed)
            return;
        IOException error = null;
        if (activePut != null) {
            putAborted = true;
            try {
                activePut.close();
            } catch (final IOException ex) {
                error = ex;
            }
        }
        closed = true;
        setStatus("CLOSE");
        try {
            if (client != null) {
                client.close();
            }
        } catch (final IOException ex) {
            if (error == null)
                error = ex;
            else
                error.addSuppressed(ex);
        }
        if (error != null) {
            setStatus("ERROR");
            throw new IOException("FDB close did not confirm archive outcome: " + error.getMessage(), error);
        }
    }

    @Override
    public synchronized boolean isSessionClosureConfirmed() {
        return false;
    }
}
