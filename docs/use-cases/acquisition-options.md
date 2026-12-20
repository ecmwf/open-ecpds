# Acquisition Options

!!! info
    These options configure the **acquisition** process for a specific host. They are set
    in the host's **Properties** field in the monitoring interface under the `acquisition.`
    prefix, and in the host's **Directory** editor where the remote paths are defined.
    The `retrieval.*` options (also on this page) control how individual file downloads
    are rate-limited and timed out.

## File Discovery & Filtering

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.action` | String | `queue` | Action taken on discovered files: `queue` to register them for retrieval/dissemination, or `delete` to delete them on the remote site |
| `acquisition.wildcardFilter` | String | *none* | Wildcard filter applied directly by the transfer module during listing — limits files returned at source. Preferred over `acquisition.regexPattern` when the transfer module supports it |
| `acquisition.regexPattern` | String | *none* | Regex filter applied at the data-mover level on listing output. Use when the transfer module does not support wildcard filtering. Placeholders `$date` and `$namePattern` are substituted before evaluation |
| `acquisition.fileage` | String | *none* | Age-based file filter. Simple forms: `>10d`, `<=5d`. When `$age` is detected the expression is evaluated as JavaScript with `$age` replaced by the file timestamp in milliseconds (e.g. `$age > (5*60*1000) && $age < (20*24*60*60*1000)`) |
| `acquisition.filesize` | String | *none* | Size-based file filter. Simple forms: `>10kb`, `<=5mb`. When `$size` is detected the expression is evaluated as JavaScript with `$size` replaced by the file size in bytes |
| `acquisition.onlyValidTime` | Boolean | `false` | When `true`, discard files whose timestamp cannot be read or parsed. When `false`, all files are selected regardless of timestamp validity (those files are exempt from `acquisition.fileage` checks) |
| `acquisition.useSymlink` | Boolean | `false` | Whether symbolic links found in the listing should be included (`true`) or excluded (`false`) |
| `acquisition.removeParameters` | Boolean | `false` | Strip HTTP query parameters (everything from `?` onwards) from filenames when listing output contains URLs |
| `acquisition.debug` | Boolean | `false` | Emit extra debug messages in the master logs for this host's acquisition process |

## Date Parsing

These options control how `$date` placeholders are resolved in directory paths, `acquisition.metadata` and `acquisition.target`. `$dirdate` (usable only in `acquisition.metadata` and `acquisition.target`) applies the same options, taken from the `[options]` block of the directory line that listed the file. See [Acquisition Directory](../host-directory/acquisition.md#date-tokens).

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.datesource` | String | *none* | Source string to parse the date from (e.g. a filename segment). When unset, the current date/time is used |
| `acquisition.dateformat` | String | `yyyyMMdd` | Java `SimpleDateFormat` pattern used to format the resolved date |
| `acquisition.datedelta` | Duration | `0` | Offset applied to the resolved date. Positive = forward in time, negative = backward |
| `acquisition.datepattern` | String | *none* | Java `SimpleDateFormat` pattern used to **parse** the string from `acquisition.datesource` |
| `acquisition.defaultDateFormat` | String | *none* | Default date format expected by the FTP server in listing output |
| `acquisition.recentDateFormat` | String | *none* | Recent-date format expected by the FTP server (used when dates are displayed in a different format for recent files) |
| `acquisition.serverTimeZoneId` | String | *none* | Time zone of the FTP server (e.g. `UTC`, `America/New_York`) |
| `acquisition.serverLanguageCode` | String | `en` | Language code of the FTP server (affects month name parsing in listings) |
| `acquisition.shortMonthNames` | String | *none* | The 12 abbreviated month names separated by `\|` (e.g. `jan\|feb\|mar\|...`) if the server uses non-standard abbreviations |
| `acquisition.systemKey` | String | `UNIX` | FTP server system key for selecting the correct listing parser |
| `acquisition.regexFormat` | String | *none* | Regex describing how the FTP server listing line is split into file attributes (see Apache Commons Net FTP file entry parser) |

## File Registration

When a new file is discovered it is registered as a data transfer. These options control how it is registered.

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.target` | String | `$target` | Target filename for the registered transfer. Placeholders: `$destination`, `$name`, `$target`, `$original`, `$link`, `$dirdate`, `$date`, `$timestamp` (epoch ms) |
| `acquisition.metadata` | String | *none* | Metadata attached to the registered transfer. Comma-separated `key=value` pairs. Same placeholders as `acquisition.target` |
| `acquisition.lifetime` | Duration | `2d` | Lifetime of the registered transfer. Expired transfers are marked unavailable for dissemination or download |
| `acquisition.priority` | Integer | `99` | Dissemination queue priority for the registered transfer (lower = earlier) |
| `acquisition.standby` | Boolean | `false` | Register the transfer in standby mode (not processed until explicitly released) |
| `acquisition.noretrieval` | Boolean | `false` | When `true`, the file is not downloaded to the data movers. Instead it is accessed on-demand via the source host |
| `acquisition.deleteoriginal` | Boolean | `false` | Delete the file from the remote site after it has been successfully retrieved |
| `acquisition.groupby` | String | `ACQ_{destination}_{host}` | Group-by label assigned to the registered transfer |
| `acquisition.transferGroup` | String | *none* | Transfer group for processing the registered request |
| `acquisition.event` | Boolean | `false` | Emit an event (e.g. MQTT notification) once the file has been retrieved and disseminated or made available in the Data Portal |

## Deduplication

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.uniqueByTargetOnly` | Boolean | `false` | Use only the target name (not the source URL) as the deduplication key |
| `acquisition.uniqueByNameAndTime` | Boolean | `false` | Include the file timestamp in the deduplication key when a valid timestamp is available |
| `acquisition.recordDUP` | Boolean | `false` | Record a [DUP operational event](../event-logging/dup-fields.md) when a discovered file is ignored as an existing duplicate. Select outputs under System Configuration / Operational Event Routing. |
| `acquisition.useTargetAsUniqueName` | Boolean | `false` | Use the initial target name (before `acquisition.target` substitution) rather than the original full path for the key. Has no effect when `acquisition.uniqueByTargetOnly` is `true` |

## Requeue Behaviour

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.requeueonupdate` | Boolean | `false` | Requeue the transfer when the file is rediscovered with a newer timestamp AND a different size. Equivalent to setting `acquisition.requeueon = "$time2 > $time1 && $size2 != $size1"` |
| `acquisition.requeueonsamesize` | Boolean | `false` | Requeue even when only the timestamp has changed (size is the same). Equivalent to `acquisition.requeueon = "$time2 > $time1"`. Only used when `acquisition.requeueonupdate` is set and `acquisition.requeueon` is not |
| `acquisition.requeueOnFailure` | Boolean | `false` | Requeue the transfer after a retrieval failure. Useful for MQTT-based acquisition where notifications are sent only once |
| `acquisition.requeueon` | String | *none* | Custom JavaScript boolean expression controlling requeue behaviour. Variables: `$size1` (original size), `$size2` (new size), `$time1` (original timestamp), `$time2` (new timestamp), `$destination`, `$target`, `$original`. Takes precedence over `requeueonupdate` / `requeueonsamesize`. Independently of these options, a file whose previous transfer ended in `FAIL` is queued again when it is rediscovered |
| `acquisition.skipPostRetrievalSizeCheckPattern` | String | *none* | Full-source-filename regex for normal (non-index) files: skip the remote size query and expected-size validation, download until EOF, and record the actual length. Works with an unknown catalogue size. Transport errors still fail retrieval. Takes precedence over `allowSourceSizeMismatchPattern` |
| `acquisition.allowSourceSizeMismatchPattern` | String | *none* | Full-source-filename regex allowing catalogue/source size mismatches. Still query the remote size and validate the download against it when known; query errors/timeouts fail retrieval |

## Queue & Listing Control

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.listParallel` | Boolean | `false` | Process multiple directories from the directory editor simultaneously |
| `acquisition.listMaxThreads` | Integer | `100` | Maximum concurrent connections for parallel directory listing (requires `acquisition.listParallel`) |
| `acquisition.listMaxWaiting` | Integer | `100` | Maximum queued listing jobs when parallel listing is enabled. Adding beyond this limit blocks until a slot is free |
| `acquisition.listSynchronous` | Boolean | `true` | When `true`, wait for the full listing to complete before starting to process entries. Disable for MQTT sources where the listing never ends |
| `acquisition.maximumDuration` | Duration | *system* | Maximum wall-clock time for one acquisition listing cycle. Falls back to the Master `[Scheduler] maximumDurationAcquisitionThread` setting (`10m` in the shipped configuration) when unset |
| `acquisition.interruptSlow` | Boolean | *system* | Kill the listing when `acquisition.maximumDuration` is exceeded. Falls back to the system-wide value when unset |

## MQTT Payload

| Option | Type | Default | Description |
|---|---|---|---|
| `acquisition.payloadExtension` | String | `.payload` | Extension appended to the inline-payload file created alongside the data file when an MQTT notification is received |

### Quick-start examples

```properties
# Basic acquisition: requeue if file changes, expire after 7 days
acquisition.lifetime = "P7D"
acquisition.requeueonupdate = "yes"
acquisition.deleteoriginal = "no"
```

```properties
# Date-based target rename: rename to date extracted from filename
acquisition.datesource = "$target[2..12]"
acquisition.datepattern = "yyyyMMddHH"
acquisition.datedelta = "-1d"
acquisition.dateformat = "MMdd"
acquisition.target = "/archive/$date/$name"
```

```properties
# Parallel listing of many directories
acquisition.listParallel = "yes"
acquisition.listMaxThreads = "5"
acquisition.listSynchronous = "no"
acquisition.maximumDuration = "PT2H"
acquisition.interruptSlow = "yes"
```

```properties
# MQTT acquisition: always requeue on failure, process payload inline
acquisition.requeueOnFailure = "yes"
acquisition.payloadExtension = ".json"
acquisition.event = "yes"
```

---

## Retrieval Rate Control

These options limit how fast individual files are downloaded from the remote site during acquisition.

| Option | Type | Default | Description |
|---|---|---|---|
| `retrieval.minimumRate` | ByteSize/s | `2359296` bytes/s | Abort the retrieval if the transfer rate drops below this threshold after `retrieval.minimumDuration` has elapsed, when `retrieval.interruptSlow` is enabled |
| `retrieval.minimumDuration` | Duration | `1m` | Interval before checking the transfer rate when `retrieval.interruptSlow` is enabled |
| `retrieval.maximumDuration` | Duration | `10m` | Maximum duration checked during retrieval when `retrieval.interruptSlow` is enabled |
| `retrieval.rateThrottling` | ByteSize/s | *none* | Cap the retrieval rate to this maximum |
| `retrieval.interruptSlow` | Boolean | `false` | Enable the slow-transfer kill switch (requires `retrieval.maximumDuration` or `retrieval.minimumRate`) |

### Quick-start example

```properties
retrieval.minimumRate = "100kB"
retrieval.minimumDuration = "PT1M"
retrieval.maximumDuration = "PT2H"
retrieval.interruptSlow = "yes"
retrieval.rateThrottling = "50MB"
```

---

## Retrieval by Chunks

A very large file can be retrieved in several pieces (*chunks*) instead of one stream. The chunks are
retrieved in parallel, each with its own connection, and the file is reassembled in order. A chunk that
fails is retried from where it stopped, so a network failure does not restart the whole file. The
options are set on the acquisition Host, or on the Host used as source of a Destination, and are off by default.

| Option | Type | Default | Description |
|---|---|---|---|
| `retrieval.chunkSize` | ByteSize | *none* | Size of the chunks. Setting it enables the retrieval by chunks (at least 1 MB, and the number of chunks per file is limited to 10,000) |
| `retrieval.chunkMinimumFileSize` | ByteSize | two chunks | Smaller files are retrieved in one piece |
| `retrieval.chunkConnections` | Integer | `4` | Maximum number of chunks retrieved in parallel (at most 16) |
| `retrieval.chunkPattern` | String | `.*` | Full-source-filename regex: only the matching files can be retrieved by chunks |

```properties
retrieval.chunkSize = "512MB"
retrieval.chunkMinimumFileSize = "2GB"
retrieval.chunkConnections = "4"
retrieval.chunkPattern = ".*[.](grib|grib2|nc)"
```

The retrieval by chunks:

- is only used by the Master data retrieval scheduler. A source used to disseminate a file or by the Data
  Portal always streams the file in one piece.
- needs a transfer module able to retrieve a range of a file: `sftp`, `http` (when the server honours `Range`
  requests) and `ecauth` (see [ECauth](../transfer-modules/ecauth.md#retrieval-by-chunks)). With any other module,
  or if the remote server refuses the range before anything was received, the file is retrieved in one piece.
- is never used for index files, files of unknown size, files deleted on the source after their retrieval,
  files retrieved through an input filter or a get handler, and not with the `ecauth.usemget` option.
- counts against the maximum number of connections of an acquisition Host: besides the connection already
  reserved for the file, the extra connections wanted by `retrieval.chunkConnections` are only taken if they are
  available (see [file-transfer connection limits](../host-directory/index.md#file-transfer-connection-limits)),
  and the chunks then use the connections obtained. With no extra connection available the chunks are
  retrieved one after the other, still with the resume of a failed chunk. A Host used as source has no limit.
- writes each chunk directly at its position in the staging file of the file (a hidden `.ecpds-receive-*` file
  next to the final file, so on the same file system of the Data Mover repository), which is renamed to the final
  name once complete and verified. There is no temporary copy of the chunks and nothing to concatenate. The space of
  the whole file is reserved when the retrieval starts, so a full file system is reported immediately and not
  while the chunks are written. A failing chunk is attempted up to `[ChunkedRetrieval] retries` times
  (default `3`). The other `[ChunkedRetrieval]` settings are listed in the
  [Data Mover configuration](../configuration/mover.md#chunkedretrieval).
- reserves the space with the `fallocate` system call (Linux, through the foreign function API: the Data Mover is
  started with `--enable-native-access=ALL-UNNAMED`, which is already the case with the provided start scripts and
  images). If the platform or the file system of the repository does not support it (the call is refused with
  *operation not supported*) the free space is only checked before the retrieval and the file is created sparse;
  the Data Mover log tells which one was used (`Space reserved` or `Space checked`). Set
  `[ChunkedRetrieval] preallocate=no` in the Data Mover configuration to only check the free space.
- keeps the checksum, the integrity check and the GRIB index of the retrieved file unchanged: they are computed
  in the original order of the file while it is received, following the bytes already written.

## Related

- [Use Cases — Acquisition](acquisition.md)
- [HTTP / HTTPS Transfer Module](../transfer-modules/http.md) — `acquisition.*` options appear in the HTTP module guide too
- [Destination Options](../concepts/destination-options.md) — scheduler, incoming, alias, mqtt options set on the destination
- [Host Options](../concepts/host-options.md) — ecpds, proxy, upload options
- [Notifications (MQTT)](../notifications/mqtt-overview.md)
- [ECtrans Common Options](../transfer-modules/ectrans.md)
