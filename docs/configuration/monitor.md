# Monitor: ecmwf.properties

The Monitor's `ecmwf.properties` configures its Master connection, HTTPS web
interface, status calculations, login presentation and display defaults.
This reference includes options omitted from the shipped file, not just the
template's assignments.

See also the [Master](master.md) and [Data Mover](mover.md) references.
The Master's schedulers and the Mover's portal are configured in their own
processes, not here.

## File location and overrides

The source template is
[`etc/monitor/conf/ecmwf.properties`](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties).
Its RPM path is `/usr/local/ecpds/monitor/conf/ecmwf.properties`; the launcher
selects it with the `ecmwf.properties` JVM property.

Use `/etc/ecpds/monitor.cnf` or the container/service environment for launcher
values such as the Master address, listener ports and keystore password.
`${...}` placeholders in the template reference JVM properties or other
sections; they are not arbitrary environment-variable substitutions.

By default the JSP pages are read from the Monitor jar. To patch a page on a running
system, set `export WEB_RESOURCES=yes` in `/etc/ecpds/monitor.cnf` and restart the
Monitor once. It then reads the pages from `/usr/local/ecpds/monitor/htdocs` when that
directory holds them (`WEB-INF/jsp/spring/layout.jsp`, as in the ECaccess-J packages), or
else from `/usr/local/ecpds/monitor/webapp`, which is filled from the jar at start-up when
it is missing or empty. Changes made to the pages are picked up without a restart. Any
other value of `WEB_RESOURCES` is used as the directory instead. A directory that is not
empty must already contain `WEB-INF/jsp/spring/layout.jsp` (the Monitor refuses to start
otherwise). The directory keeps the pages it already holds when the Monitor is replaced by another build. To use the pages of the
running build, empty the `webapp` directory (or unset `WEB_RESOURCES`) before starting the Monitor.

The Monitor's Jakarta dependencies are isolated under
`/usr/local/ecpds/lib/monitor`. Build the Monitor RPM with
`IN_DEV_CONTAINER=true mvn package`.

The final `#include "${monitor.etc}/ecmwf.properties"` loads local overrides,
normally from `/etc/ecpds/monitor/ecmwf.properties`. **It is already an active
directive despite its leading `#`.** The include must not refer back to the
same file. See the [configuration syntax and loading rules](master.md#file-location-and-configuration-layers).

For example, a local override can change display preferences without copying
the complete template:

```ini
[MonitorPlugin]
productsToShowCount=15
productsToShowPeriod=72
authMode=password,otp

[Server]
globeImageryCacheDir=/var/lib/ecpds/monitor/globe-imagery
globeLabelsCacheDir=/var/lib/ecpds/monitor/globe-labels
```

Create persistent cache directories with write access for the Monitor service
account. Restart the Monitor after configuration changes unless the relevant
feature explicitly supports live updates.

### Overriding values in a container or Kubernetes deployment

The image contains the shipped `ecmwf.properties`; do not edit it inside a running
container, because the change is lost when the container is replaced. Instead,
supply a small override file that holds only the sections and keys to change, and
make it appear in the container as `/etc/ecpds/monitor/ecmwf.properties` (the
directory that `#include` reads). With Docker or Compose, use a read-only bind
mount of a file from the host. With Kubernetes, put the file in a ConfigMap (or a
Secret when it contains passwords) and mount it at that path, for example with a
`subPath` volume mount. Launcher-level values (addresses, ports, passwords passed
through `monitor.cnf`) are set as environment variables of the container instead.

### Applying and checking a change

1. Edit the override file and restart the Monitor (restart the container or pod).
   Most options are read once at start-up.
2. Look at the Monitor log after the restart. A file that cannot be found or parsed
   is reported as a warning (`Could not load configuration (file ... not found)`
   or `Could not load configuration (error on line: N)`). With debug logging
   enabled, each loaded file is listed (`Loading configuration file <path>`).
3. Confirm the effect of the option itself, for example through the feature it
   controls, using the description in the catalogue below. A misspelled section or
   key name is silently ignored, so check the spelling against the catalogue.

## Reading this reference

**Code fallback** is the reader's value when an option is absent; **shipped
value** is the explicit template assignment. A dash means no assignment.
Multiple fallbacks are listed separately where consumers differ. `null` means
no fallback value, and is not a promise that the option is optional. Java
expressions indicate context-dependent defaults; links identify their readers.
Credentials are not reproduced.

Rows marked **template entry** have no direct literal reader in this process's
reviewed sources. A template reference or shared entry is not necessarily an
active Monitor setting; named-socket and open-map readers are described below.

Names are case-sensitive. Use explicit suffixes such as `30s` or `5m` for
duration-reading options: bare configured durations are **hours**.
Plain numeric options have their own units. In particular:

| Setting | Unit or scope |
|---------|---------------|
| `[Monitor] delay` | Duration for external service-status reporting, not web-page refresh. |
| `[MonitorPlugin] refreshDelay` | Milliseconds between background destination-status refreshes. |
| `statusCalculatorTimeout`, `destinationProductStatusResetterTimeout` | Minutes; watchdogs for stuck background tasks, not HTTP request timeouts. |
| `productsToShowPeriod` | Hours ahead in the product-status window. |
| `productStatusEventMaxAge` | Days. |
| Socket timeouts | Milliseconds. |

### What an empty or invalid value does

A key written without a value (for example `maxThreads=`) is not the same as an
absent key.

- **Text options:** the empty text is used, not the fallback. For options where
  empty means "work it out automatically" (such as the empty public URLs in
  `[DataPortal]`), this is the documented behaviour.
- **Number and duration options:** an empty or unreadable value is ignored and
  the fallback is used.
- **Yes/no options:** only `yes` and `true` (any letter case, with or without
  double quotes) mean yes. Any other value, including an empty one, `no`,
  `false`, `on` and `1`, means no. An absent key uses the fallback.

Delete the line to return to the fallback.

## Important distinctions

`[Monitor] activated` controls external monitoring integration. It does **not**
enable or disable the browser UI. `[MonitorPlugin] statusCalculator` controls
background status calculations.

`authMode` chooses which credential methods the login form displays
(`password`, `otp` or `password,otp`). It does not disable server-side
authentication or configure the OTP provider. See
[TOTP Authentication](../administration/totp.md).

`wantClientAuth=yes` asks for optional TLS client certificates; it does not
require clients to present one. The template flags `checkIsSecure`
and `production` have no direct readers in the current Monitor implementation;
they must not be treated as HTTPS enforcement or security-hardening switches.
See [TLS Certificates](../administration/certificates.md).

The Monitor uses both `[MonitorPlugin]` and selected `[HttpPlugin]` settings:
the latter controls shared Jetty sizing and HTTP/2 settings. TLS stores can
also be overridden by `[HttpPluginSSL]`.

The template entry `[MonitorPlugin] destinationsPerColumn=25` has no reader in the current code; use `destinationsPerPageOrColumn` to change how many destinations are shown per page or column.

`[Server] eventRepository` and `[StorageRepository] eventSize/eventDelay` are
template entries shared with the other services, not controls for the Master's event journal.
Configure operational-event export and journaling on the
[Master](master.md), not the Monitor.

## Option catalogue

This includes web UI readers and the shared infrastructure used by the Monitor.
Optional integrations do not become active merely because their options are
listed. File-content settings take a path when configured; their fallback is
content, not a path.

### Feature-specific sections

The MCP endpoint (on by default once `MONITOR_PUBLIC_URL` is set) and the
optional assistant widget have their own settings and browser-security
requirements; their complete Monitor settings and setup are documented in the
[MCP guide](../mcp.md):

| Section | Purpose | Detailed reference |
|---------|---------|--------------------|
| `[Mcp]` | MCP starts automatically when its runtime is installed and `MONITOR_PUBLIC_URL` is set; `enabled=false` (or `MCP_ENABLED=false`) switches it off, and `MCP_ENABLED=true` makes the Monitor refuse to start when the MCP runtime (`ecpds-mcp.jar`) is missing. `configurationFile` is the optional properties file (`MCP_CONFIG`); when `MCP_CONFIG` is not set the Monitor uses `/etc/ecpds/mcp.properties` and ignores it if that file does not exist. | [Optional build](../mcp.md#optional-build) |
| `[AssistantEmbed]` | Enables the optional assistant iframe. `enabled` (shipped `false`; also requires `[Mcp] enabled`) switches it on. `monitorOrigin` and `assistantOrigin` are exact HTTPS origins, for example `https://monitor.example.org` and `https://assistant.example.org`: scheme and host only (no path, query or user name, and no `:443`), two different hosts that share the same parent domain. If either origin is empty or invalid, the widget stays off. | [Optional Monitor assistant widget](../mcp.md#optional-monitor-assistant-widget) |
| `mcp.properties` (file named by `MCP_CONFIG` or `[Mcp] configurationFile`) | Optional limits of the MCP service: `idleTimeoutSeconds`, `maxSessions`, `maxConcurrent`, `maxQueue`, `authCacheSeconds`, `requestTimeoutSeconds`, `maxRequestBytes`, `assistantSessionSeconds`, `assistant.enabled`, `knowledge.enabled`, `oauth.issuer` (or the environment variable `MCP_OAUTH_ISSUER`), `oauth.scope` (or `MCP_OAUTH_SCOPE`), `assistantConfig.systemPromptFile`, `assistantConfig.toolCallsPerReply`, `assistantConfig.resultBytes`, `minimumApp.ios` and `minimumApp.android`, plus `publicUrl`. These are not `ecmwf.properties` options; defaults and ranges are listed in the MCP guide. | [Optional settings of `mcp.properties`](../mcp.md#quick-start-personal-tokens-only) |
| `[OperationalApi]` | Personal access tokens (limits, lifetimes) and mobile-application pairing are configured in the **Master's** `ecmwf.properties`, not in the Monitor's. The Monitor only needs `MONITOR_PUBLIC_URL` to be set. | [Master reference](master.md), [Personal access tokens](../mcp.md#personal-access-tokens), [Pairing a mobile application](../mcp.md#pairing-a-mobile-application) |
| `[HostPasswordRotation]` | `monitorEnabled` (shipped `true`) and `allowPlaintextCallbacks` (shipped `yes`): same options as in the Master's file, used by the credential-rotation feature. Restart the Monitor after changing them. | [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement) |

<!-- BEGIN PROPERTY CATALOGUE -->

### [CallBack]

Exported callback endpoint. `serverFactory` and `clientFactory` are Java socket-factory classes. This section also accepts the named socket overrides described below.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `clientFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:115](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L115) |
| `requireTrustedTls` | `false` | `yes` | [CallBackObject](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:88](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L88) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:83](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L83) |
| `port` | `9000` | `${Ports[callBack]}` | [CallBackObject:54](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L54) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:84](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L84) |
| `serverFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L117) |

### [DestinationActionForm]

Initial values for new/editable Destination forms, not retroactive changes to existing database records. Frequency and inactivity values use the form's millisecond representation; counts and size limits retain the Destination field semantics.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `dateFormat` | `yyyyMMdd` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `hostForSourceName` | Empty string | `${defaultSourceHostId}` | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `masterURLs` | Empty list | `${master.urlList}` | [DestinationEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditController.java) |
| `maxConnections` | `1` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `maxFileSize` | `-1` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `maxInactivity` | `0` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `maxPending` | `8000` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `maxRequeue` | `-1` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `maxStart` | `2` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `resetFrequency` | `1200000` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `retryCount` | `-1` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `retryFrequency` | `30000` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |
| `startFrequency` | `600000` | - | [DestinationEditorValues](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/DestinationEditorValues.java) |

### [ECauthModule]

ECauth connection and host-list cache. Durations control connection timeout, refresh polling, refresh frequency and cached-entry lifetime. Credentials here identify the ECauth service account.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `connectionTimeout` | `10000` ms (duration fallback) | - | [Tools:163](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L163); [Tools:253](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L253); [Tools:359](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L359) |

### [ECpds]

Remote Master registry host and port for the Monitor's management/data connection.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `host` | `null` (no reader fallback) | `${Login[masterServer]}` | [MasterManager:114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterManager.java#L114) |
| `port` | `6601` | `${Ports[master]}` | [MasterManager:114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterManager.java#L114) |

### [ECpdsClient]

ECpds socket-client read timeout in milliseconds. This is distinct from the server-side plugin timeout.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `soTimeOut` | `60000` | - | [ECpdsClient:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L103) |

### [ECpdsPlugin]

Master ECpds listener and request-processing behaviour. `checkPort` requires a privileged client source port when enabled. `SocketSoTimeout` applies to accepted request sockets in milliseconds. `resetDataTransferSchedulesByGroup` resets schedules on group completion. The section also accepts named socket options.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `host` | `Cnf.at("Login", "hostName", "localhost")` | - | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `port` | `Cnf.at("Ports", "ecpds", 6640)` | - | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |

### [ExecutorManager]

Opt-in virtual-thread execution for the shared executor. This is not a general scheduler concurrency limit.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowVirtualThread` | `false` | - | [ExecutorManager:79](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ExecutorManager.java#L79) |

### [HostActionForm]

Initial form values for Host creation/editing. Boolean form values use `on`/`off`; frequency values are milliseconds. These do not rewrite existing Hosts.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `acquisitionFrequency` | `600000` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `active` | `on` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `automaticLocation` | `on` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `check` | `off` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `checkFrequency` | `600000` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `mailOnError` | `off` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `mailOnSuccess` | `off` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `maxConnections` | `1` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `notifyOnce` | `on` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `retryCount` | `15` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |
| `retryFrequency` | `15000` | - | [HostEditController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/HostEditController.java) |

### [HostBean]

Host display/transfer-rate calculations. The defaults can be derived from the current transfer's sent-byte counters and duration; source links distinguish the calculation paths.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `duration` | `0` | - | [HostBean:996](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/HostBean.java#L996) |
| `duration` | `duration` | - | [HostBean:998](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/HostBean.java#L998) |
| `minSent` | `sent` | - | [HostBean:1000](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/HostBean.java#L1000) |
| `minSent` | `curSent` | - | [HostBean:1022](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/HostBean.java#L1022) |

### [HttpPlugin]

Jetty listener, pool, protocol and portal settings. Thread limits are counts; `idleThreadsTimeout` and `idleTimeout` are milliseconds; buffer/header limits are bytes. `http`/`https=-1` leaves that connector disabled. On Movers, S3 skew is seconds and S3 request limits are bytes; CORS and DNS mappings apply to portal paths. On the Monitor, only the shared Jetty/HTTP2 readers listed here apply; its HTTPS listener is in `[MonitorPlugin]`.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `http2Enabled` | `true` | - | [HttpPlugin:344](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L344) |
| `idleThreadsTimeout` | `60000` | - | [HttpPlugin:197](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L197) |
| `maxThreads` | `400` | - | [HttpPlugin:196](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L196) |
| `minThreads` | `40` | - | [HttpPlugin:197](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L197) |

### [HttpPluginSSL]

Optional explicit HTTPS store configuration. If this section exists, `keyStorePath` and `keyStorePassword` must be supplied: the normal `[Security]` fallback branch is not used. Trust-store values default to the selected key store; store type defaults to `PKCS12`.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `keyStorePassword` | `null` (no reader fallback) | - | [HttpPlugin:291](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L291) |
| `keyStorePath` | `null` (no reader fallback) | - | [HttpPlugin:284](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L284) |
| `keyStoreType` | `PKCS12` | - | [HttpPlugin:293](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L293) |
| `trustStorePassword` | `storePassword` | - | [HttpPlugin:322](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L322) |
| `trustStorePath` | `storePath` | - | [HttpPlugin:321](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L321) |
| `trustStoreType` | `storeType` | - | [HttpPlugin:323](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L323) |

### [InterruptibleRMIServerSideSocket]

Cleanup interval for server-side interruptible RMI socket state, in minutes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cleanupIntervalInMinutes` | `5` | - | [InterruptibleRMIServerSocket:355](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/interruptible/InterruptibleRMIServerSocket.java#L355) |

### [InterruptibleRMISocket]

Interruptible RMI stream-buffer pooling. Buffer size is bytes and buffer TTL is minutes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `bufferSize` | `65536` | - | [InterruptibleRMISocket:160](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/interruptible/InterruptibleRMISocket.java#L160) |
| `bufferTTLInMinutes` | `5` | - | [InterruptibleRMISocket:164](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/interruptible/InterruptibleRMISocket.java#L164) |
| `usePooledBufferedStreams` | `true` | - | [InterruptibleRMISocket:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/interruptible/InterruptibleRMISocket.java#L66) |

### [Inspection]

The file inspection runs in the Data Mover, which reads its limits. See [`[Inspection]` in the Data Mover configuration](mover.md#inspection).

### [Login]

Component identity, registration credential and addresses. `root` defaults to the hostname in normal service readers. Several utility readers use their own hostname/service fallback, so removing identity settings is not recommended. External/internal addresses are primarily consumed through template references and named socket sections.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `externalAddress` | No direct literal reader; template entry | `${Login[hostName]}` | [Template:36](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L36) |
| `hostName` | `InetAddress.getLocalHost().getHostName()` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149); [SystemTopologyService](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/services/monitoring/SystemTopologyService.java) |
| `hostName` | `localhost` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `hostName` | `null` (no reader fallback) | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [DestinationBean:1636](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/DestinationBean.java#L1636); [MonitorServer:119](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/monitor/MonitorServer.java#L119) |
| `internalAddress` | No direct literal reader; template entry | `${monitor.internalAddress}` | [Template:39](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L39) |
| `masterServer` | No direct literal reader; template entry | `${master.address}` | [Template:33](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L33) |
| `password` | `null` (no reader fallback) | `Protected value/reference` | [MonitorServer:129](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/monitor/MonitorServer.java#L129) |
| `root` | `Cnf.at("Login", "hostName")` | - | [MonitorServer:119](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/monitor/MonitorServer.java#L119) |
| `service` | `Cnf.at("Login", "hostName", InetAddress.getLocalHost().getHostName())` | `ECpdsMonitor` | [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149) |
| `service` | `ECpdsMonitor` | `ECpdsMonitor` | [MonitorServer:151](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/monitor/MonitorServer.java#L151) |

### [MasterManager]

Monitor-side cache of Master metadata. Enabling it reduces remote lookups but depends on callback/cache synchronization.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `useCache` | `false` | `${monitor.useCache}` | [MasterManager:65](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterManager.java#L65) |

### [Monitor]

External service-status integration, independent of the web monitoring UI. `activated` enables it, `debug` logs submissions and `dontSend` suppresses delivery. `delay` is a duration: the template's bare `120` means 120 hours, whereas the code fallback is five minutes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activated` | `false` | `no` | [MonitorManager:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L72) |
| `debug` | `false` | `no` | [MonitorManager:78](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L78) |
| `delay` | `300000` ms (duration fallback) | `120` | [MonitorManager:75](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L75) |
| `dontSend` | `false` | `no` | [MonitorManager:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L81) |

### [MonitorPlugin]

Monitor HTTPS, status calculation, display and directory-integration options. Watchdogs are minutes; refresh is milliseconds; product look-ahead is hours; product event age is days; `maxFormContentSize` is bytes. Product counts limit the normal display window, with grouped entries handled separately. LDAP settings are used by the optional directory lookup, not by the password/OTP form selector.

`contactsFileName`, when set, enables a five-minute CSV contact export for optional
Active Directory synchronization. The Monitor also persists its 35-day
product/cycle-to-destination history at `<contactsFileName>.destinations.json`;
keep that companion file on persistent storage, with its parent directory
writable by the Monitor. The history contains destination names and observation
times, not email addresses. The CSV resolves current metadata addresses for active
destinations. Without this option, association history is in memory only.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `authMode` | `password,otp` | `password` | [LoginController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/login/LoginController.java) |
| `checkIsSecure` | No direct literal reader; template entry | `yes` | [Template:133](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L133) |
| `compression` | `true` | - | [HttpPlugin:360](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L360) |
| `contactsFileName` | `null` (no reader fallback) | - | [MonitoringRequest:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/MonitoringRequest.java#L103) |
| `cookie` | `"ecpds" + httpsPort` | `ecpdsv2` | [HttpPlugin:220](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L220) |
| `destinationProductStatusResetterTimeout` | `15` | `20` | [MonitorContextLifecycle](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/MonitorContextLifecycle.java) |
| `destinationsPerPageOrColumn` | `46` | `46` | [MonitoringRequest:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/MonitoringRequest.java#L86) |
| `enabledProtocols` | `TLSv1.3,TLSv1.2` | `TLSv1.3,TLSv1.2` | [HttpPlugin:309](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L309) |
| `excludeCipherSuites` | `"SSL_RSA_WITH_DES_CBC_SHA", "SSL_DHE_RSA_WITH_DES_CBC_SHA", "SSL_DHE_DSS_WITH_DES_CBC_SHA", "SSL_RSA_EXPORT_WITH_RC4_40_MD5", "SSL_RSA_EXPORT_WITH_DES40_CBC_SHA", "SSL_DHE_RSA_EXPORT_WITH_DES40_CBC_SHA", "SSL_DHE_DSS_EXPORT_WITH_DES40_CBC_SHA"` | - | [HttpPlugin:328](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L328) |
| `extension` | Empty string | - | [ActiveDirectory:89](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L89) |
| `extraEmails` | `delay@my.domain` | - | [ActiveDirectory:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L86) |
| `htdocs` | `null` (no reader fallback) | `${monitor.htdocs}` | [HttpPlugin:192](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L192) |
| `https` | `-1` | `${Ports[https]}` | [HttpPlugin:203](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L203) |
| `initialiseEventHandler` | `true` | - | [HttpPlugin:385](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L385) |
| `ldapDomain` | `my.domain` | - | [ActiveDirectory:83](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L83) |
| `ldapHost` | `localhost` | - | [ActiveDirectory:77](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L77) |
| `ldapPassword` | Empty string | - | [ActiveDirectory:74](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L74) |
| `ldapPort` | `389` | - | [ActiveDirectory:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L80) |
| `ldapUser` | Empty string | - | [ActiveDirectory:71](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/ActiveDirectory.java#L71) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[externalAddress]}` | [Template:104](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L104) |
| `loginAnimatedBackground` | `true` | `true` | [LoginController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/login/LoginController.java) |
| `maxFormContentSize` | `200000` | - | [HttpPlugin:221](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L221) |
| `productStatusEventMaxAge` | `7` | `7` | [MonitoringEventHandler:69](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/monitoring/MonitoringEventHandler.java#L69) |
| `production` | No direct literal reader; template entry | `false` | [Template:137](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L137) |
| `productsToShowCount` | `10` | `10` | [MonitoringRequest:90](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/MonitoringRequest.java#L90) |
| `productsToShowHeaderCount` | `80` | `50` | [MonitoringRequest:93](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/MonitoringRequest.java#L93) |
| `productsToShowMonitoredOnly` | `false` | `no` | [MonitoringRequest:100](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/MonitoringRequest.java#L100) |
| `productsToShowPeriod` | `168` | `168` | [MonitoringRequest:96](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/controller/monitoring/MonitoringRequest.java#L96) |
| `refreshDelay` | `20000` | `20000` | [DestinationProductStatusResetterTask:77](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/monitoring/DestinationProductStatusResetterTask.java#L77) |
| `statusCalculator` | `false` | `true` | [MonitorContextLifecycle](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/MonitorContextLifecycle.java); [MonitoringOverviewController](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/monitoring/MonitoringOverviewController.java) |
| `statusCalculatorTimeout` | `15` | `15` | [MonitorContextLifecycle](https://github.com/ecmwf/open-ecpds/blob/master/ecpds-monitor/src/main/java/ecmwf/ecpds/master/plugin/http/spring/MonitorContextLifecycle.java) |
| `wantClientAuth` | `false` | `no` | [HttpPlugin:307](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L307) |

### [Other]

Shared utilities. `buffer` is an I/O buffer size in bytes; `ticketWaitDuration` is a raw millisecond timeout. `ecauthTokenCache` enables token caching. `dontCheckIp` bypasses the provider's client-address check during subscription. `tmp` appears in the templates but has no effect; the launcher sets the JVM temporary directory.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `buffer` | No direct literal reader; template entry | `131072` | [Template:186](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L186) |
| `tmp` | No direct literal reader; template entry | `${monitor.tmp}` | [Template:187](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L187) |

### [PluginList]

Network services started by the Monitor. The value is the Java class of the plugin, optionally followed by `@` and the path of the plugin's resources. The shipped `http` entry starts the web interface; removing it leaves the Monitor without a user interface. Restart the Monitor after changing this section.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `http` | No plugin definition | `ecmwf.ecpds.master.plugin.http.HttpPlugin@${monitor.lib}/plugin/http` | [Template:50](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L50) |

### [Ports]

Template port substitutions. Most keys are only referenced by listener sections and therefore have no independent code default. `ecpds` also has a direct client-reader fallback.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `callBack` | No direct literal reader; template entry | `${port.callback}` | [Template:45](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L45) |
| `ecpds` | `6640` | - | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |
| `https` | No direct literal reader; template entry | `${port.https}` | [Template:44](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L44) |
| `master` | No direct literal reader; template entry | `${port.master}` | [Template:46](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L46) |

### [RMIClientSocketFactory]

Socket settings for the RMI connections this process opens to other OpenECPDS services. `listenAddress` and `publicAddress` are the local and advertised addresses (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:99](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L99) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:100](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L100) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:97](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L97) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:98](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L98) |

### [RMIServerSocketFactory]

Socket settings for the RMI server sockets this process exposes to other OpenECPDS services. `listenAddress` is the address the sockets bind to and `publicAddress` the address advertised to clients (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:99](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L99) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:88](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L88) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:83](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L83) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:84](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L84) |

### [ResourceTracker]

Shared runtime-resource diagnostics. `defaultDebugFrequency` counts resource-close events between debug reports; it is not a time interval.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `defaultDebugFrequency` | `10000` | - | [ResourceTracker:45](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ResourceTracker.java#L45) |
| `enabled` | `true` | - | [ResourceTracker:42](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ResourceTracker.java#L42) |

### [ScriptManager]

JavaScript/Graal engine settings. `runningTimeout` and `longRunningTime` are milliseconds. `resourceLimits=0` leaves the statement limit disabled. Shared engines, compilation and virtual-thread execution are independent switches.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowExperimentalOptions` | `false` | - | [ScriptManager:96](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L96) |
| `allowVirtualThread` | `false` | - | [ScriptManager:101](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L101) |
| `engineCompilation` | `true` | - | [ScriptManager:98](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L98) |
| `longRunningTime` | `1000` | - | [ScriptManager:79](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L79) |
| `resourceLimits` | `0` | - | [ScriptManager:95](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L95) |
| `runningTimeout` | `10000` | - | [ScriptManager:76](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L76) |
| `useSharedEngine` | `true` | - | [ScriptManager:95](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L95) |
| `warnVirtualThreadSupport` | `false` | - | [ScriptManager:97](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ScriptManager.java#L97) |

### [Security]

Authentication, secret protection, socket TLS and optional HTTPS store defaults. SSL store readers can fall back to JVM `javax.net.ssl.*` properties; HTTPS has its own fallback path. The `JCE*` options (Master only) are listed in the [Master reference](master.md#security). `checkCertificates=no` disables certificate checks. See the TLS and control-channel guides before changing these values.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `SSLKeyStore` | `System.getProperty("javax.net.ssl.keyStore")` | `${monitor.etc}/ecpds-monitor.pfx` | [SSLSocketFactory:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L64) |
| `SSLKeyStore` | `null` (no reader fallback) | `${monitor.etc}/ecpds-monitor.pfx` | [HttpPlugin:296](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L296); [HttpPlugin:296](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L296) |
| `SSLKeyStore` | `System.getProperty("javax.net.ssl.keyStore", null)` | `${monitor.etc}/ecpds-monitor.pfx` | [HttpPlugin:296](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L296) |
| `SSLKeyStoreAlgorithm` | `System.getProperty("sun.SSL.keymanager.type", "SunX509")` | - | [SSLSocketFactory:76](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L76) |
| `SSLKeyStorePassword` | `System.getProperty("javax.net.ssl.keyStorePassword")` | `Protected value/reference` | [SSLSocketFactory:68](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L68) |
| `SSLKeyStorePassword` | `null` (no reader fallback) | `Protected value/reference` | [HttpPlugin:292](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L292) |
| `SSLKeyStorePassword` | `System.getProperty("javax.net.ssl.keyStorePassword", null)` | `Protected value/reference` | [HttpPlugin:292](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java#L292) |
| `SSLKeyStoreType` | `System.getProperty("javax.net.ssl.keyStoreType", "PKCS12")` | - | [SSLSocketFactory:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L72); [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java) |
| `SSLTrustStore` | `System.getProperty("javax.net.ssl.trustStore", KEY_STORE_PATH)` | - | [SSLSocketFactory:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L80) |
| `SSLTrustStoreAlgorithm` | `System.getProperty("sun.SSL.trustmanager.type", KEY_STORE_ALGORITHM)` | - | [SSLSocketFactory:92](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L92) |
| `SSLTrustStorePassword` | `System.getProperty("javax.net.ssl.trustStorePassword", KEY_STORE_PASSWORD)` | - | [SSLSocketFactory:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L84) |
| `SSLTrustStorePassword` | `System.getProperty("javax.net.ssl.trustStorePassword", storePassword)` | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java) |
| `SSLTrustStorePath` | `System.getProperty("javax.net.ssl.trustStorePath", storePath)` | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java) |
| `SSLTrustStoreType` | `System.getProperty("javax.net.ssl.trustStoreType", KEY_STORE_TYPE)` | - | [SSLSocketFactory:88](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L88) |
| `SSLTrustStoreType` | `System.getProperty("javax.net.ssl.trustStoreType", storeType)` | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/HttpPlugin.java) |
| `SSLVersion` | `TLSv1.3` | - | [SSLSocketFactory:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L61) |
| `checkCertificates` | `true` | - | [SSLSocketFactory:373](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L373) |
| `cliSharedSecret` | `${clisharedsecret.value}` | Shared secret matching the Data Movers for authenticated proxy downloads. | [ProxySocket](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java) |

### [Server]

Settings of the Monitor web interface. `anonymousUser` and `anonymousPass` name the account used for unauthenticated access. `globeImageryCacheDir`, `globeImageryMinHeapMB` and `globeLabelsCacheDir` configure the Live Earth monitoring globe. `maxIncomingConnections` is the default (10) offered for the `maxConnections` option of the Data Portal user connection options in the editors. The scheduler and repository switches belong to the Master. Read at start-up; a restart is needed.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `anonymousPass` | `anonymous` | - | [MonitoringParametersBaseBean:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/MonitoringParametersBaseBean.java#L149); [MonitoringParametersBaseBean:158](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/MonitoringParametersBaseBean.java#L158) |
| `anonymousUser` | `anonymous` | - | [ManagementProxy:453](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementProxy.java#L453); [MonitoringParametersBaseBean:148](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/MonitoringParametersBaseBean.java#L148); [MonitoringParametersBaseBean:157](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/transfer/MonitoringParametersBaseBean.java#L157) |
| `anonymousUser` | `"anonymous".equals(id)` | - | [UserDAOHandler:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/users/UserDAOHandler.java#L169); [UserDAOHandler:205](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/users/UserDAOHandler.java#L205); [UserDAOHandler:226](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/dao/users/UserDAOHandler.java#L226) |
| `eventRepository` | No direct literal reader; template entry | `no` | [Template:170](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L170) |
| `globeImageryCacheDir` | `System.getProperty("java.io.tmpdir") + File.separator + "ecpds-globe-imagery"` | - | [GlobeImageryProvisioner:133](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/GlobeImageryProvisioner.java#L133) |
| `globeImageryMinHeapMB` | `1024` | - | [GlobeImageryProvisioner:115](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/GlobeImageryProvisioner.java#L115) |
| `globeLabelsCacheDir` | `System.getProperty("java.io.tmpdir") + File.separator + "ecpds-globe-labels"` | - | [GlobeLabelsProvisioner:107](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/http/GlobeLabelsProvisioner.java#L107) |
| `maxIncomingConnections` | `10` | - | [ECtransOptions:1823](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/ECtransOptions.java#L1823) |

### [SessionCache]

Shared session cache logging and minimum pause (milliseconds). Debug frequency is a diagnostic event-count interval.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activityLogger` | `true` | - | [SessionCache:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L84) |
| `debug` | `false` | - | [SessionCache:90](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L90) |
| `debugFrequency` | `1000000` | - | [SessionCache:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L81) |
| `minimumPause` | `15000` | - | [SessionCache:87](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L87) |

### [SocketConfig]

Defaults for sockets. Buffers are bytes (`-1` leaves OS defaults), timeouts are milliseconds, backlog is pending connections, and `keepAlive` is TCP keepalive rather than application connection pooling. Named socket sections override these values; see the complete named-option list below.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `backLog` | `100` | `500` | [SocketConfig:158](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L158) |
| `connectTimeOut` | `15000` | `30000` | [SocketConfig:155](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L155) |
| `host` | `null` (no reader fallback) | - | [SocketConfig:173](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L173) |
| `interruptible` | `false` | `no` | [SocketConfig:170](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L170) |
| `keepAlive` | `null` (no reader fallback) | `yes` | [SocketConfig:161](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L161) |
| `listenAddress` | `null` (no reader fallback) | `${Login[externalAddress]}` | [SocketConfig:140](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L140) |
| `maxPrivilegedPort` | `1023` | - | [SocketConfig:89](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L89) |
| `minPrivilegedPort` | `500` | - | [SocketConfig:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L86) |
| `port` | `-1` | - | [SocketConfig:176](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L176) |
| `privilegedLocalPort` | `false` | - | [SocketConfig:137](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L137) |
| `publicAddress` | `null` (no reader fallback) | `${Login[externalAddress]}` | [SocketConfig:143](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L143) |
| `receiveBufferSize` | `-1` | `-1` | [SocketConfig:146](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L146) |
| `reuseAddress` | `null` (no reader fallback) | - | [SocketConfig:167](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L167) |
| `sendBufferSize` | `-1` | `-1` | [SocketConfig:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L149) |
| `serverPort` | `0` | - | [SocketConfig:179](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L179) |
| `soTimeOut` | `86400000` | `86400000` | [SocketConfig:152](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L152) |
| `tcpNoDelay` | `null` (no reader fallback) | - | [SocketConfig:164](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L164) |
| `trace` | `true` | `no` | [SocketConfig:131](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L131) |

### [StorageRepository]

Asynchronous persistence. `*Size` means storage-worker thread count, **not queue capacity or batch size**. `*Delay`, idle waits and ticket timeouts are milliseconds. `*MaxAuthorisedSize` caps repository entries (`0` leaves the cap unset). Options only apply to repository types instantiated by this process.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `eventDelay` | No direct literal reader; template entry | `1000` | [Template:182](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L182) |
| `eventSize` | No direct literal reader; template entry | `20` | [Template:181](https://github.com/ecmwf/open-ecpds/blob/master/etc/monitor/conf/ecmwf.properties#L181) |

### [StreamPlug]

Shared stream-copy buffer size in bytes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `buffSize` | `65536` | - | [StreamPlugThread:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamPlugThread.java#L64) |

### [TOTP]

OTP authentication provider configuration, including token endpoint, separate password/passcode client credentials, grant type and expected HTTP status. `active=false` disables this provider path; the login-form selector does not enable it.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `active` | `false` | - | [TOTP:51](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L51) |
| `clientIdForPasscode` | `null` (no reader fallback) | - | [TOTP:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L63) |
| `clientIdForPassword` | `null` (no reader fallback) | - | [TOTP:57](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L57) |
| `clientSecretForPasscode` | `null` (no reader fallback) | - | [TOTP:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L66) |
| `clientSecretForPassword` | `null` (no reader fallback) | - | [TOTP:60](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L60) |
| `expectedStatus` | `200` | - | [TOTP:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L72) |
| `grantType` | `password` | - | [TOTP:69](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L69) |
| `url` | `null` (no reader fallback) | - | [TOTP:54](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/TOTP.java#L54) |

### [ThreadService]

Shared thread runtime. Virtual threads are opt-in; `debugThreadLocal` enables thread-local diagnostics.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowVirtualThread` | `false` | - | [ThreadService:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ThreadService.java#L66) |
| `debugThreadLocal` | `false` | - | [ThreadService:69](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ThreadService.java#L69) |

### Named socket sections

[`SocketConfig.load`](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L246) reads the following keys from a
component's named section. Common section names for this service are `CallBack`, `RMIServerSocketFactory`, `RMIClientSocketFactory` and `MonitorPlugin` (the latter uses the socket configuration for its bind address, not every raw-socket option).
A transfer module or plugin must actually use that socket implementation for
its settings to apply; Jetty HTTP listeners and third-party transfer clients
do not automatically honour every low-level socket option.

Basic options inherit the values in `[SocketConfig]` shown above; the advanced
TCP options from `tcpCongestion` onward default to **unset** and are read from
the named section, not from the global `[SocketConfig]` defaults. Advanced
options depend on OS/socket support. Caller-supplied addresses, ports and
module/Host settings may override socket defaults.

| Option(s) | Meaning |
|-----------|---------|
| `listenAddress` | Local bind/source address. |
| `publicAddress` | Advertised address, distinct from the local bind address. |
| `receiveBufferSize`, `sendBufferSize` | Bytes; -1 leaves the OS default. |
| `soTimeOut` | Read timeout in milliseconds; aliases `soTimeout` and `timeOut` are tried in that order when the preferred spelling is absent. |
| `connectTimeOut` | Connection timeout in milliseconds. |
| `backLog` | Pending incoming-connection queue length. |
| `keepAlive` | TCP keepalive switch. |
| `tcpNoDelay` | TCP_NODELAY switch. |
| `reuseAddress` | SO_REUSEADDR switch. |
| `interruptible` | Use the interruptible socket implementation. |
| `privilegedLocalPort` | Allocate a local source/listening port from the configured local range. |
| `minPrivilegedPort`, `maxPrivilegedPort` | Inclusive local-port range; inherited base defaults are 500 and 1023. |
| `trace` | Socket diagnostics. |
| `host`, `port` | Default remote endpoint when the caller does not supply one. |
| `serverPort` | Local listening port; 0 requests an automatically assigned port. |
| `tcpCongestion` | Congestion-control algorithm name. |
| `soMaxPacingRate` | Maximum socket pacing rate, bytes/s. |
| `tcpMaxSegment` | Maximum TCP segment size, bytes. |
| `tcpTimeStamp` | TCP timestamps switch. |
| `tcpWindowClamp` | TCP receive-window clamp, bytes. |
| `tcpKeepAliveTime` | Idle time before keepalive probes, seconds. |
| `tcpKeepAliveInterval` | Time between keepalive probes, seconds. |
| `tcpKeepAliveProbes` | Keepalive probe count. |
| `tcpLingerEnable` | Enable linger-on-close. |
| `tcpLingerTime` | Linger timeout, seconds. |
| `tcpUserTimeout` | Maximum unacknowledged-data time, milliseconds. |
| `tcpQuickAck` | TCP quick-acknowledgement switch. |

### Constructed HTTPS/TLS keys

The HTTPS helper constructs `[Security] SSL<Key>` names and otherwise consults
the corresponding `javax.net.ssl.<key>` JVM property. Its actual keys are
`SSLKeyStore`, `SSLKeyStorePassword`, `SSLKeyStoreType`, `SSLTrustStorePath`,
`SSLTrustStorePassword` and `SSLTrustStoreType`.

`SSLTrustStorePath` is the HTTPS helper's spelling; the generic socket TLS
reader separately uses `SSLTrustStore`. Do not assume these are aliases.
The explicit `[HttpPluginSSL]` map takes precedence over the HTTPS helper's
normal store-selection branch. MQTT uses `[Security] SSLKeyStore` and
`SSLKeyStorePassword` through its own helper.

### Plugin and module families

`[PluginList]` is an open map of plugin names to definitions:

```ini
[PluginList]
name=implementation.Class@/path/to/plugin,option=value
```

The library path and per-plugin options depend on the plugin. Server plugins
support `maxConnections` and `inverseResolution`; deleting or adding a plugin
definition changes which services start. These are options **inside the value**,
not top-level `ecmwf.properties` groups. See
[Plugin Infrastructure](../concepts/plugin-infrastructure.md).

`[ECtrans]` is an open family of global transfer-option defaults, with keys
`module.option` (for example, `ftp.passive`). Its option set is defined by
`ECtransOptions` and the selected module, not a fixed list of literal `Cnf`
keys. Entity/transfer setup values can override these defaults. The complete
option/default references are:

- [ECtrans common options](../transfer-modules/ectrans.md) and the protocol pages
  under [Transfer Modules](../transfer-modules/index.md).
- [Host options](../concepts/host-options.md),
  [Destination options](../concepts/destination-options.md),
  [Web User options](../concepts/web-user-options.md) and
  [Data User options](../use-cases/data-portal-user-options.md).

These entity options are not interchangeable with service sections. Some
options are only meaningful for a particular module or execution role.

<!-- END PROPERTY CATALOGUE -->
