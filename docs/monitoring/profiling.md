# Profiling the Master

The Master can profile itself on demand. You start a time-limited run from Hawtio (or
any JMX/Jolokia client), choose what to measure, and get a **flame graph** and a **text
summary** that show where the CPU time goes or where memory is allocated. Nothing is
sampled until you start a run, and a run stops by itself.

The profiler is [async-profiler](https://github.com/async-profiler/async-profiler)
4.6 (Apache License 2.0). It is installed with the Master packages as
`lib/agents/async-profiler.jar` and contains its native library for both `amd64` and
`arm64`.

## What you can measure

| Event | Answers | Default interval |
|---|---|---|
| `cpu` | Which methods use the CPU. | 10 ms |
| `alloc` | Which classes are allocated, and by which code (bytes allocated, not objects kept). | 4 MB |
| `wall` | Where threads spend elapsed time, including waiting. Use it when the Master is slow but not busy. | 100 ms |
| `lock` | Where threads wait for contended locks. | 10 ms |

Run one event at a time: each run adds only the cost of its own sampling, and the report
is easy to read. `alloc` shows who *allocates* memory. To find what *holds* memory, use
the JDK's class histogram instead: `jcmd <pid> GC.class_histogram`.

## For administrators

### Enable the profiler

In `master.cnf`, set:

```sh
PROFILER_ENABLED=true
```

Restart the Master. The setting registers the MBean `ECaccess:service=Profiler`; it
does not start any profiling. Optional settings:

| Setting | Meaning | Default |
|---|---|---|
| `PROFILER_DIR` | Directory for the reports. | `profiler` in the log directory |
| `PROFILER_MAX_SECONDS` | Longest run, from 5 to 3600 seconds. | 900 |
| `PROFILER_KEEP` | Number of reports kept, from 1 to 200. The oldest are deleted. | 20 |

The profiler needs [Hawtio and Jolokia](jmx-export.md) (or another JMX client) to be
started. If the jar is missing, the Master starts without the profiler and prints a
message on the console.

!!! warning "Who can profile"
    Anyone who can invoke MBean operations on the Master can start a run, and the
    reports show internal class and method names. Keep Jolokia authenticated and
    limited to trusted networks, as described in [JMX monitoring](jmx-export.md). The
    report directory is private to the Master user (mode `0700`).

### Run a profile in Hawtio

1. Open the Master connection in Hawtio and select **JMX**.
2. Open **ECaccess**, then **Profiler**, then the **Operations** tab.
3. Run `start` with an event (`cpu`, `alloc`, `wall` or `lock`) and a duration in
   seconds, for example `cpu` and `300`. Use `startWithInterval` to choose the sampling
   interval: a time such as `5ms` for `cpu`, `wall` and `lock`, a size such as `2m` for
   `alloc`.
4. Check the **Status** attribute while it runs. Run `stop` to end the run early and
   write its report.
5. When the run ends, run `listReports` and then `getSummary` with a report name to read
   the text summary.

The same operations are available through Jolokia, for example:

```sh
curl -u "$JOLOKIA_USER:$JOLOKIA_PASSWORD" \
  "http://127.0.0.1:2062/jolokia/exec/ECaccess:service=Profiler/start/cpu/300"
```

### Read the report

Each run writes two files to the report directory, named after the event and the start
time in UTC, for example `cpu-20261222-115303`:

- **`.html`: the flame graph.** Copy it from the Master host and open it in a browser.
  The width of a block is the share of the samples that include that method; the
  widest blocks near the top are the methods to look at first.
- **`.txt`: the summary.** It lists the number of samples, the most expensive methods
  (or, for `alloc`, the most allocated classes) and the most frequent call stacks. You
  can read it through the `getSummary` operation without access to the host.

### Limits and effects

- One run at a time; a run lasts at least 5 seconds and at most `PROFILER_MAX_SECONDS`.
- Between runs the profiler costs nothing. During a run the cost depends on the
  interval. Start with 2 to 5 minutes at the default interval, and shorten the interval
  only when the report has too few samples.
- `cpu` normally uses the kernel's `perf_events`. If the system does not allow it, the
  run falls back to timer-based sampling, and the summary says so.
- The native library is extracted into the Master's temporary directory when the
  profiler starts. That directory must allow executing files (not mounted `noexec`).
- The profiler cannot be unloaded without restarting the Master. Remove
  `PROFILER_ENABLED` and restart to disable it.

### Troubleshooting

| Message or symptom | Cause and action |
|---|---|
| `Starting the profiler (PROFILER_ENABLED)` warning in the Master log | The library could not be loaded, often because the temporary directory is `noexec`. The message names the cause. |
| No **Profiler** entry under **ECaccess** | `PROFILER_ENABLED=true` is not set, the Master was not restarted, or the jar is missing (see the console output of the start). |
| `The profiler cannot start: …` | The profiler refused the run. The message gives the reason, for example that the kernel forbids the event. |
| `A run is already in progress` | Wait for it, or run `stop`. |
| The summary has very few samples | The Master was idle during the run, or the interval is too long. |
