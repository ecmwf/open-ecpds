# System and hosts

The topology, the live figures, the hosts, the Data Movers and the transfer groups. The conventions shared by every result (dates, sizes, paging, `null`) are on the [overview page](index.md#conventions).

## `ecpds_get_system_topology`

<!-- source: OperationalService.topology; OperationalService.topologyValue; OperationalService.observed; ManagementImpl.getSystemTopology; ManagementImpl.parseDatabaseNodes; ManagementImpl.addPhysicalLocation; PhysicalLocationService.metadata; MoverServer.getNetworkPluginInfos; MonitorServer.getNetworkPluginInfos -->

REST route: `GET /api/operations/v1/topology`. The components that make up the system, read live by the Master: the Master itself, the Monitors connected to it, the database nodes and the Data Movers (the servers that receive, store and send the data files). It is not filtered: a user who may open the System Topology page sees everything.

| Field | Type | Meaning |
|---|---|---|
| `master` | object | The Master, see below. |
| `monitors` | list of objects | The Monitors currently connected to the Master. Empty if none. |
| `database` | object | The database, see below. |
| `movers` | list of objects | The Data Movers, at most 300. |
| `moversTotal` | whole number | The number of Data Movers known, including those beyond the 300 returned. |
| `observedAt` | date and time | When the answer was produced. |
| `note` | text | A short explanation of the answer. |
| `build` | text | The software version of the Master. |

The object `master`:

| Field | Type | Meaning |
|---|---|---|
| `host` | text | Name of the machine the Master runs on. |
| `plugins` | list of objects | The network services of the Master, see "Each entry of `plugins`". |
| `physicalLocation` | object | Where the machine is, see "The object `physicalLocation`". Absent when physical locations are not configured for this component. |

Each entry of `monitors`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the Monitor. |
| `host` | text | Machine the Monitor runs on. |
| `rmiConnected` | true or false | Whether the Monitor is connected to the Master now. |
| `plugins` | list of objects | Its network services. Absent when the Monitor is not connected or the query failed; an empty list when it did not answer within a few seconds. |
| `physicalLocation` | object | As for the Master. Absent when not configured. |

The object `database`:

| Field | Type | Meaning |
|---|---|---|
| `host` | text | Host of the first database node, or `database` when no address is configured. |
| `port` | whole number | Port of the first node. `null` when it is not given. |
| `physicalLocation` | object | Location of the first node. Absent when not configured. |
| `nodes` | list of objects | All database nodes: `host` (text), `port` (whole number or `null`) and, when configured, `physicalLocation`. |
| `up` | true or false | Always `true`: the Master could answer, so the database is reachable. |

Each entry of `movers`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the Data Mover. |
| `host` | text | Machine it runs on. |
| `port` | whole number | Port the Data Mover listens on. |
| `transferGroup` | text | Name of its transfer group. |
| `active` | true or false | Whether it is enabled in the configuration. |
| `up` | true or false | Its availability: the latest per-minute availability snapshot of the Master, or the enabled setting when there is no snapshot yet. |
| `rmiConnected` | true or false | Whether the Data Mover is connected to the Master now. |
| `plugins` | list of objects | Its network services. Absent when it is not connected or the query failed; empty when it did not answer in time. |
| `physicalLocation` | object | As for the Master. Absent when not configured. |

Each entry of `plugins`:

| Field | Type | Meaning |
|---|---|---|
| `ref` | text | Identifier of the service in the configuration. |
| `name` | text | Name of the service. |
| `status` | text | State of the service, for example `ON`. |
| `port` | whole number | The listening port when the service has exactly one. `null` otherwise. |
| `ports` | list of numbers | All listening ports. Empty unless the status is `ON`. |

The object `physicalLocation`:

| Field | Type | Meaning |
|---|---|---|
| `machineId` | text | The machine the component is mapped to. |
| `source` | text | Where the location comes from (`SNMP sysLocation`, the location the machine reports itself). |
| `status` | text | Result of the last collection: `SUCCESS`, `NOT_CONFIGURED`, `UNSUPPORTED`, `TIMEOUT`, `ERROR`, `PERSISTENCE_ERROR` or `PENDING`. |
| `statusLabel` | text | The same state in words, for example `Verified` or `Awaiting collection`. |
| `stale` | true or false | `true` when the value is old or the last collection did not succeed. |
| `value` | text | The location text. Absent when none was collected. |
| `lastSuccess` | date and time | Last successful collection. Absent if there was none. |
| `lastAttempt` | date and time | Last attempt. Absent before the first attempt. |

Notes: all texts are cut to 256 characters, an object keeps at most 40 keys (sorted by name), a list at most 100 entries and nesting is limited to 5 levels; this only matters for unusually large values. A component that is `rmiConnected: false` is not connected to the Master now.

## `ecpds_get_live_kpis`

<!-- source: OperationalService.liveKpis; OperationalService.observed; OperationalService.nonNegative; OperationalService.fields; DataBaseImpl.liveKpis; MasterServer.getActualTrafficTotals; ManagementImpl.getDataPortalActivity -->

REST route: `GET /api/operations/v1/live-kpis`. The figures of the Live Earth page: data transferred in the last 24 hours, Data Portal activity, storage of the Data Movers and transfers in progress. Everything is read from the Master's memory. It is not filtered per destination: a user who may open the Live Earth page sees the totals.

| Field | Type | Meaning |
|---|---|---|
| `bytesLast24Hours` | object | The bytes actually transferred in the rolling last 24 hours. |
| `dataPortal` | object | What users do on the Data Portal now. |
| `storage` | object | The storage of the Data Movers. |
| `activeTransfers` | object | The transfers in progress, or `null` when no Live Earth page is open (this does not mean that nothing is transferring). |
| `note` | text | A short explanation of the figures. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the Master. |

The object `bytesLast24Hours`:

| Field | Type | Meaning |
|---|---|---|
| `total` | whole number | Bytes transferred, all host types together. A retried transfer is not counted twice. |
| `byHostType` | object | A map from host type (for example `Dissemination`, `Acquisition`, `Replication`, `Source`, `Backup`, `Proxy`) to the bytes transferred. At most 16 types. |

The object `dataPortal`:

| Field | Type | Meaning |
|---|---|---|
| `openSessions` | whole number | Number of open Data Portal connections. |
| `uploadBytesPerSecond` | whole number | Bytes per second sent by users, averaged over a few seconds. |
| `downloadBytesPerSecond` | whole number | Bytes per second received by users, averaged over a few seconds. |

The three fields are 0 when the Master has no figure.

The object `storage`:

| Field | Type | Meaning |
|---|---|---|
| `usedBytes` | whole number | Bytes used, over all storage volumes of the Data Movers that reported. |
| `capacityBytes` | whole number | Total capacity in bytes. |
| `percentUsed` | number | `usedBytes` over `capacityBytes`, in percent, rounded to one decimal. `null` when the capacity is 0. |
| `dataMoversReporting` | whole number | Number of Data Movers that gave a report. |

The object `activeTransfers` (when not `null`):

| Field | Type | Meaning |
|---|---|---|
| `total` | whole number | Number of transfers in progress. |
| `bitsPerSecond` | whole number | Sum of their current rates, in bits per second. |
| `byHostType` | object | A map from host type (or `Unknown`) to an object with `count` (whole number, transfers in progress) and `bitsPerSecond` (whole number). At most 16 types. |

Notes: negative values are shown as 0. `activeTransfers` is `null` unless a Live Earth page is open or the Master option `liveTransferMonitoringForceEnabled` is on; calling this tool never switches the sampling on. When the Master has no figures at all the call fails with the error `UNAVAILABLE`.

## `ecpds_list_hosts`

<!-- source: OperationalService.hostList; OperationalService.openHosts; OperationalService.hostFacts; OperationalService.errorsOf; OperationalService.observed; OperationalService.fields; OperationalService.text; OperationalService.block; OperationalService.count; OperationalService.flag; OperationalService.instant -->

REST route: `GET /api/operations/v1/hosts`. The hosts (the remote systems that data is delivered to or acquired from) that the user may open in the Monitor, sorted by name. A host the user may not open is not listed and is not counted.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The hosts of this page, see below. |
| `offset` | whole number | Number of hosts skipped. |
| `limit` | whole number | Page size used (1 to 500, default 50). |
| `hasMore` | true or false | `true` when another page follows: ask again with a larger `offset`. |
| `note` | text | A short explanation of the answer. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the Master. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `hostId` | text | Identifier of the host (digits, given as text). Use it as `host` in the other host tools. |
| `name` | text | Name of the host. |
| `type` | text | `Dissemination`, `Acquisition`, `Replication`, `Source`, `Backup` or `Proxy`. |
| `enabled` | true or false | Whether the host is enabled. |
| `address` | text | Host name or IP address. |
| `network` | text | Name of its network. `null` if none. |
| `transferMethod` | text | Name of its transfer method. `null` if none. |
| `cloud` | text | Cloud provider. `null` when unknown. |
| `comment` | text | Comment, up to 200 characters. `null` if empty. |
| `destinations` | whole number | Number of destinations the host is allocated to. |
| `latitude` | number | Latitude of the host on the map. `null` when its place is unknown. |
| `longitude` | number | Longitude. `null` when unknown. |
| `place` | text | Name of its place. `null` when unknown. |
| `last24Hours` | object | History entries of the host over all destinations in the last 24 hours. `null` if they could not be counted in time. |

The object `last24Hours`:

| Field | Type | Meaning |
|---|---|---|
| `historyEntries` | whole number | Number of history entries. 0 when none. |
| `errors` | whole number | How many of them are errors. |
| `lastErrorAt` | date and time | Time of the last error. `null` when there was none. |

Notes: `hasLocation=true` keeps only hosts with a known place, `hasLocation=false` the others; `withErrors=true` keeps only hosts with errors in the last 24 hours, the worst first (it fails with `UNAVAILABLE` when the counts could not be made). At most 5000 hosts are examined for one list. The list of hosts a user may open is kept for 30 seconds, and places and error counts for one minute.

## `ecpds_get_host_destinations`

<!-- source: OperationalService.hostDestinations; OperationalService.observed; OperationalService.text; OperationalService.flag -->

REST route: `GET /api/operations/v1/hosts/{id}/destinations`. The destinations that use one host, as delivery host or as acquisition source. It is refused if the user may not open the host. Only the destinations the user may read are listed; the others are neither shown nor counted.

| Field | Type | Meaning |
|---|---|---|
| `hostId` | whole number | The host asked for. |
| `destinations` | list of objects | The destinations, sorted by name, see below. |
| `returned` | whole number | Number of entries in `destinations`. |
| `truncated` | true or false | `true` when more than 200 destinations were readable and only the first 200 are returned. |
| `note` | text | A short explanation of the answer. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the Master. |

Each entry of `destinations`:

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | Name of the destination. |
| `role` | text | `delivery` (the destination sends to this host) or `source` (acquisition fetches from this host). A destination can appear twice, once for each role. |
| `priority` | whole number | Priority of the host for this destination (1 is tried first). `null` for the role `source`. |
| `enabled` | true or false | Whether the destination is enabled. |
| `schedulerStatus` | text | The scheduler state code of the destination, for example `WAIT` or `STOP`. |
| `userStatus` | text | The label an operator set on the destination. `null` if none. |

Notes: the list is kept for 30 seconds per user and host, so a change of rights shows within 30 seconds.

## `ecpds_get_option_help`

<!-- source: OperationalService.optionHelp; OperationalService.observed; OperationalService.block -->

REST route: `GET /api/operations/v1/option-help/{option}`. The help text of one option of a destination or a host, the same text the Monitor's editors show. It is documentation, the same for every user, and holds no data about any destination or host. An unknown option gives the error `NOT_FOUND`.

| Field | Type | Meaning |
|---|---|---|
| `option` | text | The option name asked for, for example `acquisition.fileage`. |
| `help` | text | What the option does, the values it accepts and an example, up to 4000 characters. |
| `group` | text | The part of the name before the first dot (for example `acquisition`). `null` when the name has no dot. |
| `groupNote` | text | A description of the group, up to 600 characters. `null` when there is none. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the Master. |

## `ecpds_get_host_settings`

<!-- source: OperationalService.hostSettings; OperationalService.addHostProperties; OperationalService.observed; OperationalService.text; OperationalService.block; OperationalService.source; OperationalService.flag; OperationalService.count; OperationalService.seconds; OperationalMasking.protect; OperationalMasking.options; OperationalMasking.script -->

REST route: `GET /api/operations/v1/hosts/{id}`. The settings of one host, as the Monitor's host page shows them. It is refused (`FORBIDDEN`) when the user may not open the host and `NOT_FOUND` when the host does not exist. Passwords are never returned, and option values that are secured or look like a credential are replaced by `********`.

| Field | Type | Meaning |
|---|---|---|
| `hostId` | whole number | Identifier of the host. |
| `name` | text | Name of the host. |
| `type` | text | `Dissemination`, `Acquisition`, `Replication`, `Source`, `Backup` or `Proxy`. |
| `enabled` | true or false | Whether the host is enabled. |
| `propertiesReadable` | true or false | Always `true` here. |
| `address` | text | Host name or IP address. |
| `login` | text | User name used to connect. `null` if none. |
| `directory` | text | Remote directory, up to 2000 characters, may span lines. `null` if empty. |
| `maxConnections` | whole number | Maximum number of simultaneous connections. |
| `retryCount` | whole number | Number of retries after a failure. |
| `retryFrequency` | whole number | Delay between retries, as stored; the unit is not stated in the response. |
| `connectionCheck` | object | The periodic connection check. |
| `notifications` | object | When the host sends e-mail. |
| `acquisitionFrequencySeconds` | number | How often acquisition looks for files, in seconds. `null` if not set. |
| `filter` | text | Name of the filter. `null` if none. |
| `transferGroup` | text | Name of the transfer group. `null` if none. |
| `network` | text | Name of the network. `null` if none. |
| `comment` | text | Comment, up to 1000 characters. `null` if empty. |
| `options` | object | The host's options: a map from option name (for example `ftp.passive`) to its value as text, sorted by name. Hidden values show as `********`. Empty when the host has no options. |
| `script` | text | The host's script as stored, up to 20000 characters (then ends with `… [truncated]`). `null` if none. |
| `transferMethod` | text | Name of its transfer method. `null` if none. |
| `destinations` | whole number | Number of destinations the host is allocated to. |
| `note` | text | A short explanation of the answer. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the Master. |

The object `connectionCheck`:

| Field | Type | Meaning |
|---|---|---|
| `enabled` | true or false | Whether the check is on. |
| `frequency` | whole number | Delay between checks, as stored; the unit is not stated in the response. |
| `fileName` | text | Name of the file used for the check. Empty text when none. |

The object `notifications`:

| Field | Type | Meaning |
|---|---|---|
| `onceOnly` | true or false | Whether an error is notified only once until it is solved. |
| `onError` | true or false | Whether an e-mail is sent on an error. |
| `onSuccess` | true or false | Whether an e-mail is sent on success. |

Notes: a field that is unset in the database is `null` rather than 0 or `false`.

## `ecpds_list_data_movers`

<!-- source: OperationalService.movers; OperationalService.page; OperationalService.fields; OperationalService.text; OperationalService.flag; OperationalService.count; OperationalService.instant -->

REST route: `GET /api/operations/v1/movers`. The Data Movers (the servers that receive, store and send the data files), sorted by transfer group then name. Not filtered per user: a user who may open the Data Movers page sees all.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The Data Movers of this page, see below. |
| `offset` | whole number | Number of entries skipped. |
| `limit` | whole number | Page size used (1 to 100, default 50). |
| `hasMore` | true or false | `true` when another page follows: ask again with a larger `offset`. |
| `note` | text | A short explanation of the answer. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the Data Mover. |
| `group` | text | Its transfer group. |
| `host` | text | Machine it runs on. |
| `port` | whole number | Port it listens on. |
| `enabled` | true or false | Whether it is enabled in the configuration. |
| `replicate` | true or false | Whether it takes part in replication. |
| `check` | true or false | Whether the Master checks it. |
| `maxTransfers` | whole number | Maximum number of simultaneous transfers. |
| `lastUpdateAt` | date and time | When its record was last updated. `null` if never. |
| `available` | true or false | Whether it was connected to the Master in the latest availability snapshot (one per minute). `null` when there is no snapshot. |
| `availabilityAt` | date and time | The minute of that snapshot. `null` when there is none. |
| `availabilityLast24HoursPercent` | number | Share of the last 24 hours it was available, in percent, one decimal. `null` when there is no snapshot in that period. |

Notes: a Data Mover that is `enabled` but not `available` cannot receive transfers.

## `ecpds_list_transfer_groups`

<!-- source: OperationalService.transferGroups; OperationalService.volumesOf; OperationalService.page; OperationalService.fields; OperationalService.text; OperationalService.block; OperationalService.flag; OperationalService.count; TransferServerProvider.getVolumeSnapshot -->

REST route: `GET /api/operations/v1/transfer-groups`. The transfer groups (sets of Data Movers that share the storage of the data files), sorted by name. The storage volumes are shown only to a user who may also open the disk usage page (`/do/datafile/diskusage`) and when `disk` is not `false`.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The groups of this page, see below. |
| `offset` | whole number | Number of entries skipped. |
| `limit` | whole number | Page size used (1 to 100, default 50). |
| `hasMore` | true or false | `true` when another page follows: ask again with a larger `offset`. |
| `note` | text | A short explanation of the answer. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | Name of the group. |
| `comment` | text | Comment, up to 200 characters. `null` if empty. |
| `enabled` | true or false | Whether the group is enabled. |
| `replicate` | true or false | Role: the group replicates files between its Data Movers. |
| `filter` | true or false | Role: the group filters files. |
| `backup` | true or false | Role: the group keeps backups. |
| `volumeCount` | whole number | Over how many storage volumes the data of the group is spread (1 or more), as set on the Transfer Groups page. |
| `minFilteringCount` | whole number | Number of Data Movers a file needs for the filter role. |
| `minReplicationCount` | whole number | Number of Data Movers a file needs for the replicate role. |
| `cluster` | text | Name of its cluster. `null` if none. |
| `clusterWeight` | whole number | Weight of the group in its cluster. |
| `movers` | whole number | Number of Data Movers in the group. |
| `moversEnabled` | whole number | How many of them are enabled. |
| `moverNames` | list of text | Names of the Data Movers (the list is cut after about 1000 characters of names). Empty if none. |
| `volumes` | list of objects | The storage volumes, see below. Absent when `disk=false` or the user may not open the disk usage page. `null` when the Master has no value for the group. |

Each entry of `volumes`:

| Field | Type | Meaning |
|---|---|---|
| `volume` | whole number | Number of the volume, counted from 0. |
| `usedBytes` | whole number | Bytes used, as last seen by the Master. |
| `totalBytes` | whole number | Capacity in bytes. |
| `percentUsed` | number | Used share in percent, one decimal. `null` when the capacity is 0. |

Notes: numbers that are unset in the database are `null`.
