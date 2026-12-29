# Data Mover: ecmwf.properties

The Mover's `ecmwf.properties` configures its Master connection, public
protocol listeners, data repository, retrieval behaviour and shared runtime.
This reference includes options read by the implementation even if they are
absent from the supplied template.

See also the [Master](master.md) and [Monitor](monitor.md) references.

The optional [ECaccess transfer module](../transfer-modules/ecaccess.md) requires
Master RMI connectivity and the existing `ECproxyPlugin` callback listener.
Its gateway properties belong to Hosts, not a Mover provider section.

## File location and overrides

The source template is
[`etc/mover/conf/ecmwf.properties`](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties).
Its RPM path is `/usr/local/ecpds/mover/conf/ecmwf.properties`; the launcher
selects it with the `ecmwf.properties` JVM property.

Use `/etc/ecpds/mover.cnf` or the container/service environment for launcher
settings such as addresses, ports, operational mode and shared secrets.
The template's `${...}` expressions resolve JVM properties, section references
or supported methods, not arbitrary environment variables.

The final `#include "${mover.etc}/ecmwf.properties"` loads local overrides,
normally from `/etc/ecpds/mover/ecmwf.properties`. **This is an active
directive, not a commented-out example.** Do not include the file into itself.
See the [configuration syntax and loading rules](master.md#file-location-and-configuration-layers).

For example:

```ini
[HttpPlugin]
maxThreads=200
minThreads=20
webdavEnabled=false

[SshPlugin]
maxConcurrentSessions=100
```

Restart the affected Mover after changing service configuration unless a feature
explicitly supports live updates.

### Overriding values in a container or Kubernetes deployment

The image contains the shipped `ecmwf.properties`; do not edit it inside a running
container, because the change is lost when the container is replaced. Instead,
supply a small override file that holds only the sections and keys to change, and
make it appear in the container as `/etc/ecpds/mover/ecmwf.properties` (the
directory that `#include` reads). With Docker or Compose, use a read-only bind
mount of a file from the host. With Kubernetes, put the file in a ConfigMap (or a
Secret when it contains passwords) and mount it at that path, for example with a
`subPath` volume mount. Launcher-level values (addresses, ports, passwords passed
through `mover.cnf`) are set as environment variables of the container instead.

### Applying and checking a change

1. Edit the override file and restart the Mover (restart the container or pod).
   Most options are read once at start-up.
2. Look at the Mover log after the restart. A file that cannot be found or parsed
   is reported as a warning (`Could not load configuration (file ... not found)`
   or `Could not load configuration (error on line: N)`). With debug logging
   enabled, each loaded file is listed (`Loading configuration file <path>`).
3. Confirm the effect of the option itself, for example through the feature it
   controls, using the description in the catalogue below. A misspelled section or
   key name is silently ignored, so check the spelling against the catalogue.

## Reading this reference

**Code fallback** means the reader's value when the option is absent, not the
explicit **shipped value**. A dash means no assignment in the template.
`null` means the reader supplies no fallback; it does not guarantee that omitting
the setting is valid. Different reader fallbacks are listed separately, with
source links. Java expressions are preserved for context-dependent defaults.
Credentials are not reproduced.

Rows marked **template entry** have no direct literal reader in this process's
reviewed sources. Some entries are substitutions; their presence alone does not
identify an active runtime setting. Named-socket and open-map readers are
described separately.

Names are case-sensitive. Duration-reading options accept suffixes such as `s`,
`m`, `h` and `d`; bare configured durations mean **hours**. Plain numeric socket
timeouts are milliseconds. Rates in `[TestModule]` are bytes per second;
file-content settings take a path, while their fallback is content.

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

## Operational guidance

Public listeners, portal links and control-channel authentication are separate:

- `[PluginList]` selects services to start; plugin sections configure them.
  Advertising a protocol in `[DataPortal]` does not start its listener.
- `[HttpPlugin]` serves the Data Portal, REST control channel, optional S3
  endpoint and WebDAV. Restricting public portal access does not replace
  [control-channel authentication](../administration/mover-control-channel-security.md).
- `[Security] rccSharedSecret` signs REST control requests between relays and
  regular Movers. `cliSharedSecret` protects a different direct-socket
  connection; do not confuse the two.
- `[MoverProxy]` configures a control-plane HTTP tunnel. It is not an
  OpenTelemetry exporter or a generic outbound transfer proxy.
- `[ProxySocket] plainText=yes` disables TLS on that socket. Keep internal
  traffic on trusted networks and review TLS verification before exposing it.
- `[Mover] operational` affects work availability and test behaviour.
  The `[TestModule]` options are not normal production transfer-rate limits.

Movers follow the Master's transfer-tracing decision and forward completed
spans through the existing control connection. They need no OpenTelemetry
Collector endpoint, credentials or SDK configuration; see
[Event Logging](../event-logging/overview.md#transfer-traces-and-log-correlation).

For transfer-module settings and per-user portal policy, use the linked
references in the dynamic-families section below. Those defaults can affect
many transfers, so prefer a Host or User override when only one entity needs
a different policy.

## Option catalogue

Shared components and optional modules consume their settings only when used;
listing an option does not activate that component. Named socket sections
inherit `[SocketConfig]`, then apply their own overrides.

### Feature-specific sections

The following service settings are described with their relevant transfer or
administration workflows:

| Section | Purpose | Detailed reference |
|---------|---------|--------------------|
| `[FdbModule]` | Defaults for Mover connections to remote FDB catalogues and stores. | [FDB transfer module](../transfer-modules/fdb.md) |
| `[NotificationHistorySSE]` | Limits for the Mover's notification-history event stream: `maxStreams` (default `16`, shipped `16`; minimum 1), `pollInterval` (default `2s`, shipped `2s`; minimum 250 ms) and `maxDuration` (default `5m`, shipped `5m`; limited to 1 second to 1 hour). | [Aviso client API](../notifications/history.md#aviso-client-api) |
| `[HostPasswordRotation]` | `allowPlaintextCallbacks` (default `yes`, shipped `yes`) lets credential-rotation callbacks use plaintext RMI when TLS is not required; set it to `no` to forbid this. Restart the Mover after changing it. | [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement) |
| `[PasswordProbe]` | `enabled` (default `true`; shipped `true`) turns the Mover side of the password probe and delivery on or off. `dynamicApprovals=true` (the default) accepts Master-approved, per-request endpoints. Static approvals, which are the `[PasswordProbeHosts]` entries of this Mover (one per Host identifier), are also accepted. With `dynamicApprovals=false` and no `[PasswordProbeHosts]` entry, the Mover fails to start with "Invalid Mover password probe configuration". `relayEnabled` (default `false`, not in the shipped file) lets this Mover relay a probe for a Host that is reached through a proxy Host, to the origin listed for that proxy Host identifier in `[PasswordProbeRelayOrigins]`; without an entry the relay is refused. | [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement) |
| `[PasswordDelivery]` | `enabled` (default `true`; shipped `true`) allows credential-rotation delivery on this Mover. It has an effect only when `[PasswordProbe] enabled` is also `true`. | [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement) |

<!-- BEGIN PROPERTY CATALOGUE -->

### [CallBack]

Exported callback endpoint. `serverFactory` and `clientFactory` are Java socket-factory classes. See [callback TLS setup](../use-cases/data-portal.md#direct-upload-data-path). This section also accepts the named socket overrides described below.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `clientFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:115](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L115) |
| `requireTrustedTls` | `false` | `yes` | [CallBackObject](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:90](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L90) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:85](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L85) |
| `port` | `9000` | `${Ports[callBack]}` | [CallBackObject:54](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L54) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:86](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L86) |
| `requireMutualTls` | `false` | - | [CallBackObject:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L66); [ConnectionManager:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ConnectionManager.java#L190) |
| `serverFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L117) |

### [ChunkedRetrieval]

Limits of the [retrieval by chunks](../use-cases/acquisition-options.md#retrieval-by-chunks) of a large file. The
options of a Host (`retrieval.chunk*`) choose whether and how a file is split; these settings bound them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `maximumChunks` | `10000` | - | [ChunkPlan](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ChunkPlan.java) |
| `maximumConnections` | `16` | - | [ChunkPlan](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ChunkPlan.java) |
| `minimumChunkSize` | `1048576` bytes (1 MiB) | - | [ChunkPlan](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ChunkPlan.java) |
| `preallocate` | `true` | - | [ECtransInputStream](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECtransInputStream.java) |
| `retries` | `3` (minimum 1) | - | [ECtransInputStream](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECtransInputStream.java) |

`maximumChunks` is the most chunks one file can be split into: a larger chunk size is used when needed.
`maximumConnections` is the most connections used at the same time for one file, whatever the Host option asks.
`minimumChunkSize` is the smallest chunk: a smaller configured chunk size is raised to it.
`preallocate=false` only checks the free space instead of reserving it. `retries` is the number of attempts
for a chunk that fails.

### [Command]

External helper commands. `ecauth` overrides the token-generation executable; `sh` selects the ECios shell command.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `sh` | `null` (no reader fallback) | - | [ForkECios:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L169) |

### [DataPortal]

Public endpoint hints and protocol visibility in portal pages. Empty public URLs/hosts let the portal derive values from the request/listener. These switches do not enable or disable the actual FTP/FTPS, SFTP or S3 listeners. Per-user portal settings can override global hints. FTP hints require a running listener that permits plaintext login; FTPS hints require a running TLS-enabled listener.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `ftpEnabled` | `true`, gated by running listener permitting plaintext login | - | [RESTServer:3965](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3965) |
| `ftpPublicHost` | Empty string | - | [RESTServer:3954](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3954) |
| `ftpPublicPort` | Empty string | - | [RESTServer:3955](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3955) |
| `ftpsEnabled` | `true`, gated by running TLS listener | - | [RESTServer:3966](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3966) |
| `ftpsPublicHost` | Empty string | - | [RESTServer:3956](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3956) |
| `ftpsPublicPort` | Empty string | - | [RESTServer:3957](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3957) |
| `httpsPublicBaseUrl` | Empty string | - | [RESTServer:3952](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3952) |
| `registrationAdminEmail` | Empty string | - | [RESTServer:3225](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3225); [RESTServer:3225](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3225) |
| `s3Enabled` | `true` | - | [RESTServer:3960](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3960) |
| `s3PublicEndpointUrl` | Empty string | - | [RESTServer:3953](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3953) |
| `sftpEnabled` | `true` | - | [RESTServer:3968](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3968) |
| `sftpPublicHost` | Empty string | - | [RESTServer:3958](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3958) |
| `sftpPublicPort` | Empty string | - | [RESTServer:3959](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3959) |

### [DirectUpload]

Security switch for the direct upload path of the Data Portal (browser upload sent straight to a Data Mover). `allowPlaintextCallbacks` (default `no`) must stay `no` unless the Master and the User Data Mover are on an isolated network: `yes` allows the upload pre-flight check and the accounting messages to travel over unauthenticated, unencrypted RMI, which anyone with network access can observe or modify. It must be set identically on the Master and on the Mover. Restart the service after changing it. See the [Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowPlaintextCallbacks` | `false` | `no` | [CallBackObject:102](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L102); [MoverProvider:1769](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L1769) |

### [ECauthModule]

ECauth connection and host-list cache. Durations control connection timeout, refresh polling, refresh frequency and cached-entry lifetime. Credentials here identify the ECauth service account.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `connectionTimeout` | `10000` ms (duration fallback) | `30s` | [Tools:163](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L163); [Tools:253](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L253); [Tools:359](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L359) |
| `hostListManagerDelay` | `10000` ms (duration fallback) | `10s` | [ECauthModule:1347](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L1347) |
| `hostListManagerFrequency` | `params.length > 2 ? Format.getDuration(params[2]) : 5 * Timer.ONE_MINUTE` ms (duration fallback) | `5m` | [ECauthModule:475](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L475) |
| `hostListManagerLifeTime` | `3600000` ms (duration fallback) | `1h` | [ECauthModule:474](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L474) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:177](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L177) |
| `pass` | `ecauth` | `Protected value/reference` | [ECauthModule:325](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L325) |
| `protocol` | `ssh` | `ssh` | [ECauthModule:273](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L273); [ECauthModule:326](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L326) |
| `user` | `ecauth` | `ecauth` | [ECauthModule:324](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/ECauthModule.java#L324) |

### [ECios]

ECios helper start/kill socket timeouts, in milliseconds. Also accepts named socket overrides.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `killSoTimeout` | `15000` | - | [ForkECios:258](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L258) |
| `startSoTimeout` | `15000` | - | [ForkECios:179](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L179) |

### [ECpdsClient]

ECpds socket-client read timeout and verified-upload setting. The read timeout
is distinct from the server-side plugin timeout. Direct portal uploads require
verified framing; see the
[Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path)
for details.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `soTimeOut` | `60000` | - | [ECpdsClient:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L103) |
| `verifiedUpload` | `false` | - | [ECpdsClient](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java) |

### [ECpdsPlugin]

Address of the Master's ECpds service, which the Mover contacts (for example to report transfers and uploads). `host` is the Master host name and `port` is its TCP port. The other options of this section (`checkPort`, `SocketSoTimeout`, `resetDataTransferSchedulesByGroup` and similar) belong to the Master's ECpds listener; they are described in the [Master reference](master.md#ecpdsplugin) and have no effect in the Mover. Restart the Mover after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `host` | `Cnf.at("Login", "hostName", "localhost")` | - | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `port` | `Cnf.at("Ports", "ecpds", 6640)` | - | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |

### [ECproxyPlugin]

Mover ECproxy data listener and repository. Explicit TCP options override the
accepted socket's existing values. Buffer sizes are bytes; socket timeouts are
milliseconds. Also accepts named socket settings. See the
[Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path)
for verified framing and timeout behavior.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `sourceCompletionTimeOut` | `PT30S` | commented out | How long the Data Mover waits for a source module to confirm the end of a retrieval once its data was read (final reply of the server, optional commands, re-login after a timeout). Raise it for slow sources, for example with `ftp.retryAfterTimeoutOnCheck`; the failure message is `Source transfer completion was not confirmed within …` |
| `SocketSoTimeout` | `60000` | - | [ECproxyPlugin:471](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L471) |
| `keepAlive` | `socket.getKeepAlive()` | - | [ECproxyPlugin:177](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L177) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[externalAddress]}` | [Template:159](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L159) |
| `port` | `null` (no reader fallback) | `${Ports[ecproxy]}` | [ECproxyPlugin:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L149) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[externalAddress]}` | [Template:178](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L178) |
| `receiveBufferSize` | `-1` | - | [ECproxyPlugin:173](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L173) |
| `repository` | `/tmp` | `${mover.data}` | [RegularFile:109](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L109) |
| `repository` | `null` (no reader fallback) | `${mover.data}` | [MoverServer:1328](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1328) |
| `sendBufferSize` | `-1` | - | [ECproxyPlugin:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L169) |
| `soTimeOut` | Inherits `[SocketConfig] soTimeOut` | `600000` | [Template:180](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L180) |
| `tcpNoDelay` | `socket.getTcpNoDelay()` | - | [ECproxyPlugin:178](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L178) |
| `verifiedUploadSoTimeout` | `0` (preserve socket timeout); positive values are milliseconds | - | [ECproxyPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java) |

### [ExecModule]

Defaults for the executable transfer module. `script` runs after file reception; `dir` falls back to the transfer directory. `synchronous` waits for command completion, `returnCode` is its accepted exit status, and `usePipe` supplies arguments on standard input. `mkdirs` creates parent directories and `usetmp` stages reception in a temporary file. Empty prefix and suffix select an effective `.tmp` suffix.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `args` | Empty string | - | [ExecModule:121](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L121) |
| `dir` | `dir` | - | [ExecModule:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L117) |
| `mkdirs` | `true` | - | [ExecModule:122](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L122) |
| `prefix` | Empty string | - | [ExecModule:124](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L124) |
| `returnCode` | `0` | - | [ExecModule:120](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L120) |
| `script` | `System.getProperty("ecmwf.dir", "../..") + "/gateway/bin/ectrans"` | - | [ExecModule:112](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L112) |
| `suffix` | Empty string | - | [ExecModule:125](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L125) |
| `synchronous` | `true` | - | [ExecModule:118](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L118) |
| `usePipe` | `false` | - | [ExecModule:119](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L119) |
| `usetmp` | `true` | - | [ExecModule:123](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L123) |

### [ExecutorManager]

Opt-in virtual-thread execution for the shared executor. This is not a general scheduler concurrency limit.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowVirtualThread` | `false` | - | [ExecutorManager:79](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ExecutorManager.java#L79) |

### [FTPActiveSocket]

The native FTP/FTPS listener reads `listenAddress` here for its outgoing active
data connections. Configure their timeout and port in `[FtpPlugin]`, not through
the named-socket port-range settings.

The shipped file also sets the named-socket options `soTimeOut=300000` (milliseconds) and `reuseAddress=yes` in this section (see [Named socket sections](#named-socket-sections)).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `listenAddress` | `[FtpPlugin] listenAddress` | - | [FtpPlugin:456](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L456) |

### [FTPPassiveSocket]

`boundAddress` supplies a fallback PASV advertised address when
`[FtpPlugin] passiveExternalAddress` is absent. Passive binding and port allocation
are controlled by `[FtpPlugin] passiveAddress` and `passivePorts`.

The shipped file also sets the named-socket option `soTimeOut=300000` (milliseconds) in this section (see [Named socket sections](#named-socket-sections)).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `boundAddress` | No configured advertised address | - | [FtpPlugin:466](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L466) |

### [Filter]

Streaming compression/decompression command definitions. The four `fly.*` keys are read by the stream manager. The template also retains `pre.out.*` definitions, but the current source has no direct reader for those entries.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `fly.in.lbzip2` | Empty command list | `lbzip2 -d` | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `fly.in.zstd` | Empty command list | `zstd -d --no-progress -c` | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `fly.out.lbzip2` | Empty command list | `lbzip2 -c` | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `fly.out.zstd` | Empty command list | `zstd -6 -T0 --no-progress -c` | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `pre.out.bzip2a` | No direct literal reader; template entry | `${mover.sh}/bzip2 $1 $2` | [Template](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties) |
| `pre.out.gzip` | No direct literal reader; template entry | `${mover.sh}/gzip $1 $2` | [Template](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties) |
| `pre.out.lbzip2` | No direct literal reader; template entry | `${mover.sh}/lbzip2 $1 $2` | [Template](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties) |

### [FtpDomainList]

Virtual FTP/SFTP domain mappings; arbitrary domain names are supported. `*` is the fallback. Domain mappings select backing filesystem/domain implementations, not network listener addresses.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `*` | `null` (no reader fallback) | `*` | [DOMAIN:47](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/DOMAIN.java#L47); [MinaFileSystemAccessor:871](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L871) |
| `data` | No mapping; uses `*` fallback | `data:` | [Template:281](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L281) |

### [FtpPlugin]

Native Apache FTPServer control listener and FTP/FTPS policy. `MODE Z` (zlib
compression) is not supported: it is not advertised in `FEAT` and is refused with
`504`, because lftp truncates large listings when it uses it. `welcome` and
`browser` name banner files. TLS requires
an existing private-key/certificate keystore. Named-socket timeouts and privileged
port ranges do not configure this listener. See
[FTP/FTPS configuration](../use-cases/data-portal.md#ftp-and-ftps).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activeEnabled` | `true` | `yes` | [FtpPlugin:467](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L467) |
| `activeLocalPort` | `0` (automatic) | `0` | [FtpPlugin:471](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L471) |
| `browser` | Empty content | `${mover.conf}/ftp/browser.txt` | [FtpPlugin:675](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L675) |
| `dataTimeOut` | `600000` ms | `600000` | [FtpPlugin:462](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L462) |
| `enabledProtocols` | `TLSv1.3,TLSv1.2` | `TLSv1.3,TLSv1.2` | [FtpPlugin:548](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L548) |
| `ext` | Empty list | Empty | [Util:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/Util.java#L190) |
| `extended` | `true` | `yes` | [FtpPlugin:445](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L445) |
| `hidden` | Empty list | Empty string | [DOMAIN:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/DOMAIN.java#L53) |
| `implicitTlsPort` | `0` (disabled) | `0` | [FtpPlugin:208](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L208) |
| `keyStore` | `[HttpPluginSSL] keyStorePath`, then `[HttpPlugin] keyStore`, then `[Security] SSLKeyStore` | - | [FtpPlugin:509](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L509) |
| `keyStorePassword` | Matching HTTPS/Security password setting | - | [FtpPlugin:511](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L511) |
| `keyPassword` | Effective keystore password | - | [FtpPlugin:525](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L525) |
| `keyStoreType` | HTTPS type, then `PKCS12` | - | [FtpPlugin:516](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L516) |
| `listenAddress` | `0.0.0.0` | `${Login[externalAddress]}` | [FtpPlugin:456](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L456) |
| `maxLoginFailures` | `3` | `3` | [FtpPlugin:231](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L231) |
| `maxThreads` | `0`: as many threads as `maxConnections` | `0` | [FtpPlugin:229](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L229) |
| `passive` | `true` | `yes` | [FtpPlugin:442](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L442) |
| `passiveAddress` | Control connection's local address | - | [FtpPlugin:464](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L464) |
| `passiveExternalAddress` | `[FTPPassiveSocket] boundAddress`, otherwise passive bind address | - | [FtpPlugin:466](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L466) |
| `passivePorts` | `0` (automatic) | `0` | [FtpPlugin:463](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L463) |
| `port` | `21` | `${Ports[ftp]}` | [FtpPlugin:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L110) |
| `requirePrivateData` | `true` | `yes` | [FtpPlugin:432](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L432) |
| `requireTls` | `false` | `no` | [FtpPlugin:427](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L427) |
| `rest` | `true` | - | [FtpPlugin:446](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L446) |
| `socketBuffer` | `[Other] buffer` (`65536` when absent); `0` is the system default | - | [CurrentContext:87](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/CurrentContext.java#L87) |
| `soTimeOut` | `600000` ms | `600000` | [FtpPlugin:458](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L458) |
| `tlsEnabled` | `false` | `yes` | [FtpPlugin:207](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L207) |
| `tail` | `Direct comments to ecaccess@ecmwf.int` | `${mover.title}` | Not read by the native listener |
| `welcome` | Empty content | `${mover.conf}/ftp/welcome.txt` | [FtpPlugin:675](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L675) |

`ext` lists prefixes: a client path that starts with `NAME:` for a listed `NAME` (case-insensitive) is passed to the file system unchanged instead of being resolved against the current directory. The template's `help`, `tail` and `alwaysCheckOnRETR` entries do not control the native listener's built-in HELP, command-reply text or retrieval checks.
Standalone applies its own TLS-required, passive-only configuration; see
[standalone FTPS](../getting-started/standalone.md#ftps).

### [GribIndex]

Controls how long the Mover waits for the GRIB index that it builds while it
receives a file during an acquisition. The value is a duration (the code
fallback is 50 ms). If the wait ends first, the inline index is abandoned; this
does not fail the transfer, and the index is built later from the stored file,
when a GRIB snapshot of the file is first requested. Set `PT0S` (or `0z`) to
skip the inline index and always build it later.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `inlineWaitBudget` | `50` ms | - | [GribStreamingIndex:25](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/GribStreamingIndex.java#L25) |

#### GRIB definition overrides

Packaged GRIB definitions are used by default. To override them, place files
under the Mover's `conf/grib/` directory:

```text
grib/
  ecmwf-tables.properties
  eccodes-2.50.2/
    grib1/shortName.def
    grib2/shortName.lte33.def
    grib2/shortName.legacy.def
    grib2/localConcepts/ecmf/shortName.lte33.def
    grib2/localConcepts/ecmf/shortName.legacy.def
```

Alternatively, set the JVM property
`-Decmwf.grib.definitions=/absolute/path`. Each supplied file replaces its
packaged counterpart; other packaged files remain in use. The configured
directory must exist. Empty, unreadable, malformed or oversized files are
rejected. Overrides apply only to supported GRIB layouts and products.

Keep the directory administrator-owned and readable by the service account.
Restart affected services after changing definitions; already published
immutable indexes are not updated.

### [HttpPlugin]

Jetty listener, pool, protocol and portal settings. Thread limits are counts; `idleThreadsTimeout` and `idleTimeout` are milliseconds; buffer/header limits are bytes. `http`/`https=-1` leaves that connector disabled. On Movers, S3 skew is seconds and S3 request limits are bytes; `s3ListCacheTimeout` is the time in milliseconds a sorted S3 object listing is kept per user, so that paging through a large directory reads it once (`0` disables it); CORS and DNS mappings apply to portal paths. On the Monitor, only the shared Jetty/HTTP2 readers listed here apply; its HTTPS listener is in `[MonitorPlugin]`.

The Data Portal directory-listing pages use JSP views included with the
application. The Mover needs a private, writable temporary directory for
compiled pages.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `checkControlChannelIsSecure` | `false` | - | [RESTServer:4870](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L4870) |
| `compression` | `true` | - | [HttpPlugin:585](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L585) |
| `compressionTypes` | Text types: `text/html`, `text/plain`, `text/css`, `text/csv`, `text/xml`, `text/javascript`, `application/json`, `application/javascript`, `application/xml`, `image/svg+xml` | - | [HttpPlugin:742](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L742) |
| `corsAllowOrigin` | Empty string | - | [HttpPlugin:467](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L467) |
| `dnsPathList` | Empty list | - | [HttpPlugin:480](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L480) |
| `enabledProtocols` | `TLSv1.3,TLSv1.2` | `TLSv1.3,TLSv1.2` | [HttpPlugin:636](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L636) |
| `excludeCipherSuites` | `"SSL_RSA_WITH_DES_CBC_SHA", "SSL_DHE_RSA_WITH_DES_CBC_SHA", "SSL_DHE_DSS_WITH_DES_CBC_SHA", "SSL_RSA_EXPORT_WITH_RC4_40_MD5", "SSL_RSA_EXPORT_WITH_DES40_CBC_SHA", "SSL_DHE_RSA_EXPORT_WITH_DES40_CBC_SHA", "SSL_DHE_DSS_EXPORT_WITH_DES40_CBC_SHA"` | - | [HttpPlugin:649](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L649) |
| `htdocs` | `null` (no reader fallback) | `${mover.htdocs}` | [HttpPlugin:383](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L383) |
| `http` | `-1` | `${Ports[http]}` | [HttpPlugin:376](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L376) |
| `http2Enabled` | `true` | - | [HttpPlugin:664](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L664) |
| `https` | `-1` | `${Ports[https]}` | [HttpPlugin:377](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L377) |
| `idleThreadsTimeout` | `60000` | - | [HttpPlugin:388](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L388) |
| `idleTimeout` | `120000` | - | [HttpPlugin:678](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L678); [HttpPlugin:678](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L678) |
| `jspTempDirectory` | `${mover.tmp}/portal-jsp`, or `portal-jsp` under the Java temporary directory if `mover.tmp` is unset | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java) |
| `listenAddress` | `0.0.0.0` | `${Login[externalAddress]}` | [HttpPlugin:381](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L381) |
| `logHeadersAndUri` | `false` | - | [RESTServer:4507](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L4507); [RESTServer:4507](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L4507) |
| `loginFile` | `null` (no reader fallback) | `${mover.conf}/http/login.html` | [RESTServer:146](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L146) |
| `maxThreads` | `400` | - | [HttpPlugin:387](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L387) |
| `minThreads` | `40` | - | [HttpPlugin:388](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L388) |
| `outputBufferSize` | `32768` | - | [HttpPlugin:397](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L397) |
| `registerFile` | `null` (no reader fallback) | `${mover.conf}/http/register.html` | [RESTServer:143](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L143) |
| `requestHeaderSize` | `8192` | - | [HttpPlugin:398](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L398) |
| `responseHeaderSize` | `8192` | - | [HttpPlugin:399](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L399) |
| `s3AuthenticationType` | `AWS_V2_OR_V4` | - | [HttpPlugin:451](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L451) |
| `s3Enabled` | `true` | - | [HttpPlugin:444](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L444) |
| `s3IgnoreUnknownHeaders` | `true` | - | [HttpPlugin:453](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L453) |
| `s3ListCacheMaxEntries` | `250000` | - | [BlobStore:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/BlobStore.java#L190) |
| `s3ListCacheSize` | `16` | - | [BlobStore:187](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/BlobStore.java#L187) |
| `s3ListCacheTimeout` | `5000` | - | [BlobStore:184](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/BlobStore.java#L184) |
| `s3MaximumTimeSkew` | `900` | - | [HttpPlugin:454](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L454) |
| `s3ServicePath` | `/s3` | - | [HttpPlugin:446](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L446); [HttpPlugin:446](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L446); [RESTServer:3949](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3949) |
| `s3V4MaxNonChunkedRequestSize` | `33554432` | - | [HttpPlugin:452](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L452) |
| `wantClientAuth` | `false` | - | [HttpPlugin:633](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L633) |
| `webdavEnabled` | `true` | - | [HttpPlugin:543](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L543); [RESTServer:3969](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3969) |
| `webdavPath` | `/webdav` | - | [HttpPlugin:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L545); [HttpPlugin:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L545); [RESTServer:3950](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3950) |

### [HttpPluginSSL]

Optional explicit HTTPS store configuration. If this section exists, `keyStorePath` and `keyStorePassword` must be supplied: the normal `[Security]` fallback branch is not used. Trust-store values default to the selected key store; store type defaults to `PKCS12`.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `keyStorePassword` | `null` (no reader fallback) | - | [HttpPlugin:611](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L611) |
| `keyStorePath` | `null` (no reader fallback) | - | [HttpPlugin:610](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L610) |
| `keyStoreType` | `PKCS12` | - | [HttpPlugin:612](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L612) |
| `trustStorePassword` | `storePassword` | - | [HttpPlugin:642](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L642) |
| `trustStorePath` | `storePath` | - | [HttpPlugin:641](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L641) |
| `trustStoreType` | `storeType` | - | [HttpPlugin:643](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L643) |

### [IO]

Local repository I/O implementation. `byteBufferSizeInMb` sets the buffer size in MiB; pool idle age is seconds. Direct buffers and pooling only apply when the byte-buffer path is used. `channelForce`, `channelForceMetadata` and `fdSync` govern persistence/sync behaviour; changing them trades durability and performance.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `byteBufferDirect` | `true` | - | [RegularFile:83](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L83) |
| `byteBufferPool` | `true` | - | [RegularFile:77](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L77) |
| `byteBufferPoolMaxIdleSec` | `60` | - | [RegularFile:93](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L93) |
| `byteBufferSizeInMb` | `1` | - | [RegularFile:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L86) |
| `byteBufferUse` | `true` | - | [RegularFile:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L80) |
| `channelForce` | `true` | - | [RegularFile:74](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L74) |
| `channelForceMetadata` | `true` | - | [RegularFile:89](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L89) |
| `fdSync` | `true` | - | [RegularFile:71](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L71) |

### [IncomingUsersManagementThread]

Incoming-user synchronization polling (`delay`, milliseconds) and maximum wait duration.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `delay` | `2000` | - | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |
| `maxWaitTime` | `120000` ms (duration fallback) | - | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |

### [Inspection]

Limits for the server-side file inspection. The Data Mover runs the inspection for the Data Portal and the Monitor, so these options are read from the Data Mover configuration (`ecmwf.properties` of the Mover). Record counts refer to
scanner records, such as GRIB messages or CSV rows. The elapsed-time limit is
measured in seconds; it does not guarantee a deadline for a blocked response.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `monitorMaxSeconds` | `60` (clamped to 1–3600) | - | [MonitorInspection](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/MonitorInspection.java) |
| `monitorMaxMessages` | `100000` (minimum 1) | - | [MonitorInspection](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/MonitorInspection.java) |
| `maxConcurrent` | `8` (clamped to 1–128) | - | [InspectionService](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/InspectionService.java) |
| `responseStartSeconds` | `60` (minimum 1) | - | [InspectionService](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/InspectionService.java) |

`responseStartSeconds` is the number of seconds the Mover waits for the caller to
start reading an inspection response. If nothing reads it in that time, the
Mover releases the resources held for that inspection.

Each format scanner also has its own limits, all in `[Inspection]`. A scanner that
reaches one of them returns the result so far and marks it partial. The defaults
keep the memory of an inspection in the low megabytes.

| Format | Options and defaults | Reader |
|--------|----------------------|--------|
| Parquet, ORC, Avro, Arrow | `parquetMaxFooterBytes` 8 MiB, `parquetMaxColumns` 20000, `parquetMaxRowGroupDetails` 20; `orcMaxFooterBytes` 4 MiB, `orcMaxColumns` 20000, `orcMaxStripeDetails` 100; `avroMaxHeaderBytes` 2 MiB, `avroMaxBlocks` 200000, `avroMaxFetchedBytes` 16 MiB; `arrowMaxFooterBytes` 4 MiB, `arrowMaxBatches` 1000, `arrowMaxFetchedBytes` 16 MiB; `columnarMaxBufferedBytes` 8 MiB (input without random access) | [ParquetInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/ParquetInspectionScanner.java), [OrcInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/OrcInspectionScanner.java), [AvroInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/AvroInspectionScanner.java), [ArrowInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/ArrowInspectionScanner.java) |
| Zarr | `zarrMaxNodes` 1000, `zarrMaxFileBytes` 1 MiB, `zarrMaxTotalBytes` 16 MiB, `zarrMaxAttributeBytes` 256 KiB, `zarrMaxTotalAttributeBytes` 4 MiB, `zarrMaxDepth` 16, `zarrMaxListing` 10000, `zarrMaxCoordinateBytes` 4 MiB (compressed chunks read for the map extent) | [ZarrInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/ZarrInspectionScanner.java) |
| BUFR | `bufrMaxDescriptors` 1000, `bufrMaxPreviewValues` 0 (preview off), `bufrMaxPreviewBytes` 4096 | [BufrInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/BufrInspectionScanner.java) |
| CSV | `csvMaxBytes` 64 MiB | [CsvInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/CsvInspectionScanner.java) |
| JSON, GeoJSON, XML | `jsonMaxBytes`, `geojsonMaxBytes`, `xmlMaxBytes` 64 MiB; `jsonMaxPaths` 2000, `jsonMaxPathDepth` 8, `jsonMaxNesting` 100, `jsonMaxStringLength` 1000000; `geojsonMaxCoordinates` 5000000, `geojsonMaxProperties` 500, `geojsonMaxPreview` 200, `geojsonMaxNesting` 100, `geojsonMaxStringLength` 1000000; `xmlMaxPaths` 5000, `xmlMaxPathDepth` 12, `xmlMaxDepth` 1000, `xmlMaxMarkupBytes` 1 MiB | [JsonInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/JsonInspectionScanner.java), [GeoJsonInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/GeoJsonInspectionScanner.java), [XmlInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/XmlInspectionScanner.java) |
| GeoTIFF, JPEG 2000 | `tiffMaxIfds` 64, `tiffMaxTags` 512, `tiffMaxTagBytes` 64 KiB, `tiffMaxTotalBytes` 4 MiB, `tiffMaxSubIfds` 16, `tiffMaxMetadataItems` 50, `tiffPreviewSize` 512, `tiffPreviewMaxBytes` 8 MiB, `tiffPreviewMaxPixels` 32 Mi, `tiffPreviewMaxPngBytes` 1 MiB, `tiffMaxBuffer` 8 MiB; `jp2MaxBoxes` 10000, `jp2MaxDepth` 6, `jp2MaxHeaderBytes` 1 MiB, `jp2MaxMarkers` 4096, `jp2MaxComponents` 16, `jp2MaxComments` 8, `jp2MaxBoxBody` 4096, `jp2MaxBuffer` 8 MiB | [TiffInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/TiffInspectionScanner.java), [Jp2InspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/Jp2InspectionScanner.java) |
| SQLite, GeoPackage, Shapefile | `sqliteMaxPages` 2000, `sqliteMaxCountPages` 200, `sqliteMaxFetchBytes` 16 MiB, `sqliteMaxObjects` 5000, `sqliteMaxColumns` 20000 (the same keys with the `geopackage` prefix); `geopackageMaxRows` 5000, `geopackageMaxLayers` 2000, `geopackageMaxSrs` 500; `shapefileMaxRecords` 5000000, `shapefileMaxFetchBytes` 32 MiB | [SqliteReader](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/SqliteReader.java), [ShapefileInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/ShapefileInspectionScanner.java) |
| ZIP, TAR, Office | `zipMaxEntries` 10000, `zipMaxCounted` 1000000, `zipMaxDirectoryBytes` 64 MiB, `zipSuspiciousRatio` 1000, `zipSuspiciousMinSize` 1 MiB; `tarMaxEntries` 100000, `tarMaxListed` 10000, `tarMaxFetchedBytes` 128 MiB, `tarMaxMetaBytes` 64 KiB; `officeMaxPartBytes` 1 MiB, `officeMaxRatio` 1000, `officeMaxSheets` 1000, `officeMaxXmlEvents` 200000, `officeMaxEntries` 1000000, `officeMaxDirectoryBytes` 64 MiB | [ZipInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/ZipInspectionScanner.java), [TarInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/TarInspectionScanner.java), [OfficeInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/OfficeInspectionScanner.java) |
| GZIP, BZIP2, XZ, Zstandard | `xzMaxStreams` 16, `xzMaxRecords` 1000000, `xzMaxIndexBytes` 16 MiB, `xzMaxPaddingBytes` 1 MiB; `zstdMaxBlocks` 2000000, `zstdMaxFetchedBytes` 64 MiB, `zstdMaxFrames` 1000000, `zstdMaxFrameDetails` 20; `gzipMaxSubfields` 256, `gzipMaxStringBytes` 64 KiB | [CompressionSupport](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/CompressionSupport.java) |
| PDF | `pdfMaxObjects` 300, `pdfMaxFetchBytes` 8 MiB, `pdfMaxInflateBytes` 4 MiB, `pdfMaxXrefSections` 64 | [PdfInspectionScanner](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/PdfInspectionScanner.java) |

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

### [Login]

Component identity, registration credential and addresses. `root` defaults to the hostname in normal service readers. Several utility readers use their own hostname/service fallback, so removing identity settings is not recommended. External/internal addresses are primarily consumed through template references and named socket sections.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `externalAddress` | No direct literal reader; template entry | `${Login[hostName]}` | [Template:21](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L21) |
| `hostName` | `InetAddress.getLocalHost().getHostName()` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149); [MoverServer:1353](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1353) |
| `hostName` | `localhost` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `hostName` | `null` (no reader fallback) | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [MoverServer:1353](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1353) |
| `internalAddress` | No direct literal reader; template entry | `${mover.internalAddress}` | [Template:23](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L23) |
| `masterServer` | No direct literal reader; template entry | `${master.address}` | [Template:19](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L19) |
| `password` | `null` (no reader fallback) | `Protected value/reference` | [MoverServer:1378](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1378) |
| `root` | `Cnf.at("Login", "hostName")` | - | [MoverServer:1353](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1353) |
| `service` | `Cnf.at("Login", "hostName", InetAddress.getLocalHost().getHostName())` | - | [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149); [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |

### [LoginManagement]

Failed-login throttling and ban tracking. `active` enables enforcement. Each failed SFTP login (SSH plugin) from a client address is counted and the answer is delayed by as many seconds as the failure count (at least `delay` seconds); a successful password login clears the count. When the count of an address exceeds `max`, the SSH plugin and the FTP plugin refuse further connections from it, after waiting `wait` seconds. An address gets a new chance when `timer` seconds have passed since its last failure. `timer`, `wait` and the login-path `delay` are seconds. The cleanup thread also reads `delay` as a raw millisecond polling interval with a different fallback; both readers are shown. `whitelist` is only consulted by the passcode-format check (`LoginManagement.check(host, user, passcode)`), which no listener calls, so it has no visible effect on SFTP or FTP logins.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `active` | `false` | - | [LoginManagement:52](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L52) |
| `delay` | `4` | - | [LoginManagement:75](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L75) |
| `delay` | `600000` | - | [LoginManagement:288](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L288) |
| `max` | `20` | - | [LoginManagement:70](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L70) |
| `timer` | `3600` | - | [LoginManagement:58](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L58) |
| `wait` | `300` | - | [LoginManagement:78](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L78) |
| `whitelist` | Empty list | - | [LoginManagement:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/LoginManagement.java#L64) |

### [MasterREST]

Continental/relay Master REST update interval, in milliseconds.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `delay` | `15000` | - | [MasterREST:331](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MasterREST.java#L331) |

### [MasterServer]

Master host and RMI registry port used by a regular Mover.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `host` | `null` (no reader fallback) | `${Login[masterServer]}` | [MoverServer:929](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L929) |
| `port` | `6601` | `${Ports[master]}` | [MoverServer:1037](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1037) |

### [Monitor]

External service-status integration, independent of the web monitoring UI. `activated` enables it, `debug` logs submissions and `dontSend` suppresses delivery. `delay` is a duration: the template's bare `120` means 120 hours, whereas the code fallback is five minutes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activated` | `false` | `no` | [MonitorManager:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L72) |
| `debug` | `false` | `no` | [MonitorManager:78](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L78) |
| `delay` | `300000` ms (duration fallback) | `120` | [MonitorManager:75](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L75) |
| `dontSend` | `false` | `no` | [MonitorManager:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L81) |

### [Mover]

Operational availability and whether successful processing removes the uncompressed working file.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `operational` | `true` | `${mover.operation}` | [MoverServer:211](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L211) |
| `unlinkUncompressedFileOnSuccess` | `false` | - | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |

### [MoverProvider]

Mover-side provider cache and portal-session caching. Timeout/TTL values are
milliseconds. See the
[Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path)
for direct-routing options and requirements.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cacheTimeout` | `900000` | - | [MoverProvider:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L103) |
| `debug` | `false` | - | [MoverProvider:409](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L409); [MoverProvider:444](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L444) |
| `directPortalUpload` | `true` | - | [MoverProvider](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java) |
| `directRestUpload` | `true` | - | [MoverProvider](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java) |
| `portalSessionTtlMs` | `3600000` | - | [MoverProvider:108](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L108) |

### [MoverProxy]

HTTP control-plane tunnel endpoints and connection timeout in milliseconds. `trustAllCerts=true` disables certificate verification for this REST client; do not treat that default as a production recommendation.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `connectTimeout` | `-1` | - | [MoverServer:3651](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L3651) |
| `httpMover` | Empty string | - | [MoverServer:3651](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L3651) |
| `httpProxy` | Empty string | - | [MoverServer:3650](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L3650) |
| `trustAllCerts` | `true` | - | [RESTClient:116](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTClient.java#L116) |

### [MqttPlugin]

Embedded MQTT/MQTTS broker listener ports, configuration and persistent data paths. `-1` leaves a connector unconfigured. Expiry settings are durations. `priority` and `startPriority` order the embedded broker extension and its startup; they are not Java thread priorities.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `configurationFolder` | `null` (no reader fallback) | `${mover.conf}/mqtt` | [MqttPlugin:168](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L168) |
| `dataFolder` | `null` (no reader fallback) | `${mover.mqtt}` | [MqttPlugin:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L169) |
| `listenAddress` | `0.0.0.0` | `${Login[externalAddress]}` | [MqttPlugin:141](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L141) |
| `messageExpiryMaxInterval` | `604800000` ms (duration fallback) | - | [MqttPlugin:145](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L145) |
| `mqtt` | `-1` | `${Ports[mqtt]}` | [MqttPlugin:136](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L136) |
| `mqtts` | `-1` | `${Ports[mqtts]}` | [MqttPlugin:137](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L137) |
| `priority` | `0` | - | [MqttPlugin:164](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L164) |
| `sessionExpiryMaxInterval` | `3600000` ms (duration fallback) | - | [MqttPlugin:143](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L143) |
| `startPriority` | `1000` | - | [MqttPlugin:165](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/mqtt/MqttPlugin.java#L165) |

### [NetworkWeather]

Network Weather admission/control limits. Values are counts except `maxConfigurationBytes` and `maxControlResponseBytes`, which are bytes. The Monitor controls activation; these settings bound accepted work rather than enabling probes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `maxControlResponseBytes` | `65536` | - | [WeatherLimits:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L53) |

### [Other]

Shared utilities. `buffer` is an I/O buffer size in bytes; `ticketWaitDuration` is a raw millisecond timeout. `ecauthTokenCache` enables token caching. `dontCheckIp` bypasses the provider's client-address check during subscription. `tmp` appears in the templates but has no effect; the launcher sets the JVM temporary directory.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `buffer` | `65536` | `131072` | [CurrentContext:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/CurrentContext.java#L84) |
| `ticketWaitDuration` | `120000` | - | [MoverServer:1565](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1565) |
| `tmp` | No direct literal reader; template entry | `${mover.tmp}` | [Template:329](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L329) |

### [PluginList]

Network services started by this process, one key per service name. The value is the Java class of the plugin, followed by optional comma-separated plugin options (`maxConnections`: maximum simultaneous client connections; `inverseResolution`: `yes` (the default) resolves client host names, `no` avoids the reverse-DNS cost; no connection limit is set when `maxConnections` is absent). A service that is not listed is not started, and a listed service also needs its own section to be configured. Restart the Mover after changing this section.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `ecproxy` | No plugin definition | `ecmwf.ecpds.mover.plugin.ecproxy.ECproxyPlugin,maxConnections=2000,inverseResolution=no` | [Template:47](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L47) |
| `ftp` | No plugin definition | `ecmwf.common.ftpd.FtpPlugin,maxConnections=2000,inverseResolution=no` | [Template:45](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L45) |
| `http` | No plugin definition | `ecmwf.ecpds.mover.plugin.http.HttpPlugin` | [Template:43](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L43) |
| `mqtt` | No plugin definition | `ecmwf.ecpds.mover.plugin.mqtt.MqttPlugin` | [Template:44](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L44) |
| `ssh` | No plugin definition | `ecmwf.ecpds.mover.plugin.ssh.SshPlugin` | [Template:46](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L46) |

### [Ports]

Template port substitutions. Most keys are only referenced by listener sections and therefore have no independent code default. `ecpds` also has a direct client-reader fallback.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `callBack` | No direct literal reader; template entry | `${port.callback}` | [Template:37](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L37) |
| `ecpds` | `6640` | - | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |
| `ecproxy` | No direct literal reader; template entry | `${port.ecproxy}` | [Template:33](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L33) |
| `ftp` | No direct literal reader; template entry | `${port.ftp}` | [Template:34](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L34) |
| `http` | No direct literal reader; template entry | `${port.http}` | [Template:29](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L29) |
| `https` | No direct literal reader; template entry | `${port.https}` | [Template:30](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L30) |
| `master` | No direct literal reader; template entry | `${port.master}` | [Template:36](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L36) |
| `mqtt` | No direct literal reader; template entry | `${port.mqtt}` | [Template:31](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L31) |
| `mqtts` | No direct literal reader; template entry | `${port.mqtts}` | [Template:32](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L32) |
| `ssh` | No direct literal reader; template entry | `${port.ssh}` | [Template:35](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L35) |

### [ProxySocket]

Proxy data/control socket settings. `plainText` chooses non-TLS transport and otherwise depends on the connection's addresses. `host`/`port` select the control endpoint; `dataHost`/`dataPort` can select the data endpoint separately. `cipherSuites` is the TLS suite list. Also accepts named socket options.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cipherSuites` | Empty list | - | [ProxySocket:447](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L447) |
| `cipherSuites` | `null` (no reader fallback) | - | [ProxySocket:447](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L447) |
| `dataHost` | `Cnf.at("ProxySocket", "host", socketConfig.getPublicAddress())` | - | [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:546](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L546) |
| `dataHost` | `null` (no reader fallback) | - | [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:546](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L546) |
| `dataPort` | `Cnf.at("ProxySocket", "port", 646)` | - | [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545) |
| `host` | `localName` | - | [ProxySocket:188](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L188) |
| `host` | `socketConfig.getPublicAddress()` | - | [ProxySocket:188](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L188); [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:577](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L577); [ProxySocket:599](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L599); [ProxySocket:714](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L714); [ProxySocket:714](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L714) |
| `plainText` | `localAddress.equals(definedAddress)` | `yes` | [ProxySocket:195](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L195) |
| `port` | `646` | - | [ProxySocket:239](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L239); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:578](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L578); [ProxySocket:600](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L600); [ProxySocket:680](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L680); [ProxySocket:715](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L715) |

### [RESTClient]

REST client diagnostics. Debug logging can expose request metadata; enable only for troubleshooting.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `debug` | `false` | - | [RESTClient:104](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTClient.java#L104) |

### [RMIClientSocketFactory]

Socket settings for the RMI connections this process opens to other OpenECPDS services. `listenAddress` and `publicAddress` are the local and advertised addresses (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:111](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L111) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:112](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L112) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:109](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L109) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:110](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L110) |

### [RMIServerSocketFactory]

Socket settings for the RMI server sockets this process exposes to other OpenECPDS services. `listenAddress` is the address the sockets bind to and `publicAddress` the address advertised to clients (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:111](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L111) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:90](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L90) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:85](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L85) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:86](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L86) |

### [ReplicationHost]

Network address used by replication connections between Movers. The shipped value binds them to the internal interface (`[Login] internalAddress`). Restart the Mover after changing it.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `listenAddress` | No direct literal reader; template entry | `${Login[internalAddress]}` | [Template:177](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L177) |

### [ReportCommand]

Executable commands for Mover and remote-Host reports. Host commands expand `$host`, `$port` and `$listenAddress`.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `host` | `host-report` | `${mover.sh}/report $host $port $listenAddress` | [MoverServer:2052](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2052) |
| `mover` | `mover-report` | `${mover.sh}/report` | [MoverServer:2017](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2017) |

### [ResourceTracker]

Shared runtime-resource diagnostics. `defaultDebugFrequency` counts resource-close events between debug reports; it is not a time interval.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `defaultDebugFrequency` | `10000` | - | [ResourceTracker:45](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ResourceTracker.java#L45) |
| `enabled` | `true` | - | [ResourceTracker:42](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ResourceTracker.java#L42) |

### [RetrievalInputStream]

Retrieval stream buffering and cancellation, plus progress-monitor update duration. A negative `monitored` fallback leaves periodic monitoring unconfigured.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `buffered` | `false` | `yes` | [MoverServer:1876](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1876); [MoverServer:2325](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2325) |
| `interruptible` | `false` | `yes` | [MoverServer:1880](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L1880); [MoverServer:2329](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2329) |
| `monitored` | `-1` ms (duration fallback) | `1m` | [MoverServer:2351](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2351); [ECproxyPlugin:378](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ecproxy/ECproxyPlugin.java#L378) |

### [Scheduler]

Worker cadence, concurrency and watchdogs. `*JammedTimeout`, `maximumDuration*` and `timeOut*` read durations; a negative timeout leaves that execution limit unset. `*TimeRanges` accepts configured execution windows. `max*Threads` values are concurrency counts; `cacheRatio` scales prefetch. The `purgeDataBase`/`updateECUsers` intervals are hours, with optional clock-time lists.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `downloadRepository` | `5000` ms (duration fallback) | `1s` | [MoverServer:4198](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L4198) |
| `downloadRepositoryJammedTimeout` | `300000` ms (duration fallback) | `5m` | [MoverServer:4199](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L4199) |
| `liveStatsRepository` | `2000` ms (duration fallback) | - | [MoverServer:978](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L978) |
| `liveStatsRepositoryJammedTimeout` | `300000` ms (duration fallback) | - | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |
| `trafficAccounting` | `10000` ms (duration fallback) | - | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |
| `trafficAccountingJammedTimeout` | `300000` ms (duration fallback) | - | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |
| `transferRepository` | `5000` ms (duration fallback) | `1s` | [MoverServer:956](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L956) |
| `transferRepositoryJammedTimeout` | `300000` ms (duration fallback) | `5m` | [MoverServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java) |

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
| `SSLKeyStore` | `System.getProperty("javax.net.ssl.keyStore")` | `${mover.etc}/ecpds-mover.pfx` | [SSLSocketFactory:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L64) |
| `SSLKeyStore` | `null` (no reader fallback) | `${mover.etc}/ecpds-mover.pfx` | [HttpPlugin:617](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L617); [HttpPlugin:617](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L617) |
| `SSLKeyStore` | `System.getProperty("javax.net.ssl.keyStore", null)` | `${mover.etc}/ecpds-mover.pfx` | [HttpPlugin:617](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L617) |
| `SSLKeyStoreAlgorithm` | `System.getProperty("sun.SSL.keymanager.type", "SunX509")` | - | [SSLSocketFactory:76](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L76) |
| `SSLKeyStorePassword` | `System.getProperty("javax.net.ssl.keyStorePassword")` | `Protected value/reference` | [SSLSocketFactory:68](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L68) |
| `SSLKeyStorePassword` | `null` (no reader fallback) | `Protected value/reference` | [HttpPlugin:619](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L619) |
| `SSLKeyStorePassword` | `System.getProperty("javax.net.ssl.keyStorePassword", null)` | `Protected value/reference` | [HttpPlugin:619](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java#L619) |
| `SSLKeyStoreType` | `System.getProperty("javax.net.ssl.keyStoreType", "PKCS12")` | - | [SSLSocketFactory:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L72); [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java) |
| `SSLTrustStore` | `System.getProperty("javax.net.ssl.trustStore", KEY_STORE_PATH)` | - | [SSLSocketFactory:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L80) |
| `SSLTrustStoreAlgorithm` | `System.getProperty("sun.SSL.trustmanager.type", KEY_STORE_ALGORITHM)` | - | [SSLSocketFactory:92](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L92) |
| `SSLTrustStorePassword` | `System.getProperty("javax.net.ssl.trustStorePassword", KEY_STORE_PASSWORD)` | - | [SSLSocketFactory:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L84) |
| `SSLTrustStorePassword` | `System.getProperty("javax.net.ssl.trustStorePassword", storePassword)` | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java) |
| `SSLTrustStorePath` | `System.getProperty("javax.net.ssl.trustStorePath", storePath)` | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java) |
| `SSLTrustStoreType` | `System.getProperty("javax.net.ssl.trustStoreType", KEY_STORE_TYPE)` | - | [SSLSocketFactory:88](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L88) |
| `SSLTrustStoreType` | `System.getProperty("javax.net.ssl.trustStoreType", storeType)` | - | [HttpPlugin](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/http/HttpPlugin.java) |
| `SSLVersion` | `TLSv1.3` | - | [SSLSocketFactory:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L61) |
| `checkCertificates` | `true` | - | [SSLSocketFactory:373](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L373) |
| `cliSharedSecret` | Empty string | `Protected value/reference` | [SimplePlugin:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/SimplePlugin.java#L62); [ProxySocket:82](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L82); [ECpdsClient:108](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L108) |
| `controlChannelMaxSkew` | `300000` ms (duration fallback) | - | [RESTSignature:73](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTSignature.java#L73) |
| `rccSharedSecret` | Empty string | `Protected value/reference` | [RESTSignature:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTSignature.java#L61) |

### [Server]

Per-process service switches and local paths of the Mover. `downloadRepository`, `liveStatsRepository`, `ticketRepository` and `transferRepository` (`yes`/`no`; all on when absent) start the Mover's own repositories; `networkWeatherNegotiation` (`yes`/`no`) starts the Network Weather negotiation scheduler; `trafficAccountingFile` is the file used for traffic accounting; `maxIncomingConnections` is the default (10) for the `maxConnections` option of the Data Portal user connection options. Switches that start Master workers (`*Scheduler`) are not read by the Mover. Read at start-up; a restart is needed.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `downloadRepository` | `true` | - | [MoverServer:963](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L963) |
| `liveStatsRepository` | `true` | - | [MoverServer:978](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L978) |
| `maxIncomingConnections` | `10` | - | [ECtransOptions:1823](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/ECtransOptions.java#L1823) |
| `networkWeatherNegotiation` | `true` | - | [MoverServer:972](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L972) |
| `ticketRepository` | `true` | - | [MoverServer:939](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L939) |
| `trafficAccountingFile` | `java.nio.file.Path.of(System.getProperty("mover.tmp", System.getProperty("java.io.tmpdir")), "traffic-accounting.json").toString()` | - | [MoverServer:233](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L233) |
| `transferRepository` | `true` | - | [MoverServer:956](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L956) |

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
| `backLog` | `100` | `10000` | [SocketConfig:158](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L158) |
| `connectTimeOut` | `15000` | `30000` | [SocketConfig:155](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L155) |
| `host` | `null` (no reader fallback) | - | [SocketConfig:173](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L173) |
| `interruptible` | `false` | - | [SocketConfig:170](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L170) |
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
| `trace` | `true` | `yes` | [SocketConfig:131](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L131) |

### [SshPlugin]

SSH/SFTP listener and server identity. `keyPairsDir` stores host keys, `banner` is a file path and `softwareVersion` is the advertised server string. `maxConcurrentSessions=0` means unlimited. `hidden` controls virtual-domain visibility. `windowSize` (bytes a client can send before waiting for an acknowledgement; larger is better on long-distance links), `maxPacketSize` and `socketBuffer` (send and receive buffers) tune the transfers.

RPMs do not include SSH host keys. Provision unique keys or ensure `keyPairsDir`
is writable by the Mover so it can generate them on startup. Restrict access to
the directory and preserve it across restarts. The standalone image uses a
private directory under `/data`; see [SFTP host keys](../getting-started/sftp-host-keys.md).

Each authenticated SSH session holds one connection slot (`portal.maxConnections`) until it closes. A session ends when
the client disconnects, after `idleTimeout` without traffic (client keepalives reset it; values below 10 seconds are raised to 10 seconds), or, if
`closeAfterLastChannel` is greater than zero, that long after its last channel closed. Set the latter
(for example `30s`), or the Data User options `portal.closeAfterLastChannel` and `portal.idleTimeout` for a single user, when clients close their SFTP channel but never disconnect the SSH session; a session reused within
that period stays open. Each login and close is logged with the SSH session id and how long it was open.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `banner` | Empty string | `${mover.conf}/ssh/welcome.txt` | [SshPlugin:225](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L225) |
| `hidden` | Empty list | - | [MinaFileSystemAccessor:873](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L873); [MinaFileSystemAccessor:1177](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L1177) |
| `closeAfterLastChannel` | `0` (disabled) | - | `SshPlugin` |
| `idleTimeout` | `10m` (minimum `10s`) | - | `SshPlugin` |
| `keyPairsDir` | `ssh/keys` | `${mover.conf}/ssh/keys` | [SshPlugin:124](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L124) |
| `listenAddress` | `0.0.0.0` | `${Login[externalAddress]}` | [SshPlugin:121](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L121) |
| `maxConcurrentSessions` | `0` | `0` | [SshPlugin:218](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L218) |
| `maxPacketSize` | `131072` bytes | - | [SshPlugin:192](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L192) |
| `port` | `22` | `${Ports[ssh]}` | [SshPlugin:127](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L127) |
| `port` | Empty string | `${Ports[ssh]}` | [RESTServer:3951](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/service/RESTServer.java#L3951) |
| `socketBuffer` | `1024000` bytes; `0` is the system default | - | [SshPlugin:197](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L197) |
| `softwareVersion` | `ECPDS_SSHD` | `ECPDS_SSHD` | [SshPlugin:224](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L224) |
| `windowSize` | `2097152` (2 MiB, the library default) | - | [SshPlugin:188](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/plugin/ssh/SshPlugin.java#L188) |

### [StorageRepository]

Asynchronous persistence. `*Size` means storage-worker thread count, **not queue capacity or batch size**. `*Delay`, idle waits and ticket timeouts are milliseconds. `*MaxAuthorisedSize` caps repository entries (`0` leaves the cap unset). Options only apply to repository types instantiated by this process.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `storageRepositoryDelay` | `3600000` | - | [StorageRepository:159](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/StorageRepository.java#L159) |
| `storageThreadDelay` | `15000` | - | [StorageThread:126](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/StorageThread.java#L126) |
| `ticketDelay` | `60000` | - | [TicketRepository:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L61) |
| `ticketSize` | `0` | - | [TicketRepository:60](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L60) |
| `ticketTimeOut` | `18000000` | - | [TicketRepository:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L62) |
| `ticketTimeOutAfterCompletion` | `180000` | - | [TicketRepository:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L63) |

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

### [TestModule]

Synthetic transfer behaviour for non-operational Mover tests. Error frequency is a count interval, initial delays are milliseconds and rates are bytes/s. Template-only upload settings have no direct readers in the current Mover source.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `downloadedBytesPerSecond` | `1048576` | `1048576` | [MoverServer:2290](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2290) |
| `errorsFrequency` | `1000` | `1000` | [MoverServer:519](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L519) |
| `initialDownloadDelay` | `15` | `15` | [MoverServer:2289](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverServer.java#L2289) |
| `initialUploadDelay` | No direct literal reader; template entry | `500` | [Template:326](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L326) |
| `uploadedBytesPerSecond` | No direct literal reader; template entry | `1048576` | [Template:327](https://github.com/ecmwf/open-ecpds/blob/master/etc/mover/conf/ecmwf.properties#L327) |

### [ThreadService]

Shared thread runtime. Virtual threads are opt-in; `debugThreadLocal` enables thread-local diagnostics.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowVirtualThread` | `false` | - | [ThreadService:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ThreadService.java#L66) |
| `debugThreadLocal` | `false` | - | [ThreadService:69](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ThreadService.java#L69) |

### Named socket sections

[`SocketConfig.load`](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L246) reads the following keys from a
component's named section. Common section names for this service are `CallBack`, `RMIServerSocketFactory`, `RMIClientSocketFactory`, `FtpPlugin`, `FTPPassiveSocket`, `FTPActiveSocket`, `ECproxyPlugin`, `ProxySocket`, `ECauthModule`, `FtpPASV`, `FtpPORT`, `FtpOPEN`, `HTTPSocketConfig`, `GCSSocketConfig`, `S3SocketConfig`, `WebDavModule`, `JSftp`, `TelnetWrapper` and `ECios`.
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

### FTP mapping and per-user families

| Section / key pattern | Default when absent | Meaning |
|-----------------------|---------------------|---------|
| `[FtpPlugin] restrict.<user>` | No prefix restriction | Require the client's textual IP address to start with the configured prefix. This is not CIDR syntax. |
| `[FtpAliases] <domain>` | Empty list | Alias list for the selected virtual domain. |
| `[FtpDomainList] <domain>` | No mapping; `*` is the fallback | Virtual domain to backing-domain mapping. |
| `[Filter] pre.out.<name>` | No reader in the code | Template entries for file-to-file filter commands using `$1` and `$2` paths; they have no effect unless a feature refers to them. |
| `[Filter] fly.out.lbzip2`, `fly.in.lbzip2`, `fly.out.zstd`, `fly.in.zstd` | No configured command | Streaming compression/decompression commands. |

Streaming filter executables must be installed on the machine executing them.
Adding a definition does not apply it to every transfer; the current stream
manager selects the named `lbzip2` or `zstd` command when using that format.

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

### WebDAV initialization parameters

The Mover's WebDAV servlet forwards initialization-parameter lookups to
`[HttpPlugin]` by name. This is an extension family rather than a fixed
OpenECPDS enum; unset values defer to the bundled Jackrabbit servlet's defaults.
For example, Jackrabbit's `missing-auth-mapping` parameter is distinct from
the OpenECPDS `webdavPath` listener setting.
Only parameters actually read by the bundled servlet apply; arbitrary keys do
not become new features.

<!-- END PROPERTY CATALOGUE -->

## Receive safety and timeouts

Full-object retrieval validates source completion, length and integrity digest
before replacing the target; range reads do not provide full-object validation.
If atomic replacement is unsupported, the existing target is left unchanged.
Atomic replacement does not guarantee crash durability.

`[ECtransGet] readRetryTimeout` is a retry budget for socket read timeouts
without source progress (`30000` ms by default; `0` disables retries), not a
socket timeout or overall deadline. Backend I/O or deletion that ignores
cancellation can still stall. External command filters can hide source or
nonzero-exit failures and retry timeouts without a bound. `deleteOriginal` is
best-effort, is not identity-checked or replayed after restart, and may delete
the source before destination publication.
