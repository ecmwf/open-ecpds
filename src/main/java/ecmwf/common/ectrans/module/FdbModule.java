/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.common.ectrans.module;

import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_CONNECTIONS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_PORT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_FDB_TIMEOUT;

import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.technical.Cnf;
import ecmwf.common.text.Format;
import ecmwf.fdb.Endpoint;
import ecmwf.fdb.FdbClient;
import ecmwf.fdb.Field;
import ecmwf.fdb.Request;

/**
 * Experimental FDB GRIB archive/retrieve adapter. Names for GET and SIZE are MARS selections, not filenames; selections
 * need not be complete.
 */
public final class FdbModule extends TransferModule {
    private static final String ACQUISITION_PREFIX = "/_fdb/";
    private static final String ACQUISITION_SUFFIX = ".grib";
    private static final int MAX_SOURCE_LENGTH = 232;
    private FdbClient client;
    private boolean closed;
    private boolean closureConfirmed;
    private boolean putActive;
    private volatile String status = "INIT";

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
        status = "CONNECT";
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
            client = new FdbClient(endpoint, connections, timeout);
            setAttribute("remote.hostName", endpoint.host());
        } catch (final IOException | IllegalArgumentException ex) {
            status = "ERROR";
            throw new IOException("FDB connect failed: " + ex.getMessage(), ex);
        }
    }

    private IOException failure(final String message) {
        status = "ERROR";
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
            return Request.parse(selection(name));
        } catch (final IllegalArgumentException | NullPointerException ex) {
            status = "ERROR";
            throw new IOException("Invalid FDB MARS request", ex);
        }
    }

    static String acquisitionSource(final String selection) throws IOException {
        try {
            Request.parse(selection);
            final var encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(selection.getBytes(StandardCharsets.UTF_8));
            final var source = ACQUISITION_PREFIX + encoded + ACQUISITION_SUFFIX;
            if (source.length() > MAX_SOURCE_LENGTH)
                throw new IOException("FDB acquisition request is too long for the source name");
            return source;
        } catch (final IllegalArgumentException | NullPointerException ex) {
            throw new IOException("Invalid FDB MARS request", ex);
        }
    }

    static String selection(final String name) throws IOException {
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
        status = "LIST";
        try {
            final var source = acquisitionSource(directory);
            return acquisitionListing(source, pattern, current.inspect(request(directory)));
        } catch (final IOException ex) {
            status = "ERROR";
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
        position(posn);
        connected();
        if (putActive) {
            throw failure("An FDB archive stream is already open");
        }
        status = "PUT";
        remoteName(name);
        try {
            final Path path = Files.createTempFile("ecpds-fdb-put-", ".grib");
            try {
                final OutputStream output = Files.newOutputStream(path);
                putActive = true;
                return archiveStream(path, output, () -> {
                    synchronized (FdbModule.this) {
                        try (InputStream input = Files.newInputStream(path)) {
                            if (connected().archive(input) == 0) {
                                throw new IOException("FDB archive requires at least one GRIB field");
                            }
                            status = "FLUSH";
                            connected().flush();
                        } finally {
                            putActive = false;
                        }
                    }
                }, () -> {
                    synchronized (FdbModule.this) {
                        status = "ERROR";
                    }
                }, () -> {
                    synchronized (FdbModule.this) {
                        putActive = false;
                    }
                });
            } catch (final IOException | RuntimeException ex) {
                try {
                    Files.deleteIfExists(path);
                } catch (final IOException cleanup) {
                    ex.addSuppressed(cleanup);
                }
                throw ex;
            }
        } catch (final IOException ex) {
            status = "ERROR";
            throw ex;
        }
    }

    @FunctionalInterface
    interface ArchiveAction {
        void run() throws IOException;
    }

    static OutputStream archiveStream(final Path path, final OutputStream output, final ArchiveAction archive,
            final Runnable failed, final Runnable finished) {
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
                writable();
                try {
                    out.write(value);
                } catch (final IOException ex) {
                    error = ex;
                    failed.run();
                    throw ex;
                }
            }

            @Override
            public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                writable();
                try {
                    out.write(bytes, offset, length);
                } catch (final IOException ex) {
                    error = ex;
                    failed.run();
                    throw ex;
                }
            }

            @Override
            public void flush() throws IOException {
                writable();
                try {
                    out.flush();
                } catch (final IOException ex) {
                    error = ex;
                    failed.run();
                    throw ex;
                }
            }

            @Override
            public void close() throws IOException {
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
                    archive.run();
                } catch (final IOException ex) {
                    error = ex;
                    failed.run();
                } catch (final RuntimeException ex) {
                    failed.run();
                    throw ex;
                } finally {
                    try {
                        Files.deleteIfExists(path);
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
        };
    }

    @Override
    public synchronized InputStream get(final String name, final long posn) throws IOException {
        position(posn);
        final var current = connected();
        status = "GET";
        remoteName(name);
        final var selection = request(name);
        Path path = null;
        try {
            path = Files.createTempFile("ecpds-fdb-get-", ".grib");
            try (OutputStream output = Files.newOutputStream(path)) {
                current.retrieve(selection, output);
            }
            final Path result = path;
            return new FilterInputStream(Files.newInputStream(result)) {
                @Override
                public void close() throws IOException {
                    try {
                        super.close();
                    } finally {
                        Files.deleteIfExists(result);
                    }
                }
            };
        } catch (final IOException ex) {
            status = "ERROR";
            if (path != null) {
                try {
                    Files.deleteIfExists(path);
                } catch (final IOException cleanup) {
                    ex.addSuppressed(cleanup);
                }
            }
            throw ex;
        }
    }

    /** Returns the sum of returned fields, not proof that the selection is complete. */
    @Override
    public synchronized long size(final String name) throws IOException {
        final var current = connected();
        status = "SIZE";
        remoteName(name);
        try {
            long total = 0;
            for (final Field field : current.inspect(request(name))) {
                total = Math.addExact(total, field.length());
            }
            return total;
        } catch (final ArithmeticException ex) {
            status = "ERROR";
            throw new IOException("FDB selection length overflow", ex);
        } catch (final IOException ex) {
            status = "ERROR";
            throw ex;
        }
    }

    private IOException unsupported(final String operation) {
        status = "ERROR";
        return new IOException("FDB " + operation + " is unsupported");
    }

    @Override
    public void del(final String name) throws IOException {
        status = "DEL";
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
    public synchronized void close() throws IOException {
        if (closed)
            return;
        closed = true;
        status = "CLOSE";
        try {
            if (client != null) {
                client.close();
                closureConfirmed = true;
            }
            if (putActive) {
                throw new IOException("FDB closed with an unfinished local archive stream");
            }
        } catch (final IOException ex) {
            status = "ERROR";
            throw new IOException("FDB close did not confirm archive outcome: " + ex.getMessage(), ex);
        }
    }

    @Override
    public synchronized boolean isSessionClosureConfirmed() {
        return closureConfirmed;
    }
}
