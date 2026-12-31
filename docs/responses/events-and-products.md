# Events and products

The events of web users, data users and API clients, their rankings, and the product runs. The conventions shared by every result (dates, sizes, paging, `null`) are on the [overview page](index.md#conventions).

## `ecpds_list_web_user_events`

<!-- source: OperationalService.webUserEvents; OperationalService.eventLog; OperationalService.observed -->

REST route: `GET /api/operations/v1/web-user-events`. One page of the actions that web users made in the Monitor, newest first, as the Web User Events page shows them. Logins and logouts are not listed. The caller needs the permission to open the Web User Events page; the list is not filtered further.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window that was read. |
| `until` | date and time | End of the window that was read. |
| `events` | list of objects | The events of this page, newest first, see below. |
| `returned` | whole number | Number of entries in `events`. |
| `truncated` | true or false | `true` when more events follow in the same window. |
| `nextCursor` | text | Present only when `truncated` is `true`. Pass it as `cursor` to get the next page of the same window. |
| `note` | text | A short description of the result, including how times and texts are handled. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `events`:

| Field | Type | Meaning |
|---|---|---|
| `eventId` | whole number | Identifier of the event. |
| `time` | date and time | When the action happened. The log stores the local date and time of the Master, which are converted to UTC. `null` if the stored value cannot be read. |
| `user` | text | Name of the web user. At most 32 characters. |
| `service` | text | The service (plug-in) recorded with the action in the Monitor's activity log. At most 64 characters. `null` if empty. |
| `host` | text | Address the user came from, partly hidden (see Notes). `null` if unknown. |
| `action` | text | The action, on one line, at most 100 characters, credentials hidden. |
| `comment` | text | The comment of the event, on one line, at most 200 characters, credentials hidden. `null` if there is none. |
| `failed` | true or false | `true` when the action failed. |

Notes: the window is the last 24 hours unless `from` and `until` are given, and at most 3 days. A page holds 1 to 100 events (50 by default). Events are sorted by time, then by `eventId`, both newest first. In `host`, an IPv4 address keeps its first two numbers (`192.168.*.*`), an IPv6 address its first two groups (`2001:db8:*`), and a name keeps only its domain after the first dot (`*.example.org`); anything else becomes `*`. In `action` and `comment`, control characters become spaces, text that looks like a credential (`password=...`, an authorization header, a bearer token, a personal token) is replaced by `********`, and longer text is cut and ends with `…`.

## `ecpds_rank_web_user_events`

<!-- source: OperationalService.webUserEventRanking; OperationalService.eventRanking; OperationalService.observed -->

REST route: `GET /api/operations/v1/web-user-events/ranking`. The web users, or the actions, with the most events in a window, most first. Logins and logouts are not counted. The caller needs the permission to open the Web User Events page.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window. |
| `until` | date and time | End of the window. |
| `by` | text | What is ranked: `user` or `action`. |
| `ranking` | list of objects | The first names, most events first, see below. |
| `returned` | whole number | Number of entries in `ranking`. |
| `note` | text | A short description of the result. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `ranking`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | The user name, or the action (its first 100 characters), according to `by`. |
| `events` | whole number | Number of events with this name in the window. |
| `failed` | whole number | How many of those events failed. |
| `lastAt` | date and time | Time of the most recent of those events (local time of the Master converted to UTC). |

Notes: the window is the last 24 hours unless `from` and `until` are given, and at most 7 days. The ranking holds 1 to 50 names (10 by default); there is no paging. Ties are sorted by name. The only filter is `user`. The names of actions are not masked.

## `ecpds_list_data_events`

<!-- source: OperationalService.dataEvents; OperationalService.dataEventFilters; OperationalService.eventLog; OperationalService.observed -->

REST route: `GET /api/operations/v1/data-events`. One page of the files that data users uploaded or downloaded through the Data Portal and the transfer servers, newest first, as the Data User History page shows them. The caller needs the permission to open the Data User History page.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window that was read. |
| `until` | date and time | End of the window that was read. |
| `events` | list of objects | The events of this page, newest first, see below. |
| `returned` | whole number | Number of entries in `events`. |
| `truncated` | true or false | `true` when more events follow in the same window. |
| `nextCursor` | text | Present only when `truncated` is `true`. Pass it as `cursor` to get the next page of the same window. |
| `note` | text | A short description of the result. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `events`:

| Field | Type | Meaning |
|---|---|---|
| `eventId` | whole number | Identifier of the history entry. |
| `startedAt` | date and time | When the transfer started. `null` if not recorded. |
| `user` | text | Name of the data user. At most 128 characters. `null` if empty. |
| `direction` | text | `upload` or `download`. |
| `destination` | text | The destination concerned. At most 128 characters. |
| `file` | text | Name of the file. At most 256 characters. `null` if empty. |
| `size` | whole number | Size of the file in bytes. |
| `sent` | whole number | Bytes actually sent. `null` if not recorded. |
| `durationSeconds` | number | Duration of the transfer in seconds. `null` if not recorded. |
| `protocol` | text | The protocol used (for example `ftp`, `sftp`, `http`, `s3`). At most 16 characters. |
| `server` | text | The transfer server that handled the request. At most 128 characters. |
| `host` | text | Address of the user, partly hidden (see Notes). `null` if unknown. |
| `transferId` | whole number | Identifier of the data transfer created by an upload. `null` when there is none (for example a download). |

Notes: the window is the last 24 hours unless `from` and `until` are given, and at most 3 days. A page holds 1 to 100 events (50 by default), sorted by `startedAt` then `eventId`, newest first. `host` is hidden as for `ecpds_list_web_user_events`: `192.168.*.*` for IPv4, `2001:db8:*` for IPv6, `*.example.org` for a name. Fields shown as `text` that are empty become `null`. The file name is not masked.

## `ecpds_rank_data_events`

<!-- source: OperationalService.dataEventRanking; OperationalService.dataEventFilters; OperationalService.eventRanking; OperationalService.observed -->

REST route: `GET /api/operations/v1/data-events/ranking`. The data users, destinations, protocols, transfer servers or directions with the most files (or bytes) in a window, most first. The caller needs the permission to open the Data User History page.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window. |
| `until` | date and time | End of the window. |
| `by` | text | What is ranked: `user`, `destination`, `protocol`, `server` or `direction`. |
| `ranking` | list of objects | The first names, see below. |
| `returned` | whole number | Number of entries in `ranking`. |
| `note` | text | A short description of the result. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `ranking`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | The user, destination, protocol, transfer server, or `upload` / `download`, according to `by`. An empty string when the value is not recorded. At most 128 characters. |
| `files` | whole number | Number of files with this name in the window. |
| `bytes` | whole number | Total bytes actually sent. |
| `transferSeconds` | number | Sum of the durations of the transfers, in seconds. |
| `averageBytesPerSecond` | whole number | `bytes` divided by `transferSeconds`, rounded. `null` when the summed duration is 0. |
| `lastAt` | date and time | Start of the most recent transfer with this name. |

Notes: the window is the last 24 hours unless `from` and `until` are given, and at most 3 days. The ranking holds 1 to 50 names (10 by default); there is no paging. It is sorted by `files` (default) or by `bytes` when `metric` is `bytes`, most first, then by name. The filters are `user`, `destination`, `protocol` and `upload`; the file-name search of the list does not apply. A missing sent size or duration counts as 0 in the sums.

## `ecpds_list_api_events`

<!-- source: OperationalService.apiEvents; OperationalService.apiEventFilters; OperationalService.eventLog; OperationalService.observed -->

REST route: `GET /api/operations/v1/api-events`. One page of the calls made by command-line and REST API clients, newest first, as the API Events page shows them. The caller needs the permission to open the API Events page.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window that was read. |
| `until` | date and time | End of the window that was read. |
| `events` | list of objects | The calls of this page, newest first, see below. |
| `returned` | whole number | Number of entries in `events`. |
| `truncated` | true or false | `true` when more events follow in the same window. |
| `nextCursor` | text | Present only when `truncated` is `true`. Pass it as `cursor` to get the next page of the same window. |
| `note` | text | A short description of the result. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `events`:

| Field | Type | Meaning |
|---|---|---|
| `eventId` | whole number | Identifier of the event. |
| `time` | date and time | When the call was made. `null` if not recorded. |
| `client` | text | Identifier of the API client. At most 64 characters. |
| `service` | text | The operation that was called. At most 255 characters. |
| `host` | text | Address the call came from, partly hidden (see Notes). `null` if unknown. |
| `success` | true or false | `true` when the call was accepted, `false` when it was refused. |
| `message` | text | The message recorded with the call, on one line, at most 200 characters, credentials hidden. `null` if there is none. |

Notes: the window is the last 24 hours unless `from` and `until` are given, and at most 3 days. A page holds 1 to 100 events (50 by default), sorted by `time` then `eventId`, newest first. `host` is hidden as for `ecpds_list_web_user_events`. In `message`, text that looks like a credential is replaced by `********` and longer text is cut and ends with `…`.

## `ecpds_rank_api_events`

<!-- source: OperationalService.apiEventRanking; OperationalService.apiEventFilters; OperationalService.eventRanking; OperationalService.observed -->

REST route: `GET /api/operations/v1/api-events/ranking`. The API clients, services or outcomes with the most calls in a window, most first. The caller needs the permission to open the API Events page.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window. |
| `until` | date and time | End of the window. |
| `by` | text | What is ranked: `client`, `service` or `outcome`. |
| `ranking` | list of objects | The first names, most calls first, see below. |
| `returned` | whole number | Number of entries in `ranking`. |
| `note` | text | A short description of the result. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `ranking`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | The client identifier, the service (its first 100 characters), or `success` / `refused`, according to `by`. |
| `events` | whole number | Number of calls with this name in the window. |
| `refused` | whole number | How many of those calls were refused. |
| `lastAt` | date and time | Time of the most recent call with this name. |

Notes: the window is the last 24 hours unless `from` and `until` are given, and at most 7 days. The ranking holds 1 to 50 names (10 by default); there is no paging. Ties are sorted by name. The filters are `client`, `success` and `service`; the message search of the list does not apply.

## `ecpds_get_product_summary`

<!-- source: OperationalService.productSummary; OperationalService.productFilters; OperationalService.page -->

REST route: `GET /api/operations/v1/products`. One row per run of a product (a product at a cycle time, for one product time), summarising its steps scheduled in the window. The caller needs the permission to open the product summary page; when a product, cycle time or type is asked for, the permission of the matching Monitor page is needed.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The runs of this page, see below. |
| `offset` | whole number | Number of runs skipped. |
| `limit` | whole number | Maximum number of runs in a page. |
| `hasMore` | true or false | `true` when another page follows. |
| `from` | date and time | Start of the window (on the scheduled time of the steps). |
| `until` | date and time | End of the window. |
| `note` | text | A short description of the result. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `product` | text | Name of the product (its stream). At most 64 characters. |
| `time` | text | Cycle time of the run, for example `12`. At most 16 characters. |
| `productTime` | date and time | The date and time the run is for. `null` if not recorded. |
| `steps` | whole number | Number of steps of the run. |
| `completed` | whole number | Steps that have arrived. |
| `started` | whole number | Steps that have started but not completed. |
| `expected` | whole number | Steps not yet started. |
| `late` | whole number | Steps that are late: they arrived after their time, or are still expected after it (the buffer of the step is counted). |
| `notReceived` | whole number | Steps still expected more than 15 minutes after their time. |
| `complete` | true or false | `true` when every step has completed. |
| `worstMinutesAheadOfSchedule` | whole number | The smallest margin of the steps, in minutes. A negative value is the largest delay. |
| `firstScheduledAt` | date and time | Earliest scheduled time of the steps. |
| `lastScheduledAt` | date and time | Latest scheduled time of the steps. |
| `firstArrivalAt` | date and time | Earliest arrival of a completed step. `null` if none has completed. |
| `lastArrivalAt` | date and time | Latest arrival of a completed step. `null` if none has completed. |

Notes: the window is on the scheduled time of the steps: the last 24 hours unless `from` and `until` are given, at most 7 days. A page holds 1 to 100 runs (50 by default); use `offset` to move on. Runs are sorted by `productTime`, newest first, then by product and cycle time. The minutes are counted as the Monitor does: scheduled time minus arrival time (or the current time for a step that has not arrived), plus the step's buffer, in whole minutes. Use `ecpds_get_product_steps` to see which steps are late.

## `ecpds_get_product_steps`

<!-- source: OperationalService.productSteps; OperationalService.productFilters; OperationalService.productBand; OperationalService.eventLog; OperationalService.observed -->

REST route: `GET /api/operations/v1/products/steps`. One page of the steps of the products, with their status and their margin against the schedule, the latest scheduled first. The caller needs the permission to open the product summary page; when a product, cycle time, step or type is asked for, the permission of the matching Monitor page is needed.

| Field | Type | Meaning |
|---|---|---|
| `from` | date and time | Start of the window (on the scheduled time). |
| `until` | date and time | End of the window. |
| `events` | list of objects | The steps of this page, see below. |
| `returned` | whole number | Number of entries in `events`. |
| `truncated` | true or false | `true` when more steps follow in the same window. |
| `nextCursor` | text | Present only when `truncated` is `true`. Pass it as `cursor` to get the next page of the same window. |
| `note` | text | A short description of the result, including the meaning of `band`. |
| `observedAt` | date and time | The moment the Master answered. |
| `build` | text | Version of the Master that answered. |

Each entry of `events`:

| Field | Type | Meaning |
|---|---|---|
| `product` | text | Name of the product (its stream). At most 64 characters. |
| `time` | text | Cycle time, for example `12`. At most 16 characters. |
| `step` | whole number | The step. |
| `type` | text | Type of the product, for example `fc`. At most 32 characters. `null` if not set. |
| `status` | text | `expected`, `started` or `completed`. |
| `scheduledAt` | date and time | When the step is scheduled to arrive. |
| `arrivedAt` | date and time | When the step arrived. `null` unless `status` is `completed`. |
| `lastUpdateAt` | date and time | Last change of the step. `null` if not recorded. |
| `productTime` | date and time | The date and time the product is for. `null` if not recorded. |
| `minutesAheadOfSchedule` | whole number | Minutes between the scheduled time and the arrival (or the current time if the step has not arrived), plus the buffer. Negative means late. |
| `band` | text | The colour of the Monitor: `moreThan30MinutesAhead` (green), `30to15MinutesAhead` (yellow), `15to0MinutesAhead` (orange), `late` (purple) or `notReceived` (red). |
| `bufferMinutes` | whole number | Extra minutes allowed to the step before it counts as late. 0 if none. |
| `comment` | text | Comment of the step, on one line, at most 200 characters, credentials hidden. `null` if none. |
| `userStatus` | text | Free status set for the step by a user. At most 32 characters. `null` if none. |

Notes: the window is on the scheduled time: the last 24 hours unless `from` and `until` are given, at most 3 days; `until` may be up to one day ahead to see the expected steps. A page holds 1 to 100 steps (50 by default), sorted by scheduled time then identifier, newest first. `band` is `moreThan30MinutesAhead` from 30 minutes ahead, `30to15MinutesAhead` from 15, `15to0MinutesAhead` from 0, `notReceived` when the step is still `expected` and more than 15 minutes late, and `late` otherwise. A `null` date means the value is not recorded, which differs from a value of 0.
