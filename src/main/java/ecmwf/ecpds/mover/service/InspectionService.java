// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;

import ecmwf.common.grib.GribException;
import ecmwf.common.technical.Cnf;

/** Bounded execution and streaming independent of the selected file format. */
final class InspectionService {
    private static final org.apache.logging.log4j.Logger LOG = LogManager.getLogger(InspectionService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, InspectionScanner> SCANNERS = scanners(
            new Object[][] { { "grib", new GribInspectionScanner() }, { "bufr", new BufrInspectionScanner() },
                    { "csv", new CsvInspectionScanner() }, { "netcdf", new NetcdfInspectionScanner() },
                    { "odim", new OdimInspectionScanner() }, { "zarr", new ZarrInspectionScanner() },
                    { "image", new ImageInspectionScanner() }, { "video", new VideoInspectionScanner() },
                    { "json", new JsonInspectionScanner() }, { "geojson", new GeoJsonInspectionScanner() },
                    { "xml", new XmlInspectionScanner() }, { "tiff", new TiffInspectionScanner() },
                    { "tiffpreview", new TiffInspectionScanner(true) }, { "jp2", new Jp2InspectionScanner() },
                    { "parquet", new ParquetInspectionScanner() }, { "orc", new OrcInspectionScanner() },
                    { "avro", new AvroInspectionScanner() }, { "arrow", new ArrowInspectionScanner() },
                    { "sqlite", new SqliteInspectionScanner() }, { "geopackage", new GeopackageInspectionScanner() },
                    { "shapefile", new ShapefileInspectionScanner() }, { "zip", new ZipInspectionScanner() },
                    { "tar", new TarInspectionScanner() }, { "office", new OfficeInspectionScanner() },
                    { "gzip", new GzipInspectionScanner() }, { "bzip2", new Bzip2InspectionScanner() },
                    { "xz", new XzInspectionScanner() }, { "zstd", new ZstdInspectionScanner() },
                    { "pdf", new PdfInspectionScanner() } });

    private static Map<String, InspectionScanner> scanners(final Object[][] entries) {
        final var map = new java.util.LinkedHashMap<String, InspectionScanner>();
        for (final var entry : entries) {
            map.put((String) entry[0], (InspectionScanner) entry[1]);
        }
        return Map.copyOf(map);
    }

    private static final int CAPACITY = Math.min(128, Math.max(1, Cnf.at("Inspection", "maxConcurrent", 8)));
    private static final java.util.concurrent.Semaphore ADMISSION = new java.util.concurrent.Semaphore(CAPACITY);
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(CAPACITY, CAPACITY, 0, TimeUnit.SECONDS,
            new SynchronousQueue<>(), runnable -> {
                final var thread = new Thread(runnable, "file-inspection");
                thread.setDaemon(true);
                return thread;
            });
    private static final ThreadPoolExecutor CLOSERS = new ThreadPoolExecutor(CAPACITY, CAPACITY, 0, TimeUnit.SECONDS,
            new SynchronousQueue<>(), runnable -> {
                final var thread = new Thread(runnable, "inspection-socket-close");
                thread.setDaemon(true);
                return thread;
            });
    private static final ScheduledThreadPoolExecutor DEADLINES = new ScheduledThreadPoolExecutor(1, runnable -> {
        final var thread = new Thread(runnable, "inspection-deadline");
        thread.setDaemon(true);
        return thread;
    });
    static {
        DEADLINES.setRemoveOnCancelPolicy(true);
    }

    @FunctionalInterface
    interface Verifier {
        void verify() throws Exception;
    }

    record Source(InputStream input, String etag, Verifier verifier, InspectionStore store) {
        Source(final InputStream input, final String etag, final Verifier verifier) {
            this(input, etag, verifier, null);
        }

        Source(final InputStream input, final String etag) {
            this(input, etag, () -> {
            });
        }
    }

    private record Event(byte[] bytes, boolean terminal) {
    }

    @FunctionalInterface
    interface SourceFactory {
        Source open(Control control) throws Exception;
    }

    static final class Control {
        private volatile String stopped;
        private Socket socket;
        private Process process;

        synchronized void attach(final Socket value) {
            socket = value;
            if (stopped != null) {
                closeSocket(value);
                throw new IllegalStateException("Inspection stopped before socket handshake");
            }
        }

        synchronized void attach(final Process value) throws IOException {
            if (stopped != null) {
                value.destroyForcibly();
                throw new IOException("Inspection stopped");
            }
            process = value;
        }

        synchronized void detach(final Process value) {
            if (process == value) {
                process = null;
            }
        }

        void stop(final String reason) {
            final Socket toClose;
            final Process toStop;
            synchronized (this) {
                if (stopped != null) {
                    return;
                }
                stopped = reason;
                toClose = socket;
                toStop = process;
            }
            if (toStop != null) {
                toStop.destroyForcibly();
            }
            if (toClose != null) {
                try {
                    CLOSERS.execute(() -> closeSocket(toClose));
                } catch (final RejectedExecutionException ignored) {
                    // The worker retains its admission slot until any stuck operation returns.
                }
            }
        }

        void check() throws IOException {
            if (stopped != null) {
                throw new IOException("Inspection stopped");
            }
        }

        boolean stopped() {
            return stopped != null;
        }

        private static void closeSocket(final Socket socket) {
            if (socket != null) {
                try {
                    socket.close();
                } catch (final IOException ignored) {
                }
            }
        }
    }

    /** Tells if the scanner inspects a multi-file object through an {@link InspectionStore}. */
    static boolean usesStore(final String scanner) {
        final var found = SCANNERS.get(scanner);
        return found != null && found.usesStore();
    }

    /** The scanner, or null. */
    static InspectionScanner scanner(final String scanner) {
        return SCANNERS.get(scanner);
    }

    static boolean supports(final String scanner) {
        return SCANNERS.containsKey(scanner);
    }

    static Duration duration(final String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        final String text = value.trim();
        final long millis;
        try {
            if (text.regionMatches(true, 0, "P", 0, 1)
                    || (text.startsWith("-") || text.startsWith("+")) && text.regionMatches(true, 1, "P", 0, 1)) {
                millis = Duration.parse(text).toMillis();
            } else {
                final var match = java.util.regex.Pattern.compile("([+-]?\\d+)([ywdhmsz]?)").matcher(text);
                if (!match.matches()) {
                    throw new IllegalArgumentException("Invalid inspection duration");
                }
                final long multiplier = switch (match.group(2)) {
                case "y" -> 52L * 7 * 24 * 60 * 60 * 1000;
                case "w" -> 7L * 24 * 60 * 60 * 1000;
                case "d" -> 24L * 60 * 60 * 1000;
                case "h" -> 60L * 60 * 1000;
                case "m" -> 60L * 1000;
                case "s" -> 1000;
                default -> 1;
                };
                millis = Math.multiplyExact(Long.parseLong(match.group(1)), multiplier);
            }
        } catch (final ArithmeticException | java.time.format.DateTimeParseException failure) {
            throw new IllegalArgumentException("Invalid inspection duration", failure);
        }
        if (millis <= 0 || millis > Long.MAX_VALUE / 1_000_000) {
            throw new IllegalArgumentException("Inspection duration must be positive and schedulable");
        }
        return Duration.ofMillis(millis);
    }

    static boolean reserve() {
        return ADMISSION.tryAcquire();
    }

    static void release() {
        ADMISSION.release();
    }

    static final class PendingResponse {
        private final AutoCloseable cleanup;
        private final java.util.concurrent.atomic.AtomicBoolean claimed = new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.concurrent.ScheduledFuture<?> expiry;

        PendingResponse(final AutoCloseable cleanup) {
            this.cleanup = cleanup;
            expiry = DEADLINES.schedule(this::expire, Math.max(1, Cnf.at("Inspection", "responseStartSeconds", 60)),
                    TimeUnit.SECONDS);
        }

        boolean claim() {
            if (!claimed.compareAndSet(false, true)) {
                return false;
            }
            expiry.cancel(false);
            return true;
        }

        void expire() {
            if (claimed.compareAndSet(false, true)) {
                cleanupExpired();
            }
        }

        private void cleanupExpired() {
            try {
                CLOSERS.execute(() -> {
                    close(cleanup);
                    release();
                });
            } catch (final RejectedExecutionException busy) {
                DEADLINES.schedule(this::cleanupExpired, 1, TimeUnit.SECONDS);
            }
        }
    }

    static void stream(final OutputStream output, final String scannerName, final long from, final int pageSize,
            final long maxMessages, final Duration duration, final SourceFactory sourceFactory,
            final AutoCloseable cleanup) throws IOException {
        final var scanner = SCANNERS.get(scannerName);
        if (scanner == null) {
            close(cleanup);
            release();
            throw new IOException("Unknown inspection scanner");
        }
        final var control = new Control();
        final var queue = new ArrayBlockingQueue<Event>(4);
        final var count = new AtomicLong();
        final var fields = new AtomicLong();
        final var finished = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            WORKERS.execute(() -> {
                try {
                    control.check();
                    final var source = sourceFactory.open(control);
                    String partialReason = null;
                    String partialDetail = null;
                    try (var input = source.input()) {
                        control.check();
                        emit(queue, control, Map.of("type", "start", "scanner", scannerName, "etag", source.etag()));
                        try {
                            final InspectionScanner.Consumer consumer = (record, identities) -> {
                                control.check();
                                final long index = count.incrementAndGet();
                                fields.addAndGet(identities.size());
                                if (index >= from && index - from < pageSize) {
                                    final var row = new LinkedHashMap<String, Object>();
                                    row.put("type", "message");
                                    row.put("index", index);
                                    row.putAll(record);
                                    emit(queue, control, row);
                                }
                                for (final var field : identities) {
                                    control.check();
                                    final var summary = new LinkedHashMap<String, Object>();
                                    summary.put("type", "field-summary");
                                    summary.put("identity", field.identity());
                                    summary.put("status", field.status());
                                    summary.put("count", 1);
                                    if (field.fieldNumber() != null) {
                                        final var example = new LinkedHashMap<String, Object>();
                                        example.put("message", index);
                                        example.put("field", field.fieldNumber());
                                        if (field.diagnosticKind() != null)
                                            example.put("kind", field.diagnosticKind());
                                        final var detail = safeDetail(field.diagnostic());
                                        if (detail != null)
                                            example.put("diagnostic", detail);
                                        summary.put("example", example);
                                    }
                                    emit(queue, control, summary);
                                }
                                if (maxMessages > 0 && index >= maxMessages) {
                                    throw new MessageLimit();
                                }
                            };
                            if (scanner.usesStore()) {
                                if (source.store() == null) {
                                    throw new InspectionScanner.UnsupportedFormat(
                                            "This format cannot be inspected from this source");
                                }
                                scanner.instance().scan(input, source.store(), consumer);
                            } else {
                                scanner.instance().scan(input, consumer);
                            }
                        } catch (final MessageLimit limit) {
                            partialReason = "message-limit";
                        } catch (final InspectionScanner.Partial partial) {
                            partialReason = "scanner-partial";
                            partialDetail = safeDetail(partial.getMessage());
                        }
                    }
                    control.check();
                    source.verifier().verify();
                    control.check();
                    final var result = complete(partialReason == null ? "complete" : "partial", partialReason,
                            count.get(), fields.get());
                    if (partialDetail != null) {
                        result.put("message", partialDetail);
                    }
                    emit(queue, control, result);
                } catch (final Exception failure) {
                    if (control.stopped == null) {
                        LOG.warn("Inspection failed", failure);
                        final String code;
                        if (failure instanceof VersionChanged
                                || failure instanceof jakarta.ws.rs.WebApplicationException web
                                        && web.getResponse().getStatus() == 412) {
                            code = "version-changed";
                        } else if (failure instanceof InspectionScanner.UnsupportedFormat) {
                            code = "unsupported";
                        } else if (failure instanceof InspectionScanner.InvalidFormat) {
                            code = "invalid";
                        } else if (failure instanceof GribException grib) {
                            code = grib.kind().name().toLowerCase(java.util.Locale.ROOT);
                        } else {
                            code = "io";
                        }
                        final var result = error(code, count.get(), fields.get());
                        if (failure instanceof InspectionScanner.UnsupportedFormat
                                || failure instanceof InspectionScanner.InvalidFormat) {
                            final var detail = safeDetail(failure.getMessage());
                            if (detail != null) {
                                result.put("message", detail);
                            }
                        }
                        tryEmit(queue, control, result);
                    }
                } finally {
                    close(cleanup);
                    release();
                    finished.set(true);
                }
            });
        } catch (final RejectedExecutionException busy) {
            close(cleanup);
            release();
            write(output, JSON.writeValueAsBytes(Map.of("type", "error", "message", "Inspection capacity reached")));
            return;
        }
        final java.util.concurrent.ScheduledFuture<?> timer;
        if (duration != null) {
            final long nanos = duration.toNanos();
            timer = DEADLINES.schedule(() -> {
                control.stop("time-limit");
                queue.offer(new Event(new byte[0], false));
            }, nanos, TimeUnit.NANOSECONDS);
        } else {
            timer = null;
        }
        var terminal = false;
        try {
            for (;;) {
                if ("time-limit".equals(control.stopped)) {
                    write(output, JSON.writeValueAsBytes(complete("partial", "time-limit", count.get(), fields.get())));
                    return;
                }
                final Event next;
                try {
                    next = queue.poll(1, TimeUnit.SECONDS);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Inspection response interrupted", interrupted);
                }
                if (next != null) {
                    if ("time-limit".equals(control.stopped)) {
                        continue;
                    }
                    write(output, next.bytes());
                    if (next.terminal()) {
                        terminal = true;
                        return;
                    }
                } else if (finished.get() && queue.isEmpty()) {
                    return;
                } else {
                    write(output, JSON.writeValueAsBytes(Map.of("type", "heartbeat")));
                }
            }
        } finally {
            if (timer != null) {
                timer.cancel(false);
            }
            if (!terminal) {
                control.stop("client-disconnected");
            }
        }
    }

    private static Map<String, Object> complete(final String status, final String reason, final long count,
            final long fields) {
        final var result = new LinkedHashMap<String, Object>();
        result.put("type", "complete");
        result.put("status", status);
        result.put("reason", reason);
        result.put("count", count);
        result.put("fields", fields);
        result.put("summaryCoverage", "complete".equals(status) ? "complete" : "partial");
        return result;
    }

    private static Map<String, Object> error(final String code, final long count, final long fields) {
        final var result = new LinkedHashMap<String, Object>();
        result.put("type", "error");
        result.put("status", count > 0 ? "partial" : "error");
        result.put("code", code);
        result.put("message", switch (code) {
        case "version-changed" -> "File version changed";
        case "unsupported" -> "This format is not supported by the selected inspector";
        case "invalid" -> "The file is invalid or truncated";
        default -> "Inspection failed";
        });
        result.put("count", count);
        result.put("fields", fields);
        result.put("summaryCoverage", "partial");
        return result;
    }

    private static String safeDetail(final String detail) {
        return detail == null || detail.isBlank() ? null : detail.substring(0, Math.min(detail.length(), 256));
    }

    private static void emit(final ArrayBlockingQueue<Event> queue, final Control control,
            final Map<String, Object> record) throws IOException {
        final var bytes = JSON.writeValueAsBytes(record);
        final var event = new Event(bytes, "complete".equals(record.get("type")) || "error".equals(record.get("type")));
        try {
            while (!queue.offer(event, 100, TimeUnit.MILLISECONDS)) {
                control.check();
            }
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Inspection interrupted", interrupted);
        }
    }

    private static void tryEmit(final ArrayBlockingQueue<Event> queue, final Control control,
            final Map<String, Object> record) {
        try {
            emit(queue, control, record);
        } catch (final IOException ignored) {
        }
    }

    private static void write(final OutputStream output, final byte[] bytes) throws IOException {
        output.write(bytes);
        output.write('\n');
        output.flush();
    }

    private static void close(final AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (final Exception failure) {
            LOG.warn("Inspection cleanup failed", failure);
        }
    }

    private static final class MessageLimit extends IOException {
        private static final long serialVersionUID = 1L;
    }

    static final class VersionChanged extends IOException {
        private static final long serialVersionUID = 1L;
    }
}
