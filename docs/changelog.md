# Changelog

All notable changes to OpenECPDS are listed here in **descending order** (most recent first).
Releases use a `MAJOR.MINOR.PATCH-DDMMYYYY` build identifier (e.g. `8.6.0-21122026`).

---

## open-ecpds 8.6.0-21122026

- **Small files no longer show a zero rate**: Transfer history comments and the Monitor (destination and transfer lists, transfer page, Data Portal history) show `< 0.01` instead of `0.0` when a few bytes were transferred in a time too long to give a rate.
- **Copy, clear and stop in the iPhone Assistant**: The top-right menu can copy the whole conversation as text and clear it, and an answer being awaited can be stopped with the send button or the menu.
- **Live figures of the system, hosts with errors, and a better weekly report**: The new tool `ecpds_get_live_kpis` (REST route `live-kpis`) gives the figures of the Live Earth page: the bytes of the last 24 hours by host type, the Data Portal activity and the storage of the Data Movers. `ecpds_list_hosts` and its REST route accept `withErrors=true` to list only the hosts that had errors in the last 24 hours, the worst first. The `weekly_report` prompt uses both, names the components that are not connected, checks an empty traffic against the bytes of the last 24 hours and on destinations that have activity, and mentions large stand-by counts.
- **Failures that explain themselves**: `ecpds_get_recent_failures` and its REST route now default to the last 24 hours and 20 entries, and a refused window says why and gives the server time; the iPhone Assistant tells the model the current time and records the arguments of each call.
- **Touchable names in the iPhone Assistant**: The destination and host names that the server returned during the conversation are underlined in the answers; touching one opens its page.
- **Choose the model from the server in the iPhone application**: For ChatGPT, Mistral and any OpenAI-compatible server, **Choose from the server** next to the model name lists the models the server offers and fills in the one you pick.
- **Clearer global traffic result**: `ecpds_get_global_traffic` and `GET /api/operations/v1/traffic` name the sections the user may not open in `sectionsNotOpen`, and an open section with no traffic says so in a `summary` (a missing `trend` has a `trendNote`), so an empty period is not mistaken for a lack of access.
- **Stand-by transfers in the overview**: `ecpds_get_overview` and `GET /api/operations/v1/overview` return `standbyTransfers`, the number of transfers on stand-by (held) over the destinations the user may read. The iPhone **Transfers** card shows it next to **Queued** and **Running**.
- **Evidence pill in the iPhone Assistant**: Each answer shows an **Evidence** pill that unfolds to the evidence the model wrote and, under **Technical details**, the tools it used. **Show evidence** switches it off.
- **Suggestions and keyboard in the iPhone Assistant**: Suggested questions open at any time from the lightbulb or the menu, a destination is picked from a searchable list, and the keyboard closes by pulling the conversation down, touching it or using the keyboard button.
- **Hosts and destinations open each other in the iPhone application**: A host of a destination opens its page when the account may open it, and the host page lists the destinations that use it, each opening its own page. Route `GET /api/operations/v1/hosts/{id}/destinations` and tool `ecpds_get_host_destinations`; only destinations the user may read, at most 200.
- **Destination and Host headings in the iPhone application**: The first section of the destination and host pages is headed **Destination** or **Host** instead of **Status**.
- **Explanation of each option in the iPhone application**: An information button next to each option of a destination or a host opens a short explanation (`GET /api/operations/v1/option-help/{option}`, tool `ecpds_get_option_help`), the same text as the Monitor's editors. Options marked `visible=false` are no longer returned in options or in the option changes of the change log.
- **Every destination loads in the iPhone application**: The destination list now loads completely, in pages of 100 as the host list does, up to 5000 destinations. Before, it could stop early (for example at 300 of 806).
- **Settings of one host in MCP and REST**: `ecpds_get_host_settings` and `GET /api/operations/v1/hosts/{id}` show the settings of one host (address, login, directory, limits, connection check, options and script, never the password) for a user who may open the host.
- **Setup pages in the iPhone application**: A read-only **Setup** page on the destination screen shows its settings, limits, notifications, hosts (the **Hosts** section opens each host), options and script. The Hosts tab has the same **Setup** page for a host.
- **Pair the iPhone application on the phone itself**: While the pairing code is shown, the address of the pairing page is a link, with buttons **Open it on this phone** and to copy the code, so the whole setup can be done on the phone. A request cut while the application is in the background no longer cancels the pairing.
- **iPhone application shows when the server is down**: **This phone** is green (**Connected**) only when the server answered the last time it was asked; otherwise it says that the server is not answering, and the **Diagnostics** page shows since when and why.
- **Faster host list for large sites**: The Master keeps the hosts a user may open for 30 seconds, so the last pages of a list of thousands of hosts load quickly. `ecpds_list_hosts` and `GET /api/operations/v1/hosts` accept pages of up to 500 (`limit`; default 50); the iPhone application shows the first hosts at once and loads up to 5000.
- **Pairing is on in the standalone image**: The standalone container sets `pairingEnabled=yes`, so a new user can pair the iPhone application without editing the Master configuration. The shipped Master configuration keeps it off.
- **OAuth 2.0 sign-in for MCP and the operations API**: With `oauthEnabled` on the Master and `oauth.issuer` in `mcp.properties`, AI clients sign in through the Monitor's identity provider (for example Keycloak) instead of a personal token. The Master checks signature, audience, scope and account. Personal tokens still work.
- **Several assistant sources in the iPhone application**: The assistant can use the iPhone's own model, Claude, ChatGPT, Mistral or any OpenAI-compatible server, each with its own key and model name. Choosing a source asks for consent naming the recipient, and an **Allowed** list withdraws it. A **Diagnostics** page in Settings shows the server, its version, the last answer and a connection test.
- **Assistant as a conversation in the iPhone application**: The **Assistant** tab is a conversation, set up in **Settings > Assistant**, using the assistant configuration and read-only tools of the server. **Disconnect** asks for confirmation.
- **Hosts tab in the iPhone application**: **Hosts** lists the hosts the user may open, as a list or a map (standard, satellite or 3D), filtered by state and type. Destinations show their hosts as the Monitor does, with the Monitor's status names and colours, the user status (for example **Stopped-admin**), filters and sorting.
- **Hosts list with places in MCP and REST**: `ecpds_list_hosts` and `GET /api/operations/v1/hosts` list the hosts the user may open, with type, state, address, network, place, coordinates and the errors of the last 24 hours, filtered and paged.
- **User status in the destination list**: Each entry of `ecpds_list_destinations` and `GET /api/operations/v1/destinations` has a `userStatus` field, the label an operator set by hand, so a client can show "Stopped-admin" as the Monitor does.
- **Pair a mobile app from the Monitor menu**: The signed-in user menu and the access tokens page offer **Pair a mobile app** when the Master has pairing switched on.
- **Checklist for operators of the mobile application**: The pairing section of the MCP guide lists what to check before users install the application: address, certificate, settings, reverse proxy and revoking a phone.
- **OpenECPDS application for iPhone**: A read-only application (source in `mobile/ios`) shows the overview, destinations and hosts, with an optional assistant. It connects to one or several servers, with the server's icon.
- **Typed REST responses and test vectors for mobile applications**: The OpenAPI file describes the responses of the main routes (overview, destinations, status, failures, queue, transfers, hosts) with examples checked against the code, and `mobile-test-vectors.json` supports pairing tests.
- **Renewal of the token of a paired mobile application**: `POST /api/operations/v1/token/renew` replaces the token near the end of its life, so the user does not pair again. A pairing ends after a year (`mobileChainDays`).
- **Pairing of mobile applications**: A user pairs the application by typing its code on the `/do/mobilepairing` page, which also shows a QR code to scan. The access token is encrypted and never shown. Off by default (`pairingEnabled`).
- **Assistant configuration in MCP and REST**: `ecpds_get_assistant_config` and `GET /api/operations/v1/assistant-config` give an application the system prompt, suggested questions, reply limits and a version, so it can run the assistant on the MCP tools.
- **Capabilities in MCP and REST**: `ecpds_get_capabilities` and `GET /api/operations/v1/capabilities` tell a client which tool families the user can use now, with the token expiry, the call limit and the callable tool names.
- **OpenAPI description and server handshake**: A machine-readable file lists every route, parameter and error, and a test keeps it exact. The public `GET /api/operations/v1/server` shows the API versions, pairing availability and the oldest accepted mobile app.
- **Data file lookup in MCP and REST**: `ecpds_get_data_file` shows a data file with its metadata and its transfers, listing only those to destinations the user may read.
- **Transfer methods and modules, policies, categories and destination metadata in MCP and REST**: Five read-only tools show them, without options, rules or passwords, under the permission of the matching Monitor page.
- **System topology, Data Movers and transfer groups in MCP and REST**: Three new read-only tools show the system topology, the Movers with their availability and the transfer groups, under the permission of the matching Monitor page.
- **Clearer fingerprint step in Rotate transfer credential**: The field shows the expected `SHA256:` format and how to get it, and the error says what is wrong. The steps of the dialog are described on the Hosts page.
- **Revoke all rotation grants**: The Rotation Grants page has a **Revoke all** button that removes every grant of the selected Web User after confirmation.
- **AI & API Traffic pages**: Calls made with personal access tokens are counted per web user, hour and day under Data Storage. Each web user page lists the tokens (administrators can revoke them) and has AI & API limit fields.
- **AI client access is introduced up front**: The MCP page is now "Operate with an AI Client (MCP)", with a five-minute start and a daily-operations guide, and is presented on the home page.
- **Documentation checked against the code**: Durations without a unit are hours; login failure handling, GRIB inline indexing, object storage, GCS options and about thirty option descriptions were corrected (`Options.md` follows).
- **Master FTP service offers EPSV and EPRT**: The shipped Master configuration now sets `[FtpPlugin] extended=yes` (a duplicate entry kept it at `no`), so IPv6 clients can transfer data. `portal.excludeProtocols` is now a declared option.
- **Access tokens page shows your limits and recent use**: Active tokens out of the maximum, lifetime and simultaneous calls, the meaning of `RATE_LIMITED`/`UNAVAILABLE`, and the calls of the last 24 hours.
- **ECauth delivery trace**: The host selected, the session (cached or new, server version), each ecauth command with its OK/KO reply and time, the data channel address; never the command arguments (ticket, exec text) nor the service login.
- **FDB and Exec delivery trace**: FDB records the connection settings, each step with timing and counts and the failing step; Exec the script name, exit code and the end of its error output (never the arguments).
- **Azure delivery trace**: Each request of the Azure Blob client (method, target without the SAS query, status, time, `x-ms-error-code`, `x-ms-request-id`, retries) and the authentication method; no key, token or login recorded.
- **GCS delivery trace**: Each request of the Google Storage client (method, target without query, status, time, upload id, retries) and the Google error code and reason of a failure; no token or key recorded.
- **HTTP and WebDAV delivery trace**: Every request (redirects, retries, authentication rounds) with method, target without query, status, time, selected response headers, connection and TLS session; same option, table and tools.
- **S3 delivery trace**: Each request (operation, target, status, request ids, time, retries) and the AWS error code of a failure are recorded in the trace. The login is no longer part of the trace's connect line.
- **FTP and FTPS delivery trace**: The modules record the control commands (password masked) and replies with their timing, the connections and, for FTPS, the TLS protocol, cipher and server certificate; same option, table and tools as SFTP.
- **SFTP delivery trace**: A failed attempt records versions, algorithms, authentication methods, step timing and socket statistics in `TRANSFER_TRACE` (14 days, option `ectrans.trace`), read with `ecpds_get_delivery_trace` and on the data transfer page.
- **Transfer server on every history entry**: `TRANSFER_HISTORY.TRS_NAME` records the server that ran each attempt. `ecpds_get_transfer` shows it and `ecpds_analyze_failures` attributes errors to it exactly.
- **MCP `ecpds_analyze_failures`**: The failures of a destination (or one host) over up to 3 days: errors per host, grouped error texts, transfer servers, hour by hour, and plain observations. REST route `failure-analysis`.
- **Slow queries are reported, never hidden**: The Monitor says when a query was stopped for taking too long (default 5 s raised to 10 s, `DataBase.defaultQueryTimeout`); hosts, disk usage and data users no longer lose entries silently.
- **UPLOAD_HISTORY retired**: A delivery is already recorded by its `DATA_TRANSFER` (host, times, size), so the table, its insert per delivery and its purge are gone; the weather discovery reads the transfers.
- **Event logs kept 14 days, API Events Log from the database**: Web user, data and API events are kept 14 days, and the API Events Log reads one day in SQL instead of the whole table.
- **Product monitoring in MCP and REST**: `ecpds_get_product_summary` and `ecpds_get_product_steps` (and `/products` routes) show the runs and steps of the products with scheduled and arrival times, delay and the Monitor's colour band.
- **Event logs and rankings in MCP and REST**: Six tools and routes list the web user events, data user history and API events (3-day windows, addresses partly hidden) and rank users, destinations, clients or services over up to 7 days.
- **Data users, web users and API clients in MCP and REST**: Six read-only tools and routes list and show the accounts (state, last login, categories, permissions) and the options of a data or web user, secrets masked.
- **Access token limits per web user, on the whole system**: Operational calls are limited on the Master (`maxConcurrent` 32, `userMaxConcurrent` 8); `monitor.api*` web user properties override them. Over the limit: `RATE_LIMITED` (HTTP 429).
- **Access Token Guide names the server after the Monitor**: The Claude Code command and JSON example use the Monitor's nickname (`ecpds` when none) instead of a fixed `ecpds`, so several Monitors can be added to one client.
- **Short JSON errors and higher limits on the MCP and REST endpoints**: Refusals return a small `{"error":{"code":...}}` body instead of a 48 KB HTML page. Monitor defaults are 32 parallel calls and 128 sessions.
- **My access page and renamed tokens menu**: The user menu has a *My access* page showing your account, profiles, Monitor areas and visible destinations. *MCP access tokens* is renamed *Access tokens (AI & API)*.
- **Access Token Guide and longer expiry**: The tokens page has a Guide (concept, AI CLI and REST API setup, safety advice) and an expiry list from 7 days to 12 months. The shipped `personalTokenMaxDays` is 365.
- **`portal.idleTimeout` for FTP/FTPS**: The Data User option also sets the idle timeout of the FTP/FTPS control connection (minimum `10s`; `[FtpPlugin] soTimeOut`, 10 minutes, when unset). An invalid value is ignored.
- **Faster directory listings in the Data Portal**: For a destination not grouped by date, the Master reads the sub-directories of a listed directory with one grouped request. A directory shows the latest scheduled time of its files.
- **On-demand profiler for the Master**: With `PROFILER_ENABLED=true`, Hawtio or any JMX client can start a time-limited CPU, allocation, wall-clock or lock profile and read the flame graph. See [Profiling](monitoring/profiling.md).
- **Aviso live watch**: A `watch` request now returns its headers and the `connection_established` frame at once and delivers each event as it happens. Before, the Mover held the response back, so the client saw nothing.
- **MCP documentation tools**: MCP clients and the Monitor assistant can search, read and list the documentation and about 120 source files of the running version. Read-only, on by default (`knowledge.enabled=false` disables).
- **FTP source retrieval with a silent control connection**: With `ftp.keepControlConnectionAlive`, the NOOP after the transfer waits at most 5 seconds and an unresponsive connection is closed. New `[ECproxyPlugin] sourceCompletionTimeOut`.
- **FTP/FTPS connection limit**: A user at `portal.maxConnections` now receives `421 Maximum number of connections exceeded` instead of `530`, without counting as a failed login. FTP sessions are always released.
- **Read-only MCP with personal tokens**: The MCP service at `/mcp/` accepts personal access tokens, generated in the Monitor user menu (or OAuth 2.0 access tokens, see above). A token reads only what its owner can access. On once `MONITOR_PUBLIC_URL` is set.
- **MCP lists destinations**: `ecpds_list_destinations` (also `GET /api/operations/v1/destinations`) returns the destinations the token's owner may read, with status, queue and bad transfer count, filtered by name, country, state and status.
- **MCP overview, queue, transfers and hosts**: `ecpds_get_overview`, `ecpds_get_queue`, `ecpds_search_transfers`, `ecpds_get_transfer` and `ecpds_get_hosts`, also as REST routes, report health, waiting files, delivery and failing hosts.
- **MCP destination and host properties**: `ecpds_get_destination_properties` and `ecpds_get_host_properties` show settings, address, login, directory, options and script. Passwords are never returned and hidden options show `********`.
- **MCP traffic, change log, acquisition and data users**: `ecpds_get_destination_traffic`, `ecpds_get_global_traffic`, `ecpds_get_portal_traffic`, `ecpds_get_change_log`, `ecpds_get_acquisition` and `ecpds_get_data_user`.
- **MCP prompts and usage report**: Seven ready-made prompts (`daily_check`, `problem_destinations`, `why_is_it_late`, `what_changed`, `acquisition_check`, `weekly_report`, `was_it_delivered`) and `jq` commands for usage reports.
- **MCP with several Monitors**: `MONITOR_PUBLIC_URL` on the Master (or `[OperationalApi] audience`) can list several Monitor public addresses, separated by commas. A token is accepted only by the Monitor the user was signed in to.
- **Assistant inside the Monitor**: The assistant is used only in the Monitor **Assistant** widget, linked to the signed-in user's session by a short-lived read-only token, with no separate login or consent. See [Model and chat assistant](assistant.md).
- **Search on file metadata**: `meta.<name><op><value>` rules select transfers by metadata. The Data Portal has a **Metadata search** panel and `GET /ecpds/data/search/<destination>`, limited by `[DataFileAccess] searchMaxDays`, `searchMaxResults`.
- **Map viewer**: GeoJSON, GeoTIFF, GeoPackage, Shapefile, GRIB, NetCDF, ODIM and Zarr files get a map icon beside the Inspector eye in the Data Portal, showing the geographic extent over a self-hosted basemap (no external map service).
- **GeoJSON drawn on the map**: For a GeoJSON file of up to 2 MiB (5,000 features, 300,000 vertices) the map viewer also draws the points, lines and polygons. Larger files show the extent only.
- **GeoTIFF and COG drawn on the map**: For a raster in EPSG:4326 or EPSG:3857 the map viewer also draws a low-resolution picture (at most 512 pixels on a side), bounded by the `tiffPreview*` inspector settings.
- **Inspector in the Monitor**: The destination page has an Inspector Guide button, left of the column selector. The Guide is one page shared by the Monitor and the Data Portal.
- **Zarr with Zstandard**: Zarr stores compressed with Zstandard, alone or inside Blosc, now get a map extent. OpenECPDS decodes Zstandard itself, without a native library.
- **Open data demo destinations**: Six stopped destinations (`demo_dwd_opendata`, `demo_noaa_oisst`, `demo_noaa_cpc`, `demo_natural_earth`, `demo_geotiff`, `demo_columnar`) retrieve small public files for the inspector and the map viewer when started.
- **More inspectors**: The Inspector reads Zarr, ODIM, Parquet, ORC, Avro, Arrow, SQLite, GeoPackage, Shapefile, GeoTIFF/COG, JPEG 2000, JSON, GeoJSON, XML, archives, compressed files, PDF and Office documents (bounded by `[Inspection]`).
- **FTP performance**: The number of FTP threads follows `maxConnections` (`maxThreads=0`), and the `[FtpPlugin] socketBuffer` option sets the send and receive buffers of the data sockets (default: `[Other] buffer`, `0` for the system default).
- **FTP temporary files**: Files whose name starts with a dot, such as the temporary name of an upload, are listed by `LIST`, `NLST` and `MLSD` without `-a`. A failed `RNTO`, `SIZE` or `MDTM` logs its cause in the Mover log.
- **Retrieval by chunks**: A very large file is retrieved in parallel chunks and a failed chunk is resumed. Set `retrieval.chunkSize` on an acquisition or source Host (`sftp`, `http`, `ecauth` modules; `ecauth` needs 5.7.0).
- **Azure authentication**: The Azure module authenticates as a Microsoft Entra ID service principal when `azure.tenantId` is set (client secret or `azure.clientCertificate`), so a credential limited to one container can replace the account key.
- **SFTP authentication failures**: A failed SFTP authentication now reports the login, the methods tried and offered, the private key source and whether a password is set. Secrets are never shown.
- **SFTP performance**: The `[SshPlugin]` options `windowSize`, `maxPacketSize` and `socketBuffer` tune the SSH window, packet size and socket buffers. A client that jumps far ahead in a file does not make the Mover read the bytes in between.
- **HTTPS downloads**: Files are not compressed on the fly when a client accepts gzip, which limited a download to about 70 MB/s per stream. Only text content is compressed; `[HttpPlugin] compressionTypes` changes the list.
- **Monitor pages**: With `WEB_RESOURCES=yes` in `monitor.cnf`, the Monitor reads its JSP pages from a directory filled from the jar (or from the directory given), so that a page can be patched on a running system.
- **FTPS dissemination speed**: The FTPS transfer module no longer limits a transfer to about 25 MB/s: its buffers are now 64 KB instead of 1 KB. The FTP host option `receiveBuffSize` now sets the receive buffer.

## open-ecpds 8.5.1-14122026

- **Monitor on Spring**: The Monitor is rebuilt on Spring MVC 7 and Jakarta/Jetty EE11, replacing Struts/Tiles. POST and CSRF protection is now enforced, and downloads and error dialogs are unified across the transfer, destination and basket pages.
- **File Inspector**: Users can inspect the metadata of authorized, available files from the destination, Data Transfer and Data File pages. A running inspection shows progress, elapsed time and a Complete, Incomplete or Cancelled result.
- **GRIB inspector and indexes**: the inspector and indexes match ecCodes 2.50.2 on the tested ECMWF open data, including IFS and AIFS wave forecasts (`wave`, `waef`), ensemble mean and spread, probability forecasts and IFS 0.1° intervals.
- **Acquired GRIB indexes**: setting `scheduler.gribIndex="yes"` in destination Options (default `no`) creates an index for each acquired GRIB file. The Data Portal serves the index and supports byte-range downloads.
- **Operational Event Routing**: administrators choose Splunk, OpenTelemetry or both per event category under **System Configuration → Operational Event Routing**, without a restart. A **DUP** event reports files found again.
- **Data Portal direct uploads**: Eligible FTP, FTPS, SFTP, S3, HTTPS REST and WebDAV uploads stream directly from the User Data Mover to the Target Data Mover. The Master still authorizes and accounts for them, so large uploads scale better.
- **SFTP session lifetime**: The Data User options `portal.idleTimeout` and `portal.closeAfterLastChannel` close idle sessions or those whose last channel has closed, freeing the connection slot. The Mover log shows channels.
- **Incoming connection duration**: The Monitor shows the duration measured by the Mover, so a clock difference between Monitor and Mover no longer displays `0ms`.
- **Host credential rotation**: Authorized operators stage, test and activate new SFTP credentials for approved endpoints while the destination is stopped, with grants managed per destination. `secretStore=openbao` selects OpenBao.
- **S3 signing secrets**: New secrets are stored Base64-encoded by default. Set `[DatabaseEncryption] enabled=yes` to encrypt newly saved secrets.
- **Contacts API**: `GET /ecpds/v1/monitoring/contacts` returns 35 days of destination-association history with current destination metadata and contact addresses. It requires the `monitoringContactsList` permission.
- **Destination metadata**: Concurrent edits are detected instead of overwritten.
- **Data Portal pages**: The portal home and page templates are packaged JSP views, so the `homeFile` and `portalFile` settings are no longer used.
- **Development credentials**: Development containers create private credentials automatically, and new databases receive generated initial account passwords. `make dev-secrets` keeps existing credentials unless you explicitly regenerate them.
- **FTP listings**: The FTP server logs its sessions and no longer offers `MODE Z`, which made lftp truncate large listings. A listing that cannot be completed ends with `451`.
- **S3 and WebDAV listings**: S3 listings are paged, sorted and cached per user for a few seconds (`s3ListCacheTimeout`, `s3ListCacheSize`, `s3ListCacheMaxEntries`). S3 and WebDAV report failures instead of returning an empty or partial list.
- **Destination Data Transfers listing**: The new index `listTargetIndex` avoids a slow sort for destinations with many transfers, and a database failure no longer returns a truncated list.
- **Destination creation**: Country and Owner are mandatory and validated, and a failed save shows the database error instead of a generic message.
- **Host deletion**: Deleting an old Host no longer times out or blocks the Scheduler, and the Monitor shows the real error if it fails.
- **Database schema update**: Credential rotation and GRIB indexes add tables, columns, triggers and an index, and need matching Master and Mover versions. Rotation grants need the `/do/user/rotationGrants/` Web Resource.

## open-ecpds 8.3.0-22112026

- **HTTPS multipart downloads**: Unused range tickets are cancelled on failure, interrupted transfers are accounted for, and multipart requests are limited to 128 ranges by default.
- **FTPS client**: Apache Commons Net replaces ftp4j. Encrypted FTP now fails if the server rejects private data-channel protection.
- **Standalone security bootstrap**: Each installation gets its own generated account, API, database and service credentials, with protected credential files and internal RMI mutual TLS by default. See [Standalone access](getting-started/standalone.md#access).
- **Component and development credentials**: Component image defaults contain no fixed demo passwords or shared secrets, local development generates private credentials, and image builds reject RPMs containing recognised key paths.
- **Local account passwords**: Web User and Data User logins migrate to Argon2id, with write-only Monitor forms and separate encrypted S3 credentials. See [local passwords and S3 setup](administration/local-passwords.md).
- **CLI upload result**: Successful uploads now return success, and failed uploads no longer remove the source when `-remove` is used.
- **Dependency updates**: MariaDB Connector/J, Nimbus JOSE JWT and jsoup updated.

## open-ecpds 8.3.0-20112026

- **Opt-in Host credential rotation**: Authorised Destination operators stage, test and activate OpenBao-backed credentials for SFTP, FTPS, HTTPS, WebDAV, S3, Azure and GCS endpoints over mutually authenticated connections.
- **Native Kubernetes deployment**: Checked-in Kustomize profiles replace Kompose-generated manifests, with local, dynamic and existing storage options and optional OpenBao Agent integration. See the [Kubernetes guide](deployment/kubernetes.md).
- **Local OpenBao startup**: Standalone launchers generate development TLS certificates on first use and keep existing ones; vault initialisation and unsealing are manual. See [Standalone OpenBao](deployment/standalone-openbao.md).
- **Faster HTTPS download setup**: The Data Portal resolves file metadata and ETag together and requests multipart range tickets in one Master call, keeping version checks, quotas and throttling.
- **Typed SQL parameters**: Database request templates can bind typed values by name; existing requests are unchanged. See [Database requests](contributing.md#database-requests).
- **One-way destination replication**: An HTTP acquisition Host can replicate a remote OpenECPDS destination using Aviso inventory and replay, with durable checkpoints. It is opt-in and does not propagate deletions.
- **Standalone Aviso demo**: Adds an `aviso_demo` upload destination for the `test` Data Portal user, independent of MQTT. See the [walkthrough](getting-started/standalone.md#try-aviso-watch-and-replay).
- **MQTT notifications and event history**: Adds `mqttEventJson` bindings, inline Base64 content and CloudEvents with durable delivery via `mqtt.cloudEvents`. `notification.captureMode="strict"` saves events atomically with transfers.
- **Optional DissFTPd shared-key authentication**: The FTP module supports per-account HMAC-SHA256 challenge-response through `ftp.sharedKey`. Accounts without a key are unchanged; once a key is set, login requires it.
- **OpenTelemetry Journal admission**: Adds memory and per-database-owner limits and a `journalMaxEventBytes` limit on serialised event size, shown in the Monitor. See [Durable database journal](event-logging/overview.md#durable-database-journal).
- **MQTT notification event reference**: Documents NTF fields with Splunk and OpenTelemetry examples. See [NTF fields](event-logging/ntf-fields.md).
- **Opt-in WIS2 acquisition profiles**: The bundled `wis2` profile, selected with `http.mqttProfile="wis2"`, reads WIS2 inline content and verifies SHA-256, SHA-384 and SHA-512 digests before retrieval completes.
- **Build JDK**: Switches to Oracle GraalVM JDK 25.0.5.1.

---

## open-ecpds 8.2.2-27102026

- **Database-backed MQTT Activity**: Publication activity is saved to the database asynchronously, independently of MQTT delivery and the OpenTelemetry Journal, with configurable limits and purging.
- **OpenTelemetry Journal in Operations**: The Operational Event Journal moves from Admin Tasks to Operations, where operators view queue health and pause or resume collection and delivery at `/do/monitoring/eventjournal`.
- **ECCMD directory/gateway extension**: Explicit registrations provide ECCMD user lookup and ECaccess gateway transfers independently of core authentication. See [ECaccess user directory](administration/ecaccess-identity.md).
- **Bounded operational-event journaling**: Database admission runs off operational threads with configurable per-owner limits. When queues are full or the database fails, new telemetry is dropped; the Monitor shows dropped admissions.
- **Per-signal resource attributes**: `ECPDS_OTEL_LOGS_RESOURCE_ATTRIBUTES`, `ECPDS_OTEL_METRICS_RESOURCE_ATTRIBUTES` and `ECPDS_OTEL_TRACES_RESOURCE_ATTRIBUTES` override shared resource keys per signal.
- **Optional physical system locations**: The Master collects SNMP `sysLocation.0` values from explicit mappings or component inventory within approved CIDRs, and shows them in topology boxes and Data Mover details. Off by default.
- **Consistent message formatting and previews**: Login phrases and System Messages offer opt-in restricted Markdown, with plain text by default, and System Message dialogs show a live preview. Long messages wrap on mobile.
- **Login Page Content**: A shared administration editor manages phrases, documentation articles, ordering and visibility for the Monitor and Data Portal login pages, with audience-specific previews.
- **Extension-owned transfer options**: Optional modules register their own transfer options, defaults and help, which the Monitor merges into one catalogue. ECaccess options live in its extension with unchanged names and defaults.
- **Optional OTLP certificate-validation bypass**: `[OpenTelemetry] tlsVerify=no` disables certificate checks for OTLP exporters only, with a warning. Intended for temporary testing; it cannot be combined with client-TLS credentials.
- **OpenTelemetry SDK diagnostics**: SDK export diagnostics, including authentication, TLS and connection errors, now go to `master.log` through a dedicated logger.
- **Traffic/rates date ranges**: Destination Traffic, Global Data Rates, Portal Traffic and Transfer Rates gain a **Custom range** calendar popup next to the Period presets. It filters charts, tables and summary cards together.
- **Monitor missing-session diagnostics**: Authorisation conditions without a session user evaluate as false with one DEBUG message per request, instead of repeated ERROR messages. Genuine authorisation errors are handled as before.
- **Shared Chart/Table searches**: Arrival Chart, Transfer Chart, Transfer Rates and Transfer Timeline keep one search across Chart and Table views, with a clear button and match count. Charts, cards and CSV exports follow it.
- **Delay Notification updates**: Clicking a cycle header cycles its cells through Definite, Possible and cleared. Product Descriptions have a **Show in Delay Notification** option, on by default.
- **Product generation timing label**: The label *On schedule / slightly late* is renamed *Slightly late (≤60m)*. Delay Notification uses the same step-based status as the product summary page.

---

## open-ecpds 8.2.1-20102026

- **Optional ECaccess gateway transfers**: The ECaccess module moves to `ecpds-ecaccess`, adding ECCMD discovery, gateway failover and load balancing, resumed transfers and file operations. See [ECaccess gateway transfers](transfer-modules/ecaccess.md).
- **Optional ECaccess identity extension**: The `ecpds-ecaccess` adapter provides ECCMD password/passcode authentication and ECUser import. Account authorisation stays in the core; failures never fall back to local passwords.
- **Identity extension SPI**: Optional, explicitly configured authentication and user-directory providers allow external credential validation and ECUser lookup without forking the Master. Disabled providers change nothing.
- **OpenID Connect Monitor login**: An opt-in sign-in button uses the OIDC authorisation-code flow with PKCE and maps verified identities to existing active local accounts. Off by default; no automatic provisioning.
- **Local OpenTelemetry testing**: `make start-otel`, `stop-otel` and `logs-otel` manage an opt-in Docker Collector that prints decoded telemetry, and a new Eclipse launch group starts it with a Master.
- **Incoming transfer tracing**: With transfer tracing enabled, completed portal transfers and immediate `ecpds` uploads produce a sampled `ecpds.portal.transfer` span, and INH logs carry trace IDs.
- **Distributed tracing**: Optional sampled traces link Master scheduling to Mover execution, including Continental Movers, for transfers and DataFile retrievals. Only the Master needs OpenTelemetry access; off by default.
- **Destination Host history**: The Destination Change Log now records Host allocation, removal, priority changes, enable/disable and deletion, including changes to shared Hosts. See [Change Log](monitor-ui/destinations.md#change-log).
- **OpenTelemetry configuration**: OTLP connection settings can be exported in `master.cnf` for Java to inherit, and log-batching defaults live in `[OpenTelemetry]` in `ecmwf.properties`.
- **OpenTelemetry application metrics**: Optional Master-side OTLP counters, histograms and gauges cover dissemination, retrieval, portal transfers and globe KPIs, enabled independently of tracing.
- **Operational Event Journal administration**: A three-tab Admin Task covers health, event collection and queued delivery, with audited pause/resume controls and configurable backlog thresholds.
- **Native OpenTelemetry operational events**: All seven event categories can be exported as OTLP log records, independently of `splunk.log`. An optional database journal using the `OPERATIONAL_EVENT` table persists events before export.
- **Monitor contextual help and Host activity**: Adds explanatory panels and topic Guide buttons, including Destination limits/failover and alias-routing guides. Host indicators distinguish discovery, retrievals and dissemination.
- **Monitor character encoding**: Tiles and Struts descriptors declare UTF-8, fixing corrupted non-ASCII page titles.
- **Prometheus cardinality**: Shipped JMX exporter configurations exclude per-transfer `Transfer:*` MBeans to prevent unbounded series growth; diagnostics remain in Hawtio/Jolokia.
- **Prometheus: Destination metric labels**: Destination metrics use stable names with a `destination` label, for example `Destination_TransferCount{destination="HIE"}`. See [Exporting JMX Metrics](monitoring/jmx-export.md#prometheus-and-grafana).
- **Host connection limits**: Acquisition retrievals respect the Host's Max Connections as well as the Destination maximum. Limits are per Destination by default; `ectrans.sharedConnectionLimit="true"` shares them across Destinations.
- **Retrieval socket diagnostics**: Acquisition GETs can record socket statistics, and Network Weather and transfer details show retrieval, dissemination and unidentified measurements separately.
- **Acquisition: size checks**: `acquisition.skipPostRetrievalSizeCheckPattern` skips the remote size query and validation for matching files. `acquisition.allowSourceSizeMismatchPattern` allows a catalogue/source size mismatch.
- **Acquisition listing metadata and preview**: CSV, JSON, XML, STAC and S3 inventory listings support size extraction, and **Parse Preview** under **Test on Server** shows parsed names, sizes and timestamps. Sizes accept `KiB`..`EiB`.

## open-ecpds 8.2.0-16102026

- **Live ECPDS Earth: flyover and fullscreen controls**: A new airplane icon starts a 3D camera tour between active transfer locations, respecting the Host Type filter. The action toolbar stays available in fullscreen.
- **Network Weather**: The page `/do/admin/networkweather` shows recent delivery and retrieval conditions between Data Movers and Hosts from transfer outcomes, socket measurements and optional TCP/MTR probes, with a **Live Earth** overlay.
- **Storage Lifecycle Policies**: The page `/do/admin/storagepolicies` defines, orders and tests storage policies, shows dry-run estimates and savings, and sets per-file holds. Opt-in enforcement removes redundant replicas.
- **Monitoring: Delay Notification**: The page `/do/monitoring/delaynotification` sends one notice for all products and cycles affected by a delay, with a Definite/Possible matrix, timing filters and editable text.
- **Product Messages: Markdown**: Delay/Resumed messages are now Markdown by default, with a live preview. Direct sends from the Master are formatted HTML, and existing notices keep their format.

## open-ecpds 8.2.0-12102026

- **Standalone test accounts and Operations access**: The test database adds an `operator` account with all destinations and Operations but no administration. Current standalone installations use [generated credentials](getting-started/standalone.md#access).
- **Monitor navigation: Operations landing page**: The start-page **Monitoring** card becomes **Operations** and opens `/do/operations`. Existing `/do/monitoring*` URLs are unchanged.
- **Destination Metadata contacts**: Contact emails for Delay Notification, notifications, missing-contacts reports and REST/JMX lookups now come from destination metadata fields of type `email`, `contact` and `mail-group`, not XML attachment files.
- **Live ECPDS Earth and maps: Cloud target geolocation**: Cloud targets (AWS, Google Cloud Storage, Azure) are now placed at their provider region, with provider badges and labels on the globe and host maps. Master and Monitor must be upgraded together.
- **Standalone image: Hawtio, Jolokia and Prometheus**: The all-in-one image includes the Hawtio JMX console and Prometheus JMX exporters on ports `9404`, `9405` and `9406`.
- **TLS certificate deployment: OpenSSL-compatible PFX files**: Incompatible PKCS#12 keystores are automatically repackaged in an interoperable format when Master, Monitor or Mover HTTP/MQTT services start, so Hawtio and OpenSSL work without `-legacy`.
- **Administration: Scheduler Traffic**: The read-only page `/do/admin/schedulertraffic` shows current Master scheduler workers, with a Proxy/Backup/Replication switch, filtering, sorting and refresh.
- **Data transfers: Delivered filename and search**: Transfers record the module-reported remote filename when it differs from **Target**. An optional **Delivered** column and a `delivered=` filter apply to `DONE` transfers only.
- **Live ECPDS Earth: 24-hour traffic KPI and event delivery**: The **24H TOTAL** KPI uses continuous byte accounting with separate counters per Host type. Globe event queues are retryable, so short transfers are kept.
- **JMX monitoring: Hawtio/Jolokia and Prometheus integration**: A Hawtio container replaces the HTML JMX adaptor for Master, Monitor and Mover. An opt-in Prometheus JMX exporter supports Grafana dashboards.
- **Opsview: targeted login-token refresh**: Opsview calls refresh the login token and retry only on `401 Unauthorized`; other errors are reported on the first attempt.
- **Live ECPDS Earth: Host type filter and Continental Mover markers**: A Host Type filter replaces the Dissemination/Acquisition toggle, and Replication, Backup and Proxy transfers appear as arcs. `proxy.root` places a Proxy Host's marker.
- **Live ECPDS Earth: 2D map view**: A new toggle switches the globe to a flat 2D map and back, remembered per browser.
- **Dissemination "Test on Server" resolves transfer-specific placeholders**: Testing a Dissemination Directory template or script using `$dataFile[…]` or `$dataTransfer[…]` tokens offers a DataTransfer picker or a manual-values form.
- **System Messages**: The admin page `/do/admin/systemmessages` defines time-bounded warning/maintenance banners with severity and start/end times. They show on the Monitor landing page and Data Portal and hide on expiry.
- **REST API: monitoring summary endpoints**: `GET /v1/monitoring/summary` and `GET /v1/monitoring/summary/{product}` are added, and existing summary endpoints gain filters and `statusCode`/`statusLevel`. All need `monitoringSummaryList`.
- **Monitoring: page showing every product/cycle at once**: `/do/monitoring/summary/` now lists every cycle for every product in one table, with a sortable **Prod.** column and an **All Cycles and Products** button on `/do/monitoring`.
- **Product monitoring: Email Notifications and `{{CYCLES}}`**: An **Email Notifications** card offers **Delay Notification** and **Legacy Email Actions**. Grouped Product Messages support `{{CYCLES}}` with compact or full cycle lists.
- **Destination Metadata: Opsview notes export and Markdown fields**: Fields gain **Include in Notes**, an **Export Notes** button for Opsview, a `markdown` type, default values and an **Editable at destination level** flag.
- **REST API: permission to control export of sensitive fields**: The `showSensitiveInfo` Service Permission controls sensitive fields in REST responses. Data User and Web User passwords are never returned.
- **REST API: manage Web Users**: The `v1/web/user/add[2]`, `v1/web/user/list` and `v1/web/user/del/{id}` endpoints manage web accounts, gated by Web Users permissions. New users have no ACL category until an administrator assigns one.
- **Dependency and build updates**: log4j, MariaDB JDBC, Apache HttpClient and jsoup updated, and the `net.i2p.crypto:eddsa` dependency removed in favour of the JVM's EdDSA.

## open-ecpds 8.2.0-17092026

- **Separate control-channel shared secrets**: `rccSharedSecret` authenticates the `mover/*`/`master/*` REST/JSON channel of Proxy/Continental Data Movers, and `cliSharedSecret` the `ecpds` CLI socket. Both are disabled by default.
- **S3/Azure Memory Estimator**: The Host page has a **Memory Estimator** button for S3 and Azure hosts. It estimates peak heap use per transfer, and for concurrent transfers, across file sizes, using the editor's unsaved module properties.
- **HTTP module rate limiting**: `http.minRequestInterval` paces outgoing requests to avoid overwhelming or being banned by a slow site. `429` and `503` responses are retried, honouring `Retry-After` or using exponential backoff.
- **Dissemination Host max-connections indicator**: Destination pages show a warning or info icon when a Host's Max Connections differs from the Destination's, since the lower of the two applies.
- **System Topology**: The page `/do/monitoring/topology` shows a live diagram of the deployment (Master Server, database, Data Movers, Monitor), grouped by host machine, with down Data Movers greyed out and a configurable auto-refresh.
- **Live ECPDS Earth**: The 3D globe `/do/monitoring/globe` shows ongoing Dissemination and Acquisition transfers as arcs coloured by status, with KPI cards and a filter. Locations come from GeoIP, with `[GeoIP]` `forced.*` overrides.
- **Grouped monitoring pages**: A *Product Descriptions* entry can **"Group all cycles/times into one page"**. `/do/monitoring` then shows one pill coloured by the worst status, linking to a page such as `/do/monitoring/summary/GOPER`.
- **Product Descriptions & Tips**: The *Product Descriptions* page attaches a **Description** and **Tips** to a product, optionally per type. The Description feeds `{{DESCRIPTION}}` in "Products Delay"/"Products Resumed" messages.
- **Product exclusion filter**: The `/do/monitoring` product filter accepts comma-separated patterns, with `!` or `-` to exclude (`*ERA5T*, !*TEST*`). A **Products** panel lists every known product to hide or show it.
- **Embedded, version-matched documentation**: The documentation button now opens a copy built into the running release (served at `/docs/`), so users see documentation matching their version. It falls back to the online site if no embedded copy exists.
- **Properties/JavaScript separator fix**: Fixed a bug where saving a Host or Destination's Properties and JavaScript could lose part of the JavaScript and leave a garbled Properties entry.
- **Nested Properties and duration validation**: The Properties editor and server validate nested `key=value` entries in options such as `alias.pattern` and `scheduler.force`. Durations accept shorthand (`48h`, `30m`, `10s`) or ISO-8601.
- **Admin notification indicators**: A notification dot marks *Outstanding Transfers* in the admin pages and left-hand menu. A red badge on a Destination's *Outstanding* icon shows its unsuccessful transfer count, at no database cost.
- **Critical Password**: A dedicated **Critical Password** (at least 12 characters, stored as a SHA-256 hash), separate from the administrator login, confirms irreversible administrative operations. It is set under *Admin Tasks*.
- **Purge All Data**: The *Purge All Data* admin action requires a confirmation checkbox, the typed phrase `PURGE ALL DATA` and optionally the Critical Password. It hard-deletes all database records, then scans disks on every Data Mover.
- **Scheduler performance**: Queries behind the dissemination, acquisition, backup and replication schedulers are optimised, and connection-slot assignment balances load better under concurrency. Transmission waits if no server is free.
- **TLS certificate status indicator**: The *TLS Certificates* entry changes colour by certificate health across Movers and Monitors: red for expired, yellow for self-signed or expiring within 30 days. The status is cached for up to 1 hour.
- **HTTP/2 support**: The Data Mover and Monitoring UI HTTP plugins support HTTP/2 with HTTP/1.1 fallback via ALPN. `HttpPlugin.http2Enabled` (default `true`) can restrict them to HTTP/1.1. The Jetty thread pool idle timeout is 60 s.
- **S3 improvements**: `s3.region = "auto"` discovers the bucket region, and `s3.crossRegionAccess = "yes"` always discovers it upfront. `sts:AssumeRole` uses the global STS endpoint, overridable with `s3.stsRegion`.
- **Session monitoring**: The Current Sessions table on the Data User page now shows per-session Bytes In/Out, Downloads, Uploads and Protocol. A **Show Stuck** button lists HTTPS sessions open over 30 s with no streams started.
- **Proxy SSL fix**: Fixed SSL handshake failures when a Proxy Host certificate lacks the IP as a SAN (`trustAllCerts = true`).
- **Configurable ECtrans checksum algorithm**: `ectrans.checksumAlgorithm` (`MD5`, `SHA-1`, `SHA-256`, `CRC32`, `Adler32`) selects the checksum when `ectrans.createChecksum` is enabled. `ectrans.checksumExt` sets the sidecar extension.
- **Data retrieval diagnostics**: The `ecpds` command's `-waitfor` option prints details of transfers queued for retry while a group is in progress. It also lists files that ended in `FAIL` status, so the caller gets an explicit error.

## open-ecpds 8.1.0-24082026

- **Dependency and build updates**: GraalVM is 25.2.4-graalce. Jetty moves from 10.0.26 (EOL) to 12.1.12, removing several known CVEs. Apache Wink is replaced by Eclipse Jersey 3.1 and Jackson 1.x by 2.x. The Maven build has seven modules.
- **Standalone Docker image**: A new image (`docker/ecpds/standalone`) packages MariaDB, Master, Data Mover and Monitor in one container, started with a single `docker run`. All runtime data lives under one `/data` volume.
- **Multi-architecture Docker images**: Images are now built for `amd64` and `arm64` by building natively on each architecture and combining them into one manifest (`make manifest`). Single-architecture pushes remain available.
- **`ecpds` CLI distribution**: The `ecpds` client is bundled in the standalone container, published as a minimal Docker image (`ghcr.io/ecmwf/open-ecpds/cli`), and attached to each GitHub Release as `ecpds-amd64` and `ecpds-arm64` binaries.
- **Centralised TLS certificate management**: Administrators view, generate (self-signed or CSR), import (PEM, PKCS#12, JKS), download and deploy certificates to all Monitors and Data Movers (HTTPS and MQTT/TLS), with hot-reload.
- **SFTP/SCP incoming plugin**: The Data Portal now accepts SFTP and SCP uploads and downloads, built on Apache MINA SSHD, with password and public-key authentication.
- **WebDAV support**: The Data Portal supports WebDAV as an incoming and outgoing protocol, usable from clients such as Finder, Windows Explorer, `cadaver` and `curl`. WebDAV is also an ECtrans module for dissemination and acquisition.
- **Destination Metadata Framework**: Adds web-based editing, automatic form generation, REST API support and XML import for Destination metadata.
- **Host duplication**: Duplication is now type-aware. Dissemination, Acquisition and Proxy hosts offer a Destination picker, and all host types accept an optional **Nickname** for the copy.
- **Destination alias diagram**: The Monitor UI shows the full recursive alias hierarchy around a Destination, including conditional aliases annotated with their conditions.
- **Portal session recovery**: If the load balancer routes a request to a different Data Mover, the portal session is found on the original one and transferred, so users are not asked to log in again.
- **Web login with logout**: A dedicated web login replaces browser HTTP Basic Authentication and supports proper logout. Browsers and command-line clients (`curl`, `wget`) use separate flows, and existing clients keep working.
- **Portal Service modes**: Data Users now have a **Portal Service** field: **Standard Login** (default), **Open Access** (no login) or **Self-Service** (visitors register by email verification and receive personal credentials).
- **Self-service registration page**: Self-Service users get a page `/ecpds/register?user=<login>` that emails a verification link, then the activated credentials. Failed logins redirect to it, and the portal offers a registration link.
- **CORS preflight**: The data portal answers CORS preflight OPTIONS requests with the headers configured at data user level.
- **Login page improvements**: The login page has an on-screen numeric keypad for OTP, a show/hide password toggle, a clear button and an optional animated background (`loginAnimatedBackground` in `ecmwf.properties`).
- **User-initiated status icon**: A user icon in the Destination Transfers table and Transfer History marks status changes made by end users (e.g. Stop or Requeue), as opposed to the scheduler.
- **S3 multipart memory fix**: `s3.queueCapacity` (default 4) is honoured, and part buffers come from a fixed pre-allocated pool without copying. Peak heap per transfer is bounded by `(numUploadThreads + queueCapacity) × partSize` MB.
- **`ecpds` CLI data user authentication**: The `-user` and `-pass` options let unprivileged users authenticate against the user database. The Master checks destination access and the `put` or `delete` (`-purge`) permission.
- **API Client management UI**: A page under *Access Control* lets administrators create, edit and delete API clients. A generated secret is shown once and stored as a SHA-256 hash. Service Permissions use a guided picker or regex editor.

## open-ecpds 8.0.4-05072026

- **Data User CORS option**: A new CORS option at Data User level defines allowed origins (or `*`) for browser access to download endpoints, including preflight and ranged downloads.
- **Error and warning filters and badges**: Destinations, Hosts, Web Users and Data Users can be filtered by properties with errors or warnings, and Destinations and Hosts with problems show a red badge on their icons.
- **Requeue guard**: Transfers can no longer be requeued to Destinations with no enabled dissemination hosts, which avoids the `NoHosts` status.
- **Test on Server file preview**: The *Test on Server* panel previews live file content from a remote acquisition host to tune CSV, JSON or other parser settings. Detected URLs are editable, and a line count selector defaults to 5.
- **Acquisition run control**: On a Destination's *Hosts & Users* tab, each acquisition host shows a play button (run now) when idle and an interrupt button when running.

## open-ecpds 8.0.4-01072026

- **Python in Host editors**: Python formatting and testing are supported in the Host editors, with placeholder values taken from an existing transfer or entered manually.
- **Acquisition Console**: Acquisition Hosts have a console combining the Progress Console and listing output.
- **Data Mover availability**: Availability periods and overall statistics are now collected and displayed for Data Movers.
- **Configuration guides**: Guides for listing, authentication, connection, registration, acquisition and dissemination are available from the Hosts pages and underpin [Transfer Modules](transfer-modules/index.md) and Host Directory.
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
