# Overview and destinations

The overview, the destinations, their queue, transfers, settings and hosts, and the failure summaries. The conventions shared by every result (dates, sizes, paging, `null`) are on the [overview page](index.md#conventions).

## `ecpds_list_destinations`

<!-- source: Tools.destinationsData; ECpdsBase.getOperationalDestinations; ECpdsBase.getOperationalDestinationCount; OperationalService.listDestinations -->

REST route: `GET /api/operations/v1/destinations`. A page of the destinations that the token's owner may open in the Monitor, with a few counters for each. Destinations the owner may not open are neither listed nor counted.

| Field | Type | Meaning |
|---|---|---|
| `destinations` | list of objects | The entries of this page, see below. |
| `returned` | whole number | Number of entries in `destinations`. |
| `total` | whole number | Number of destinations that match the filters, over all pages. |
| `nextCursor` | text | Value to pass as `cursor` to read the next page. Absent when there is no next page. |
| `truncated` | true or false | `true` when more matching destinations exist after this page. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

Each entry of `destinations`:

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `active` | true or false | `true` when the destination is enabled. |
| `schedulerStatus` | text | Scheduler status code of the destination, for example `IDLE`, `WAIT`, `EXEC` or `STOP`. Empty text if none is recorded. |
| `userStatus` | text | Label that an operator set by hand (the Monitor shows it after the status, for example `Stopped-admin`). Empty text when there is none. |
| `country` | text | Two-letter country code of the destination. Empty text if none. |
| `queued` | whole number | Number of transfers waiting to be sent (status `WAIT`). |
| `transferring` | whole number | Number of transfers being sent now (status `EXEC`). |
| `oldestDueQueuedSeconds` | whole number | Age in seconds of the oldest queued transfer whose scheduled time has passed. `-1` when no queued transfer is due. |
| `badTransferCount` | whole number | Number of transfers that the Monitor lists as bad: queued after at least one start, requeued by the scheduler or past the retry limit, stopped without a user decision, or failed. Deleted transfers are ignored. Always `0` when `failuresReadable` is `false`. |
| `badTransfers` | true or false | `true` when `badTransferCount` is above 0. |
| `failuresReadable` | true or false | `true` when the owner may also read the failures of this destination. |

Notes: `limit` is 1 to 500 (default 100). The default order is by name; with `sort` other than `name`, or with `minQueued` or `stuckMinutes`, the order follows `sort` (most bad transfers, longest queue or oldest due transfer first) and the cursor continues at a row number. `0` and `-1` are different: `queued` 0 means nothing is waiting, `oldestDueQueuedSeconds` -1 means nothing is due.

## `ecpds_get_capabilities`

<!-- source: Tools.capabilitiesData; OperationalService.capabilities; OperationalService.observed -->

REST route: `GET /api/operations/v1/capabilities`. What the token's owner can use now, so that a client can offer only what will work. It grants nothing: every later call is checked again. Any valid token may read it.

| Field | Type | Meaning |
|---|---|---|
| `user` | text | Identifier of the Monitor account that owns the token. |
| `token` | object | The token, see below. |
| `features` | object | One entry per family of tools, see below. |
| `limits` | object | The limits of the owner, see below. |
| `actions` | object | The object `{ "available": false }`: no tool changes anything. |
| `tools` | list of text | Names of the tools that can be called, sorted alphabetically. The documentation tools appear only when the documentation tools are enabled on the server. |
| `assistant` | object | The assistant, see below. |
| `note` | text | A short explanation of how to read `features`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

The object `token`:

| Field | Type | Meaning |
|---|---|---|
| `expiresAt` | date and time | When the token stops working. |
| `allDestinations` | true or false | `true` when the token is allowed to reach every destination the owner may open. Most `features` need it. |

The object `features`: its keys are fixed and each value is `true or false`, `true` only if a call for that family can succeed now. The keys are `overview`, `destinations`, `hosts`, `failures`, `traffic`, `dataUsers`, `webUsers`, `apiClients`, `webUserEvents`, `dataEvents`, `apiEvents`, `products`, `dataMovers`, `transferGroups`, `topology`, `liveKpis`, `transferMethods`, `transferModules`, `policies`, `categories` and `dataFile`. `failures` is `true` when the token may read failures; `traffic` needs the Data Rates or Portal Traffic page; the other families need the matching Monitor page (see "Permissions of each tool").

| Field | Type | Meaning |
|---|---|---|
| `limits.maxConcurrent` | whole number | Number of calls the owner may have running at the same time. |

The object `assistant`:

| Field | Type | Meaning |
|---|---|---|
| `enabled` | true or false | Always `true`. |
| `configVersion` | text | Version of the assistant configuration, the same as `version` of `ecpds_get_assistant_config`. A change means the application should fetch it again. |

## `ecpds_get_assistant_config`

<!-- source: Tools.assistantConfigData; AssistantConfig.body; Prompts.suggestions -->

REST route: `GET /api/operations/v1/assistant-config`. The configuration an application needs to run the assistant: the instructions given to the model, the suggested questions and the limits of one reply. It holds no data and no secret, and needs no Monitor page permission.

| Field | Type | Meaning |
|---|---|---|
| `version` | text | 12 hexadecimal characters that change whenever any other field changes. |
| `systemPrompt` | text | The instructions given to the model. Built in, or read from the file set by `assistantConfig.systemPromptFile` (at most 8192 characters). |
| `suggestions` | list of objects | The suggested questions, see below. |
| `limits` | object | The limits of one reply, see below. |

Each entry of `suggestions` (one for each prompt of the server):

| Field | Type | Meaning |
|---|---|---|
| `id` | text | Name of the prompt. |
| `title` | text | Short title to show to the user. |
| `description` | text | What the question does. |
| `arguments` | list of objects | The values the user must give. Each has `name` (text) and `description` (text). |
| `template` | text | The text of the question; each argument appears as `{name}` and must be replaced. |
| `tools` | list of text | Names of the tools the question uses. An application can hide the suggestion if the user cannot call them. |

The object `limits`:

| Field | Type | Meaning |
|---|---|---|
| `toolCallsPerReply` | whole number | Maximum number of tool calls for one reply (setting `assistantConfig.toolCallsPerReply`, 1 to 20, default 8). |
| `resultBytes` | whole number | Maximum size in bytes of one tool result passed to the model (setting `assistantConfig.resultBytes`, 1024 to 131072, default 32768). |

## `ecpds_get_overview`

<!-- source: OperationalService.overview; OperationalService.observed -->

REST route: `GET /api/operations/v1/overview`. Counters over all the destinations the token's owner may open; the others are not counted.

| Field | Type | Meaning |
|---|---|---|
| `destinations` | whole number | Number of destinations. |
| `enabled` | whole number | How many are enabled. |
| `disabled` | whole number | How many are disabled. |
| `withBadTransfers` | whole number | How many have at least one bad transfer (see `badTransferCount` of `ecpds_list_destinations`). Destinations whose failures the owner may not read are not counted here. |
| `withQueuedTransfers` | whole number | How many have at least one queued transfer. |
| `stuck` | whole number | How many are stuck, see `stuckMeans`. |
| `stuckMeans` | text | The rule used for `stuck`: the oldest due queued transfer has waited at least 60 minutes. |
| `queuedTransfers` | whole number | Total of queued transfers (status `WAIT`). |
| `runningTransfers` | whole number | Total of transfers being sent (status `EXEC`). |
| `standbyTransfers` | whole number | Total of transfers in stand-by (status `HOLD`, waiting to be downloaded). |
| `bySchedulerStatus` | list of objects | Number of destinations for each scheduler status, sorted by status code. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

Each entry of `bySchedulerStatus`:

| Field | Type | Meaning |
|---|---|---|
| `status` | text | Scheduler status code, for example `IDLE` or `STOP`. |
| `destinations` | whole number | Number of destinations that have this status. |

## `ecpds_get_queue`

<!-- source: OperationalService.queue; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/queue`. The backlog of one destination. The owner must be allowed to open the destination page; an unknown destination gives `NOT_FOUND`.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `queued` | whole number | Number of transfers in status `WAIT`; `0` if none. |
| `oldestDueQueuedSeconds` | whole number | Age in seconds of the oldest queued transfer whose scheduled time has passed. `null` when no queued transfer is due (the list tool uses `-1` for this). |
| `statuses` | list of objects | One entry for each status that has at least one transfer and is not final (`INIT`, `SCHE`, `FETC`, `HOLD`, `WAIT`, `EXEC`, `RETR`, `STOP`, `FAIL`, `INTR`), sorted by code. Done transfers are in `doneLast24Hours`. |
| `doneLast24Hours` | object | Transfers that finished successfully, see below. |
| `note` | text | Says that the counts cover every transfer that is not final, whatever its age. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

Each entry of `statuses`:

| Field | Type | Meaning |
|---|---|---|
| `status` | text | Transfer status code. |
| `label` | text | The name the Monitor shows, for example `Queued` for `WAIT`. |
| `transfers` | whole number | Number of transfers in this status. |
| `bytes` | whole number | Total size in bytes of these transfers (a transfer of unknown size counts as 0). |
| `oldestScheduledAt` | date and time | Earliest scheduled time among them. `null` if none is set. |

The object `doneLast24Hours`:

| Field | Type | Meaning |
|---|---|---|
| `meaning` | text | Says that it counts Done transfers that were scheduled during the last 24 hours. |
| `transfers` | whole number | Their number. |
| `bytes` | whole number | Their total size in bytes. |
| `latestFinishedAt` | date and time | Latest finish time among them. `null` if there is none. |

## `ecpds_search_transfers`

<!-- source: OperationalService.transfers; OperationalService.transferItem; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/transfers`. A page of the transfers of one destination, newest first. The window applies to the product time (the date the Monitor shows), not to the delivery time. The owner must be allowed to open the destination page.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `from` | date and time | Start of the window (included). |
| `until` | date and time | End of the window (excluded). |
| `windowIs` | text | Reminds that the window is the product time of the transfer. |
| `transfers` | list of objects | The transfers of this page, see below. |
| `returned` | whole number | Number of entries in `transfers`. |
| `nextCursor` | text | Value to pass as `cursor` for the next page. Present only when `truncated` is `true`. |
| `truncated` | true or false | `true` when more transfers match after this page. |
| `commentsIncluded` | true or false | `true` when `comment` and `userStatus` are present, which needs the permission to read failures. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

Each entry of `transfers`:

| Field | Type | Meaning |
|---|---|---|
| `transferId` | whole number | Identifier of the transfer; pass it to `ecpds_get_transfer`. |
| `target` | text | Name of the file on the remote site (at most 256 characters). |
| `status` | text | Transfer status code, for example `DONE`. |
| `statusLabel` | text | The name the Monitor shows, for example `Done`. |
| `size` | whole number | Size of the file in bytes. `null` when not known. |
| `sent` | whole number | Bytes sent so far. |
| `productTime` | date and time | Product time, the date the Monitor shows. `null` if not set. |
| `scheduledAt` | date and time | Time the transfer is scheduled for. `null` if not set. |
| `startedAt` | date and time | Start of the last attempt. `null` if never started. |
| `finishedAt` | date and time | End of the transfer. `null` if not finished. |
| `starts` | whole number | Number of times the transfer was started. |
| `requeues` | whole number | Number of times it was put back in the queue. |
| `comment` | text | Last comment recorded (at most 200 characters, one line). Absent unless `commentsIncluded` is `true`; `null` if empty. |
| `userStatus` | text | Label set by an operator. Absent unless `commentsIncluded` is `true`; `null` if none. |

Notes: `limit` is 1 to 100; without `from` and `until` the window is the last 24 hours, and it is at most 7 days within the last 90 days. Sorted by product time then identifier, newest first. A time that is not set is `null`, which is not the same as a time of 0.

## `ecpds_get_transfer`

<!-- source: OperationalService.transfer; OperationalService.transferItem; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/transfers/{transferId}`. One transfer of a destination with its history. A transfer of another destination is reported as not found. The owner must be allowed to open the destination page.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `transfer` | object | The transfer, see below. |
| `history` | list of objects | The status changes, newest first, at most 50. |
| `historyTruncated` | true or false | `true` when there are more than 50 history entries. |
| `historyOrder` | text | The text `newest first`. |
| `commentsIncluded` | true or false | `true` when `comment`, `userStatus`, `host` and `server` are present, which needs the permission to read failures. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

The object `transfer` has the fields of an entry of `ecpds_search_transfers` (`transferId`, `target`, `status`, `statusLabel`, `size`, `sent`, `productTime`, `scheduledAt`, `startedAt`, `finishedAt`, `starts`, `requeues`, and `comment` and `userStatus` when `commentsIncluded` is `true`) and in addition:

| Field | Type | Meaning |
|---|---|---|
| `queuedAt` | date and time | Time the transfer was last queued. `null` if not set. |
| `lastFailureAt` | date and time | Time of its last recorded failure. `null` if it never failed. |
| `host` | text | Host used for the last attempt (at most 64 characters). Present only when `commentsIncluded` is `true`; `null` if no host. |

Each entry of `history`:

| Field | Type | Meaning |
|---|---|---|
| `at` | date and time | When the entry was recorded. |
| `status` | text | Transfer status code at that moment. |
| `statusLabel` | text | The name the Monitor shows. |
| `sent` | whole number | Bytes sent at that moment. |
| `error` | true or false | `true` when the entry records an error. |
| `host` | text | Host involved. Present only when `commentsIncluded` is `true`. |
| `server` | text | Transfer server (Data Mover) that ran the attempt. Present only when `commentsIncluded` is `true`; `null` if none recorded. |
| `comment` | text | Comment of the entry (at most 200 characters). Present only when `commentsIncluded` is `true`; `null` if empty. |

## `ecpds_get_destination_properties`

<!-- source: OperationalService.destinationProperties; OperationalService.observed; OperationalMasking.protect -->

REST route: `GET /api/operations/v1/destinations/{destination}/properties`. The settings of one destination, as the Monitor's Parameters page shows them. The owner must be allowed to open the destination page. Values are shown as stored in the database; any text is on one line and limited in length (longer text ends with `…`).

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `dataUser` | text | Data user that owns the destination. `null` if none. |
| `country` | text | Two-letter country code. `null` if none. |
| `enabled` | true or false | `true` when the destination is enabled. |
| `schedulerStatus` | text | Scheduler status code. |
| `userStatus` | text | Label set by an operator. `null` if none. |
| `comment` | text | Free comment of the destination (at most 1000 characters, may have several lines). `null` if empty. |
| `type` | whole number | Code of the destination type; the Monitor shows its label in the Type menu. |
| `settings` | object | The scheduling settings, see below. |
| `notifications` | object | The e-mail switches, see below. |
| `lastUpdate` | date and time | Last change of the destination. `null` if unknown. |
| `options` | object | The options of the destination: each key is an option name (for example `ectrans.example`) and each value is the option's value as text. A value hidden because it is secured or looks like a credential is `********`. Empty when no option is set. |
| `optionsNote` | text | Says that `********` marks hidden values. |
| `script` | text | The destination script as stored, with its lines. At most 20000 characters (a longer script ends with `… [truncated]`). `null` if there is none. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

The object `settings` (a value is `null` when the database holds none):

| Field | Type | Meaning |
|---|---|---|
| `onHostFailure` | whole number | What to do when a host fails: `0` use the next host and stay on it, `1` use the next host but return to the first one later. |
| `ifTargetExists` | whole number | What to do when the file already exists on the remote site: `0` overwrite, `1` resume. |
| `maxConnections` | whole number | Maximum number of simultaneous connections. |
| `retryCount` | whole number | Number of unsuccessful cycles through the host list allowed; -1 turns retries off. |
| `retryFrequency` | whole number | Delay before a retry, in milliseconds. |
| `maxStart` | whole number | Number of starts of one transfer after which it is requeued. |
| `startFrequency` | whole number | Delay before a requeued transfer starts again, in milliseconds. |
| `keepInSpool` | whole number | When the file is deleted from the Data Mover: `0` on expiration, `1` on success. |
| `resetFrequency` | whole number | Delay after which the destination can be restarted after sustained use of a backup host, in milliseconds. |
| `maxRequeue` | whole number | Number of requeues after which a transfer is marked failed. |
| `maxPending` | whole number | Maximum number of pending transfers. |
| `transferRate` | whole number | Transfer rate limit as stored; the unit is not stated in the response. |
| `maxInactivity` | whole number | Maximum inactivity, in milliseconds. |
| `maxFileSize` | whole number | Maximum size of a file in bytes; 0 or less means no limit. |
| `stopIfDirty` | true or false | The scheduler stops its running thread when the destination was updated after it started (the Monitor flag Restart on Update). |
| `forceProxy` | true or false | The Force Proxy flag of the destination, as stored. |
| `monitored` | true or false | The destination is shown in the Monitor display (the Show In Monitor flag). |
| `backup` | true or false | The Backup flag of the destination. |
| `groupByDate` | true or false | Files are grouped in directories named after the date. |
| `acquisition` | true or false | The destination acquires data. |
| `dateFormat` | text | Date pattern used when `groupByDate` is on. |
| `filter` | text | Name of the filter. |
| `transferGroup` | text | Name of the transfer group. |
| `sourceHostId` | whole number | Identifier of the host used to recover missing files (the host for sources). |
| `meaning` | text | Says that codes are shown as stored. |

The object `notifications`: `onUpdate`, `onStart`, `onEnd` and `onError`, each `true or false`: an e-mail is sent when the destination is updated, when a transfer starts, when it ends, or when it fails. A value is `null` when the database holds none.

## `ecpds_get_host_properties`

<!-- source: OperationalService.hostProperties; OperationalService.addHostProperties; OperationalService.observed; OperationalMasking.protect -->

REST route: `GET /api/operations/v1/destinations/{destination}/host-properties`. The hosts of one destination: the delivery hosts in priority order and the source host used for acquisition. The owner must be allowed to open the destination page. Details are given only for hosts whose own page the owner may open. Passwords are never shown.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `hosts` | list of objects | The hosts, at most 50, delivery hosts first, then the source host. |
| `note` | text | Explains `role`, hidden values and `propertiesReadable`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

Each entry of `hosts`:

| Field | Type | Meaning |
|---|---|---|
| `role` | text | `delivery` for a host the destination sends to, `source` for the host acquisition fetches from. |
| `priority` | whole number | Order of use among delivery hosts (lowest first). `null` for the source host. |
| `hostId` | whole number | Identifier of the host. |
| `name` | text | Name (nickname) of the host. |
| `type` | text | Transfer module of the host. |
| `enabled` | true or false | `true` when the host is enabled. |
| `propertiesReadable` | true or false | `true` when the owner may open the host page. When `false` the fields below are absent. |
| `address` | text | Network address or name of the remote server. |
| `login` | text | Login used on the remote server. |
| `directory` | text | Remote directory (may have several lines). |
| `maxConnections` | whole number | Maximum number of simultaneous connections. |
| `retryCount` | whole number | Consecutive failures allowed before the next host is used. |
| `retryFrequency` | whole number | Delay before a retry as stored; the unit is not stated in the response. |
| `connectionCheck` | object | `enabled` (true or false), `frequency` (whole number, delay between two checks as stored) and `fileName` (text, name of the test file, empty text if none). |
| `notifications` | object | `onceOnly` (notify once for consecutive errors), `onError` and `onSuccess`, each true or false. |
| `acquisitionFrequencySeconds` | number | Delay in seconds between two listings of the remote site, for acquisition. `null` if not set. |
| `filter` | text | Name of the filter. |
| `transferGroup` | text | Name of the transfer group. |
| `network` | text | Name of the network. |
| `comment` | text | Free comment (at most 1000 characters). |
| `options` | object | The options of the host, same form as `options` of `ecpds_get_destination_properties`. |
| `script` | text | The host script as stored (at most 20000 characters). |

Notes: the fields from `address` on are `null` when the database holds none. A value of `connectionCheck` or `notifications` is `null` when unset.

## `ecpds_get_destination_status`

<!-- source: Tools.statusData; ECpdsBase.getOperationalDestination -->

REST route: `GET /api/operations/v1/destinations/{destination}`. The current state of one destination. The owner must be allowed to open the destination page; an unknown destination gives `NOT_FOUND`.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `active` | true or false | `true` when the destination is enabled. |
| `schedulerStatus` | text | Scheduler status code, for example `IDLE`, `WAIT`, `EXEC` or `STOP`. |
| `observedAt` | date and time | When the status was read. |
| `build` | text | Software version of the server. |

## `ecpds_get_recent_failures`

<!-- source: Tools.failureData; OperationalService.recentFailures; ECpdsBase.getOperationalRows -->

REST route: `GET /api/operations/v1/destinations/{destination}/failures`. A page of the transfers of one destination that recorded a problem in the window. The owner must be allowed to open the destination page and its unsuccessful-transfers page.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `from` | date and time | Start of the window (included). Without `from` it is 24 hours before `until`. |
| `until` | date and time | End of the window (excluded). Without `until` it is now. |
| `observedAt` | date and time | When the answer was produced. |
| `problems` | list of objects | The transfers of this page, see below. |
| `nextCursor` | text | Value to pass as `cursor` (with the same `from` and `until`) for the next page. Absent when there is none. |
| `truncated` | true or false | `true` when more transfers exist after this page. |
| `coverage` | text | Says that each transfer appears once, with its latest recorded problem, and that this is not a complete history of attempts. |
| `build` | text | Software version of the server. |

Each entry of `problems`:

| Field | Type | Meaning |
|---|---|---|
| `transferId` | whole number | Identifier of the transfer; pass it to `ecpds_get_transfer`. |
| `lastProblemAt` | date and time | Time of the latest problem recorded for the transfer. |
| `currentStatus` | text | Status code of the transfer now, which can differ from the problem (a transfer may have recovered). |

Notes: `limit` is 1 to 100 (default 20). The window is at most 24 hours, within the last 7 days. Sorted by `lastProblemAt`, newest first, then by `transferId`. Deleted transfers are left out.

## `ecpds_diagnose_destination`

<!-- source: Tools.diagnosisData; Tools.statusData; Tools.failureData; OperationalService.recentFailures -->

No REST route: available as an MCP tool only. The status of a destination and the first page of its recorded problems, together with simple checks. It states observations, never a cause. The owner must be allowed to open the destination page and its unsuccessful-transfers page.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `status` | object | The result of `ecpds_get_destination_status`. |
| `failures` | object | The result of `ecpds_get_recent_failures` for the same destination, window and `limit`; only the first page is read, so use its `nextCursor` with `ecpds_get_recent_failures` for more. |
| `documentation` | list of text | Paths of documentation pages worth reading: always `docs/monitor-ui/data-transfers.md` and `docs/architecture/data-transfer-lifecycle.md`, plus `docs/monitor-ui/destinations.md` when the destination is disabled and `docs/monitor-ui/hosts.md` when the page holds problems. |
| `checks` | list of text | Two codes: `DESTINATION_ACTIVE` or `DESTINATION_INACTIVE`, then `NO_RECORDED_PROBLEMS_IN_PAGE` or `RECORDED_PROBLEMS_IN_PAGE`. |
| `next` | list of text | Two sentences saying which tools to call next. |
| `limitations` | list of text | Three sentences: status and failures are separate reads, not one snapshot; the failures page is bounded and may be truncated; recorded problems are not a complete history and do not establish a cause or health. |

Notes: `status` and `failures` each carry their own `observedAt` and `build`. The window and `limit` follow the rules of `ecpds_get_recent_failures` (default: last 24 hours, 20 entries).

## `ecpds_get_hosts`

<!-- source: OperationalService.hosts; OperationalService.observed -->

REST route: `GET /api/operations/v1/destinations/{destination}/hosts`. The delivery hosts of one destination in priority order, with their recent errors. Addresses, logins and options are in `ecpds_get_host_properties`. The owner must be allowed to open the destination page and its unsuccessful-transfers page.

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `hosts` | list of objects | The hosts, at most 50, see below. |
| `note` | text | Explains that errors are history entries flagged as errors and that `lastError` looks back seven days. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | Software version of the server. |

Each entry of `hosts`:

| Field | Type | Meaning |
|---|---|---|
| `priority` | whole number | Order of use (lowest first). |
| `hostId` | whole number | Identifier of the host. |
| `name` | text | Name (nickname) of the host. |
| `type` | text | Transfer module of the host. |
| `enabled` | true or false | `true` when the host is enabled. |
| `connectionCheck` | object | `lastCheckAt` (date and time of the last connection check, `null` if none) and `reachable` (true or false: the host is marked valid by the checks, `null` if no state is recorded). |
| `last24Hours` | object | `historyEntries` (whole number of history entries of the last 24 hours for this destination and host), `errors` (whole number of them flagged as errors) and `lastErrorAt` (date and time of the latest of those errors, `null` if none). |
| `lastError` | text | Comment of the latest error entry of the last 7 days (at most 200 characters). `null` if there is none. |
