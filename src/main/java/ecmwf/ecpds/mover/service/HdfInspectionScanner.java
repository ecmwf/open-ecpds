// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Brokers version-checked ranges to a heap-limited, short-lived HDF5 worker. */
final class HdfInspectionScanner {
    private static final byte[] SIGNATURE = { (byte) 0x89, 'H', 'D', 'F', 13, 10, 26, 10 };
    private static final long MAX_FETCHED = 8L * 1024 * 1024;
    private static final int RANGE_SIZE = 64 * 1024;
    private static final int MAX_RESULT = 1024 * 1024;
    private static final Semaphore CAPACITY = new Semaphore(1);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ScheduledThreadPoolExecutor WATCHDOG = new ScheduledThreadPoolExecutor(1, runnable -> {
        final var thread = new Thread(runnable, "hdf-inspection-watchdog");
        thread.setDaemon(true);
        return thread;
    });
    static {
        WATCHDOG.setRemoveOnCancelPolicy(true);
    }

    private HdfInspectionScanner() {
    }

    static boolean hasUserBlock(final InputStream input, final InspectionSeekable seekable) throws IOException {
        for (long offset = 512; offset > 0 && offset <= seekable.length() - SIGNATURE.length; offset *= 2) {
            seekable.seek(offset);
            if (java.util.Arrays.equals(input.readNBytes(SIGNATURE.length), SIGNATURE)) {
                return true;
            }
        }
        return false;
    }

    static void scan(final InputStream input, final InspectionScanner.Consumer consumer) throws IOException {
        if (!(input instanceof InspectionSeekable source)) {
            throw new InspectionScanner.UnsupportedFormat("HDF5 inspection requires a seekable source");
        }
        final String configured = System.getProperty("ecpds.inspection.netcdfWorkerDir");
        final String mover = System.getProperty("mover.dir");
        final String monitorHtdocs = System.getProperty("monitor.htdocs");
        final Path directory = configured != null ? Path.of(configured)
                : mover != null ? Path.of(mover, "netcdf-inspector")
                        : monitorHtdocs != null ? Path.of(monitorHtdocs).resolveSibling("netcdf-inspector")
                                : Path.of("ecpds-netcdf-inspector/target/runtime");
        if (!Files.isDirectory(directory)) {
            throw new InspectionScanner.UnsupportedFormat("HDF5 inspection worker is not available");
        }
        if (!CAPACITY.tryAcquire()) {
            throw new InspectionScanner.Partial("HDF5 inspection capacity is busy");
        }
        Process process = null;
        try {
            final var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            final var builder = new ProcessBuilder(java, "-Xmx96m", "-XX:MaxMetaspaceSize=96m",
                    "-XX:MaxDirectMemorySize=16m", "-Xss512k", "-XX:ActiveProcessorCount=1",
                    "--illegal-native-access=deny", "-cp", directory.toAbsolutePath().resolve("*").toString(),
                    "ecmwf.inspector.netcdf.HdfInspectionWorker");
            builder.environment().clear();
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            process = builder.start();
            source.attach(process);
            final Process worker = process;
            final var timedOut = new AtomicBoolean();
            final var timeout = WATCHDOG.schedule(() -> {
                timedOut.set(true);
                worker.destroyForcibly();
            }, 30, TimeUnit.SECONDS);
            try (var fromWorker = new DataInputStream(worker.getInputStream());
                    var toWorker = new DataOutputStream(worker.getOutputStream())) {
                toWorker.writeLong(source.length());
                toWorker.flush();
                for (;;) {
                    final int operation;
                    try {
                        operation = fromWorker.readUnsignedByte();
                    } catch (final EOFException failure) {
                        throw new InspectionScanner.Partial(timedOut.get() ? "HDF5 inspection time limit reached"
                                : "HDF5 metadata could not be inspected");
                    }
                    if (operation == 1) {
                        final long offset = fromWorker.readLong();
                        final int length = fromWorker.readInt();
                        if (offset < 0 || offset > source.length() || length <= 0 || length > RANGE_SIZE) {
                            throw new IOException("Invalid HDF5 worker range");
                        }
                        if (source.fetched() > MAX_FETCHED - RANGE_SIZE) {
                            throw new InspectionScanner.Partial("HDF5 inspection read limit reached");
                        }
                        source.seek(offset);
                        final byte[] bytes = new byte[length];
                        final int count = input.read(bytes);
                        toWorker.writeInt(count);
                        if (count > 0) {
                            toWorker.write(bytes, 0, count);
                        }
                        toWorker.flush();
                    } else if (operation == 2) {
                        final int length = fromWorker.readInt();
                        if (length <= 0 || length > MAX_RESULT) {
                            throw new IOException("Invalid HDF5 worker result size");
                        }
                        final byte[] bytes = fromWorker.readNBytes(length);
                        if (bytes.length != length) {
                            throw new EOFException("Incomplete HDF5 worker result");
                        }
                        deliver(bytes, consumer);
                        return;
                    } else {
                        throw new IOException("Invalid HDF5 worker operation");
                    }
                }
            } finally {
                timeout.cancel(false);
            }
        } finally {
            if (process == null) {
                CAPACITY.release();
            } else {
                source.detach(process);
                process.destroyForcibly();
                try {
                    process.waitFor(5, TimeUnit.SECONDS);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                if (process.isAlive()) {
                    process.onExit().thenRun(CAPACITY::release);
                } else {
                    CAPACITY.release();
                }
            }
        }
    }

    private static void deliver(final byte[] bytes, final InspectionScanner.Consumer consumer) throws IOException {
        final Map<String, Object> result = JSON.readValue(bytes, new TypeReference<>() {
        });
        if (!(result.get("record") instanceof Map<?, ?> record)
                || !(result.get("observations") instanceof List<?> observations)
                || !(result.get("partial") instanceof Boolean partial)) {
            throw new IOException("Invalid HDF5 worker result");
        }
        final var fields = new ArrayList<InspectionScanner.Observation>();
        for (final var value : observations) {
            if (!(value instanceof Map<?, ?> item) || !(item.get("identity") instanceof Map<?, ?> identity)
                    || !(item.get("status") instanceof String status)
                    || !("supported".equals(status) || "unknown".equals(status))) {
                throw new IOException("Invalid HDF5 worker observation");
            }
            final var strings = new java.util.LinkedHashMap<String, String>();
            for (final var entry : identity.entrySet()) {
                if (!(entry.getKey() instanceof String key) || !(entry.getValue() instanceof String text)) {
                    throw new IOException("Invalid HDF5 worker identity");
                }
                strings.put(key, text);
            }
            fields.add(new InspectionScanner.Observation(strings, status));
        }
        final var row = new java.util.LinkedHashMap<String, Object>();
        for (final var entry : record.entrySet()) {
            if (!(entry.getKey() instanceof String key) || "type".equals(key) || "index".equals(key)) {
                throw new IOException("Invalid HDF5 worker record");
            }
            row.put(key, entry.getValue());
        }
        consumer.accept(row, fields);
        if (partial) {
            throw new InspectionScanner.Partial("Some HDF5 metadata could not be captured");
        }
    }
}
