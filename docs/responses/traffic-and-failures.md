# Traffic and failures

Daily traffic, the change log of a destination, acquisition, and the analysis of failed deliveries. The conventions shared by every result (dates, sizes, paging, `null`) are on the [overview page](index.md#conventions).

## `ecpds_get_destination_traffic`

<!-- source: OperationalService.destinationTraffic; OperationalService.trend; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/traffic`. The daily traffic of one destination, as the Traffic page of the destination shows it, with a trend. It can be read by anyone who may open the destination; other destinations are not found.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `days` | whole number | The length of the period that was asked for, in days (including today). |
| `traffic` | list of objects | One entry per day that has transfers, newest first, see below. A day without transfers has no entry, so the list can be shorter than `days` or empty. |
| `trend` | object or `null` | Compares the latest complete day with the days before it, see below. `null` when it cannot be computed. |
| `note` | text | A fixed sentence that explains the ordering, the rate and the trend. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that answered. |

Each entry of `traffic`:

| Field | Type | Meaning |
|---|---|---|
| `date` | text | The day, as `yyyy-mm-dd` (UTC). |
| `bytes` | whole number | Bytes delivered to the destination that day. |
| `files` | whole number | Number of files delivered that day. |
| `rateMbps` | number | Average transfer rate while transferring, in megabits per second (bytes times 8 divided by 1,048,576, over the transfer time), rounded to 2 decimals. It is not the volume spread over the day. |

The object `trend`:

| Field | Type | Meaning |
|---|---|---|
| `day` | text | The day that is compared (`yyyy-mm-dd`): the newest day that is not today. |
| `bytes` | whole number | Bytes of that day. |
| `averageBytesOfPreviousDays` | whole number | Average bytes per day of the up to 7 days before it (days without entry are not counted), rounded. |
| `previousDays` | whole number | How many days that average is made of. |
| `changePercent` | whole number | `(bytes - average) / average` in percent, rounded. Negative means lower. |
| `assessment` | text | `much lower than the previous days` (change of -50% or less), `much higher than the previous days` (+100% or more), otherwise `within the usual range`. |

Notes: today is left out of the trend because it is not over. `trend` is `null` when fewer than 4 days (not counting today) have entries or when the average of the earlier days is 0. Values are daily sums of the traffic statistics of the destination.

## `ecpds_get_change_log`

<!-- source: OperationalService.changes; OperationalChangeLog.describe; OperationalChangeLog.change; OperationalMasking.optionChanges; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/changes`. What changed on a destination and on its hosts (the Change log of the Monitor), newest first. It can be read by anyone who may open the destination. Changes of a host are listed only if the user may open that host; the others are counted in `entriesHiddenForHosts` and not shown.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `days` | whole number | How many days back the search went. |
| `changes` | list of objects | The change records, newest first, see below. |
| `truncated` | true or false | `true` when there are more records in the period than the `limit` that was asked for. |
| `entriesHiddenForHosts` | whole number | Number of records (among the ones returned by the search) left out because they are about a host the user may not open. |
| `note` | text | A fixed sentence about masking: passwords are shown only as modified, a hidden option shows `********` on both sides when it changed, a script change is only reported as modified. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that answered. |

Each entry of `changes`:

| Field | Type | Meaning |
|---|---|---|
| `changeId` | whole number | Identifier of the record in the change log. |
| `at` | date and time | When the change was made. Can be `null`. |
| `by` | text | The web user who made it (at most 32 characters). Can be `null`. |
| `type` | text | `Destination settings`, `Host settings` or `Host event` (a host was allocated to the destination, enabled, disabled or removed). |
| `event` | text | Only for `Host event`: what happened to the host (at most 200 characters). |
| `host` | text | Only for `Host event`: the name of the host. Can be `null`. |
| `hostId` | text | Only for `Host event`: the internal identifier of the host. Can be `null`. |
| `changes` | list of objects | The fields that differ between before and after, see below. Can be empty. |

Each entry of an entry's `changes` has `field` and one of the following shapes:

| Field | Type | Meaning |
|---|---|---|
| `field` | text | The name of the field as the Monitor labels it. For a `Host event` it is the internal name `ASO_ALLOCATED`, `HOS_EXISTS`, `HOS_ACTIVE` or `ASO_PRIORITY` (allocated, existing, enabled, priority). |
| `before` | text | The value before the change (at most 200 characters, one line). `null` or empty when there was none. Present for plain fields. |
| `after` | text | The value after the change, same rules as `before`. Present for plain fields. |
| `modified` | true or false | Always `true`. Present instead of `before` and `after` when the value is a secret (for example a password) or for the field `Script`: the value is never shown. |
| `options` | list of objects | Present for the options of a host or a destination (the field that holds the options): one entry per option that changed, see below. |

Each entry of `options`:

| Field | Type | Meaning |
|---|---|---|
| `option` | text | The option name, sorted alphabetically. Only options that are shown by the Monitor are listed. |
| `before` | text | The value before; `null` if the option did not exist. A hidden value shows `********`. |
| `after` | text | The value after; `null` if the option was removed. A hidden value shows `********`. |

Notes: at most `limit` records are read (1 to 50, 20 by default), so `entriesHiddenForHosts` records count against that limit. Texts are cleaned of control characters and cut at 200 characters.

## `ecpds_get_acquisition`

<!-- source: OperationalService.acquisition; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/acquisition`. The source host of a destination (the host the data is fetched from) and the files recently fetched from it. It can be read by anyone who may open the destination; the files, the frequency and the connection check are given only if the user may also open the source host.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `acquisitionEnabled` | true or false | Whether acquisition is switched on for the destination. Can be `null` if not set. |
| `sourceHost` | object or `null` | The source host, see below. `null` when the destination has no source host. |
| `latestAcquiredAt` | date and time | When the newest file was acquired. `null` if there is no file. Only if the source host is readable. |
| `secondsSinceLatest` | whole number | Seconds between `latestAcquiredAt` and now. `null` if there is no file. Only if the source host is readable. |
| `last24Hours` | object | Totals of the last 24 hours, see below. Only if the source host is readable. |
| `recentFiles` | list of objects | The newest files fetched from the source host, newest first, see below. Only if the source host is readable. |
| `note` | text | Present when there is no source host or it is not readable (it says so), and otherwise a fixed hint on what to compare when nothing recent arrived. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that answered. |

The object `sourceHost`:

| Field | Type | Meaning |
|---|---|---|
| `hostId` | whole number | Identifier of the host. |
| `name` | text | The name of the host (at most 64 characters). |
| `type` | text | The type of the host (for example its transfer protocol). |
| `enabled` | true or false | Whether the host is enabled. |
| `propertiesReadable` | true or false | Whether the user may open this host. When `false` the fields below and the files are left out. |
| `acquisitionFrequencySeconds` | number | How often the host is polled, in seconds. Can be `null`. Only if readable. |
| `connectionCheck` | object | `lastCheckAt` (date and time of the last connection check, or `null`) and `reachable` (true or false, `null` if never checked). Only if readable. |

The object `last24Hours`:

| Field | Type | Meaning |
|---|---|---|
| `files` | whole number | Files acquired in the last 24 hours. |
| `bytes` | whole number | Their total size in bytes. |
| `averageDownloadSeconds` | number | Average download time per file, in seconds. `null` when `files` is 0. |
| `among` | text | A sentence saying how many files this is counted among (for example `the latest 100 files acquired from this host`). |

Each entry of `recentFiles`:

| Field | Type | Meaning |
|---|---|---|
| `fileId` | whole number | Identifier of the data file. |
| `name` | text | Original file name (at most 256 characters). |
| `size` | whole number | Size in bytes. Can be `null`. |
| `productTime` | date and time | The time of the product the file belongs to. Can be `null`. |
| `acquiredAt` | date and time | When the file was fetched. Can be `null`. |
| `dataMover` | text | The server that fetched the file. Can be `null`. |
| `downloadSeconds` | number | Download time in seconds. Can be `null`. |
| `totalSeconds` | number | Total time until the acquisition was complete, in seconds. Can be `null`. |
| `transferGroup` | text | The transfer group of the file. Can be `null`. |
| `deleted` | true or false | Whether the file has been deleted. Can be `null`. |

Notes: the files are the newest 100 of the source host, which may serve several destinations; `recentFiles` keeps the first `limit` (1 to 100, 20 by default) of them. The totals of `last24Hours` use the 100 files, not only the returned ones.

## `ecpds_get_portal_traffic`

<!-- source: OperationalService.portalTraffic; OperationalService.portalItems; OperationalService.trend; OperationalService.observed -->

REST route: `GET /api/operations/v1/users/{user}/traffic`. The daily Data Portal traffic of one data user (an account that connects to the Data Portal), with a trend. It needs the permission to open the Portal Traffic page of that user; it is not tied to a destination.

| Field | Type | Meaning |
|---|---|---|
| `user` | text | The data user. |
| `days` | whole number | The length of the period that was asked for, in days. |
| `traffic` | list of objects | One entry per day with recorded activity, newest first, see below. Can be empty. |
| `trend` | object or `null` | Compares the latest complete day with the days before it. Same fields as the trend of `ecpds_get_destination_traffic`, with `bytes` being uploads plus downloads. `null` when it cannot be computed (fewer than 4 days without today, or an average of 0). |
| `note` | text | A fixed sentence explaining the fields and the trend. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that answered. |

Each entry of `traffic`:

| Field | Type | Meaning |
|---|---|---|
| `date` | text | The day, as `yyyy-mm-dd` (UTC). |
| `connections` | whole number | Number of connections that day. |
| `denials` | whole number | Number of refused access attempts. |
| `bytesIn` | whole number | Bytes uploaded to the Data Portal by the user. |
| `bytesOut` | whole number | Bytes downloaded from the Data Portal by the user. |
| `rateInMbps` | number | Average upload rate in megabits per second, over the upload time, rounded to 2 decimals. |
| `rateOutMbps` | number | Average download rate in megabits per second, rounded to 2 decimals. |

## `ecpds_get_global_traffic`

<!-- source: OperationalService.globalTraffic; OperationalService.portalItems; OperationalService.trend; OperationalService.describe; OperationalService.observed -->

REST route: `GET /api/operations/v1/traffic`. The totals of the whole system per day: the data delivered to all destinations (the Data Rates page) and the Data Portal activity of all data users (the Portal Traffic page). It needs permission to open at least one of the two pages; a section whose page the user may not open is `null`.

| Field | Type | Meaning |
|---|---|---|
| `days` | whole number | The length of the period that was asked for, in days. |
| `dissemination` | object or `null` | The delivery totals, see below. `null` if the user may not open the Data Rates page. |
| `dataPortal` | object or `null` | The Data Portal totals, see below. `null` if the user may not open the Portal Traffic page. |
| `sectionsNotOpen` | list of text | The names of the sections that are `null` (`dissemination`, `dataPortal`). Empty when both are open. |
| `note` | text | A fixed sentence explaining the sections, that `null` means not open and an empty `days` means no traffic. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that answered. |

Each section (`dissemination` and `dataPortal`):

| Field | Type | Meaning |
|---|---|---|
| `days` | list of objects | One entry per day with traffic, newest first. For `dissemination`: `date`, `bytes`, `files`, `rateMbps`, as in `ecpds_get_destination_traffic` but summed over all destinations. For `dataPortal`: `date`, `connections`, `denials`, `bytesIn`, `bytesOut`, `rateInMbps`, `rateOutMbps`, as in `ecpds_get_portal_traffic` but summed over all data users. Empty when nothing was recorded (this is not a lack of access). |
| `trend` | object or `null` | As in the single-destination and single-user tools (the Data Portal one uses uploads plus downloads). `null` when it cannot be computed. |
| `summary` | text | A sentence such as `Open to this user. Traffic was recorded on 12 of the last 14 days.` |
| `trendNote` | text | Only when `trend` is `null`: says a trend needs at least 4 days with traffic and earlier days to compare with, and that this is not a lack of access. |

Notes: `days` is 1 to 90 (14 by default). Portal figures for a day count only activity that has a user or a denial.

## `ecpds_get_delivery_trace`

<!-- source: OperationalService.deliveryTrace; OperationalService.eventWindow -->

REST route: `GET /api/operations/v1/destinations/{destination}/delivery-trace`. What the transfer module reported during recent delivery attempts of a destination: protocol library messages, steps with their timing, how the attempt ended and the network statistics. It needs the permission to open the unsuccessful-transfers page of the destination, as the errors come from remote systems. Passwords and keys are never in a trace.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `from` | date and time | Start of the period searched. |
| `until` | date and time | End of the period searched. |
| `traces` | list of objects | The newest traces first, see below. Empty when none was recorded. |
| `limitations` | list of text | Fixed sentences: what a trace is, which transfer modules record one, that traces are kept 14 days, and that a trace holds no secret. |
| `observation` | text | Only when `traces` is empty: the value `NO_TRACE_RECORDED`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `traces`:

| Field | Type | Meaning |
|---|---|---|
| `at` | date and time | When the attempt was traced. |
| `transfer` | whole number | The identifier of the transfer. |
| `host` | text | The host that was used (at most 64 characters). Can be `null`. |
| `server` | text | The transfer server that ran the attempt. Can be `null`. |
| `protocol` | text | The protocol or module (for example `SFTP`). |
| `failed` | true or false | Whether the attempt ended in error. A trace of a successful attempt exists only when the host records all attempts. |
| `trace` | text | The multi-line trace text: library lines (versions, algorithms, authentication methods), steps with milliseconds since the start, the failure with its causes and the socket statistics. Can be `null`. |

Notes: at most `limit` traces are returned (1 to 10, 3 by default), newest first. The text of a trace is at most 6,000 characters; a longer text ends with `…` (the stored trace is also shortened when it is long, keeping its first and last lines).

## `ecpds_analyze_failures`

<!-- source: OperationalService.failureAnalysis; OperationalService.errorPattern; OperationalService.percent; OperationalService.eventWindow; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/failure-analysis`. A summary of the failures of one destination over a period: which hosts, which error texts, which transfer servers and when. It reports what the history records and never a cause. It needs the permission to open the unsuccessful-transfers page of the destination.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `from` | date and time | Start of the period (the last 24 hours by default, at most 3 days). |
| `until` | date and time | End of the period. |
| `host` | text | Only when a host was asked for: its name. The totals, the error texts, the transfer servers and the timeline are then for this host only. |
| `historyEntries` | whole number | Number of history entries in the period (a transfer attempt can write several). |
| `errors` | whole number | How many of them are flagged as errors. |
| `observations` | list of objects | Plain statements, see below. |
| `hostsNote` | text | A fixed sentence saying that every host with history entries is listed in `hosts`. |
| `hosts` | list of objects | The hosts, most errors first, at most 50, see below. |
| `errorTexts` | list of objects | The most frequent error texts, at most 10, see below. |
| `errorTextsCoverage` | text | `complete`, or `N of M errors` when only N of the M errors were grouped. |
| `transferServers` | list of objects | The transfer servers, most errors first, at most 10, see below. |
| `transferServersRecorded` | text | `no entries`, `all entries`, or a percentage of entries whose server is recorded (for the others the server the transfer was last given to is used). |
| `timeline` | list of objects | The period hour by hour, oldest first, see below. Hours without entries are not listed. |
| `next` | list of text | Fixed suggestions of the tools to use next. |
| `limitations` | list of text | Fixed sentences on how to read the figures. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that answered. |

Each entry of `observations`:

| Field | Type | Meaning |
|---|---|---|
| `code` | text | One of `NO_ERRORS_RECORDED`, `HOST_NOT_DELIVERING_SINCE_LAST_ERROR`, `ERRORS_CONCENTRATED_ON_ONE_HOST`, `EVERY_HOST_AFFECTED`, `ONE_ERROR_DOMINATES`, `ERRORS_CONCENTRATED_ON_ONE_SERVER`, `ERROR_RATIO_ROSE`. |
| `text` | text | The statement in words, with the figures. |

Each entry of `hosts`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | The host name. |
| `historyEntries` | whole number | History entries of the host in the period. |
| `errors` | whole number | Entries flagged as errors. |
| `deliveries` | whole number | Entries with the status `DONE`. |
| `errorRatio` | text | Errors divided by entries, as a rounded percentage such as `37%`. |
| `firstErrorAt` | date and time | Time of the first error. `null` if none. |
| `lastErrorAt` | date and time | Time of the last error. `null` if none. |
| `lastDeliveryAt` | date and time | Time of the last `DONE` entry. `null` if none. |
| `state` | text | `NO_ERRORS`, `DELIVERING_AFTER_LAST_ERROR` or `LAST_RECORDED_ERROR_AFTER_LAST_DELIVERY`. |

Each entry of `errorTexts`:

| Field | Type | Meaning |
|---|---|---|
| `pattern` | text | The error text with the parts that vary replaced: long hexadecimal ids by `<id>`, IPv4 addresses by `<ip>`, paths by `<path>`, other numbers by `#` (at most 160 characters). `(no comment)` when the entry has no text. |
| `example` | text | One original error text (at most 200 characters). Can be `null`. |
| `errors` | whole number | Number of errors with this pattern. |
| `share` | text | Their share of the grouped errors, such as `62%`. |
| `hosts` | list of text | Up to 5 host names that had it. |
| `firstAt` | date and time | First time seen. Can be `null`. |
| `lastAt` | date and time | Last time seen. Can be `null`. |

Each entry of `transferServers`:

| Field | Type | Meaning |
|---|---|---|
| `server` | text | The transfer server name. Can be `null`. |
| `historyEntries` | whole number | History entries it ran. |
| `errors` | whole number | Entries flagged as errors. |
| `deliveries` | whole number | Entries with the status `DONE`. |

Each entry of `timeline`:

| Field | Type | Meaning |
|---|---|---|
| `hour` | date and time | Start of the hour (UTC). |
| `historyEntries` | whole number | Entries in that hour. |
| `errors` | whole number | Errors in that hour. |
| `deliveries` | whole number | `DONE` entries in that hour. |

Notes: a host or server with fewer than 5 entries is not compared in the observations. Error texts are grouped from the 400 most frequent (host, error text) combinations of the period; `errorTextsCoverage` says if some errors are not covered.
