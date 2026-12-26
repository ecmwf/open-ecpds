# Changelog

All notable changes to OpenECPDS are listed here in **descending order** (most recent first).
Releases use a `MAJOR.MINOR.PATCH-DDMMYYYY` build identifier (e.g. `8.6.0-21122026`).

---

## open-ecpds 8.6.0-21122026

- **AI & API Traffic pages**: the calls that web users make with personal access tokens (AI clients and the REST API) are kept per hour and per day, with the failed and refused calls and the time per call. They are shown under Data Storage and by an icon on the page of each web user, which also has an AI & API Guide. The page of a web user also lists its access tokens, which administrators can revoke, and the edit page has fields for its AI & API limits and for refusing tokens. Run `update.sql` once: it creates the tables AI_API_TRAFFIC and AI_API_TRAFFIC_DAILY.
- **AI client access is introduced up front**: the MCP page is now "Operate with an AI Client (MCP)", opens with what you can ask and a five-minute start, and has its own navigation section with a new daily-operations guide; the home page, Why OpenECPDS and the documentation guide present it.
- Documentation checked statement by statement against the code: durations without a unit are hours, login failure handling, password probe approvals, GRIB inline indexing, object storage, GCS endpoint options and about thirty option descriptions corrected; the GCS, HTTP and S3 option descriptions in `Options.md` follow.
- **Master FTP service offers EPSV and EPRT**: the shipped Master configuration now sets `[FtpPlugin] extended=yes` (it was `no`, as a duplicate entry hid the first value), so IPv6 clients can transfer data. Set `extended=no` to refuse these commands. `portal.excludeProtocols` is now a declared option with a description.
- **Documentation videos play again**: the three silent recordings (Live Earth, MQTT activity, destination filter) pointed to a path that does not exist on the published site; the links now resolve.
- **Options reference complete again**: 44 options (azure.authorityHost, tenantId, region, clientCertificate, the ecauth.* group, ectrans.filterInputStream/notifyPre/notifyPost, scheduler.storagePolicy) were only in the generated Options.md and vanished at the next build. Their descriptions are now in the options source.
- **Delivery trace card fixed**: the Monitor query did not select every column of the trace entity, so the Master refused it and the card stayed empty. It now selects them all.
- **Delivery trace card: errors no longer hidden**: when the Master cannot read the traces of a transfer the page now says so (the error is in the Master log), and a transfer without trace shows a note explaining when traces are kept.
- **Access tokens page shows your limits and recent use**: active tokens out of the maximum, lifetime and simultaneous calls (set on your account or system default), the meaning of `RATE_LIMITED`/`UNAVAILABLE`, and the calls of the last 24 hours. Deploy Master and Monitors together.
- **Delivery trace card explains why it is missing**: when the user may not open the unsuccessful transfers of the destination, or the traces could not be loaded, the data transfer page now says so instead of showing nothing.
- **Access tokens page errors on mobile**: a failure of the page (Master not answering, session or address problems) answered with an empty page that some phones offered to download. It now shows the standard error page, and the cause of a failure is logged.
- **ECauth delivery trace**: the host selected, the session (cached or new, server version), each ecauth command with its OK/KO reply and time, the data channel address; never the command arguments (ticket, exec text) nor the service login.
- **FDB and Exec delivery trace**: FDB records the connection settings, each step with timing and counts and the failing step; Exec the script name, exit code and the end of its error output (never the arguments).
- **Azure delivery trace**: each request of the Azure Blob client (method, target without the SAS query, status, time, `x-ms-error-code`, `x-ms-request-id`, retries) and the authentication method; no key, token or login recorded.
- **GCS delivery trace**: each request of the Google Storage client (method, target without query, status, time, upload id, retries) and the Google error code and reason of a failure; no token or key recorded.
- **HTTP and WebDAV delivery trace**: every request (redirects, retries, authentication rounds) with method, target without query, status, time, selected response headers, connection and TLS session; same option, table and tools.
- **S3 delivery trace**: each request (operation, target, status, request ids, time, retries) and the AWS error code of a failure are recorded in the trace. The login is no longer part of the trace's connect line.
- **FTP and FTPS delivery trace**: the modules record the control commands (password masked) and replies with their timing, the connections and, for FTPS, the TLS protocol, cipher and server certificate; same option, table and tools as SFTP.
- **SFTP delivery trace**: the SFTP module records what happened in a failed attempt (versions, algorithms, auth methods, step timing, socket statistics) in `TRANSFER_TRACE` (`update.sql`, 14 days, option `ectrans.trace`), read with `ecpds_get_delivery_trace` and on the Monitor data transfer page (Delivery trace).
- **Transfer server on every history entry**: `TRANSFER_HISTORY.TRS_NAME` records the server that ran each attempt (add the column with `update.sql`, instant). `ecpds_get_transfer` shows it and `ecpds_analyze_failures` attributes errors to it exactly.
- **MCP `ecpds_analyze_failures`**: the failures of a destination (or one host) over up to 3 days: errors per host, grouped error texts, transfer servers, hour by hour, and plain observations. REST route `failure-analysis`; 36 tools.
- **Slow queries are reported, never hidden**: the Monitor says when a query was stopped for taking too long (default 5 s raised to 10 s, `DataBase.defaultQueryTimeout`); hosts, disk usage and data users no longer lose entries silently.
- **UPLOAD_HISTORY retired**: a delivery is already recorded by its `DATA_TRANSFER` (host, times, size), so the table, its insert per delivery and its purge are gone; the weather discovery reads the transfers. Drop the table after the upgrade (`update.sql`).
- **Event logs kept 14 days, API Events Log from the database**: web user, data and API events are kept 14 days (the date selectors offer all of them); the API Events Log reads one day in SQL, not the whole table. Unused API event methods removed.
- **Product monitoring in MCP and REST**: `ecpds_get_product_summary` and `ecpds_get_product_steps` (and `/products` routes) show the runs and steps of the products with scheduled and arrival times, delay and the Monitor's colour band.
- **Event logs and rankings in MCP and REST**: six tools and routes list the web user events, data user history and API events (3-day windows, paged, addresses partly hidden) and rank users, destinations, clients or services over up to 7 days.
- **Indexes for the event and product tools**: `apiEventDate` on `API_EVENT` and `productStatusSchedule` on `PRODUCT_STATUS`. Add them to an existing database, online, by running `docker/ecpds/database/update.sql`.
- **Data users, web users and API clients in MCP and REST**: six read-only tools and routes list and show the accounts (state, last login, categories, pages, permissions) and the options of a data or web user, secrets masked.
- **Access token limits per web user, on the whole system**: the Master had a fixed limit of 4 operational calls for everybody; it is now configurable (`[OperationalApi] maxConcurrent` 32, `maxWaitSeconds` 3) with a share per user (`userMaxConcurrent` 8). The web user properties `monitor.apiEnabled`, `monitor.apiMaxConcurrent`, `monitor.apiMaxActiveTokens` and `monitor.apiMaxTokenDays` override them. Over the limit: `RATE_LIMITED` (HTTP 429).
- **Access Token Guide names the server after the Monitor**: the Claude Code command and the JSON example register the Monitor under its nickname in lowercase (letters, digits and dashes, `ecpds` when there is none) instead of `ecpds`, so several Monitors can be added to the same client side by side.
- **Short JSON errors and higher limits on the MCP and REST endpoints**: refusals answered with the Monitor's HTML error page (about 48 KB); they now return a small `{"error":{"code":...}}` body with `Retry-After` or `WWW-Authenticate`. Monitor defaults raised (32 parallel calls instead of 4, 128 sessions) with a waiting queue (`maxQueue`), a 5 s token cache (`authCacheSeconds`) and a periodic WARN log of refusals.
- **Session expiry on Access tokens and My access**: reloading either page after the session had expired answered `HTTP ERROR 401`. A browser is now sent to the login page like on the other pages and returns to the page after signing in; background requests still get a 401.
- **Destination page: list and counters agree**: for users without access to `/do/transfer/data` the list hid every transfer whose initial scheduled time was still in the future, even an ASAP transfer already delivered, while the status counters ignored the rule. Both now show a transfer once its scheduled time has passed or when it is ASAP, as already done for its history.
- **My access page and renamed tokens menu**: the user menu has a new *My access* page showing your account, profiles, the areas of the Monitor you may open and the destinations you can see (the same checks as the menu and the Destinations page). *MCP access tokens* is now *Access tokens (AI & API)*.
- **Access Token Guide and longer expiry**: the tokens page has a Guide (what a token is, setup for an AI CLI and the REST API with scripting examples, expiry and safety advice) and an expiry list from 7 days to 12 months. The shipped `personalTokenMaxDays` is now 365 (was 30).
- **`portal.idleTimeout` for FTP/FTPS**: the Data User option now sets the idle timeout of the FTP/FTPS control connection too (minimum `10s`; `[FtpPlugin] soTimeOut`, 10 minutes, when unset), so the connection slots of clients that never log out are freed sooner. An invalid value is ignored.
- **Faster directory listings in the Data Portal**: for a destination that is not grouped by date, the Master now reads the sub-directories of a listed directory with one grouped request instead of every transfer below it. A directory shows the latest scheduled time of its files and is listed before the files.
- **On-demand profiler for the Master**: with `PROFILER_ENABLED=true`, Hawtio or any JMX client can start a time-limited CPU, allocation, wall-clock or lock profile of the Master and read the flame graph and text summary. See [Profiling](monitoring/profiling.md).
- **Aviso live watch**: a `watch` request now returns its headers and the `connection_established` frame at once and delivers each event as it happens. Before, the Mover held the response back, so the client saw nothing.
- **MCP documentation tools**: MCP clients and the Monitor assistant can search, read and list the documentation of the running version, plus about 120 transfer, scheduling and protocol source files, all packaged into the MCP runtime at build time. They are read-only and on by default (`knowledge.enabled=false` switches them off). See [Documentation tools](mcp.md#documentation-tools).
- **FTP source retrieval with a silent control connection**: with `ftp.keepControlConnectionAlive`, the NOOP sent after the transfer waits at most 5 seconds and a connection that does not answer is closed, so a fully received file is no longer reported as `Source transfer completion was not confirmed`. New `[ECproxyPlugin] sourceCompletionTimeOut` (default 30 seconds).
- **FTP/FTPS connection limit**: a user at `portal.maxConnections` now receives `421 Maximum number of connections exceeded` instead of `530`, without counting as a failed login. FTP sessions are always released.
- **Read-only MCP with personal tokens**: the MCP service at `/mcp/` accepts only personal access tokens, generated under **MCP access tokens** in the Monitor user menu. A token reads only what its owner can access. On by default once `MONITOR_PUBLIC_URL` is set. See [Read-only MCP](mcp.md).
- **MCP lists destinations**: `ecpds_list_destinations` (also `GET /api/operations/v1/destinations`) returns the destinations the token's owner may read, with status, queue and bad transfer count. It filters by name, country, state, status, queue and stuck time, and sorts worst first.
- **MCP overview, queue, transfers and hosts**: `ecpds_get_overview`, `ecpds_get_queue`, `ecpds_search_transfers`, `ecpds_get_transfer` and `ecpds_get_hosts`, also as REST routes, answer "is everything fine?", "what is waiting?", "was this file delivered?" and "which host fails?".
- **MCP destination and host properties**: `ecpds_get_destination_properties` and `ecpds_get_host_properties` show settings, address, login, directory, options and script. Passwords are never returned and hidden options show `********`. A host needs its page permission.
- **MCP traffic, change log, acquisition and data users**: `ecpds_get_destination_traffic`, `ecpds_get_global_traffic`, `ecpds_get_portal_traffic`, `ecpds_get_change_log`, `ecpds_get_acquisition` and `ecpds_get_data_user`, each with the permissions of the matching Monitor page.
- **MCP prompts and usage report**: seven ready-made prompts (`daily_check`, `problem_destinations`, `why_is_it_late`, `what_changed`, `acquisition_check`, `weekly_report`, `was_it_delivered`) and `jq` commands to report usage from the audit log. See [Prompts](mcp.md#prompts).
- **MCP with several Monitors**: `MONITOR_PUBLIC_URL` on the Master (or `[OperationalApi] audience`) can list several Monitor public addresses, separated by commas. A token is issued for the Monitor the user is signed in to and is accepted only by that Monitor. A single address behaves as before.
- **MCP access tokens page**: a wrong-address refusal uses the standard Monitor error page, and reloading after creating or revoking a token no longer asks to re-submit the form.
- **Assistant inside the Monitor**: the assistant is used only in the Monitor **Assistant** widget. It is linked to the signed-in user's session by a short-lived read-only token, with no separate login or consent. See [Model and chat assistant](assistant.md).
- **Search on file metadata**: `meta.<name><op><value>` rules (for example `meta.type=fc meta.step>=24`) in the destination search box select transfers by file metadata. The Data Portal gets a **Metadata search** panel and the data REST API gets `GET /ecpds/data/search/<destination>`, bounded by `[DataFileAccess] searchMaxDays` and `searchMaxResults`. See [Data Portal REST Routes](use-cases/data-portal-rest-api.md).
- **Map viewer**: GeoJSON, GeoTIFF, GeoPackage, Shapefile, GRIB, NetCDF, ODIM and Zarr files (including those that only have latitude and longitude variables) get a map icon beside the Inspector eye in the Data Portal. It shows the geographic extent found by the Inspector over a self-hosted basemap (Natural Earth country outlines, no external map service) and adds no server-side processing.
- **GeoJSON drawn on the map**: for a GeoJSON file of up to 2 MiB (5,000 features, 300,000 vertices) the map viewer now also draws the geometries themselves (points, lines and polygons), read from the file in the browser; larger files keep showing the extent only.
- **GeoTIFF and COG drawn on the map**: for a raster in EPSG:4326 or EPSG:3857 the map viewer also draws a low-resolution picture (at most 512 pixels on a side) made by the server from the smallest suitable overview, bounded by the `tiffPreview*` inspector settings.
- **Inspector: concurrent scans**: the TIFF, JPEG 2000, Tar and Shapefile inspectors keep state while scanning and are now instantiated per inspection instead of being shared between concurrent inspections.
- **Monitor: unknown destination**: opening `/do/transfer/destination/<name>` for a destination that does not exist now shows a "Not found" page saying that the destination does not exist, instead of an internal server error (HTTP 404 instead of 500). This applies to every page of a destination (traffic, aliases, change log, operations and so on).
- **Inspector in the Monitor**: The destination page has an Inspector Guide button, to the left of the column selector. The Guide is now one shared page, identical in the Monitor and the Data Portal, and the Monitor shows the same eye and map icons beside the names of supported targets.
- **Zarr with Zstandard**: Zarr stores compressed with Zstandard, alone or inside Blosc, now get a map extent. OpenECPDS decodes Zstandard itself, without a native library.
- **Open data demo destinations**: six stopped destinations (`demo_dwd_opendata`, `demo_noaa_oisst`, `demo_noaa_cpc`, `demo_natural_earth`, `demo_geotiff`, `demo_columnar`) retrieve small public files for the inspector and the map viewer when started.
- **More inspectors**: the Inspector now reads Zarr, ODIM, Parquet, ORC, Avro, Arrow, SQLite, GeoPackage, Shapefile, GeoTIFF/COG, JPEG 2000, JSON, GeoJSON, XML, archives, compressed files, PDF and Office documents. BUFR shows its descriptors and CSV profiles its columns. Every scanner is bounded (see `[Inspection]`) and nothing is extracted or decompressed.
- **FTP performance**: As with the previous server, the number of FTP threads follows `maxConnections` (`maxThreads=0`), and the new `[FtpPlugin] socketBuffer` option sets the send and receive buffers of the data sockets (default: `[Other] buffer`, `0` for the system default).
- **FTP temporary files**: Files whose name starts with a dot, such as the temporary name of an upload that is renamed afterwards, are listed again by `LIST`, `NLST` and `MLSD` without `-a`, as with the previous server. A failed `RNTO`, `SIZE` or `MDTM` now logs its cause in the Mover log.
- **Host editor**: A value that is too long for its column (for example options pasted into **Login**, which holds 64 characters) is now rejected with a message naming the field, and the inputs enforce the limit. A failed save shows its cause in the form instead of an error page.
- **Form field lengths**: the Destination, Data User, Data Policy, Web User, transfer and storage forms (and others) refuse a value too long for its database column with a message naming the field, and a failed save shows its cause. A destination metadata value is limited to 65535 bytes, as its column.
- **Retrieval by chunks**: a very large file can be retrieved in parallel chunks, and a failed chunk is resumed instead of restarting the file. Set `retrieval.chunkSize` on an acquisition or source Host (`sftp`, `http` and `ecauth` modules, Master retrieval scheduler only). `ecauth` needs version 5.7.0 on the remote system. See [Retrieval by Chunks](use-cases/acquisition-options.md#retrieval-by-chunks).
- **Azure authentication**: the Azure module authenticates as a Microsoft Entra ID service principal when `azure.tenantId` is set (client secret or `azure.clientCertificate`), so a credential limited to one container can replace the storage account key. The SAS token endpoint has timeouts, and the account key no longer appears in the debug log.
- **SFTP authentication failures**: a failed SFTP authentication now reports the login, the methods tried and offered, the private key source and whether a password is set. Secrets are never shown.
- **SFTP performance**: The new `[SshPlugin]` options `windowSize`, `maxPacketSize` and `socketBuffer` tune the SSH window, packet size and socket buffers (the last two default to the values of the previous SFTP server). A client that jumps far ahead in a file no longer makes the Mover read all the bytes in between.
- **HTTPS downloads**: Files are no longer compressed on the fly when a client accepts gzip, which limited a download to about 70 MB/s for each stream. Only the text content (pages, JSON, CSS and JavaScript) is compressed, and `[HttpPlugin] compressionTypes` changes that list.
- **Monitor pages**: The optional `WEB_RESOURCES=yes` setting of `monitor.cnf` makes the Monitor read its JSP pages from a directory filled from the jar (or from the directory given), so that a page can be patched on a running system.
- **Selection basket**: The Clean button of the selection basket is back (it was dropped in the Spring migration). It empties the selection of the destination and returns to the destination page.
- **New destination**: A `defaultSourceHostId` that is not an existing source host is no longer pre-selected in the new destination form, and an unknown Host For Sources is refused with a message instead of failing on the database foreign key `DESTINATION_ibfk_3`.
- **Traffic snapshots**: The per-destination and per-user traffic counters of `PortalBytesScheduler` are no longer rejected (`Invalid INTEGER SQL parameter: downloadBytes`) when a destination or user moves more than 2 GiB in a minute.
- **FTPS dissemination speed**: The FTPS transfer module no longer limits a transfer to about 25 MB/s with a 1 KB pipe and copy buffer (both are now 64 KB). The FTP host option `receiveBuffSize` now sets the receive buffer instead of the send buffer.

## open-ecpds 8.5.1-14122026

- **Monitor on Spring**: The Monitor is rebuilt on Spring MVC 7 and Jakarta/Jetty EE11, replacing Struts/Tiles. POST and CSRF protection is now enforced, and downloads and error dialogs are unified across the transfer, destination and basket pages.
- **File Inspector**: Users can inspect the metadata of authorized, available files from the destination, Data Transfer and Data File pages. A running inspection shows progress, elapsed time and a Complete, Incomplete or Cancelled result.
- **GRIB inspector and indexes**: The inspector and indexes now match ecCodes 2.50.2 on the ECMWF open data we tested. Newly characterized are IFS and AIFS wave forecasts (`wave`, `waef`), ensemble mean and spread, probability forecasts and IFS 0.1° statistical intervals. Unsupported fields are still rejected.
- **Acquired GRIB indexes**: Setting `scheduler.gribIndex="yes"` in destination Options (default `no`) creates an index for each acquired GRIB file. The Data Portal serves the index and supports byte-range downloads. Unsupported metadata is rejected rather than guessed.
- **Operational Event Routing**: administrators choose Splunk, OpenTelemetry or both for each event category under **System Configuration → Operational Event Routing**, without a restart. A new **DUP** event reports files that acquisition found again and ignored (`acquisition.recordDUP`). See [Event Logging](event-logging/overview.md#per-category-routing).
- **Data Portal direct uploads**: Eligible FTP, FTPS, SFTP, S3, HTTPS REST and WebDAV uploads stream directly from the User Data Mover to the Target Data Mover. The Master still authorizes and accounts for them, so large uploads scale better.
- **SFTP session lifetime**: The Data User options `portal.idleTimeout` and `portal.closeAfterLastChannel` close a session that is idle or whose last channel has closed, which frees its connection slot. The Mover log now shows how many channels each session still holds.
- **Incoming connection duration**: The Monitor shows the duration measured by the Mover, so a clock difference between Monitor and Mover no longer displays `0ms`.
- **Host credential rotation**: authorized operators can stage, test and activate new SFTP credentials for approved endpoints while the destination is stopped, with rotation grants managed per destination. Passwords use database storage by default; select OpenBao with `secretStore=openbao`.
- **S3 signing secrets**: New secrets are stored Base64-encoded by default. Set `[DatabaseEncryption] enabled=yes` to encrypt newly saved secrets.
- **Contacts API**: `GET /ecpds/v1/monitoring/contacts` returns 35 days of destination-association history with the current destination metadata and contact addresses, and requires the `monitoringContactsList` permission. Delay Notification uses the same history.
- **Destination metadata**: Concurrent edits are detected instead of overwritten.
- **Data Portal pages**: The portal home and page templates are packaged JSP views, so the `homeFile` and `portalFile` settings are no longer used.
- **Development credentials**: Development containers create private credentials automatically, and new databases receive generated initial account passwords. `make dev-secrets` keeps existing credentials unless you explicitly regenerate them.
- **FTP listings**: The FTP server logs its sessions and no longer offers `MODE Z`, which made lftp truncate large listings. A listing that cannot be completed ends with `451`.
- **S3 and WebDAV listings**: S3 listings are paged, sorted and cached per user for a few seconds (`s3ListCacheTimeout`, `s3ListCacheSize`, `s3ListCacheMaxEntries`). S3 and WebDAV report failures instead of returning an empty or partial list.
- **Destination Data Transfers listing**: The new index `listTargetIndex` avoids a slow sort for destinations with many transfers, and a database failure no longer returns a truncated list.
- **Destination creation**: Country and Owner are mandatory and validated, and a failed save shows the database error instead of a generic message.
- **Host deletion**: Deleting an old Host no longer times out or blocks the Scheduler, and the Monitor shows the real error if it fails.
- **Database schema update**: credential rotation and GRIB indexes add tables, columns, triggers and an index. Apply `docker/ecpds/database/ecpds.sql` to an existing database with services stopped, and deploy matching Master and Mover versions. Rotation grants also need the `/do/user/rotationGrants/` Web Resource in an authorized category.

## open-ecpds 8.3.0-22112026

- **HTTPS multipart downloads**: Unused range tickets are cancelled on failure, interrupted transfers are accounted for, and multipart requests are limited to 128 ranges by default.
- **FTPS client**: Apache Commons Net replaces ftp4j. Encrypted FTP now fails if the server rejects private data-channel protection.
- **Standalone security bootstrap**: Each installation gets its own generated account, API, database and service credentials, with protected credential files and internal RMI mutual TLS by default. See [Standalone access](getting-started/standalone.md#access).
- **Component and development credentials**: Fixed demo passwords and shared secrets are removed from component image defaults, local development generates private credentials, and image builds reject RPMs containing recognised key paths. See [Installation](getting-started/installation.md).
- **Local account passwords**: Web User and Data User logins migrate to Argon2id, with write-only Monitor forms and separate encrypted S3 credentials. See [local passwords and S3 setup](administration/local-passwords.md).
- **CLI upload result**: Successful uploads now return success, and failed uploads no longer remove the source when `-remove` is used.
- **Dependency updates**: MariaDB Connector/J, Nimbus JOSE JWT and jsoup updated.

## open-ecpds 8.3.0-20112026

- **Opt-in Host credential rotation**: Authorised Destination operators can stage, test and activate OpenBao-backed credentials for SFTP, FTPS, HTTPS, WebDAV, S3, Azure and GCS endpoints, using mutually authenticated service connections. Configured Host credentials remain supported. See [Credential rotation](deployment/kubernetes.md#credential-rotation-enablement).
- **Native Kubernetes deployment**: Checked-in Kustomize profiles replace Kompose-generated manifests, with local, dynamic and existing storage options and optional OpenBao Agent integration. See the [Kubernetes guide](deployment/kubernetes.md).
- **Local OpenBao startup**: Standalone launchers generate development TLS certificates on first use and keep existing ones; vault initialisation and unsealing are manual. See [Standalone OpenBao](deployment/standalone-openbao.md).
- **Faster HTTPS download setup**: The Data Portal resolves file metadata and ETag together and requests multipart range tickets in one Master call, keeping version checks, quotas and throttling.
- **Typed SQL parameters**: Database request templates can bind typed values by name; existing requests are unchanged. See [Database requests](contributing.md#database-requests).
- **One-way destination replication**: An HTTP acquisition Host can replicate a remote OpenECPDS destination using Aviso inventory and replay, with durable checkpoints. It is opt-in and does not propagate deletions. See [One-way destination replication with Aviso](notifications/aviso-acquisition.md).
- **Standalone Aviso demo**: Adds an `aviso_demo` upload destination for the `test` Data Portal user, independent of MQTT. See the [walkthrough](getting-started/standalone.md#try-aviso-watch-and-replay).
- **MQTT notifications and event history**: Adds structured `mqttEventJson` bindings, optional inline Base64 content and CloudEvents with durable delivery via `mqtt.cloudEvents`. History is enabled by default, and `notification.captureMode="strict"` persists events atomically with transfers. See [MQTT notifications](notifications/mqtt-dissemination.md).
- **Optional DissFTPd shared-key authentication**: The FTP module supports per-account HMAC-SHA256 challenge-response through `ftp.sharedKey`. Accounts without a key are unchanged; once a key is set, it is required for login. See [FTP shared-key authentication](transfer-modules/ftp.md#dissftpd-shared-key-authentication).
- **OpenTelemetry Journal admission**: Adds memory and per-database-owner limits and a `journalMaxEventBytes` limit on serialised event size, shown in the Monitor. See [Durable database journal](event-logging/overview.md#durable-database-journal).
- **MQTT notification event reference**: Documents NTF fields with Splunk and OpenTelemetry examples. See [NTF fields](event-logging/ntf-fields.md).
- **Opt-in WIS2 acquisition profiles**: A bundled `wis2` notification profile, selected with `http.mqttProfile="wis2"`, interprets WIS2 inline content directly and verifies advertised SHA-256, SHA-384 and SHA-512 digests before scheduled retrieval completes. Notification attribution appears in the Monitor's **Acquisition Notification** card. See [WIS2 acquisition profile](notifications/wmo-wis2.md#optional-wis2-acquisition-profile).
- **Build JDK**: Switches to Oracle GraalVM JDK 25.

---

## open-ecpds 8.2.2-27102026

- **Database-backed MQTT Activity**: Publication activity is persisted to the database asynchronously, independently of MQTT delivery and the OpenTelemetry Journal, with configurable limits and purging. Database failures never republish notifications. See [Monitoring publication activity](notifications/mqtt-dissemination.md#monitoring-publication-activity).
- **OpenTelemetry Journal in Operations**: Renamed Operational Event Journal and moved from Admin Tasks to Operations, where operators can view queue health and pause or resume collection and delivery. The new URL is `/do/monitoring/eventjournal`; old bookmarks still work.
- **ECCMD directory/gateway extension**: Explicit registrations provide ECCMD user lookup and ECaccess gateway transfers independently of core authentication. See [ECaccess user directory](administration/ecaccess-identity.md).
- **Bounded operational-event journaling**: Database admission runs off operational threads with configurable per-owner limits. When queues are full or the database fails, new telemetry is dropped and persisted rows are kept for retry; the Monitor shows dropped admissions and queue statistics. See [Database journal limits](event-logging/overview.md#guarantees-and-operational-limits).
- **Per-signal resource attributes**: `ECPDS_OTEL_LOGS_RESOURCE_ATTRIBUTES`, `ECPDS_OTEL_METRICS_RESOURCE_ATTRIBUTES` and `ECPDS_OTEL_TRACES_RESOURCE_ATTRIBUTES` override shared resource keys per signal without Collector changes. See [Per-signal resource attributes](event-logging/overview.md#per-signal-resource-attributes).
- **Optional physical system locations**: The Master can collect SNMP `sysLocation.0` values, from explicit mappings or automatic component inventory within approved CIDRs, and show them with status in topology boxes and Data Mover details. Disabled by default; supports SNMPv3 and v2c. See [Physical system locations](monitoring/physical-locations.md).
- **Consistent message formatting and previews**: Login phrases and System Messages offer opt-in restricted Markdown, with plain text by default, and System Message dialogs show a live preview. Long messages wrap on mobile.
- **Login Page Content**: A shared administration editor manages phrases, documentation articles, ordering and visibility for the Monitor and Data Portal login pages, with audience-specific previews. See [Login Page Content](administration/login-page-content.md).
- **Extension-owned transfer options**: Optional modules can register their own transfer options, defaults and help, which the Monitor merges into one catalogue. ECaccess options now live in its extension, with unchanged names and defaults. See [Extension-owned transfer options](concepts/plugin-infrastructure.md#extension-owned-transfer-options).
- **Optional OTLP certificate-validation bypass**: `[OpenTelemetry] tlsVerify=no` disables certificate checks for OTLP exporters only, with a warning. Intended for temporary testing; it cannot be combined with client-TLS credentials.
- **OpenTelemetry SDK diagnostics**: SDK export diagnostics, including authentication, TLS and connection errors, now go to `master.log` through a dedicated logger.
- **Traffic/rates date ranges**: Destination Traffic, Global Data Rates, Portal Traffic and Transfer Rates gain a **Custom range** calendar popup next to the Period presets. It filters charts, tables and summary cards together.
- **Monitor missing-session diagnostics**: Authorisation conditions without a session user evaluate as false with one DEBUG message per request, instead of repeated ERROR messages. Genuine authorisation errors are handled as before.
- **Shared Chart/Table searches**: Arrival Chart, Transfer Chart, Transfer Rates and Transfer Timeline keep one search across Chart and Table views, with a clear button, match count and help. Charts, summary cards and CSV exports follow it. See [Chart and table filters](monitor-ui/monitoring.md#chart-and-table-filters).
- **Delay Notification updates**: Clicking a cycle header cycles its cells through Definite, Possible and cleared. Generated lists now show each cycle's affected types, and Product Descriptions gain a **Show in Delay Notification** option, enabled by default. See [Product Descriptions](administration/product-descriptions.md#fields).
- **Product generation timing label**: *On schedule / slightly late* is renamed *Slightly late (≤60m)*. Delay Notification now uses the same step-based status as the product summary page, so a cycle whose remaining steps are on time is no longer shown as overdue.

---

## open-ecpds 8.2.1-20102026

- **Optional ECaccess gateway transfers**: The ECaccess module moves to `ecpds-ecaccess`, adding ECCMD discovery, gateway failover and load balancing, resumed transfers and file operations. See [ECaccess gateway transfers](transfer-modules/ecaccess.md).
- **Optional ECaccess identity extension**: The `ecpds-ecaccess` adapter provides ECCMD password/passcode authentication and ECUser import. Account authorisation stays in the core, and failures never fall back to local passwords. See [ECaccess identity](administration/ecaccess-identity.md).
- **Identity extension SPI**: Optional, explicitly configured authentication and user-directory providers allow external credential validation and ECUser lookup without forking the Master. Behaviour is unchanged when providers are disabled. See [Identity extensions](concepts/plugin-infrastructure.md#identity-extensions).
- **OpenID Connect Monitor login**: An opt-in sign-in button uses the OIDC authorisation-code flow with PKCE and maps verified identities to existing active local accounts. Disabled by default, with no automatic provisioning or federated logout. See [OpenID Connect login](administration/openid-connect.md).
- **Local OpenTelemetry testing**: `make start-otel`, `stop-otel` and `logs-otel` manage an opt-in Docker Collector that prints decoded telemetry, and a new Eclipse launch group starts it with a Master.
- **Incoming transfer tracing**: With transfer tracing enabled, completed portal transfers and immediate `ecpds` uploads produce a sampled `ecpds.portal.transfer` span, and INH logs carry trace IDs. See [Transfer traces](event-logging/overview.md#transfer-traces-and-log-correlation).
- **Distributed tracing**: Optional sampled traces link Master scheduling to Mover execution, including Continental Movers, for both transfers and DataFile retrievals. Only the Master needs OpenTelemetry access; tracing is off by default and best effort. Related logs carry trace and span IDs.
- **Destination Host history**: The Destination Change Log now records Host allocation, removal, priority changes, enable/disable and deletion, including changes to shared Hosts. See [Change Log](monitor-ui/destinations.md#change-log).
- **OpenTelemetry configuration**: OTLP connection settings can be exported in `master.cnf` for Java to inherit, and log-batching defaults live in `[OpenTelemetry]` in `ecmwf.properties`.
- **OpenTelemetry application metrics**: Optional Master-side OTLP counters, histograms and gauges cover dissemination, retrieval, portal transfers and globe KPIs, enabled independently of tracing. Prometheus/JMX is unchanged. See [OpenTelemetry metrics](event-logging/overview.md#opentelemetry-metrics).
- **Operational Event Journal administration**: A three-tab Admin Task covers health, event collection and queued delivery, with audited pause/resume controls and configurable backlog thresholds.
- **Native OpenTelemetry operational events**: All seven event categories can be exported as OTLP log records, independently of `splunk.log`. An optional database journal persists events before export and survives endpoint outages and restarts; it is not a transactional audit trail and needs the `OPERATIONAL_EVENT` table. See [Event outputs](event-logging/overview.md#choosing-event-outputs).
- **Monitor contextual help and Host activity**: Adds explanatory panels and topic Guide buttons, including Destination limits/failover and alias-routing guides. Host indicators now distinguish discovery, scheduled retrievals and dissemination. See the [Destination walkthrough](monitor-ui/destinations.md).
- **Monitor character encoding**: Tiles and Struts descriptors declare UTF-8, fixing corrupted non-ASCII page titles.
- **Prometheus cardinality**: Shipped JMX exporter configurations exclude per-transfer `Transfer:*` MBeans to prevent unbounded series growth; diagnostics remain in Hawtio/Jolokia.
- **Prometheus: Destination metric labels**: Destination metrics use stable names with a `destination` label, for example `Destination_TransferCount{destination="HIE"}`. See [Exporting JMX Metrics](monitoring/jmx-export.md#prometheus-and-grafana).
- **Host connection limits**: Acquisition retrievals respect the Host's Max Connections as well as the Destination maximum. Limits are per Destination by default; `ectrans.sharedConnectionLimit="true"` shares them across Destinations on the same Master. See [connection limits](host-directory/index.md#file-transfer-connection-limits).
- **Retrieval socket diagnostics**: Acquisition GETs can record socket statistics, and Network Weather and transfer details now show retrieval, dissemination and unidentified measurements separately. See [Transfer Network Statistics](monitoring/transfer-statistics.md).
- **Acquisition: size checks**: `acquisition.skipPostRetrievalSizeCheckPattern` skips the remote size query and validation for matching files. `acquisition.allowSourceSizeMismatchPattern` allows a catalogue/source size mismatch.
- **Acquisition: listing metadata and parsing preview**: CSV, JSON, XML, STAC and S3 inventory listings support consistent size extraction, and **Test on Server → Preview File Content → Parse Preview** shows parsed names, sizes and timestamps without downloading files. Binary size aliases (`KiB`, `MiB`, up to `EiB`) are accepted. See [HTTP listing metadata](transfer-modules/http.md#sizes-timestamps-and-metadata-requests).

## open-ecpds 8.2.0-16102026

- **Live ECPDS Earth: flyover and fullscreen controls**: A new airplane icon starts a 3D camera tour between active transfer locations, respecting the Host Type filter. The action toolbar stays available in fullscreen. See [Globe flyover](monitor-ui/monitoring.md#globe-flyover).
- **Network Weather**: New page at `/do/admin/networkweather` for following recent delivery and retrieval conditions between Data Movers and Hosts, using transfer outcomes, socket measurements and optional TCP/MTR probes, with a permission-filtered **Live Earth** overlay. Paths are chosen manually or automatically. Collection, selection and probes are off by default. See [Network Weather](monitor-ui/admin.md#network-weather).
- **Storage Lifecycle Policies**: New page (`/do/admin/storagepolicies`) to define, order and test storage policies, view dry-run estimates and savings, and set per-file holds. Opt-in enforcement removes redundant replicas while preserving verified originals; disabled by default. See [Storage Lifecycle Policies](administration/storage-lifecycle-policies.md).
- **Monitoring: Delay Notification**: New page (`/do/monitoring/delaynotification`, linked from Operations) sends one notice covering all products and cycles affected by a delay, with a Definite/Possible matrix, timing filters, recipients from the affected destinations and editable text. Sent notices can be updated, resolved, cancelled or deleted; operators confirm actual sending. See [Delay Notification](monitoring/delay-notification.md).
- **Product Messages: Markdown**: Delay/Resumed messages are now Markdown by default, with a live preview. Direct sends from the Master are formatted HTML, and existing notices keep their format.

## open-ecpds 8.2.0-12102026

- **Standalone test accounts and Operations access**: The test database adds an `operator` account with all destinations and Operations but no administration. Current standalone installations use [generated credentials](getting-started/standalone.md#access).
- **Monitor navigation: Operations landing page**: The start-page **Monitoring** card becomes **Operations** and opens `/do/operations`. Existing `/do/monitoring*` URLs are unchanged.
- **Destination Metadata contacts**: Contact emails for Delay Notification, notifications, missing-contacts reports and REST/JMX lookups now come from destination metadata fields of type `email`, `contact` and `mail-group`, not XML attachment files.
- **Live ECPDS Earth and maps: Cloud target geolocation**: Cloud targets (AWS, Google Cloud Storage, Azure) are now placed at their provider region, with provider badges and labels on the globe and host maps. Master and Monitor must be upgraded together.
- **Standalone image: Hawtio, Jolokia and Prometheus**: The all-in-one image includes the Hawtio JMX console and Prometheus JMX exporters on ports `9404`, `9405` and `9406`.
- **TLS certificate deployment: OpenSSL-compatible PFX files**: Incompatible PKCS#12 keystores are automatically repackaged in an interoperable format when Master, Monitor or Mover HTTP/MQTT services start, so Hawtio and OpenSSL work without `-legacy`.
- **Administration: Scheduler Traffic**: New read-only page (`/do/admin/schedulertraffic`) shows current Master scheduler workers, with a Proxy/Backup/Replication switch, filtering, sorting and refresh, without database scans or Mover probes. See [Scheduler Traffic](monitor-ui/admin.md#scheduler-traffic).
- **Data transfers: Delivered filename and search**: Transfers record the module-reported remote filename when it differs from **Target**. An optional **Delivered** column and a `delivered=` filter apply to transfers in **Done (DONE)** status only. See [Delivered filename](monitor-ui/destinations.md#delivered-filename).
- **Live ECPDS Earth: reliable 24-hour traffic KPI and event delivery**: The **24H TOTAL** KPI now uses continuous byte accounting rather than viewer-dependent samples, with separate counters per Host type. Globe event queues are retryable, so short transfers are no longer lost. See [Live Earth](monitor-ui/monitoring.md#live-earth).
- **JMX monitoring: Hawtio/Jolokia and Prometheus integration**: A new Hawtio container replaces the legacy HTML JMX adaptor for Master, Monitor and Mover, and an opt-in Prometheus JMX exporter supports Grafana dashboards. See [Exporting JMX Metrics](monitoring/jmx-export.md).
- **Opsview: targeted login-token refresh**: Opsview calls refresh the login token and retry only on `401 Unauthorized`; other errors are reported on the first attempt.
- **Live ECPDS Earth: Host type filter and Continental Mover markers**: A Host Type filter replaces the Dissemination/Acquisition toggle, and Replication, Backup and Proxy transfers now appear as arcs. A new `proxy.root` Host option places a Proxy Host's Continental Mover marker at its actual location.
- **Live ECPDS Earth: 2D map view**: A new toggle switches the globe to a flat 2D map and back, remembered per browser.
- **Dissemination "Test on Server" resolves transfer-specific placeholders**: Testing a Dissemination Directory template or script that uses `$dataFile[…]`, `$dataTransfer[…]` and similar tokens now offers a DataTransfer picker or manual-values form. See [Dissemination Directory](host-directory/dissemination.md#test-on-server).
- **System Messages**: New admin page (`/do/admin/systemmessages`) defines time-bounded warning/maintenance banners with severity and start/end times, shown on the Monitor landing page and Data Portal and hidden on expiry. See [System Messages](administration/system-messages.md).
- **REST API: monitoring summary endpoints**: `GET /v1/monitoring/summary` and `GET /v1/monitoring/summary/{product}` are added, and the existing summary endpoints gain optional filters and `statusCode`/`statusLevel` fields. All are gated by a new `monitoringSummaryList` permission, closing a gap where two had no permission check. See the [REST API Reference](rest-api.md#monitoring).
- **Monitoring: page showing every product/cycle at once**: `/do/monitoring/summary/` now lists every cycle for every product in one table, with a sortable **Prod.** column and an **All Cycles and Products** button on `/do/monitoring`.
- **Product monitoring: Email Notifications and `{{CYCLES}}`**: An **Email Notifications** card offers **Delay Notification** and **Legacy Email Actions** when contacts exist for the scope. Grouped Product Messages variants support `{{CYCLES}}` with compact or full cycle lists. See [Product Status Messages](administration/product-status-messages.md).
- **Destination Metadata: Opsview notes export, Markdown fields and defaults**: Metadata fields gain an **Include in Notes** option and an **Export Notes** button that sends them to Opsview, plus a `markdown` field type, default values and an **Editable at destination level** flag. The REST API exposes the new properties, no longer leaks password-field defaults, and `PUT /v1/destination/{name}/metadata` no longer clears Include in Notes flags. See [REST API — Destination Metadata](rest-api.md#destination-metadata).
- **REST API: permission to control export of sensitive fields**: A new `showSensitiveInfo` Service Permission controls sensitive fields in REST responses. Data User and Web User passwords are never returned. See [REST API — Sensitive Fields](rest-api.md#sensitive-fields).
- **REST API: manage Web Users**: New `v1/web/user/add[2]`, `v1/web/user/list` and `v1/web/user/del/{id}` endpoints manage web accounts, gated by new Web Users permissions. New users have no ACL category until an administrator assigns one. See [REST API — Web Users](rest-api.md#web-users).
- **Dependency and build updates**: log4j, MariaDB JDBC, Apache HttpClient and jsoup updated, and the `net.i2p.crypto:eddsa` dependency removed in favour of the JVM's EdDSA.

## open-ecpds 8.2.0-17092026

- **Separate control-channel shared secrets**: `rccSharedSecret` authenticates the `mover/*`/`master/*` REST/JSON control channel used by Proxy/Continental Data Movers, and `cliSharedSecret` authenticates the `ecpds` CLI socket connection to the Master Server. The two are independent, need not match, and are disabled by default. See [Securing the Mover Control Channel](administration/mover-control-channel-security.md).
- **S3/Azure Memory Estimator**: The Host page has a **Memory Estimator** button for S3 and Azure hosts. It estimates peak heap use per transfer, and for several concurrent transfers, across file sizes, using the module properties currently in the editor, including unsaved edits.
- **HTTP module rate limiting**: `http.minRequestInterval` paces outgoing requests to avoid overwhelming or being banned by a slow site. `429` and `503` responses are now retried automatically, honouring `Retry-After` where present and otherwise using exponential backoff with jitter.
- **Dissemination Host max-connections indicator**: Destination pages show a warning or info icon when a Host's Max Connections differs from the Destination's, since the lower of the two applies.
- **System Topology**: A new Monitoring page (`/do/monitoring/topology`) shows a live diagram of the deployment (Master Server, database, Data Movers and the Monitor), grouped by host machine, with down Data Movers greyed out and a configurable auto-refresh. See [System Topology](monitor-ui/monitoring.md#system-topology).
- **Live ECPDS Earth**: A new real-time 3D globe (`/do/monitoring/globe`) shows ongoing Dissemination and Acquisition transfers as direction-aware arcs coloured by status, with KPI cards and a Dissemination/Acquisition/Both filter. Locations come from GeoIP (with `[GeoIP]` `forced.*` overrides), and a new Admin Task sets the local server's location.
- **Grouped monitoring pages**: A product's generic entry in *Product Descriptions* can be set to **"Group all cycles/times into one page"**. `/do/monitoring` then shows a single pill, coloured by the worst status, linking to one merged page (e.g. `/do/monitoring/summary/GOPER`). Tips and Descriptions collapse to one entry when every type has the same value. See [Product Descriptions](administration/product-descriptions.md).
- **Product Descriptions & Tips**: A new *Product Descriptions* page lets administrators attach a **Description** and **Tips** to a product, optionally per type. The Description feeds the `{{DESCRIPTION}}` placeholder in "Products Delay"/"Products Resumed" messages, and Tips appear as an info card on the monitoring page. **Import from Monitoring** creates blank entries for unconfigured products.
- **Product exclusion filter**: The `/do/monitoring` product filter accepts comma-separated patterns, with `!` or `-` to exclude (e.g. `*ERA5T*, !*TEST*`). A new **Products** panel lists every known product so they can be hidden or shown without editing the filter.
- **Embedded, version-matched documentation**: The documentation button now opens a copy built into the running release (served at `/docs/`), so users see documentation matching their version. It falls back to the online site if no embedded copy exists.
- **Properties/JavaScript separator fix**: Fixed a bug where saving a Host or Destination's Properties and JavaScript could lose part of the JavaScript and leave a garbled Properties entry.
- **Nested Properties and duration validation**: The Properties editor and server now validate nested `key=value` entries in multi-value options such as `alias.pattern`, `scheduler.force`, `ectrans.notifyAuth` and `ectrans.notifyPublish`, flagging unknown keys, invalid types or choices, and duplicate keys. Durations may also be written in shorthand (`48h`, `30m`, `10s`) as well as ISO-8601 (`PT48H`).
- **Admin notification indicators**: A notification dot now marks *Outstanding Transfers* in the admin pages and left-hand menu. A red badge on a Destination's *Outstanding* icon shows its unsuccessful transfer count, and the Data Users count badge is now green, as it is informational. None of these add database load.
- **Critical Password**: A dedicated **Critical Password** (at least 12 characters, stored as a SHA-256 hash), separate from the administrator login, now confirms irreversible administrative operations. Any administrator can set or renew it under *Admin Tasks*, and a banner prompts for it until it is set.
- **Purge All Data**: A new multi-step *Purge All Data* admin action requires a confirmation checkbox and the typed phrase `PURGE ALL DATA`, plus optionally the Critical Password. It can trigger cleanup immediately and hard-delete all database records in a background task, then trigger a disk scan on every Data Mover.
- **Scheduler performance**: Queries behind the dissemination, acquisition, backup and replication schedulers were optimised, and connection-slot assignment now balances load better under concurrency. The scheduler delays transmission instead of failing when no transfer server is available.
- **TLS certificate status indicator**: The *TLS Certificates* entry changes colour by overall certificate health across Movers and Monitors: red for expired, yellow for self-signed or expiring within 30 days. The status is cached for up to an hour and refreshed after any certificate deployment or reload.
- **HTTP/2 support**: The Data Mover and Monitoring UI HTTP plugins now support HTTP/2 with HTTP/1.1 fallback via ALPN. `HttpPlugin.http2Enabled` (default `true`) can revert to HTTP/1.1 only. The Jetty thread pool idle timeout was corrected from 120 ms to 60 s, reducing thread churn.
- **S3 improvements**: `s3.region = "auto"` discovers the bucket region, and `s3.crossRegionAccess = "yes"` now always discovers it upfront, preventing stream-replay errors on `301 PermanentRedirect`. Fixed AWS Organizations region-restriction failures: `sts:AssumeRole` now uses the global STS endpoint (overridable with `s3.stsRegion`), and region discovery uses the configured `s3.region`.
- **Session monitoring**: The Current Sessions table on the Data User page now shows per-session Bytes In/Out, Downloads, Uploads and Protocol. A **Show Stuck** button lists HTTPS sessions open over 30 s with no streams started.
- **Proxy SSL fix**: Fixed SSL handshake failures when a Proxy Host certificate lacks the IP as a SAN (`trustAllCerts = true`).
- **Configurable ECtrans checksum algorithm**: `ectrans.checksumAlgorithm` (`MD5`, `SHA-1`, `SHA-256`, `CRC32`, `Adler32`) selects the on-the-fly checksum when `ectrans.createChecksum` is enabled. `ectrans.checksumExt` sets the sidecar file extension for FTP/FTPS/SFTP.
- **Data retrieval diagnostics**: The `ecpds` command's `-waitfor` option now prints details of transfers queued for retry while a group is in progress. It also lists files that ended in `FAIL` status, so the caller gets an explicit error instead of a false success.

## open-ecpds 8.1.0-24082026

- **Dependency and build updates**: Upgraded GraalVM to 25.2.4-graalce. Upgraded Jetty from 10.0.26 (EOL) to 12.1.12, removing several known CVEs. Replaced Apache Wink (EOL) with Eclipse Jersey 3.1 (REST contracts preserved) and Jackson 1.x with Jackson 2.x. The Maven build is now split into seven modules.
- **Standalone Docker image**: A new image (`docker/ecpds/standalone`) packages MariaDB, Master, Data Mover and Monitor in one container, started with a single `docker run`. All runtime data lives under one `/data` volume.
- **Multi-architecture Docker images**: Images are now built for `amd64` and `arm64` by building natively on each architecture and combining them into one manifest (`make manifest`). Single-architecture pushes remain available.
- **`ecpds` CLI distribution**: The `ecpds` client is bundled in the standalone container, published as a minimal Docker image (`ghcr.io/ecmwf/open-ecpds/cli`), and attached to each GitHub Release as `ecpds-amd64` and `ecpds-arm64` binaries.
- **Centralised TLS certificate management**: Administrators can view, generate (self-signed or CSR), import (PEM, PKCS#12, JKS), download and deploy certificates to all Monitors and Data Movers (HTTPS and MQTT/TLS), and hot-reload them without interruption. Each component generates its own self-signed certificate on first start.
- **SFTP/SCP incoming plugin**: The Data Portal now accepts SFTP and SCP uploads and downloads, built on Apache MINA SSHD, with password and public-key authentication.
- **WebDAV support**: The Data Portal supports WebDAV as an incoming and outgoing protocol, usable from clients such as Finder, Windows Explorer, `cadaver` and `curl`. WebDAV is also an ECtrans module for dissemination and acquisition.
- **Destination Metadata Framework**: Adds web-based editing, automatic form generation, REST API support and XML import for Destination metadata.
- **Host duplication**: Duplication is now type-aware. Dissemination, Acquisition and Proxy hosts offer a Destination picker, and all host types accept an optional **Nickname** for the copy.
- **Destination alias diagram**: The Monitor UI shows the full recursive alias hierarchy around a Destination, including conditional aliases annotated with their conditions.
- **Portal session recovery**: If the load balancer routes a request to a different Data Mover, the portal session is found on the original one and transferred, so users are not asked to log in again.
- **Web login with logout**: A dedicated web login replaces browser HTTP Basic Authentication and supports proper logout. Browsers and command-line clients (`curl`, `wget`) use separate flows, and existing clients keep working.
- **Portal Service modes**: Data Users now have a **Portal Service** field: **Standard Login** (default), **Open Access** (no login) or **Self-Service** (visitors register by email verification and receive personal credentials).
- **Self-service registration page**: Self-Service users get a registration page (`/ecpds/register?user=<login>`) that emails a verification link, then the activated credentials. Failed logins on these users redirect to it, and the portal menu offers a *Share registration link* item.
- **CORS preflight**: The data portal answers CORS preflight OPTIONS requests with the headers configured at data user level.
- **Login page improvements**: The login page has an on-screen numeric keypad for OTP, a show/hide password toggle, a clear button and an optional animated background (`loginAnimatedBackground` in `ecmwf.properties`).
- **User-initiated status icon**: A user icon in the Destination Transfers table and Transfer History marks status changes made by end users (e.g. Stop or Requeue), as opposed to the scheduler.
- **S3 multipart memory fix**: `s3.queueCapacity` (default 4) is now honoured, and part buffers come from a fixed pre-allocated pool without copying. Peak heap per transfer is bounded by `(numUploadThreads + queueCapacity) × partSize` MB, and per-part GC pressure is removed.
- **`ecpds` CLI data user authentication**: The new `-user` and `-pass` options let unprivileged users authenticate against the user database without a privileged source port. The Master checks destination access and the `put` (submit, requeue) or `delete` (`-purge`) permissions. Without them, legacy ECUSER authentication is unchanged.
- **API Client management UI**: A new page under *Access Control* lets administrators create, edit and delete API clients. A generated secret is shown once and stored only as a SHA-256 hash. Service Permissions are set with a guided picker or regex editor, and clients can also be provisioned from `ecmwf.properties`.

## open-ecpds 8.0.4-05072026

- **Data User CORS option**: A new CORS option at Data User level defines allowed origins (or `*`) for browser access to download endpoints, including preflight and ranged downloads.
- **Error and warning filters and badges**: Destinations, Hosts, Web Users and Data Users can be filtered by properties with errors or warnings, and Destinations and Hosts with problems show a red badge on their icons.
- **Requeue guard**: Transfers can no longer be requeued to Destinations with no enabled dissemination hosts, which avoids the `NoHosts` status.
- **Test on Server file preview**: The *Test on Server* panel can preview live file content from a remote acquisition host, to help tune CSV, JSON or other parser settings. Detected URLs are editable and can be re-fetched, a line count selector (default 5) keeps previews fast, and the button is also available in view mode for users with edit permissions.
- **Acquisition run control**: On a Destination's *Hosts & Users* tab, each acquisition host shows a play button (run now) when idle and an interrupt button when running.

## open-ecpds 8.0.4-01072026

- **Python in Host editors**: Python formatting and testing are supported in the Host editors, with placeholder values taken from an existing transfer or entered manually.
- **Acquisition Console**: Acquisition Hosts have a console combining the Progress Console and listing output.
- **Data Mover availability**: Availability periods and overall statistics are now collected and displayed for Data Movers.
- **Configuration guides**: Guides for listing, authentication, connection, registration, acquisition and dissemination are now available from the Hosts pages (the basis for the [Transfer Modules](transfer-modules/index.md) and [Host Directory](host-directory/index.md) sections).
- **Token authentication**: Static `Bearer`/`API` tokens are supported, as is automatic refresh of expiring tokens (OAuth 2, NASA Earthdata, etc.) through a function in the JavaScript editor.
- **Single-file URLs**: The Host Directory URL may point directly to a file, and a HEAD (or GET) request produces a single listing entry with size and modification time.
- **Monitoring Interface usability**: Active filters show a badge and highlight, Data Transfers can be filtered by Transfer Method once assigned to a Host, and new icons (Sync Now, Requeue, Stop) were added to the Data Transfer page.
- **Network Statistics**: A new card on the Data Transfer page shows TCP connection activity and throughput for completed transfers, with per-connection metrics (RTT, congestion window, segment counts) for troubleshooting.

## open-ecpds 8.0.1-19062026

- **Data Portal dashboards and statistics**: New dashboards track Data Portal uploads and downloads, globally and per data user, and activity statistics help identify quieter periods.
- **AWS SDK v2**: The Data Portal supports server-side AWS S3 SDK v2 operations (including upload and synchronisation), and the S3 transfer module client now uses AWS SDK v2.
- **Editor warnings**: Warning badges on the *Properties*, *Directory*, *JavaScript* and *Python* accordions highlight problems, and the Host editor warns when the Directory content does not match the selected type.
- **Data user session and connection controls**: All active sessions for a data user can be closed in one click, and the maximum number of connections can be scheduled (e.g. higher off-peak).
- **Quotas**: Upload and download byte quotas are supported for Data Portal users and at Destination level. Once reached, new transfer requests are refused until usage falls below the limit.
- **Destination and data user filters**: Destinations can be filtered by whether they have data users, with a badge showing direct or data-policy association. A filter and *Delete All* button identify problematic data users and web users.
- **Workflow improvements**: The *Add panel* stays open after each addition, creating entities is simpler, and association cards have presets and a *Remove All* option.
- **Feedback form and Web User properties**: A feedback form collects user input, and Web Users now have properties like Data Users.

## open-ecpds 8.0.1-29052026

- Fixed a packaging issue where the monitor RPM omitted the `ecpds.war` application.
- Release `8.0.0-26052026` has been withdrawn and should no longer be used.

## open-ecpds 8.0.0-26052026

- Introduced the **Aegis** release following the initial Genesis release.
- Upgraded to GraalVM 25.0.3 and updated external APIs to address security issues.

---

## open-ecpds 7.7.0-18052026

- **UI improvements**: Usability and accessibility changes based on end-user feedback, including a fully **responsive interface** for phones and tablets and better **dark theme** support, particularly for maps.
- **Disk usage and download monitoring**: New graphs show disk usage per data mover and transfer group, and a new download monitoring page tracks retrieval activity live per data mover and disk.

## open-ecpds 7.5.0-05042026

- **New web interface**: The JSP, Struts 1.x and jQuery stack was replaced with Bootstrap 5, Bootstrap Icons and DataTables.js, giving a more responsive interface.

## open-ecpds 7.3.7-27022026

- **HTTP and container**: DNF in the Java container uses timeouts and retries, and the HTTP module gains `http.maxRedirects` and better URI handling.
- **Hosts and users**: Host latitude and longitude can be set manually, and Data Users of a destination are visible only to privileged users.
- **Downloads**: Failed browser downloads show a popup, and the link is hidden when the file is unavailable.

## open-ecpds 7.3.6-17022026

- **Splunk events**: `PRS` gains an `ErrorMessage` field and `ERR` gains a `NetworkCode` field.
- **Interface safety**: Deleting destinations, hosts, transfer groups or data movers requires typing the entity name. Pop-ups replace browser alerts.
- **CLI check**: The `ecpds` command can check whether a destination exists.
- **Retrieval and purge**: Retrieval failures report combined errors, failed downloads delete the stage file, and files can be purged on a mover outside their data file entry's group.
- **Mail and ECAUTH**: The mail subsystem accepts separate SMTP and store hosts and supports IMAPS, and `ECAUTH` directory listing display is configurable.
- **Fix**: Transfer group allocation for new files is balanced correctly.

## open-ecpds 7.3.5-20012026

- **Allocation**: Transfer group and filesystem allocation is deferred until push or pull, and transfer servers can be ordered by live disk usage and free space.
- **Retrieval**: The HTTP module resolves relative HREFs in HTML files, and post-retrieval size checks can be skipped for sources with inconsistent sizes.
- **Fixes**: Pre-scheduled downloads from the monitoring interface work again, and listing a non-directory path no longer raises an error.
- **Performance**: Transfer queries for retrieval, replication and backup are faster.
- **Other**: Uncompressed files can be unlinked after dissemination when the compressed file exists. The portal gains favicons, and Splunk entries carry a timestamp.

---

## open-ecpds 7.3.4-09122025

- **Mover search and fix**: Data transfers can be filtered by `mover` in the search box, and the original data mover is found reliably during replication.

## open-ecpds 7.3.3-02122025

- **Disk-aware allocation**: Movers report space and filesystem identifiers for weighted allocation by disk usage, and replication is accounted for when disks are replaced.

## open-ecpds 7.3.1-11112025

- **Host options endpoint**: A REST endpoint updates host options, allowing automated HTTPS token rotation.
- **Options**: `incoming.tmp` is replaced by `incoming.tmpDetect` and `incoming.tmpPattern`, and `ectrans.filterpattern` applies to original filenames.

## open-ecpds 7.3.0-05112025

- **Destinations**: Destinations are listed alphabetically, data users are reachable from the destination menu, and a flag enables change notifications by email.
- **Replication and groups**: Proxy Hosts can use destination filter options, and each transfer group needs at least one active data mover.
- **Targets and S3**: `$dataTransfer[asap]` is a new target directory option, and `s3.externalId` is secured for cross-account trust.
- **Interface**: Anonymous users are identified in listings, editor text boxes validate cut, paste and drag, and downloads with special characters work in most browsers.

## open-ecpds 7.2.5-15102025

- **Mail and proxy**: SMTP, POP and IMAP have default ports, `proxy.useDestinationFilter` enforces destination-level compression, and updating a Proxy Host shows a warning.
- **Fix**: Data Mover links in Transfer History events work again.

## open-ecpds 7.2.5-09102025

- **Diagnostics**: `mtr` output shows AS numbers, exceeded connection limits give explicit login-failure messages, and the `ecpds` CLI reports a missing destination name.
- **Azure and housekeeping**: Azure gains a chunk size option for memory-limited movers, and obsolete statistics tables are retained for less time.

## open-ecpds 7.2.5-30092025

- **Destinations**: A `forceproxy` search criterion was added, and Acquisition Threads start only if the Destination is not stopped.
- **Cleanup**: S3 multipart uploads close output before `complete()`, and the deprecated `Q2DISS_REPORT`, `STATISTICS` and `DISK_USAGE` tables were removed.

## open-ecpds 7.2.4-26092025

- **WAR compatibility**: `CloseableClientResponse` was removed.

## open-ecpds 7.2.1-23092025

- **Transfers**: Restricted users see the full history of pre-scheduled files, the scheduler delays transmission when no server is available, and streams close properly if replication fails.
- **Proxies and groups**: Destinations can disseminate through proxies only, and a transfer group falls back to another in the same Cluster when no Mover is available.
- **Modules**: GCS has a configurable upload chunk size, and S3 has better role assumption and error extraction.
- **Dependency and build updates**: GraalVM 25.0.0, JDK 25.0.0, jsch 2.27.3, s3-stream-upload 2.2.4, httpclient5 5.3.1.

## open-ecpds 7.2.0-02092025

- **Portal and HTTP**: HTTP headers and responses were improved for portal compliance (GitHub issues #1 to #5), and connections close reliably.
- **Dependency and build updates**: `metaDate` and `metaTime` are validated, with base image `rockylinux/rockylinux:9.6`, GraalVM 24.2.2 and JDK 24.0.2.

## open-ecpds 7.1.7-20082025

- **Leak fixes**: RMI stream objects are unexported on close, and a memory leak from expired RMI scheduled tasks is fixed.
- **Fixes**: Batch file selection and race conditions causing stuck transfers are fixed, and `RestClient` is cached for Opsview notifications.

## open-ecpds 7.1.0-21072025

- **Major release**: Includes dependency updates, bug fixes and new features, with Hibernate 7, Oracle MySQL JDBC instead of MariaDB, and virtual threads where possible.
- **Breaking changes**: Scripts need explicit return statements, and `wmoLikeFormat` was removed from the FTP, FTPS and SFTP modules.
- **Purging**: Expired files on movers and proxies are purged more aggressively.

## open-ecpds 6.8.8-06062025

- **Leak prevention**: `finalize()` was replaced with `java.lang.ref.Cleaner`, and thread-locals, MDC and the context class loader are cleaned.
- **Polyglot**: Contexts are sandboxed and pooled, with statement limits.
- **Other**: `$${context:...}` placeholders work in host and destination editors, and `bzip2a` was removed in favour of `lbzip2`.
- **Dependency and build updates**: GraalVM 24.2.1, JDK 24.0.1, Azure 1.53.0, HiveMQ MQTT 2025.3, Jetty 10.0.25, Log4j 2.24.0 and others.

## open-ecpds 6.8.2-16022025

- **Runtime**: Polyglot gains native access and virtual threads, ZGC is used, JVM heap control is finer, and a **DirectBuffer** pool improves I/O.
- **Transfers**: MQTT retrieval progress is shown, up to 50 data transfer deletions run concurrently, and the HTTP/S module allows custom `User-Agent` and `Accept` headers.

## open-ecpds 6.8.0-01032025

- **Monitoring**: `libsocketoption.so` times out `ss` processes after 2 s, new Splunk events support denial monitoring, and transfer pages show retrieval progress.
- **Product page**: Default sorting, search by email and quick access to destination type.

## open-ecpds 6.7.9-09112024

- **Splunk and portal**: Extra Splunk fields were added, and the data portal is configured for **RFC 3986** compliance.

---

## Related

- [Support Materials](support.md)
- [Contributing](contributing.md)
