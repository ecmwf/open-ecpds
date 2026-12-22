/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */

package ecmwf.common.mbean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * On-demand profiling of the running JVM with async-profiler: one time-limited run at a time of one event (cpu, alloc,
 * wall or lock). At the end of a run the profile is written to the report directory as a flame graph (.html) and as a
 * text summary (.txt) that can also be read through JMX. The operator chooses the event and the duration only: no
 * profiler command, no file name and no directory can be given, and the oldest reports are removed.
 *
 * <p>
 * It is registered only when the profiler is enabled (see {@link #create()}).
 */
public final class ProfilerControl implements ProfilerControlMBean {
    /** The name under which the profiler is registered. */
    public static final String OBJECT_NAME = "ECaccess:service=Profiler";

    private static final Logger _log = LogManager.getLogger(ProfilerControl.class);

    private static final int MIN_SECONDS = 5;

    private static final int FLAT_LINES = 40;

    private static final int TRACES = 15;

    private static final long MAX_SUMMARY_BYTES = 512 * 1024;

    private static final Pattern REPORT = Pattern.compile("(cpu|ctimer|alloc|wall|lock)-\\d{8}-\\d{6}");

    private static final Pattern TIME_INTERVAL = Pattern.compile("\\d{1,9}(ns|us|ms|s)");

    private static final Pattern SIZE_INTERVAL = Pattern.compile("\\d{1,9}[kmg]?");

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC);

    /** What the profiler library offers. */
    interface Engine {
        String execute(String command) throws Exception;

        String version();

        long samples();

        String flat(int max);

        String traces(int max);
    }

    /** A run in progress. */
    private static final class Run {
        private final String event;
        private final String actualEvent;
        private final String interval;
        private final String base;
        private final long startMillis;
        private final int seconds;
        private ScheduledFuture<?> task;

        private Run(final String event, final String actualEvent, final String interval, final String base,
                final long startMillis, final int seconds) {
            this.event = event;
            this.actualEvent = actualEvent;
            this.interval = interval;
            this.base = base;
            this.startMillis = startMillis;
            this.seconds = seconds;
        }
    }

    private final Engine engine;

    private final Path dir;

    private final int maxSeconds;

    private final int keep;

    private ScheduledThreadPoolExecutor timer = null;

    private Run current = null;

    private String last = "No profiling run yet";

    ProfilerControl(final Engine engine, final Path dir, final int maxSeconds, final int keep) {
        this.engine = engine;
        this.dir = dir;
        this.maxSeconds = maxSeconds;
        this.keep = keep;
    }

    /**
     * Creates the profiler from the system properties: profiler.dir (report directory), profiler.maxSeconds (longest
     * run, 900 by default) and profiler.keep (number of reports kept, 20 by default).
     *
     * @return the profiler
     *
     * @throws IOException
     *             if the report directory cannot be used
     */
    public static ProfilerControl create() throws IOException {
        final var path = System.getProperty("profiler.dir", "").trim();
        final var dir = Paths.get(path.isEmpty() ? System.getProperty("java.io.tmpdir") + "/profiler" : path)
                .toAbsolutePath().normalize();
        if (dir.toString().indexOf(',') >= 0) {
            throw new IOException("The profiler directory must not contain a comma: " + dir);
        }
        final var max = bounded("profiler.maxSeconds", 900, MIN_SECONDS, 3600);
        final var keep = bounded("profiler.keep", 20, 1, 200);
        try {
            Files.createDirectories(dir,
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        } catch (final UnsupportedOperationException e) {
            Files.createDirectories(dir, new FileAttribute<?>[0]);
        }
        final var control = new ProfilerControl(new AsyncProfilerEngine(), dir, max, keep);
        _log.info("Profiler {} ready: reports in {}, runs of {} to {} seconds, {} reports kept", control.getVersion(),
                dir, MIN_SECONDS, max, keep);
        return control;
    }

    private static int bounded(final String name, final int def, final int min, final int max) {
        final var value = Integer.getInteger(name, def);
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public String start(final String event, final int seconds) {
        return startWithInterval(event, seconds, null);
    }

    @Override
    public synchronized String startWithInterval(final String event, final int seconds, final String interval) {
        if (current != null) {
            throw new IllegalStateException("A run is already in progress: " + describe(current));
        }
        final var ev = event == null ? "" : event.trim().toLowerCase(Locale.ROOT);
        if (!List.of("cpu", "alloc", "wall", "lock").contains(ev)) {
            throw new IllegalArgumentException("The event must be cpu, alloc, wall or lock");
        }
        if (seconds < MIN_SECONDS || seconds > maxSeconds) {
            throw new IllegalArgumentException(
                    "The duration must be between " + MIN_SECONDS + " and " + maxSeconds + " seconds");
        }
        final var iv = interval == null || interval.isBlank() ? defaultInterval(ev)
                : interval.trim().toLowerCase(Locale.ROOT);
        if (!("alloc".equals(ev) ? SIZE_INTERVAL : TIME_INTERVAL).matcher(iv).matches()) {
            throw new IllegalArgumentException("alloc takes a size such as 4m, the other events a time such as 10ms");
        }
        final var now = System.currentTimeMillis();
        var actual = ev;
        try {
            engine.execute(startCommand(ev, iv));
        } catch (final Exception e) {
            if (!"cpu".equals(ev)) {
                throw new IllegalStateException("The profiler cannot start: " + e.getMessage(), e);
            }
            _log.info("CPU profiling with perf_events not possible ({}), using the timer based sampling",
                    e.getMessage());
            try {
                actual = "ctimer";
                engine.execute(startCommand(actual, iv));
            } catch (final Exception e2) {
                throw new IllegalStateException("The profiler cannot start: " + e2.getMessage(), e2);
            }
        }
        final var base = ev + "-" + STAMP.format(Instant.ofEpochMilli(now));
        final var run = new Run(ev, actual, iv, base, now, seconds);
        if (timer == null) {
            timer = new ScheduledThreadPoolExecutor(1, r -> {
                final var t = new Thread(r, "Profiler");
                t.setDaemon(true);
                return t;
            });
            timer.setRemoveOnCancelPolicy(true);
        }
        run.task = timer.schedule(() -> finish(run), seconds, TimeUnit.SECONDS);
        current = run;
        last = "Started: " + describe(run);
        _log.info("Profiler started: {}", describe(run));
        return "Started " + describe(run) + ". The report " + base + " will be available in " + seconds + " seconds";
    }

    private static String defaultInterval(final String event) {
        return switch (event) {
        case "alloc" -> "4m";
        case "wall" -> "100ms";
        case "lock" -> "10ms";
        default -> "10ms";
        };
    }

    private static String startCommand(final String event, final String interval) {
        return switch (event) {
        case "alloc" -> "start,event=alloc,alloc=" + interval;
        case "lock" -> "start,event=lock,lock=" + interval;
        default -> "start,event=" + event + ",interval=" + interval;
        };
    }

    private String describe(final Run run) {
        return run.event + ("cpu".equals(run.event) && !run.event.equals(run.actualEvent) ? " (timer based)" : "")
                + " for " + run.seconds + "s, interval " + run.interval;
    }

    @Override
    public synchronized String stop() {
        if (current == null) {
            return "Nothing is running. " + last;
        }
        final var run = current;
        run.task.cancel(false);
        return finish(run);
    }

    private synchronized String finish(final Run run) {
        if (current != run) {
            return last;
        }
        current = null;
        final var html = dir.resolve(run.base + ".html");
        final var txt = dir.resolve(run.base + ".txt");
        final var seconds = Math.max(1, (System.currentTimeMillis() - run.startMillis) / 1000);
        var problem = "";
        try {
            final var text = new StringBuilder(8192);
            text.append("OpenECPDS profiling report ").append(run.base).append('\n');
            text.append("Event: ").append(run.event);
            if (!run.event.equals(run.actualEvent)) {
                text.append(" (sampled with the ").append(run.actualEvent).append(" engine: perf_events unavailable)");
            }
            text.append('\n').append("Interval: ").append(run.interval).append('\n');
            text.append("Started (UTC): ").append(STAMP.format(Instant.ofEpochMilli(run.startMillis))).append('\n');
            text.append("Duration: ").append(seconds).append(" seconds (requested ").append(run.seconds).append(")\n");
            text.append("Profiler: ").append(engine.version()).append(", JVM ")
                    .append(System.getProperty("java.vm.version")).append('\n').append("Samples: ")
                    .append(engine.samples()).append('\n');
            text.append("\n=== Most expensive ")
                    .append("alloc".equals(run.event) ? "classes (bytes allocated)" : "methods").append(" (top ")
                    .append(FLAT_LINES).append(") ===\n").append(engine.flat(FLAT_LINES));
            text.append("\n=== Most frequent call stacks (top ").append(TRACES).append(") ===\n")
                    .append(engine.traces(TRACES));
            Files.writeString(txt, text, StandardCharsets.UTF_8);
        } catch (final Exception e) {
            problem = "; the summary could not be written: " + e.getMessage();
            _log.warn("Cannot write the profiling summary", e);
        }
        try {
            engine.execute("stop,flamegraph,file=" + html);
        } catch (final Exception e) {
            problem += "; the flame graph could not be written: " + e.getMessage();
            _log.warn("Cannot stop the profiler or write the flame graph", e);
        }
        prune();
        last = "Last run: " + describe(run) + ", report " + run.base + problem;
        _log.info("Profiler finished: {}", last);
        return "Report " + run.base + problem;
    }

    private void prune() {
        try (Stream<Path> files = Files.list(dir)) {
            final var bases = new ArrayList<>(files.filter(f -> reportBase(f.getFileName().toString()) != null)
                    .collect(java.util.stream.Collectors.groupingBy(f -> reportBase(f.getFileName().toString())))
                    .entrySet());
            bases.sort(Comparator.comparingLong((java.util.Map.Entry<String, List<Path>> e) -> e.getValue().stream()
                    .mapToLong(p -> p.toFile().lastModified()).max().orElse(0)).reversed());
            for (var i = keep; i < bases.size(); i++) {
                for (final var file : bases.get(i).getValue()) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (final IOException e) {
            _log.warn("Cannot remove the old profiling reports", e);
        }
    }

    private static String reportBase(final String file) {
        final var dot = file.lastIndexOf('.');
        if (dot < 0 || !(file.endsWith(".txt") || file.endsWith(".html"))) {
            return null;
        }
        final var base = file.substring(0, dot);
        return REPORT.matcher(base).matches() ? base : null;
    }

    @Override
    public synchronized boolean isRunning() {
        return current != null;
    }

    @Override
    public synchronized String getStatus() {
        if (current == null) {
            return last;
        }
        final var left = Math.max(0, current.seconds - (System.currentTimeMillis() - current.startMillis) / 1000);
        return "Running " + describe(current) + ", " + left + " seconds left, report " + current.base;
    }

    @Override
    public String getVersion() {
        return engine.version();
    }

    @Override
    public String getReportDirectory() {
        return dir.toString();
    }

    @Override
    public String[] listReports() {
        try (Stream<Path> files = Files.list(dir)) {
            return files
                    .filter(f -> f.getFileName().toString().endsWith(".txt")
                            && reportBase(f.getFileName().toString()) != null)
                    .sorted(Comparator.comparingLong((Path p) -> p.toFile().lastModified()).reversed())
                    .map(f -> reportBase(f.getFileName().toString())).toArray(String[]::new);
        } catch (final IOException e) {
            throw new IllegalStateException("Cannot list the reports: " + e.getMessage(), e);
        }
    }

    @Override
    public String getSummary(final String report) {
        var name = report == null ? "" : report.trim();
        if (name.endsWith(".txt") || name.endsWith(".html")) {
            name = name.substring(0, name.lastIndexOf('.'));
        }
        if (!REPORT.matcher(name).matches()) {
            throw new IllegalArgumentException("Not a report name: use one returned by listReports");
        }
        final var file = dir.resolve(name + ".txt");
        try {
            if (!Files.isRegularFile(file)) {
                throw new IllegalArgumentException("Unknown report " + name);
            }
            final var size = Files.size(file);
            final var content = Files.readString(file, StandardCharsets.UTF_8);
            return size > MAX_SUMMARY_BYTES ? content.substring(0, (int) MAX_SUMMARY_BYTES) + "\n[truncated]" : content;
        } catch (final IOException e) {
            throw new IllegalStateException("Cannot read the report: " + e.getMessage(), e);
        }
    }
}
