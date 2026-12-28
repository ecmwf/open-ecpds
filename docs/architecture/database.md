# Database

OpenECPDS uses a relational database to persist its operational records, configuration,
access control and monitoring history. This page is a logical catalog of the tables in
the base schema. It describes their purpose without listing columns or prescribing
database maintenance procedures. [Automatic cleanup](#automatic-cleanup) states how long
the operational records are kept.

The database image and the embedded standalone database use **MariaDB 11.4**.
The standalone installs signed upstream 11.4 packages and verifies the server version.

The catalog reflects the schema defined in
[`docker/ecpds/database/ecpds.sql`](https://github.com/ecmwf/open-ecpds/blob/master/docker/ecpds/database/ecpds.sql).
Deployments with site-specific changes may have additional or different tables.
The standalone image build copies this schema into its build context.

The database image initializes new installations from `ecpds.sql`. The schema
includes the operational event, storage lifecycle and credential rotation tables.

## Transfers, files and products

| Table | Purpose |
|---|---|
| `DATA_FILE` | Registered data files, including their source, arrival details, size and file-level metadata. |
| `DATA_TRANSFER` | Transfer requests and their current scheduling, delivery, retry and expiry state. |
| `TRANSFER_HISTORY` | Timestamped transfer status and event history, including host, the transfer server that ran the attempt, comments and errors. |
| `INCOMING_HISTORY` | History of incoming-user and Data Portal file operations. |
| `TRANSFER_TRACE` | What the transfer module reported about a delivery attempt: protocol steps, timing and how the attempt ended. See [Data Transfers](../monitor-ui/data-transfers.md). |
| `TRANSFER_STATISTICS` | Per-connection network statistics captured during a transfer. |
| `WEATHER_SENDING` | Network Weather sending outcomes, including failures without socket measurements. |
| `WEATHER_CONNECTION` | Connection records associated with Network Weather measurements. |
| `MONITORING_VALUE` | Timing values used to monitor expected, earliest, latest and predicted product arrival. |
| `PRODUCT_STATUS` | Current status and timing information for monitored products and cycles. |
| `PUBLICATION` | Scheduled publication or notification work associated with a transfer. |
| `MQTT_ACTIVITY` | MQTT publication outcomes and per-Mover broker results for the Activity dashboard. |
| `METADATA_ATTRIBUTE` | Names of metadata attributes that can be attached to data files. |
| `METADATA_VALUE` | Metadata attribute values associated with individual data files. |
| `PRODUCT_METADATA` | Product descriptions and tips, optionally scoped by product type. |

## Acquired GRIB index generations

These tables support optional [immutable GRIB/index pairs](../use-cases/data-portal.md#acquired-grib-index-generations).

Acquisition SHA-256 is stored as an explicitly tagged content checksum in
`DATA_FILE.DAF_CHECKSUM`, which also accommodates original and filtered-content
checksums. A checksum value without an algorithm tag is read as Adler-32.
Snapshot eligibility requires an explicit SHA-256 checksum; an untagged value
is not treated as SHA-256 based on its length.

| Table | Purpose |
|---|---|
| `GRIB_DESTINATION` | Destination index-namespace admission state and an ownership identity that changes when a destination is recreated. |
| `GRIB_SNAPSHOT_JOB` | Durable, retryable index work for acquired file instances. |
| `GRIB_SNAPSHOT` | Generation identity, source and definition digests, Mover artifact location, original path, sizes, frozen expiry and publication state. Source and index bytes remain on Mover storage. |
| `GRIB_SNAPSHOT_HEAD` | Published generation selection for an acquired transfer and file instance. |

Installation-owned triggers coordinate destination activation with transfer
registration and reject reserved `.index` targets using the database collation.
Transfer guards consult admission state only for reserved-name inserts or
destination/target changes into that namespace, not ordinary progress updates.
Printable ASCII targets outside that namespace bypass the GRIB admission
queries; other character sets retain database-collation checks.
The opt-in is `scheduler.gribIndex` in destination Options. Java interprets
the option and synchronizes the durable admission state in the destination
write transaction; SQL does not parse the Options text.
Application runtime reads and updates this schema through named requests; it
does not create or repair the tables or triggers.
Index maintenance runs on a 30-second cadence. Discovery advances through
primary-key pages of at most 512 transfers, and cleanup through at most 128
job candidates per pass. Discovery and claiming check for enabled destinations
before examining transfer candidates. Completed jobs do not trigger repeated
catalogue scans; cleanup still progresses while indexing is disabled.

## Notification history and delivery

These tables support optional [notification history and replay](../notifications/history.md)
and durable MQTT CloudEvents delivery.

| Table | Purpose |
|---|---|
| `NOTIFICATION_HISTORY` | Captured file-availability events, including their destination, sequence, event identity and CloudEvents payload, for history and replay. |
| `NOTIFICATION_HISTORY_STATE` | Shared history sequence allocation, payload-byte accounting and timestamp state. |
| `NOTIFICATION_HISTORY_STREAM` | Per-destination sequence counters and removed-history boundaries used for replay gap detection. |
| `NOTIFICATION_CHECKPOINT` | Named consumer replay positions and acknowledgement timestamps per Data Portal user and destination. |
| `ACQUISITION_CHECKPOINT` | Replay positions and last inventory times for acquisition Hosts that replicate destinations via Aviso. |
| `NOTIFICATION_OUTBOX` | MQTT topics and CloudEvents payloads awaiting delivery to Data Mover brokers. |
| `NOTIFICATION_OUTBOX_STATE` | Shared pending-delivery payload-byte accounting and concurrency state for outbox capacity enforcement. |
| `NOTIFICATION_OUTBOX_TARGET` | Per-Mover pending deliveries, retry schedules, attempt counts and delivery-claim leases. |

## Destinations, hosts and transfer configuration

| Table | Purpose |
|---|---|
| `DESTINATION` | Destination definitions and their delivery or acquisition settings. |
| `ALIAS` | Alternate destination names and their relationships to destinations. |
| `ASSOCIATION` | Associations between destinations and hosts, including priority. |
| `DESTINATION_META_FIELD` | Definitions for the configurable metadata fields shown on destinations. |
| `DESTINATION_META_FIELD_TYPE` | Destination types for which a metadata field is available. |
| `DESTINATION_META_VALUE` | Values of metadata fields for individual destinations. |
| `HOST` | Host definitions, including connection, protocol, role and operational settings. |
| `HOS_ECU` | Associations between hosts and ECPDS users. |
| `DES_ECU` | Associations between destinations and ECPDS users. |
| `HOST_LOCATION` | Host IP and geographic location information. |
| `HOST_OUTPUT` | The latest captured output and timestamp from host acquisition activity. |
| `HOST_STATS` | Host connection, transfer and check statistics. |
| `TRANSFER_GROUP` | Groups of hosts and destinations with shared transfer and replication settings. |
| `TRANSFER_METHOD` | Named transfer methods and their protocol-specific configuration. |
| `ECTRANS_MODULE` | Transfer modules available to the system. |
| `TRANSFER_SERVER` | Transfer server or Data Mover registrations and their group assignments. |
| `SCHEDULER_VALUE` | Scheduler-maintained host counters and runtime state. |
| `COUNTRY` | Country codes and display names used by destination and host records. |

## Host credential rotation

| Table | Purpose |
|---|---|
| `HOST_PASSWORD_ROTATION` | Pending credential references, staging state and probe results per Host. |
| `HOST_PASSWORD_SECRET` | Rotation secrets and destruction markers when database secret storage is selected; passwords follow the ordinary Host storage policy. |
| `HOST_PASSWORD_PROBE_ATTEMPT` | Credential probe attempt timestamps used to enforce per-Host rate limits. |
| `HOST_PASSWORD_ACTIVATION` | Credential activation history, including the operator, endpoint and first confirmed delivery. |
| `HOST_PASSWORD_ACTIVE` | Active and previous vault credential references per Host. |
| `HOST_PASSWORD_APPROVAL` | Immutable endpoint approval revisions recorded by the self-service approval of a Host endpoint (enabled by default, `[HostPasswordRotation] selfServiceApprovalEnabled`). |
| `HOST_PASSWORD_APPROVAL_CURRENT` | Current self-service approval revision per Host; mutation requires `selfServiceApprovalEnabled` (the default) and a currently authorized Monitor session. |
| `HOST_PASSWORD_APPROVAL_PROBE` | Revision bound to a passed pending-credential probe, consumed during activation. |
| `HOST_PASSWORD_ROTATION_GRANT` | Credential rotation permissions granted to Monitor users for specific destinations. |
| `HOST_PASSWORD_GRANT_LOCK` | Serialization and capability marker for destination visibility and rotation grants. |
| `HOST_PASSWORD_DELIVERY` | Vault-backed transfer dispatches, their assigned Movers and delivery outcomes. |
| `HOST_PASSWORD_RETIREMENT` | Destruction status of superseded vault credential versions and references to their replacements. |

## Users, access and API clients

| Table | Purpose |
|---|---|
| `WEB_USER` | Accounts used to sign in to the Monitoring Interface. |
| `PERSONAL_TOKEN` | One-way digests and owner-bound metadata for expiring, revocable personal access tokens: tokens made on the access tokens page, tokens of paired mobile applications and short-lived assistant sessions. Full bearer values are not stored. Pairing requests are not stored in the database. |
| `CATEGORY` | Access-control categories used to group permissions. |
| `WEU_CAT` | Assignments of access-control categories to Monitoring Interface users. |
| `URL` | Protected Monitoring Interface URL resources. |
| `CAT_URL` | Assignments of URL resources to access-control categories. |
| `ECUSER` | ECPDS service and operational user accounts. |
| `INCOMING_USER` | Accounts used for incoming access and Data Portal services. |
| `INCOMING_ASSOCIATION` | Assignments of incoming users to destinations. |
| `INCOMING_PERMISSION` | File-operation permissions assigned to incoming users. |
| `INCOMING_POLICY` | Reusable incoming-access policies. |
| `POLICY_ASSOCIATION` | Assignments of incoming policies to destinations. |
| `POLICY_USER` | Assignments of incoming policies to users. |
| `OPERATION` | File operations that can be granted to incoming users. |
| `PORTAL_SUBSCRIBER` | Email subscriptions associated with incoming-user accounts. |
| `API_CLIENT` | API client identities and credential hashes. |
| `API_PERMISSION` | Service access patterns granted to API clients. |
| `API_EVENT` | API client usage and request outcomes. |

## Monitoring, administration and audit

| Table | Purpose |
|---|---|
| `ACTIVITY` | User activity context associated with recorded events. |
| `EVENT` | Operational actions, comments and errors associated with user activity. |
| `CHANGE_LOG` | Before-and-after records for changes to managed objects. |
| `OPERATIONAL_EVENT` | Optional durable delivery outbox for native OpenTelemetry events; acknowledged records are deleted. |
| `SYSTEM_MESSAGE` | Scheduled system messages displayed to users. |
| `SYSTEM_PHYSICAL_LOCATION` | SNMP-collected physical locations and collection status per machine, including last attempt and success times. |
| `DELAY_NOTICE` | Registered delay notices and their status and content history. |
| `STORAGE_POLICY` | Storage lifecycle policy definitions and their matching criteria. |
| `STORAGE_LIFECYCLE` | Per-file lifecycle evaluation state, pinning details, eligibility times and reclamation results. |
| `STORAGE_POLICY_METRIC` | Cumulative reclaimed-byte and dropped-replica metrics, plus the last application time, per storage policy. |
| `SYS_CONFIG` | Named, shared system settings managed by OpenECPDS features. Operational event output permissions are stored as one JSON matrix under group `OperationalEventRouting`, parameter `routing`; the Monitor manages this value through the configuration API. |
| `FEEDBACK` | Feedback submitted through the Monitoring Interface. |

## Statistics and traffic

| Table | Purpose |
|---|---|
| `BANDWIDTH` | Aggregated transfer volume, duration and file counts by destination and date. |
| `PORTAL_TRAFFIC` | Portal connection, denial, byte and duration totals at minute-level intervals, keyed by user. |
| `PORTAL_TRAFFIC_DAILY` | Daily aggregates of portal connections, denials, bytes and duration per user. |
| `AI_API_TRAFFIC` | Calls made with personal access tokens (AI clients and the REST API) per web user and hour: calls, failed calls, calls refused by a limit and time spent. |
| `AI_API_TRAFFIC_DAILY` | Daily aggregates of the calls made with personal access tokens per web user. |
| `PORTAL_BYTES_SNAPSHOT` | Minute-level portal upload and download byte snapshots per user. |
| `DESTINATION_BYTES_SNAPSHOT` | Minute-level upload and download byte snapshots per destination. |
| `MOVER_AVAILABILITY_SNAPSHOT` | Minute-level availability history for Data Movers. |

## Automatic cleanup

The Master removes old rows from the tables below once a day. It runs the SQL script
`purgeDataBase` (in `conf/sql/` of the Master) at the time set by `[Scheduler] purgeDataBase`
(every `24` hours) and `purgeDataBaseTime` (`00:15:00`). A table that is not listed here is
not cleaned by this script: it holds configuration, users or other records that stay until an
administrator removes them.

| Tables | Rows are removed |
|---|---|
| `EVENT` and `ACTIVITY` | Web user events: 14 days after the event. An `ACTIVITY` row goes when no event refers to it any more. |
| `API_EVENT` | 14 days after the event. |
| `INCOMING_HISTORY` | 14 days after the scheduled time of the operation. |
| `TRANSFER_TRACE` | 14 days after the delivery attempt. |
| `PRODUCT_STATUS` | 14 days after its last update. |
| `AI_API_TRAFFIC` | 7 days after the calls were recorded. The daily totals stay in `AI_API_TRAFFIC_DAILY`. |
| `PORTAL_TRAFFIC` | 7 days after the traffic was recorded. The daily totals stay in `PORTAL_TRAFFIC_DAILY`, and `BANDWIDTH` keeps the per-destination figures. |
| `TRANSFER_HISTORY`, `TRANSFER_STATISTICS`, `DATA_TRANSFER` | A transfer whose lifetime has ended (or whose data file was deleted) is first marked as deleted. Its rows are then removed when it was queued more than 7 days ago, or when its lifetime was one hour or less. The history rows are removed first, and the transfer row stays while history rows refer to it. |
| `PUBLICATION` | With the transfer it belongs to, as above. A publication that has been processed is removed at the next cleanup. |
| `DATA_FILE`, `METADATA_VALUE` | A data file is marked as deleted when none of its transfers is active. Its rows are removed once its files are removed from the Data Movers and no transfer or metadata value refers to it. |
| `MONITORING_VALUE` | Rows that no transfer or data file refers to, except the 1000 most recent. |
| `MQTT_ACTIVITY` | When the expiry time of the entry has passed. |
| `SCHEDULER_VALUE`, `HOST_OUTPUT`, `HOST_STATS`, `HOST_LOCATION`, `BANDWIDTH` | When the destination or host they belong to no longer exists. |

The notification history has its own retention settings, described in
[Notification History](../notifications/history.md). The administrator action
[Purge All Data](../administration/purge.md) removes the transfer records of every destination
at once.

## How to read this catalog

This catalog is an implementation reference, not a configuration interface.
Use the Monitor UI, command-line tools or supported APIs to manage operational
records, including when acting as an administrator. Do not insert, update or
delete application records directly in the database. The application manages
these tables and their consistency.

Do not load the destructive full installation dump into a populated database.
Schema operations must follow the site's backup and database change procedures.
Optional features report database-readiness problems on their administration pages.

## Application caches

Hibernate second-level caching is configured in `conf/hibernate.hbm.xml`,
`conf/hibernate.cfg.xml` and `conf/ehcache.xml`. An entity with a cache mapping but
without an explicit Ehcache region uses the default template. Hibernate query
caching is disabled.

The Master also caches the complete system-message list and destination metadata
catalog (field definitions and type restrictions) for 30 seconds. Returned objects
are copies, and message expiry is still evaluated against the current time on
each request. Administrative saves/deletes invalidate the corresponding local
snapshot; external database changes become visible on refresh.
Database read failures are not cached. Destination-specific metadata values and
transactional notification, outbox and lifecycle state are not added to these caches.

```ini
[ECpdsBase]
resultCacheTimeout=30s
```

Set this to `0` to disable these result caches. The database MBean's `clearCache`
operation clears both snapshots as well as Hibernate's cache. Ehcache regions
have independent size and expiry policies; Galera does not invalidate local Java
caches.

To collect Hibernate second-level cache hit/miss/put counters, enable:

```ini
[DataBase]
cacheStatistics=yes
```

The database MBean also exposes the writable `HibernateStatisticsEnabled`
attribute for temporary runtime collection and the read-only
`HibernateCacheStatistics` report. Collection is off by default unless enabled
separately in the Hibernate configuration. Counters are local to the Master and do
not include direct JDBC operations, result-cache hits or Ehcache evictions.
Disable collection after profiling if it is no longer needed.

## SQL script timeouts

Administrators maintaining named SQL scripts in `conf/sql` can specify a timeout in
whole seconds alongside their `#menu`, `#name` and `#group` directives:

```text
#timeout "10"
```

Without this directive, the default of 10 seconds (`DataBase.defaultQueryTimeout`) applies to
scripts with bound parameters, which includes the queries behind the heavy Monitor pages. When a
query is stopped for taking too long, the Monitor says so ("The database took too long to answer,
so the data could not be loaded. Nothing is missing: ...") instead of showing an empty list.
Use `#timeout "0"` to explicitly disable the statement timeout. Other database,
driver and connection limits still apply.
Use a single non-negative whole number of seconds. Invalid or duplicate directives
reject the request.

Timeouts apply to selects, counts, mapped-object queries and updates. For scripts
containing multiple statements or `LOOP`/`CHUNK` operations, the value applies to
each statement, not to the total script duration. Timeout enforcement depends on
the database driver; it does not limit connection waiting time.

After editing a loaded script, invoke `updateScriptContent(menu, group, name)` on
the Master's database MBean to refresh that script, or `reloadRepository()` to
reload the repository (including new scripts). Subsequent requests use the loaded
SQL and timeout without restarting; already running statements keep their original
SQL and timeout.
