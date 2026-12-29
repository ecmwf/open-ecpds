# Acquisition Directory

!!! info
    All options use the `acquisition.` prefix in the host *Properties* field. Most options can also be set per directory line in the `[options]` prefix block, in which case they override the global host setting for that line only.

!!! info
    For **Acquisition** hosts the Directory field is a listing specification: each line describes one remote directory to scan for files to retrieve. The entire field may also be a **JavaScript** or **Python** script that returns the listing lines dynamically at runtime. The script runs on a Data Mover.

## How it works

### Scheduler cycle

The **AcquisitionScheduler** runs continuously inside the MasterServer. On each cycle it queries every destination that has acquisition enabled, then iterates over the Acquisition hosts associated with those destinations. For each (destination, host) pair that is not already running, it spawns an **AcquisitionThread** to process that host.

A host is only picked up when its *Acquisition Time* has elapsed since the last run. The thread count is capped by `[Scheduler] maxAcquisitionThreads` (built-in default 100; the shipped Master configuration sets 140). If the cap is reached the scheduler waits until threads finish before starting new ones.

### File retrieval concurrency

File retrieval is scheduled separately from directory listing. Concurrent retrievals
respect both the Acquisition Host's and the Destination's **Max Connections**, plus
the download scheduler's pool limit. The Host limit is per Destination unless
`ectrans.sharedConnectionLimit="true"` is set in the Host Properties.
The Destination maximum caps retrievals across its acquisition Hosts independently
of outgoing dissemination: a value of 5 allows up to 5 scheduled retrievals and
5 outgoing transfers, not 5 combined. Directory listings and Mover-side on-the-fly
fallback retrievals are outside the retrieval limits.
See [File-transfer connection limits](index.md#file-transfer-connection-limits).

### AcquisitionThread lifecycle

1. **Read the Directory field.** Each non-empty line is a *listing spec*. If the entire content is wrapped in `$(...)` it is evaluated as a script on a DataMover first; the returned string is then treated as the listing spec lines.
2. **Parse each line** — extract inline `[options]`, trailing `{regex}` filename filter, `$date` tokens, and optional wildcard filter — and build the final remote path.
3. **List the remote directory** via a DataMover using the configured transfer module (FTP, SFTP, WebDAV, S3, HTTP, …). The raw listing output is stored in the *Directory Listings* panel.
4. **Parse each file entry** using an FTP-style parser (`systemKey`, date formats, language code). Each entry is checked against the file selection filters.
5. **Act on matched entries**: schedule them for retrieval (`action=queue`) or delete them from the remote server (`action=delete`).
6. **Write progress** to the *Progress* panel (the console log above) after each listing step.

### Progress panel vs Directory Listings

| Panel | Shows |
|---|---|
| **Progress** (top) | Console log: connection attempts, timing, per-file outcome (*selected / not-selected / error*), summary counts |
| **Directory Listings** (below) | Raw file listing from the remote server, parsed into structured blocks per path |

## Directory configuration

### Plain text mode

Write one line for each remote directory to scan. Blank lines are ignored.

### Line syntax

```
[option1=value1;option2=value2]/path/to/$date/{filename-regex}
```

Each non-empty line in the *Directory* field describes one remote path to list. All parts except the path are optional.

| Part | Example | Description |
|---|---|---|
| `[options]` | `[filesize>1000;fileage<24h]` | Per-line option overrides, separated by `;` or `,`. Override host-level `acquisition.*` settings for this line only. |
| path | `/data/feed/$date/` | Remote directory path. Supports `$date` and `$host[field]` tokens. |
| `{regex}` | `{.*\.nc}` | Java regex matched against each filename. Only entries whose name matches are selected. Omit to match all files. |

In the `[options]` block a comparison option is written with the operator directly after the name, for example `filesize>1000`, `fileage<=24h` or `filesize==1024`; other options use `name=value`.

### Plain text examples

```
/data/ecmwf/$date/{.*\.grib2}
[fileage<6h]/data/ecmwf/$date[datedelta=-1d]/{.*\.grib2}
[filesize>1024;fileage<48h]/archive/$date[dateformat=yyyy/MM/dd]/
```

### Date tokens

| Token | Description |
|---|---|
| `$date` | Replaced with the current date/time formatted according to `acquisition.dateformat` (default `yyyyMMdd`) and shifted by `acquisition.datedelta`. |
| `$date[dateformat=…,datedelta=…]` | Per-token overrides. E.g. `$date[dateformat=yyyy/MM,datedelta=-1d]` gives yesterday's year/month. |
| `$date[datesource=…,datepattern=…]` | Parse date from an external string instead of using the current time. `datesource` is the string, `datepattern` is the Java `SimpleDateFormat` pattern to parse it. |
| `$dirdate` | Used only in `acquisition.target` and `acquisition.metadata`. Same as `$date`, but the format and delta come from the `[options]` block of the directory line that listed the file, instead of the host-level `acquisition.*` settings. In the path of a directory line, `$date` already uses the options of that line. |
| `$timestamp` | Replaced with the file's modification time in milliseconds (Unix epoch, rounded down to whole seconds). Available in `acquisition.target` and `acquisition.metadata`. |

The host-level defaults used by the tokens above are these options:

| Option | Default | Description |
|---|---|---|
| `acquisition.dateformat` | `yyyyMMdd` | Java `SimpleDateFormat` pattern used to format `$date` and `$dirdate`. |
| `acquisition.datedelta` | `0` | Time shift applied to the date (for example `-1d` for yesterday; a negative value goes back in time). |
| `acquisition.datesource` | *none* | String the date is parsed from. When not set, the current date and time are used. |
| `acquisition.datepattern` | *none* | `SimpleDateFormat` pattern used to parse `acquisition.datesource`. Only used when `acquisition.datesource` is set. |

### Host field tokens

Available in the Directory field for dynamic path construction. They are substituted before plain-text lines are processed or before the script runs.

#### Host

`$host[name]` `$host[comment]` `$host[host]` `$host[login]` `$host[passwd]` `$host[userMail]` `$host[networkCode]` `$host[networkName]` `$host[nickname]`

#### Transfer Method & Module

`$transferMethod[name]` `$transferMethod[comment]` `$transferMethod[value]` `$ectransModule[name]`

#### Date

`$date` `$date[dateformat=…,datedelta=…]`

### Script mode

If the entire Directory field content is wrapped in `$( ... )`, it is executed as a script on an allocated DataMover. The script must return a string; each line of that string is interpreted as a listing spec. This allows dynamic directory list generation.

!!! note
    Select **JavaScript** or **Python** mode using the radio buttons above the editor — the wrapper is added automatically on save. The script runs on an allocated DataMover and its **returned string** is interpreted as the listing specification — one path (with optional options and regex) per line, exactly as in Plain Text mode. Use an explicit `return` in both languages; Python's `print()` writes output and does not return the listing. Variables (`$host[…]`, `$transferMethod[…]`, etc.) are substituted *before* the script runs.

#### JavaScript example

```javascript
// Build directory lines dynamically — one per output line
var today = new Date();
var yesterday = new Date(today);
yesterday.setDate(yesterday.getDate() - 1);
var formatDate = function(date) {
    var yyyy = date.getFullYear();
    var mm = String(date.getMonth() + 1).padStart(2, '0');
    var dd = String(date.getDate()).padStart(2, '0');
    return yyyy + "/" + mm + "/" + dd;
};
return "/data/feed/" + formatDate(today) + "/{.*\\.nc}\n" +
    "[fileage<48h]/data/feed/" + formatDate(yesterday) + "/{.*\\.nc}";
```

#### Python example

```python
from datetime import datetime, timedelta

base = "/data/feed/"
lines = []
for delta in range(3):  # today and 2 previous days
    day = datetime.utcnow() - timedelta(days=delta)
    age = delta * 24
    lines.append("[fileage<" + str(age + 24) + "h]" + base + day.strftime("%Y/%m/%d") + "/{.*\\.nc}")
return "\n".join(lines)
```

Use the **Test on Server** button to execute the script and inspect its output before saving.

### Test on Server

The **Test on Server** button in the Directory card header sends the current editor content to the host server and runs it in the same environment used during real transfers — including the correct DataMover, transfer method credentials, and variable substitution. The result is displayed in a panel below the editor.

**How it works:**

- For **Plain Text** mode: the listing spec lines are evaluated as-is against the remote host. Each line is resolved and the resulting remote paths are returned.
- For **JavaScript** and **Python** modes: the script is executed on an allocated DataMover; its returned string is displayed exactly as the scheduler receives it at runtime.

**Preview File Content:**

After loading a structured listing, click **Parse Preview** beside that file to check
CSV, JSON, XML, STAC or S3 inventory extraction. Parsing uses the current
**Options → Properties** values, including unsaved edits to `http.parser` and
`http.parserOptions`; it does not save changes or download any linked files.
The results show each record's name, URL, size in bytes and UTC timestamp, with
warnings for missing metadata and a view of the source record. Complete size and
timestamp information avoids additional per-file metadata requests during acquisition.
Results and errors appear directly below the file header, with a record count and
warning summary. The **Source content** section collapses when parsing starts;
expand it to compare the original document with the results.
The **Configuration check** panel compares the detected document format with the
configured parser and flags likely delimiter mismatches, empty results, missing
fields and non-HTTP links. It recommends relevant column or field options to review;
the metadata counts cover all extracted records, not just the displayed rows.
Detection is heuristic: STAC/JSON and S3/CSV are compatible format families, and the
correct size unit must be confirmed against the source documentation. Recommendations
never change Properties automatically.
The preview checks only the loaded sample (up to 1 MB), which may be truncated, and
shows at most 2,000 parsed records. It does not apply acquisition filters or verify
download authentication. Multi-line formats are parsed as a document, not as separate
physical lines. HTML and script-based listing modes are not supported by Parse Preview.

When the resolved output contains one or more file paths/URIs, a **Preview File Content** button appears below the result. Clicking it fetches the actual content of up to five of those paths — live, via the host's configured transfer module on the DataMover, the same `ECtransGet` mechanism used for real retrieval — and displays it with format detection (JSON/XML pretty-printing, syntax highlighting) and Raw/Pretty copy controls. This is only offered for Acquisition and Source hosts, since their Directory field resolves to paths that genuinely exist on the remote server; it is not available for Dissemination (or Replication/Backup/Proxy) hosts, whose Directory field instead resolves to the *destination* path a file would be written to, not one that can be meaningfully read back. The list of paths to fetch is shown in an editable textarea, so individual entries can be adjusted before fetching.

**Tips:**

- All `$host[…]`, `$transferMethod[…]`, and `$date` variables are substituted before execution, so the output reflects real runtime values.
- The button is **disabled** while the editor contains validation errors (unrecognised options or type mismatches) — fix those first.
- A running test can be cancelled; the result panel shows success, error, or timeout status.
- Use this to verify path patterns, debug regex filters, and check that date-based expressions produce the expected directory lines before committing a change.

### Wildcard filter

The `acquisition.wildcardFilter` option appends a glob-style wildcard to the path sent to the remote server before listing. This lets the transfer module filter server-side, reducing the number of entries returned. The `acquisition.regexPattern` option applies an additional regex filter at the listing call, on the Data Mover, before the Master receives the entries. Both options accept the `$date` token. In `acquisition.regexPattern`, the token `$namePattern` is replaced by the `{regex}` of the directory line.

## File selection

### Selection pipeline

Each file entry returned by the remote listing passes through the following checks in order. A file is *selected* only if all checks pass.

| Check | Option(s) | Default | Description |
|---|---|---|---|
| Entry type | `acquisition.useSymlink` | `false` | Directories and entries of unknown type are always skipped. Symbolic links are skipped unless `useSymlink=true`. |
| Date parseable | `acquisition.onlyValidTime` | `false` | If `true`, entries whose modification date could not be parsed are rejected. |
| Name pattern | *(from `{regex}` in line)* | match all | The filename is matched against the Java regex in the `{...}` suffix of the directory line. Non-matching entries are skipped. |
| File size | `acquisition.filesize` | no limit | Comparison expression: operator + value. Operators: `==` `!=` `>` `<` `>=` `<=` (as a Host property, e.g. `acquisition.filesize=">1MB"`; a bare value such as `2096` means equals). Value can use units (e.g. `1MB`). Can also be a JS expression referencing `$size` (bytes). Symlinks bypass this check. |
| File age | `acquisition.fileage` | no limit | Same operator syntax but compared against the file's age (current time minus modification time). Value is a duration (e.g. `24h`, `7d`). Can also be a JS expression with `$age` (milliseconds). Skipped if file time is unknown (`-1`). |
| URL params | `acquisition.removeParameters` | `false` | For HTTP/URL entries only: if `true`, the query string (`?...`) is stripped from the filename when computing the target name. |

### Listing parser options

When the transfer module returns a raw FTP-style listing, the following options control how it is parsed:

| Option | Default | Description |
|---|---|---|
| `acquisition.systemKey` | `UNIX` | Server OS/format. Values: `UNIX`, `VMS`, `WINDOWS`, `OS/2`, `OS/400`, `AS/400`, `MVS`, `NETWARE`, `MACOS PETER`. |
| `acquisition.regexFormat` | — | Custom regex to parse non-standard listing lines. Overrides the `systemKey` format. |
| `acquisition.defaultDateFormat` | — | Java `SimpleDateFormat` pattern for entries that include full date+time (e.g. `yyyy-MM-dd HH:mm`). |
| `acquisition.recentDateFormat` | — | Pattern for entries that only include month/day/time (no year), used when the file is recent. |
| `acquisition.serverLanguageCode` | `en` | ISO 639-1 language code for month name parsing (e.g. `fr`, `de`). |
| `acquisition.shortMonthNames` | — | The 12 short month names separated by `|` (e.g. `jan|feb|mar|...`), overriding the language-specific defaults. |
| `acquisition.serverTimeZoneId` | — | Java timezone ID for interpreting listing timestamps (e.g. `UTC`, `America/New_York`). |

## Scheduling

### Action

| Option | Default | Description |
|---|---|---|
| `acquisition.action` | `queue` | `queue` — register the file in the database for retrieval by the Data Retrieval Scheduler. `delete` — delete the matched file from the remote server (no scheduling). |

### Uniqueness & deduplication

Before scheduling, the scheduler checks whether the file already exists in the database using a *unique key* built from the destination name, effective target filename, and optionally the modification time.

| Option | Default | Description |
|---|---|---|
| `acquisition.uniqueByTargetOnly` | `false` | If `true`, the unique key is the target filename only (ignoring the original full path). Two files with the same target name are treated as the same file regardless of their remote location. |
| `acquisition.useTargetAsUniqueName` | `false` | Use the *initial* target (before `acquisition.target` substitution) as the uniqueness key rather than the original full path. Has no effect when `acquisition.uniqueByTargetOnly` is `true`. |
| `acquisition.uniqueByNameAndTime` | `false` | Append the file modification timestamp to the unique key so that the same filename with a different mtime is treated as a new file. |

### Re-queueing

If a file already exists in the database, the scheduler evaluates whether it should be re-scheduled. A file whose previous transfer ended in `FAIL` is always queued again when it is rediscovered, whatever the options below.

| Option | Default | Description |
|---|---|---|
| `acquisition.requeueon` | — | A JavaScript expression that evaluates to `true` to re-queue. Variables: `$time1`/`$size1` (existing DB record), `$time2`/`$size2` (new remote values, in ms and bytes), `$destination`, `$target`, `$original`. Example: `$time2 > $time1 && $size2 != $size1` |
| `acquisition.requeueonupdate` | `false` | Re-queue when the remote modification time is newer than the stored one **and** the size is different. Same as `requeueon = "$time2 > $time1 && $size2 != $size1"`. Ignored if `requeueon` is set. |
| `acquisition.requeueonsamesize` | `false` | Only used together with `requeueonupdate`: re-queue when the remote modification time is newer, even if the size is the same. Same as `requeueon = "$time2 > $time1"`. Has no effect on its own. Ignored if `requeueon` is set. |
| `acquisition.requeueOnFailure` | `false` | If `true` and a retrieval fails, put the transfer back to `SCHE` (scheduled) rather than marking it `FAIL`, so that the retrieval is attempted again. |

### Target & metadata

| Option | Default | Description |
|---|---|---|
| `acquisition.target` | `$target` | Template for the stored filename. Tokens: `$target` (initial filename), `$name` (basename without path), `$original` (full remote path), `$link` (symlink target if any), `$destination`, `$date`, `$dirdate`, `$timestamp` (file mtime in ms, rounded to seconds). |
| `acquisition.metadata` | *(empty)* | Arbitrary metadata string stored with the scheduled transfer. Supports the same tokens as `target`. Can be used downstream by dissemination rules. |

### Retrieval parameters

| Option | Default | Description |
|---|---|---|
| `acquisition.priority` | `99` | Scheduling priority for the queued transfer (lower number = higher priority). |
| `acquisition.lifetime` | `2d` | How long the scheduled transfer is kept alive in the database before expiry. |
| `acquisition.standby` | `false` | If `true`, the transfer is created in standby mode and will not be retrieved until explicitly released. |
| `acquisition.groupby` | *auto* | Group key used to batch transfers together (default: `ACQ_{destination}_{host}`). |
| `acquisition.transferGroup` | — | Override the transfer group used for the retrieval DataMover selection. |
| `acquisition.event` | `false` | If `true`, emit an event (for example an MQTT notification) once the data is available. |
| `acquisition.recordDUP` | `false` | Emit a [DUP operational event](../event-logging/dup-fields.md) for discovered files ignored as duplicates. Independent of `acquisition.event`; select outputs under System Configuration / Operational Event Routing. |
| `acquisition.noretrieval` | `false` | Register the transfer in the database but skip the actual retrieval (metadata-only scheduling). |
| `acquisition.deleteoriginal` | `false` | Delete the remote file after it has been successfully retrieved. |
| `acquisition.payloadExtension` | `.payload` | File extension appended to notification payload filenames when a message body is included in the listing entry. |

## Advanced

### Performance & parallelism

| Option | Default | Description |
|---|---|---|
| `acquisition.listSynchronous` | `true` | If `true`, the remote listing call blocks until the full directory listing is received before parsing begins. If `false`, listing and parsing run in a pipeline (listing data is streamed as it arrives). |
| `acquisition.listParallel` | `false` | If `true`, individual file entries within a single listing are processed in parallel using a thread pool (speeds up database checks and inserts for large directories). |
| `acquisition.listMaxWaiting` | `100` | Maximum number of file entries queued for parallel processing before the listing reader pauses. |
| `acquisition.listMaxThreads` | `100` | Maximum number of parallel threads used when `listParallel=true`. |

### Timeout & interruption

| Option | Default | Description |
|---|---|---|
| `acquisition.maximumDuration` | *server default (`10m` in the shipped configuration)* | Per-host maximum run time. If the AcquisitionThread runs longer than this it is automatically interrupted. Overrides the server-wide `[Scheduler] maximumDurationAcquisitionThread` setting of the Master configuration for this host. |
| `acquisition.interruptSlow` | *server default* | Overrides the server-wide `[Scheduler] interruptSlowAcquisitionThread` flag (`yes` in the shipped configuration) for this host. Set to `false` to allow this host to exceed the maximum duration without being killed. |

### Pattern matching

| Option | Default | Description |
|---|---|---|
| `acquisition.wildcardFilter` | *(empty)* | Glob-style string appended to the path before sending the list request to the remote server. Reduces the number of entries the Data Mover returns. E.g. `*.nc` sends `/data/feed/20240101/*.nc` to the server. |
| `acquisition.regexPattern` | *(empty)* | Regex passed to the Data Mover to filter entries at the listing call level (before the AcquisitionThread receives them). Complements the per-line `{regex}` filter. May contain `$date` and `$namePattern` (the `{regex}` of the line). |
| `acquisition.skipPostRetrievalSizeCheckPattern` | — | Full-source-filename regex. Matching normal (non-index) files bypass the remote size query and expected-size validation. Download until EOF and record the actual downloaded length, even if no catalogue size is available. Transport errors still fail retrieval, but an incomplete response ending cleanly cannot be detected by size. Takes precedence over `allowSourceSizeMismatchPattern`. |
| `acquisition.allowSourceSizeMismatchPattern` | — | Full-source-filename regex. Allow a mismatch between the stored/catalogue size and the source-reported size. The remote query still runs, and the downloaded length is checked against that size when known. Query errors/timeouts still fail retrieval. |

For example, to bypass the query for all normal files on a host:

```properties
acquisition.skipPostRetrievalSizeCheckPattern = ".*"
```

Neither option changes index-file retrieval.

When a non-empty `skipPostRetrievalSizeCheckPattern` is configured, acquisition
host headers show a compact **Size verification bypassed** warning. Hover over it
for the explanation, which is also available to screen readers on keyboard focus. Successful retrieval history
messages include **Size verification bypassed** only for files whose download
actually bypassed verification. Bytes received are recorded, but an incomplete
response that ends without a transport error cannot be detected by size.

### Diagnostics

| Option | Default | Description |
|---|---|---|
| `acquisition.debug` | `false` | If `true`, each parsed file entry and option is also written to the MasterServer debug log in addition to the Progress panel. |

## Related

- [Host Directory Field](index.md)
- [Dissemination Directory](dissemination.md)
- [Replication, Source, Backup & Proxy Directory](replication.md)
- [Transfer Modules](../transfer-modules/index.md)
