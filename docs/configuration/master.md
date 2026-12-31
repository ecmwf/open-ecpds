# Master: ecmwf.properties

The Master is the central OpenECPDS service: it schedules transfers, talks to the
database and exposes the public services. Its configuration file is called
`ecmwf.properties`. It controls scheduling, database access, public services,
operational events and shared infrastructure. This reference lists every option the
Master reads, including options that are absent from the shipped file (for those,
the built-in default applies).

Other services have separate references: [Monitor](monitor.md) and
[Data Mover](mover.md). Terms such as Master, Monitor and Data Mover are explained
in the [glossary](../glossary.md).

!!! tip "Quick start"
    1. Find the option you want to change in the [catalogue](#option-catalogue)
       (sections are in alphabetical order, one section per `[Group]`).
    2. Write the section and the option in your override file (see
       [File location and configuration layers](#file-location-and-configuration-layers)),
       for example:

        ```ini
        [Scheduler]
        maxAcquisitionThreads=60
        ```

    3. Restart the Master and check its log (see
       [Applying and checking a change](#applying-and-checking-a-change)).

## Identity extensions

Identity extensions are optional plug-ins that let the Master check passwords or
look up users in an external system. They are configured in the sections below.
All of them are read once at Master start-up, so changing them requires a restart,
and a configured provider that cannot start stops the Master from starting.

| Section and option | Default | What it does |
|--------------------|---------|--------------|
| `[AuthenticationExtension] class` | Empty | Java class name of the provider that checks passwords and passcodes. When empty and `[TOTP] active=yes`, the bundled ECMWF TOTP adapter is used; when empty and TOTP is not active, only the local Web User passwords stored in the database are used. |
| `[AuthenticationExtension] required` | `no` | `yes` or `no`. With `yes`, the Master refuses to start if no authentication provider is configured. Any other value stops the Master from starting. |
| `[UserDirectoryExtension] class` | Empty | Java class name of the provider that looks up users in an external directory. Empty means no external directory. |
| `[InteractiveLoginExtension] class` | Empty | Java class name of the provider that enables browser-based (single sign-on) login in the Monitor. Empty means browser login is off. |
| `[InteractiveLoginMapping] <Web User ID>` | No mapping | One line per local Web User: a JSON object with the verified external `issuer` and `subject`, for example `alice={"issuer":"https://idp.example.org","subject":"1234"}`. |
| `[RemoteServiceExtensions] <service ID>` | No registration | Maps a service ID to the name of the section that holds that provider's settings. Empty means no remote service extension is registered. |

Provider-specific options are written in the same section as the provider's
`class` option. See [Identity extensions](../concepts/plugin-infrastructure.md#identity-extensions)
for installation, lifecycle and the order in which providers are tried.

The optional [ECaccess directory extension](../administration/ecaccess-identity.md)
uses `host`, `port` (default `640`) and `requestTimeoutMillis` in
`[UserDirectoryExtension]`. `requestTimeoutMillis` is the maximum time, in
milliseconds, that one directory request may take. The default is `10000` and the
accepted range is `1` to `60000`; any other value stops the Master from starting. It
does not change the shared `[RMIClientSocketFactory]` timeouts. This extension looks
users up only: it does not check passwords or passcodes.

See [OpenID Connect login](../administration/openid-connect.md) for the bundled
browser-login provider, its full configuration and the account requirements, and
[Remote service extensions](../concepts/plugin-infrastructure.md#remote-service-extensions)
and the optional [ECaccess transfer module](../transfer-modules/ecaccess.md) for the
remote service providers.

## Credential storage and rotation

`[LocalPasswords] hashWritesEnabled` defaults to `yes` and controls hashed local
password writes. `[LocalPasswords] allowEmptyDataUserPasswords` defaults to `no`,
rejecting empty local Data User passwords and empty passwords used as S3 signing
secrets. Setting it to `yes` permits authentication without a secret.
See the security warning in [Local account passwords](../administration/local-passwords.md).
`[DatabaseEncryption] enabled` defaults to `no`; enabling it encrypts newly
saved separate S3 signing secrets with the configured external PKCS#12 key.
It does not encrypt Host passwords. See
[Local account passwords](../administration/local-passwords.md) for the settings
and key backup requirements.

`[OpenBao]` configures the optional Master vault client. Host password rotation
uses either OpenBao or database storage, selected by
`[HostPasswordRotation] secretStore` (`database` by default, or `openbao`).
Database-backed rotated passwords follow the ordinary Host password storage policy
and are stored in plaintext. Protect database access and backups accordingly.
Rotation settings default to enabled; authorization, endpoint approval and an
allowed callback transport remain required. See [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement)
and, for the evaluation container, [Standalone vault modes](../deployment/standalone-vault.md).

## File location and configuration layers

The source template is
[`etc/master/conf/ecmwf.properties`](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties).
RPM installations place it in `/usr/local/ecpds/master/conf/ecmwf.properties`.
The launcher selects the file with the `ecmwf.properties` JVM property; container
mounts can change where its contents are stored.

Use `/etc/ecpds/master.cnf` or the container/service environment for launcher
settings such as addresses, ports, database connection details and secrets.
The launcher translates supported variables into the JVM properties referenced
by the template. Arbitrary environment variables do **not** automatically become
`ecmwf.properties` options.

The launcher variables that the shipped template uses are:

| Variable | Used for |
|----------|----------|
| `EXTERNAL_ADDRESS` | Address or host name of the Master towards clients (`[Login] hostName` and `externalAddress`). Empty: the machine's host name. |
| `INTERNAL_ADDRESS` | Address used between OpenECPDS components (`[Login] internalAddress`, the RMI and callback sockets). |
| `PORT_ECPDS`, `PORT_FTP`, `PORT_CALLBACK` | TCP ports of the ECpds listener, the FTP listener and the callback endpoint (`[Ports]`). The container image sets `9640`, `9021` and `9600`. |
| `CLI_SHARED_SECRET` | Shared secret of the command-line client (`[Security] cliSharedSecret`). |
| `MONITOR_PUBLIC_URL` | Public address(es) of the Monitor; sets the default of `[OperationalApi] audience`. |
| `DATABASE_ALIAS` | Database address (`[DataBase] alias`). |
| `DATABASE_MIN_SPOOL_SIZE`, `DATABASE_MAX_SPOOL_SIZE` | Minimum and maximum number of database connections (container image defaults `5` and `50`). |
| `RETRIEVAL_MAX_SPOOL_SIZE` | Maximum parallel retrievals (`[Scheduler] maxDownloadThreads`; container image default `50`). |
| `METADATA_MISSING_CONTACTS_MAIL` | `[MetaData] missingContactsMail`. |
| `MAIL_HOST`, `MAIL_USER` | Mail server and account (`[Mail] host` and `user`). Mail notifications are switched on only when both are set. |
| `OPSVIEW_HOST` | OpsView server; when set, OpsView publication is switched on (see [`[OpsViewManager]`](#opsviewmanager)). |

The final directive:

```ini
#include "${master.etc}/ecmwf.properties"
```

loads a local override file from the launcher's `master.etc` directory if it
exists and is readable. Despite the leading `#`, **`#include` is an active
configuration directive**, not an ordinary comment. It must start at the
beginning of the line. The supplied service layout uses a separate directory for
this file, normally `/etc/ecpds/master`; do not point an include back to the
file containing it. An unreadable or missing include produces a warning.

An override contains only the sections and values to change, for example:

```ini
[TransferScheduler]
queueSize=80

[StoragePolicy]
enabled=no
interval=1m
```

Restart the affected service after changing configuration unless a feature's
documentation explicitly describes runtime reload support. Many values are
cached when classes or services initialize. `#reload "Group"` permits the
configuration loader to reload that group, but does not make every consumer
apply a changed value dynamically.

### Overriding values in a container or Kubernetes deployment

The image contains the shipped `ecmwf.properties`; do not edit it inside a running
container, because the change is lost when the container is replaced. Instead,
supply a small override file that holds only the sections and keys to change, and
make it appear in the container as `/etc/ecpds/master/ecmwf.properties` (the
directory that `#include` reads). With Docker or Compose, use a read-only bind
mount of a file from the host. With Kubernetes, put the file in a ConfigMap (or a
Secret when it contains passwords) and mount it at that path, for example with a
`subPath` volume mount. Launcher-level values (addresses, ports, passwords passed
through `master.cnf`) are set as environment variables of the container instead.

### Applying and checking a change

1. Edit the override file and restart the Master (restart the container or pod).
   Most options are read once at start-up.
2. Look at the Master log after the restart. A file that cannot be found or parsed
   is reported as a warning (`Could not load configuration (file ... not found)`
   or `Could not load configuration (error on line: N)`). With debug logging
   enabled, each loaded file is listed (`Loading configuration file <path>`).
3. Confirm the effect of the option itself, for example through the feature it
   controls, using the description in the catalogue below. A misspelled section or
   key name is silently ignored, so check the spelling against the catalogue.

## Syntax and defaults

| Syntax | Meaning |
|--------|---------|
| `[Group]` followed by `key=value` | A case-sensitive section and option name. |
| `# text` | A comment, except recognized directives such as `#include`, `#reload` and `#property`. |
| `${master.data}` | A JVM system property supplied by the launcher. |
| `${Login[hostName]}` | Another option in this configuration. |
| `${fully.qualified.Class.method()}` | A supported static-method substitution used by the templates. |
| `yes` / `no`, `true` / `false` | Boolean values. |
| `30s`, `5m`, `24h`, `7d` | Explicit durations for duration-reading options. The unit letters are `z` (milliseconds), `s` (seconds), `m` (minutes), `h` (hours), `d` (days), `w` (weeks) and `y` (52 weeks). ISO-8601 durations such as `PT30S` are also accepted. |
| `00:15:00` | A time of day (hours:minutes:seconds). Used by options that start work at fixed times, such as `[Scheduler] purgeDataBaseTime`. |

!!! warning "Duration units depend on the reader"
    Options read as durations treat a bare configured number (no unit letter) as
    **hours**, not milliseconds. Plain integer options may instead use
    milliseconds, seconds, minutes, bytes or counts. For example,
    `[Monitor] delay=120` means 120 hours, while `[SocketConfig] connectTimeOut=30000`
    means 30,000 milliseconds (30 seconds). To avoid mistakes, always write the unit
    letter for duration options, for example `120m`. The built-in defaults of duration
    options are expressed in milliseconds; the tables below mark them
    "(duration fallback)".
    A duration that cannot be read (for example `5 minutes`) is silently replaced by
    the built-in default, so check the spelling.

The catalogue tables have four columns:

- **Option:** the exact option name (case-sensitive).
- **Code fallback when absent:** the value the Master uses when the option is not
  in the file. This is the built-in default.
- **Shipped value:** the value written in the template file that comes with
  OpenECPDS. It is not necessarily equal to the code fallback, so removing a line
  from the template can change behaviour. A dash means the template does not set
  the option, so the code fallback applies.
- **Reader:** a link to the source code that reads the option.

`null` means that the reader supplies no value, which is not the same as being safe
to omit. An empty list and an empty string are shown explicitly. In the
descriptions above each table, durations and sizes state their unit.

Context-dependent Java expressions are retained rather than replaced by a
guessed constant. Where readers use different fallbacks, they appear on separate
rows with links to their source. File-content options interpret the configured
value as a **path**, but their fallback is **content**. Shipped credentials are
not reproduced here.

Entries marked **template entry** are not read by name in the Master source code.
They may be consumed through `${...}` substitutions from other options, so their
presence alone does not prove that they switch anything on or off. Named-socket and open-map readers are
documented separately.

## Operational guidance

- Enable native log export, journaling and tracing independently; see
  [Event Logging](../event-logging/overview.md). Only the Master needs Collector
  connectivity and OpenTelemetry connection settings.
- `[StoragePolicy] enabled=yes` can enforce existing policies immediately.
  Read [Storage Lifecycle Policies](../administration/storage-lifecycle-policies.md)
  before enabling it.
- Scheduler switches in `[Server]` enable workers; `[Scheduler]` configures
  their cadence, concurrency and watchdogs. Increasing concurrency also increases
  database, memory and Mover load.
- Repository `*Size` settings select **storage-worker thread counts**, not
  queue capacities or records per batch. Do not use them as retention limits.
- Keep RMI and callback interfaces on trusted networks. Public service bind
  addresses and advertised addresses serve different purposes.
- Protect credentials and keystores with restrictive file permissions.
  `trustAllCerts`, `checkCertificates=no` and plaintext proxy connections
  weaken transport protection; shipped values are not security recommendations.

## Option catalogue

The following sections cover literal property readers, shared infrastructure,
named socket overrides and dynamic option families in the OpenECPDS sources.
Shared components only use their options when instantiated; listing a component
does not enable it. Host, destination, user and transfer-module property families
are linked below rather than conflated with service switches.

### Feature-specific sections

The sections in this part belong to a feature that has its own guide. Their options
are listed here with defaults and units; follow the link for the complete workflow.
Unless stated otherwise, "default" means the value used when the option is absent
from the file, and the shipped file sets the same value.

#### [OperationalApi]

The read-only API that the AI client (MCP) service and the mobile application use.
See [Operate with an AI client](../mcp.md#quick-start-personal-tokens-only) and
[Pairing a mobile application](../mcp.md#pairing-a-mobile-application).
Values outside the stated range are silently moved to the nearest allowed value.

| Option | Default | Unit and range | What it does |
|--------|---------|----------------|--------------|
| `enabled` | `yes` | `yes` or `no` | Switches the API on. It is active only when an audience is known (see `audience`). |
| `audience` | Empty | One or more full URLs, separated by commas or spaces | The MCP address(es) the Master accepts tokens for. When empty, the Master uses each address in the `MONITOR_PUBLIC_URL` setting of the deployment with `/mcp/` added (for example `https://monitor.example.org/mcp/`). When both are empty, the API stays off. |
| `personalTokensEnabled` | `yes` | `yes` or `no` | Lets Web Users create personal access tokens. |
| `personalTokenDefaultDays` | `7` | Days, 1 up to `personalTokenMaxDays` | Lifetime proposed for a new personal token. |
| `personalTokenMaxDays` | `30` in the code, `365` in the shipped file | Days, 1 to 365 | Longest lifetime a user can choose. |
| `personalTokenMaxActive` | `10` | Count, 1 to 100 | Maximum active tokens per user. |
| `maxConcurrent` | `32` | Calls, 1 to 1024 | Calls handled at the same time by this Master. |
| `maxWaitSeconds` | `3` | Seconds, 0 to 8 | How long a call waits for a free place before it is refused. |
| `userMaxConcurrent` | `8` | Calls, 1 to 256 | Calls handled at the same time for one Web User. A Web User can have its own value in its properties (`monitor.apiMaxConcurrent`). |
| `pairingEnabled` | `no` | `yes` or `no` | Lets users pair the mobile application. Needs the API to be active. |
| `pairingSeconds` | `300` | Seconds, 60 to 900 | How long a pairing request waits for the user to approve it. |
| `pairingTokenDays` | `60` | Days, 1 to 365 | Lifetime of the token given to a paired application. |
| `pairingMaxPending` | `200` | Count, 1 to 10000 | Maximum pairing requests waiting at the same time. |
| `pairingPerAddressPerHour` | `10` | Count, 1 to 1000 | Maximum pairing requests from one network address in one hour. |
| `mobileRenewPercent` | `30` | Percent, 1 to 90 | A paired application may renew its token during the last part of the token's life; this is the size of that part. |
| `mobileChainDays` | `365` | Days, 30 to 1095 | Longest time an application stays paired by renewal alone. After that the user pairs again. |
| `oauthEnabled` | `no` | `yes` or `no` | Accepts OAuth 2.0 access tokens of your identity provider (for example Keycloak) on the MCP endpoint and the operations API, next to personal tokens. Needs the API to be active. See [Sign in with OAuth 2.0](../mcp.md#sign-in-with-oauth-20-keycloak). |
| `oauthIssuer` | The `issuer` of `[InteractiveLoginExtension]` | HTTPS address | The exact `iss` value of the access tokens. |
| `oauthJwksUri` | The `jwksUri` of `[InteractiveLoginExtension]` | HTTPS address | Where the Master reads the public keys that sign the tokens (RS256 only). |
| `oauthUserIdClaim` | The `userIdClaim` of `[InteractiveLoginExtension]` | Claim name | The claim of the access token that holds the local Web User ID, used when no `[InteractiveLoginMapping]` entry matches the issuer and subject. |
| `oauthScope` | `ecpds:read` | One scope name | The scope a token must carry. |
| `oauthMaxTokenSeconds` | `3600` | Seconds, 60 to 86400 | The longest life of an accepted token (`exp` minus `iat`). A longer-lived token is refused. |

#### [HostPasswordRotation]

Settings for changing the password of a stopped Destination's Host automatically.
The code defaults equal the shipped values. See
[Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement).

| Option | Default | What it does |
|--------|---------|--------------|
| `secretStore` | `database` | Where rotated passwords are stored: `database` or `openbao` (a vault, see [`[OpenBao]`](#openbao)). Any other value stops the Master from starting. Passwords stored in the database are in plain text, so protect database access and backups. |
| `monitorEnabled` | `yes` | Enables the HTTPS API that the Monitor uses to stage, test and discard a new password. It needs the Monitor-to-Master callback transport. Set the same flag in the Monitor to show **Rotate credential** next to active dissemination Hosts. |
| `selfServiceApprovalEnabled` | `yes` | Lets a user approve, from the Monitor, the endpoint to test and deliver to. With `no`, only endpoints listed in the `[PasswordProbeHosts]` section (one line per Host ID) are accepted. |
| `allowPlaintextCallbacks` | `yes` | Allows the callback from the Mover to use the unencrypted RMI transport. Set `no` when the Master and Movers are not on an isolated network. |
| `deliveryEnabled` | `yes` | Allows the Master to deliver new passwords through a Mover. |
| `activationEnabled` | `yes` | Allows the new password to be activated. Activation also needs `deliveryEnabled` and `retirementEnabled` to be `yes`. |
| `retirementEnabled` | `yes` | Allows the old password to be retired (removed) after the grace period that follows activation. |
| `reauthentication` | `LOCAL_PASSWORD` | How a user proves their identity before a rotation: `LOCAL_PASSWORD` (re-enter the local password) or `FRESH_MFA` (a new multi-factor login). Any other value is refused when used. |

#### [OpenBao]

The optional vault (OpenBao) client of the Master. It is used only when
`[HostPasswordRotation] secretStore=openbao`. See
[Standalone OpenBao](../deployment/standalone-openbao.md).

| Option | Default | What it does |
|--------|---------|--------------|
| `enabled` | `no` | Switches the vault client on. |
| `address` | Empty | URL of the vault, for example `https://openbao.example.org:8200`. Required when `enabled=yes`. |
| `mount` | `ecpds` | Name of the secret engine mount that holds the passwords. |
| `tokenFile` | Empty | Absolute path of the file that holds the vault token (normally written by the OpenBao Agent). Required when `enabled=yes`; a relative path stops the Master from starting. |

#### [NotificationHistory]

Native notification history, replay, and MQTT CloudEvents. All values must be
positive; an invalid value disables the history, and with `revisionFencing=yes` it
stops the Master from starting. The code defaults equal the shipped values. See
[Notification history and replay](../notifications/history.md#enable-history).

| Option | Default | Unit | What it does |
|--------|---------|------|--------------|
| `enabled` | `yes` | `yes` or `no` | Records the notifications sent for each transfer. |
| `revisionFencing` | `yes` | `yes` or `no` | Protects the history from out-of-order updates. It requires `enabled=yes`; otherwise the Master does not start. |
| `retention` | `7d` | Duration | How long history entries are kept. |
| `maxPayloadBytes` | `1073741824` | Bytes (1 GiB) | Maximum total size of the stored history. |
| `maxOutboxBytes` | `1073741824` | Bytes (1 GiB) | Maximum total size of MQTT CloudEvents waiting to be published. |
| `checkpointRetention` | `30d` | Duration | How long replay checkpoints are kept. |
| `mqttTopicPrefix` | `open-ecpds/notifications` | Text | First part of the MQTT topic used for CloudEvents. It must not be empty, must not start with `$`, must not end with `/`, must not contain `+` or `#`, and must be at most 300 characters. |

#### [PhysicalLocation]

Optional, Master-only collection of the physical location of machines (the SNMP
`sysLocation` text) for the System Topology and Data Mover pages. It is off by
default. The companion sections are `[PhysicalLocationSystems]`,
`[PhysicalLocationMachine.<ID>]` and `[PhysicalLocationProfile.<ID>]`. See
[Physical system locations](../monitoring/physical-locations.md) for the target
mappings, credential files and limits. Read at start-up; an invalid configuration
disables the collector without stopping the Master.

| Option | Default | Unit and range | What it does |
|--------|---------|----------------|--------------|
| `enabled` | `no` | `yes` or `no` | Switches the collector on. |
| `interval` | `30m` | Duration, 1m to 7d | Time between two polls of the same machine. |
| `staleAfter` | `24h` | Duration, from `interval` to 30d | Age after which a collected value is shown as stale. |
| `timeout` | `2s` | Duration, 100ms to 10s | Time to wait for each SNMP answer. |
| `retries` | `1` | Count, 0 to 2 | Number of repeated requests after a timeout. |
| `concurrency` | `4` | Count, 1 to 16 | Machines polled at the same time. |
| `maxTargets` | `256` | Count, 1 to 1024 | Maximum number of different machines. |
| `discovery` | `no` | `yes` or `no` | Adds machines automatically from the live inventory. Needs `discoveryProfile` and `allowedNetworks`. |
| `discoveryProfile` | Empty | Profile name | Profile (`[PhysicalLocationProfile.<name>]`) used for discovered machines. |
| `allowedNetworks` | Empty | Up to 64 CIDR networks, separated by commas | Networks in which machines may be discovered. |
| `inventoryInterval` | `1m` | Duration, 10s to 1h | How often the live inventory is read when discovery is on. |
| `discoveryPort` | `161` | Port, 1 to 65535 | SNMP port used for discovered machines. |

<!-- BEGIN PROPERTY CATALOGUE -->

### [API]

API clients (applications that call the Master's REST API). No client is shipped
in this section. Each line is `clientId=secret:service-name-regex`: the secret of the
client, then a regular expression of the service names it may use. Entries are
imported into the database at start-up. Afterwards, manage the clients in the Monitor
and delete the plain-text lines from the file once you have checked the import.

### [CallBack]

The callback endpoint through which Data Movers and Monitors call back to the Master (RMI over TLS). `serverFactory` and `clientFactory` are Java socket-factory classes; leave them as shipped. `requireTrustedTls=yes` refuses callbacks that are not protected by trusted TLS; `requireMutualTls=yes` additionally requires the caller to present a certificate. `port` is the TCP port (in the shipped file taken from `[Ports] callBack`). See [callback TLS setup](../use-cases/data-portal.md#direct-upload-data-path). This section also accepts the [named socket options](#named-socket-sections).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `clientFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:115](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L115) |
| `requireTrustedTls` | `false` | `yes` | [CallBackObject:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L66); [CallBackObject:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L80); [CallBackObject:95](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L95); [CallBackObject:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L103) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:410](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L410) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:405](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L405) |
| `port` | `9000` | `${Ports[callBack]}` | [CallBackObject:54](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L54) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:406](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L406) |
| `requireMutualTls` | `false` | - | [CallBackObject:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L66); [ConnectionManager:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ConnectionManager.java#L190) |
| `serverFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L117) |

### [Command]

External helper commands run by the Master. `ecauth` is the executable that generates ECauth tokens (it overrides `[Server] ecauth`). `sh` is the shell command used to start the ECios helper process. When empty, the command comes from the fallback shown in the table.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `ecauth` | `Cnf.at("Server", "ecauth", Cnf.at("ECauthSession", "cmd"))` | - | [ECauthTokenGenerator:46](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECauthTokenGenerator.java#L46) |
| `sh` | `null` (no reader fallback) | - | [ForkECios:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L169) |

### [DataBase]

**Database password.** The `ECPDS_DATABASE_PASSWORD` environment variable, when nonempty, overrides
the password file specified by `ECPDS_DATABASE_PASSWORD_FILE` or the
`database.passwordFile` JVM property, then the configured `password`. Password
files must contain a nonempty single-line value without a trailing newline.
Supply credentials at deployment time rather than
putting them in an RPM or image. Environment variables may be visible to
privileged users and container administrators; protect access accordingly.

Database connection and tuning. The connection is described by `driver`, `protocol` and `subProtocol` (the JDBC driver and URL prefix, shipped as `org.mariadb.jdbc.Driver`, `jdbc` and `mariadb`), `alias` (the address and name of the database in the form `sequential://<host>[:<port>]/<database>`, for example `sequential://localhost/ecpds`; the shipped file takes it from the launcher variable `DATABASE_ALIAS`), `user` and `password`. See [Database](../architecture/database.md).

Units: `initSleep` is seconds; `purge` is **hours** (database entries older than this are removed by the purge task); `maxTransferLife` is **days** (a transfer record is kept this long after the file expired); `maxIdentityCount` is the number of versions of the same file whose records are kept; `defaultQueryTimeout` is seconds (the longest a query may run when the query sets no limit of its own); `fetchSize` is a number of rows; `retryTransactionDelay` is milliseconds. `initCount` is the number of attempts to connect at start-up, with `initSleep` seconds between two attempts. `cacheStatistics=yes` switches on the database cache counters; leave it `no` except when profiling. The `debug*` options write extra diagnostics to the log. The shipped file uses the Hibernate broker, whose built-in defaults differ from the generic broker shown in the first rows.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `alias` | `null` (no reader fallback) | `${database.alias}` | [ECaccessServer:167](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L167) |
| `alias` | `System.getProperty("database.alias", "")` | `${database.alias}` | [ManagementImpl:3509](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L3509) |
| `backup` | No direct literal reader; template entry | `${master.conf}/backup.sql` | [Template:370](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L370) |
| `brokerFactory` | `ecmwf.common.database.BrokerFactoryOJB` | `ecmwf.common.database.BrokerFactoryHibernate` | [ECaccessServer:165](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L165) |
| `cacheStatistics` | `false` | `no` | [HibernateSessionFactory:233](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/HibernateSessionFactory.java#L233) |
| `debugCache` | `false` | - | [BrokerHibernate:126](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L126) |
| `debugFrequency` | `10000` | - | [BrokerHibernate:132](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L132) |
| `debugPool` | `false` | - | [BrokerHibernate:129](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L129) |
| `debugSql` | `false` | `no` | [ECaccessServer:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L169) |
| `defaultQueryTimeout` | `10` | - | [BrokerHibernate:108](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L108) |
| `driver` | `null` (no reader fallback) | `org.mariadb.jdbc.Driver` | [ECaccessServer:166](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L166) |
| `emulateCalcFoundRows` | `"hsqldb".equalsIgnoreCase(Cnf.at("DataBase", "subProtocol", ""))` | - | [DBResultSet:55](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/DBResultSet.java#L55) |
| `enableStreamingFetch` | `true` | `no` | [BrokerHibernate:111](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L111) |
| `fetchSize` | `500` | - | [BrokerHibernate:102](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L102) |
| `initCount` | `1` | - | [ECaccessServer:148](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L148) |
| `initSleep` | `30` | - | [ECaccessServer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L149) |
| `logEvents` | `true` | `yes` | [ECaccessServer:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L169) |
| `maxIdentityCount` | `7` | `7` | [MasterServer:2346](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L2346) |
| `maxTransferLife` | `210` | `210` | [MasterServer:2347](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L2347) |
| `password` | `null` (no reader fallback) | `Protected value/reference` | [ECaccessServer:225](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L225) |
| `protocol` | `null` (no reader fallback) | `jdbc` | [ECaccessServer:166](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L166) |
| `purge` | `360` | `360` | [ECaccessServer:232](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L232) |
| `repository` | `null` (no reader fallback) | `${master.conf}/sql` | [ECaccessServer:168](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L168) |
| `retryTransactionCount` | `2` | - | [BrokerHibernate:120](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L120) |
| `retryTransactionDelay` | `1000` | - | [BrokerHibernate:123](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L123) |
| `server` | `null` (no reader fallback) | - | [ECaccessServer:168](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L168) |
| `setAutoCommit` | `false` | - | [BrokerHibernate:114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L114) |
| `setReadOnly` | `false` | - | [BrokerHibernate:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L117) |
| `subProtocol` | Empty string | `mariadb` | [DBResultSet:56](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/DBResultSet.java#L56) |
| `subProtocol` | `null` (no reader fallback) | `mariadb` | [ECaccessServer:166](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L166) |
| `user` | `null` (no reader fallback) | `master` | [ECaccessServer:167](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L167) |

### [DataFileAccess]

Limits of the search on the metadata of the files (Data Portal **Metadata search** and the `data/search` route).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `searchMaxDays` | `31` days (kept between 1 and 366) | - | [DataFileAccessImpl:1120](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DataFileAccessImpl.java#L1120) |
| `searchMaxResults` | `1000` files (kept between 1 and 10000) | - | [DataFileAccessImpl:1116](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DataFileAccessImpl.java#L1116) |

### [DatabaseEncryption]

Optional encryption of newly saved separate S3 signing secrets with an AES key stored in an external PKCS#12 keystore. Host passwords are not encrypted. The keystore is only read, never created. The key is cached after first use, so a restart is needed after any change. See [Local account passwords](../administration/local-passwords.md) for key creation and backup.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `enabled` | `false` | `no` | [S3SigningSecret:46](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/S3SigningSecret.java#L46) |
| `keyAlias` | `database-encryption` | - | [DatabaseEncryption:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L72) |
| `keyStore` | Empty (falls back to `[LocalPasswords] s3EncryptionKeyStore`, then to `[DevelopmentDatabaseEncryption] keyStore`) | - | [DatabaseEncryption:58](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L58) |
| `keyStorePassword` | Empty | - | [DatabaseEncryption:71](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L71) |

`[DevelopmentDatabaseEncryption]` (`keyStore`, `keyStorePassword`, `keyAlias` with default `database-encryption`) is a last-resort keystore location for development setups; it is read only when neither `[DatabaseEncryption] keyStore` nor `[LocalPasswords] s3EncryptionKeyStore` is set ([DatabaseEncryption:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L66)). Do not use it in production.

### [DirectUpload]

Security switch for the direct upload path of the Data Portal (browser upload sent straight to a Data Mover). `allowPlaintextCallbacks` (default `no`) must stay `no` unless the Master and the User Data Mover are on an isolated network: `yes` allows the upload pre-flight check and the accounting messages to travel over unauthenticated, unencrypted RMI, which anyone with network access can observe or modify. It must be set identically on the Master and on the Mover. Restart the service after changing it. See the [Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowPlaintextCallbacks` | `false` | `no` | [CallBackObject:102](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L102); [MoverProvider:1810](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L1810) |

### [ECaccessScheduler]

Shared scheduler's minimum wait duration.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `minimumWait` | `1000` ms (duration fallback) | - | [ECaccessScheduler:59](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessScheduler.java#L59) |

### [ECauthModule]

Settings for the ECauth service (the authentication service used for token-based logins). On the Master only `connectionTimeout` is read: the longest time to wait for a connection to ECauth, as a duration (`10s`; a bare number is hours, so write the unit). The host-list and account options of this section belong to the Data Mover; see the [Data Mover reference](mover.md#ecauthmodule).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `connectionTimeout` | `10000` ms (duration fallback) | - | [Tools:163](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L163); [Tools:253](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L253); [Tools:359](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L359) |

### [ECauthSession]

Fallback command for ECauth token generation. `[Command] ecauth` and `[Server] ecauth` take precedence over it. When none of the three is set, no token can be generated.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cmd` | `null` (no reader fallback) | - | [ECauthTokenGenerator:47](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECauthTokenGenerator.java#L47) |

### [ECios]

ECios helper start/kill socket timeouts, in milliseconds. Also accepts named socket overrides.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `killSoTimeout` | `15000` | - | [ForkECios:258](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L258) |
| `startSoTimeout` | `15000` | - | [ForkECios:179](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L179) |

### [ECpdsBase]

Database-facing cache durations. `cachePause` is the pause between cache refreshes, `cacheTimeout` is how long a cached entry stays valid and `resultCacheTimeout` is how long the result of a repeated query is reused. A bare number is read as hours, so always give a unit (`30s`, `5m`, or `z` for milliseconds). Read at startup; a restart is needed.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cachePause` | `5000` ms (duration fallback) | - | [ECpdsBase:413](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/ECpdsBase.java#L413) |
| `cacheTimeout` | `60000` ms (duration fallback) | - | [ECpdsBase:410](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/ECpdsBase.java#L410) |
| `resultCacheTimeout` | `30000` ms (duration fallback); `0` disables the reuse | `30s` | [ECpdsBase:416](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/ECpdsBase.java#L416) |

### [ECpdsClient]

ECpds socket-client read timeout and verified-upload setting. The timeout is
distinct from the server-side plugin timeout. Direct portal uploads require
verified framing; see the
[Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path)
for details.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `soTimeOut` | `60000` | - | [ECpdsClient:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L103) |
| `verifiedUpload` | `false` | - | [ECpdsClient:105](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L105) |

### [ECpdsPlugin]

The ECpds listener: the service that receives file submissions and requests from clients such as the [ECPDS command-line client](../getting-started/ecpds-cli.md). `port` is the TCP port (shipped value from `[Ports] ecpds`, `6640` when absent). `checkPort=yes` accepts only clients connecting from a privileged source port (below 1024). `SocketSoTimeout` and `soTimeOut` are read timeouts in milliseconds. `resetDataTransferSchedulesByGroup=yes` resets the schedules of a transfer group when the group completes. `defaultApplication` (`pgen`) is the metadata application name that is treated as the standard one: when a request names a different application, the stream name becomes `<stream>-<application>`. When a client waits for a transfer group to finish, `waitForInitialWait` is how long to keep waiting for the first files of the group to appear, and `waitForRefreshInterval` is the minimum time between two progress messages sent to the client; `waitForReloadInterval` is how often the Master re-reads the list of files still waiting for each group. All three are durations (write a unit). The section also accepts the [named socket options](#named-socket-sections).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `SocketSoTimeout` | `60000` | - | [ECpdsPlugin:610](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L610) |
| `checkPort` | `true` | `no` | [ECpdsPlugin:777](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L777) |
| `defaultApplication` | `pgen` | - | [ECpdsPlugin:156](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L156) |
| `failOnDestinationNotFound` | `true` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java); [ECpdsPlugin:1989](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L1989); [ECpdsPlugin:2148](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L2148) |
| `forceStandby` | `false` | - | [ECpdsPlugin:138](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L138) |
| `host` | `Cnf.at("Login", "hostName", "localhost")` | - | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `ignoreMissingScheduleTime` | `true` | - | [ECpdsPlugin:1667](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L1667) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[externalAddress]}` | [Template:477](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L477) |
| `maxSourceNameLength` | `255` | - | [ECpdsPlugin:153](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L153) |
| `port` | `Cnf.at("Ports", "ecpds", 6640)` | `${Ports[ecpds]}` | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |
| `port` | `null` (no reader fallback) | `${Ports[ecpds]}` | [ECpdsPlugin:468](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L468) |
| `resetDataTransferSchedulesByGroup` | `false` | `yes` | [ECpdsPlugin:160](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L160) |
| `soTimeOut` | Inherits `[SocketConfig] soTimeOut` | `600000` | [Template:479](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L479) |
| `transferGroup` | `null` (no reader fallback) | - | [ECpdsPlugin:295](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L295) |
| `waitForInitialWait` | `25000` ms (duration fallback) | - | [ECpdsPlugin:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L149) |
| `waitForRefreshInterval` | `15000` ms (duration fallback) | - | [ECpdsPlugin:145](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L145) |
| `waitForReloadInterval` | `5000` ms (duration fallback) | - | [ECpdsPlugin:141](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L141) |

### [ECproxyPlugin]

The ECproxy data listener belongs to the Data Mover; see the [Data Mover reference](mover.md#ecproxyplugin) for its port, buffers and timeouts. The Master reads only `repository`: the directory on which it tests, when it starts, whether the file system lets a file be deleted while it is still open. The test creates and removes a small temporary directory there. The default is `/tmp`; set it to the directory that holds the transfer data. The result is written to the Master log at start-up.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `repository` | `/tmp` | - | [RegularFile:109](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L109) |

### [ExecModule]

Defaults for the executable (Exec) transfer module, which hands each file to a program. `script` is the program to run; it must exist and be readable, otherwise the transfer fails. `dir` is the working directory (the transfer directory when empty). `args` is extra arguments for the program. `synchronous=yes` waits for the program to finish. `returnCode` is the exit status that means success. `usePipe=yes` passes the arguments on standard input. `mkdirs=yes` creates missing parent directories. `usetmp=yes` first writes the received file under a temporary name made of `prefix` and `suffix`; when both are empty, the suffix `.tmp` is used.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `args` | Empty string | - | [ExecModule:123](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L123) |
| `dir` | `dir` | - | [ExecModule:119](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L119) |
| `mkdirs` | `true` | - | [ExecModule:124](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L124) |
| `prefix` | Empty string | - | [ExecModule:126](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L126) |
| `returnCode` | `0` | - | [ExecModule:122](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L122) |
| `script` | `System.getProperty("ecmwf.dir", "../..") + "/gateway/bin/ectrans"` | - | [ExecModule:114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L114) |
| `suffix` | Empty string | - | [ExecModule:127](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L127) |
| `synchronous` | `true` | - | [ExecModule:120](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L120) |
| `usePipe` | `false` | - | [ExecModule:121](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L121) |
| `usetmp` | `true` | - | [ExecModule:125](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/module/ExecModule.java#L125) |

### [ExecutorManager]

Opt-in virtual-thread execution for the shared executor. This is not a general scheduler concurrency limit.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowVirtualThread` | `false` | - | [ExecutorManager:79](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ExecutorManager.java#L79) |

### [FTPActiveSocket]

The native FTP/FTPS listener reads `listenAddress` here for outgoing active
data connections. Configure their timeout and port through `[FtpPlugin]`.

The shipped file also sets the named-socket options `soTimeOut=7200000` (milliseconds) and `reuseAddress=yes` in this section (see [Named socket sections](#named-socket-sections)).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `listenAddress` | `[FtpPlugin] listenAddress` | - | [FtpPlugin:456](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L456) |

### [FTPPassiveSocket]

`boundAddress` supplies a fallback PASV advertised address when
`[FtpPlugin] passiveExternalAddress` is absent. Passive binding and port allocation
are controlled by `[FtpPlugin] passiveAddress` and `passivePorts`; named-socket
privileged-port ranges do not configure this listener.

The shipped file also sets the named-socket options `privilegedLocalPort=yes`, `minPrivilegedPort=50000`, `maxPrivilegedPort=60000` and `soTimeOut=300000` (milliseconds) in this section (see [Named socket sections](#named-socket-sections)).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `boundAddress` | No configured advertised address | - | [FtpPlugin:466](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L466) |

### [Filter]

Streaming compression/decompression command definitions. The four `fly.*` keys are read by the stream manager. The template also retains `pre.out.*` definitions, but the current source has no direct reader for those entries.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `fly.in.lbzip2` | Empty command list | - | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `fly.in.zstd` | Empty command list | - | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `fly.out.lbzip2` | Empty command list | - | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |
| `fly.out.zstd` | Empty command list | - | [StreamManagerImp](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamManagerImp.java) |

### [FtpDomainList]

Virtual FTP/SFTP domain mappings; arbitrary domain names are supported. `*` is the fallback. Domain mappings select backing filesystem/domain implementations, not network listener addresses.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `*` | `null` (no reader fallback) | `*` | [DOMAIN:47](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/DOMAIN.java#L47); [MinaFileSystemAccessor:871](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L871) |
| `attachments` | No mapping; uses `*` fallback | `attachments:` | [Template:506](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L506) |
| `countries` | No mapping; uses `*` fallback | `countries:` | [Template:508](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L508) |
| `data` | No mapping; uses `*` fallback | `data:` | [Template:510](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L510) |
| `destinations` | No mapping; uses `*` fallback | `destinations:` | [Template:507](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L507) |
| `hosts` | No mapping; uses `*` fallback | `hosts:` | [Template:509](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L509) |
| `types` | No mapping; uses `*` fallback | `types:` | [Template:511](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L511) |

### [FtpPlugin]

The FTP/FTPS listener of the Master (Apache FTPServer). It is started only when `ftp` is listed in [`[PluginList]`](#pluginlist). The same options exist on the Data Mover (see the [Mover's FtpPlugin reference](mover.md#ftpplugin)); only the shipped values differ. Standalone disables this Master listener and serves FTPS through the Mover.

TLS (FTPS) is off in the shipped file. To turn it on, set `tlsEnabled=yes`. The keystore is taken from `[FtpPlugin] keyStore`, otherwise from `[HttpPluginSSL] keyStorePath`, `[HttpPlugin] keyStore` or `[Security] SSLKeyStore` (in that order). When `[FtpPlugin] keyStore` itself is not set and the keystore file is missing or empty, a self-signed certificate is created there. When `keyStore` is set, the file must already exist and hold a private key with its certificate chain, otherwise the listener does not start. `requireTls=yes` and `implicitTlsPort` need `tlsEnabled=yes`. Timeouts named `soTimeOut` and `dataTimeOut` are in milliseconds. Example:

```ini
[FtpPlugin]
tlsEnabled=yes
requireTls=yes
passivePorts=50000-50100
passiveExternalAddress=ftp.example.org
```

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activeEnabled` | `true` | - | [FtpPlugin:467](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L467) |
| `activeLocalPort` | `0` (automatic) | - | [FtpPlugin:471](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L471) |
| `browser` | Empty content | `${master.conf}/ftp/browser.txt` | [FtpPlugin:675](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L675) |
| `dataTimeOut` | `600000` ms | `600000` | [FtpPlugin:462](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L462) |
| `enabledProtocols` | `TLSv1.3,TLSv1.2` | - | [FtpPlugin:548](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L548) |
| `ext` | Empty list | Empty | [Util:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/Util.java#L190) |
| `extended` | `true` | `yes` | [FtpPlugin:445](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L445) |
| `hidden` | Empty list | Empty string | [DOMAIN:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/DOMAIN.java#L53) |
| `implicitTlsPort` | `0` (no implicit FTPS listener) | - | [FtpPlugin:208](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L208) |
| `keyPassword` | The keystore password | - | [FtpPlugin:525](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L525) |
| `keyStore` | `[HttpPluginSSL] keyStorePath`, then `[HttpPlugin] keyStore`, then `[Security] SSLKeyStore` | - | [FtpPlugin:509](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L509) |
| `keyStorePassword` | `[HttpPluginSSL] keyStorePassword`, then `[HttpPlugin] keyStorePassword`, then `[Security] SSLKeyStorePassword` | - | [FtpPlugin:511](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L511) |
| `keyStoreType` | `[HttpPluginSSL] keyStoreType`, then `[HttpPlugin] keyStoreType`, then `PKCS12` | - | [FtpPlugin:516](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L516) |
| `listenAddress` | `0.0.0.0` | `${Login[externalAddress]}` | [FtpPlugin:456](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L456) |
| `maxLoginFailures` | `3` | - | [FtpPlugin:231](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L231) |
| `maxThreads` | `0`: as many threads as `maxConnections` | - | [FtpPlugin:229](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L229) |
| `passive` | `true` | `yes` | [FtpPlugin:442](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L442) |
| `passiveAddress` | The control connection's local address | - | [FtpPlugin:464](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L464) |
| `passiveExternalAddress` | `[FTPPassiveSocket] boundAddress`, otherwise the passive bind address | - | [FtpPlugin:466](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L466) |
| `passivePorts` | `0` (automatic) | - | [FtpPlugin:463](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L463) |
| `port` | `21` | `${Ports[ftp]}` | [FtpPlugin:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L110) |
| `requirePrivateData` | `true` | - | [FtpPlugin:432](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L432) |
| `requireTls` | `false` | - | [FtpPlugin:427](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L427) |
| `rest` | `true` | - | [FtpPlugin:446](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L446) |
| `socketBuffer` | `[Other] buffer` (`65536` when absent); `0` is the system default | - | [CurrentContext:87](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/CurrentContext.java#L87) |
| `soTimeOut` | `600000` ms | `600000` | [FtpPlugin:458](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L458) |
| `tlsEnabled` | `false` | - | [FtpPlugin:207](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L207) |
| `tail` | `Direct comments to ecaccess@ecmwf.int` | `FTP Admin Interface` | Not read by the native listener |
| `welcome` | Empty content | `${master.conf}/ftp/welcome.txt` | [FtpPlugin:675](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L675) |

Meaning of the options not explained above: `port` is the control port; `listenAddress` the address the listener binds to; `passive`, `extended` (EPSV and EPRT commands) and `rest` (resume with REST) switch FTP features off with `no`; `activeEnabled=no` refuses active-mode data connections; `activeLocalPort` is the local port used for them (`0` lets the system choose); `passivePorts` is the range of ports offered to clients in passive mode, written as `50000-50100` (`0` lets the system choose) and `passiveAddress` the local address those ports are opened on; `passiveExternalAddress` is the address announced to clients, which must be set when the Master is behind address translation; `maxLoginFailures` is the number of wrong logins allowed on one connection; `maxThreads` caps the worker threads (`0` uses the `maxConnections` value of the plug-in definition); `welcome` and `browser` are text files shown to command-line and browser clients; `hidden` lists the virtual domains (see [`[FtpDomainList]`](#ftpdomainlist)) that are hidden from the root directory listing; `requireTls=yes` refuses logins on a connection that is not yet protected by TLS; `requirePrivateData=yes` (the default) refuses any attempt of a TLS client to switch off the encryption of its data connections (the `PROT` command accepts only `P`).

`ext` lists prefixes: a client path that starts with `NAME:` for a listed `NAME` (case-insensitive) is passed to the file system unchanged instead of being resolved against the current directory. `socketBuffer` is the size in bytes of the data-connection socket buffers (`0` selects the system default). The template's `help` and `tail` entries do not control the native listener's built-in HELP or command-reply text.

### [GeoIP]

Forced locations for IP addresses or host names, used for the Live Earth globe and for geoblocking when automatic lookup is wrong or impossible (for example for local addresses). A key `forced.<address-or-prefix>` gives the location as `latitude,longitude[,continent,country,city]`; continent, country and city are required for geoblocking. The longest matching prefix wins (`forced.1.2.3.4` beats `forced.1.2`; a prefix matches whole dot-separated parts). The shipped entry is an example. Restart the Master after changing the section. See [Live Earth monitoring](../monitor-ui/monitoring.md).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `forced.136.156` | No direct literal reader; template entry | `44.520320,11.360250,Europe,IT,Bologna` | [Template](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties) |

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

### [LocalPasswords]

Storage rules for local account passwords. `hashWritesEnabled` (default `yes`) stores local passwords as one-way hashes when they are saved. `allowEmptyDataUserPasswords` (default `no`) rejects empty Data User passwords and empty S3 signing secrets; `yes` permits authentication without a secret. `s3EncryptionKeyStore`, `s3EncryptionKeyStorePassword` and `s3EncryptionKeyAlias` select the keystore used to read and write encrypted S3 secrets when `[DatabaseEncryption] keyStore` is empty. Restart the Master after changing them. See [Local account passwords](../administration/local-passwords.md).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `allowEmptyDataUserPasswords` | `false` | `no` | [MasterServer:1351](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L1351) |
| `hashWritesEnabled` | `true` | `yes` | [BrokerHibernate:1114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L1114) |
| `s3EncryptionKeyAlias` | `s3-signing` | - | [DatabaseEncryption:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L64) |
| `s3EncryptionKeyStore` | Empty | - | [DatabaseEncryption:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L62) |
| `s3EncryptionKeyStorePassword` | Empty | - | [DatabaseEncryption:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L63) |

### [Login]

The identity of the Master: its name, the credential it uses to register with other components, and its network addresses. `hostName` is the name under which the Master is known (shipped: the machine's host name). `root` is the unique name used to identify this Master in the database, notifications and event logs; it defaults to `hostName`. `password` is the registration credential shared with Monitors and Data Movers. `externalAddress` is the address used by clients outside the platform and `internalAddress` the address used between OpenECPDS components; both are used only through `${Login[...]}` references in other sections, so changing them changes those sections. Several readers have their own fallback when `hostName` is absent, so do not remove the identity options.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `externalAddress` | No direct literal reader; template entry | `${Login[hostName]}` | [Template:38](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L38) |
| `hostName` | `InetAddress.getLocalHost().getHostName()` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [ECaccessScheduler:337](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessScheduler.java#L337); [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149) |
| `hostName` | `role` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [TransferTracing:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L110) |
| `hostName` | `null` (no reader fallback) | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [MasterServer:8462](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8462) |
| `hostName` | `master` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [OperationalEvents:144](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L144); [OperationalEvents:144](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L144) |
| `hostName` | `localhost` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `internalAddress` | No direct literal reader; template entry | `${master.internalAddress}` | [Template:41](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L41) |
| `password` | `null` (no reader fallback) | `Protected value/reference` | [MasterServer:8078](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8078) |
| `root` | `Cnf.at("Login", "hostName", role)` | - | [TransferTracing:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L110) |
| `root` | `Cnf.at("Login", "hostName")` | - | [MasterServer:8462](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8462) |
| `root` | `Cnf.at("Login", "hostName", "master")` | - | [OperationalEvents:144](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L144); [OperationalEvents:144](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L144) |
| `service` | `Cnf.at("Login", "hostName", InetAddress.getLocalHost().getHostName())` | - | [ECaccessScheduler:337](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessScheduler.java#L337); [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149) |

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

### [Mail]

How the Master sends (and, optionally, reads) e-mail, for example the notification e-mails. `host` is the mail server and `user` the account name; `smtpHost` replaces `host` for outgoing mail only. `port` is the SMTP port (`25`). `auth=yes` logs in with `user` and `password`. `starttls=yes` requires an encrypted SMTP connection (STARTTLS). `defaultFrom` is the sender address used when a message has none (the `user` value by default). With no `host`, no mail can be sent.

The `store*` options are only needed to read mail: `storeHost` and `storeType` (`imap`, `imaps`, `pop3` or `pop3s`) enable it; `storePort` defaults to the standard port of the type (`993`, `143`, `995`, `110`) when `-1`; `folderName` is the folder to read; `tls=yes` requires STARTTLS on a non-encrypted store type. When `storeHost` or `storeType` is empty, the Master only sends mail. Keep `password` in a protected local override file. Example:

```ini
[Mail]
host=smtp.example.org
port=587
user=ecpds@example.org
password=secret
starttls=yes
```

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `auth` | `true` | - | [MailMBean:286](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L286) |
| `debug` | `false` | - | [MailMBean:280](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L280) |
| `defaultFrom` | `mailUser` | - | [MailMBean:445](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L445) |
| `folderName` | `INBOX` | - | [MailMBean:277](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L277) |
| `host` | Empty string | `${mail.host}` | [MailMBean:272](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L272) |
| `password` | Empty string | - | [MailMBean:276](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L276) |
| `port` | `25` | - | [MailMBean:284](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L284) |
| `smtpHost` | `defaultHost` | - | [MailMBean:273](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L273) |
| `starttls` | `true` | - | [MailMBean:285](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L285) |
| `storeHost` | Empty string | - | [MailMBean:274](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L274) |
| `storePort` | `-1` | - | [MailMBean:302](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L302) |
| `storeType` | Empty string | - | [MailMBean:279](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L279) |
| `tls` | `true` | - | [MailMBean:314](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L314) |
| `user` | Empty string | `${mail.user}` | [MailMBean:275](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/MailMBean.java#L275) |

### [Master]

`updateECproxyAddressAndPort=yes` makes the Master replace the ECproxy address and port stored for a Data Mover as soon as that Mover registers with a different address or port. With `no` (the default), a stored address is kept and a warning is logged; an empty stored address is always filled in.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `updateECproxyAddressAndPort` | `false` | - | [MasterServer:4909](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L4909) |

### [MetaData]

How the Master handles the contact information of destinations (see [Destination metadata](../administration/destination-metadata.md)). `reload` is how often the contacts are re-read, as a duration (shipped `24h`; with no unit a number is hours). `missingContactsMail` is the e-mail address to which the Master sends the list of destinations that have no contact, each time the contacts are re-read; empty means no e-mail is sent.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `missingContactsMail` | Empty string | `${metadata.missingContactsMail}` | [ManagementImpl:253](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L253) |
| `reload` | `86400000` ms (duration fallback) | `24h` | [ManagementImpl:197](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L197) |

### [Monitor]

Reporting of the status (green, yellow, red, blue) of the Destinations to an external monitoring system; the shipped provider is OpsView (see [`[OpsViewManager]`](#opsviewmanager)). It is independent of the Monitor web interface. `activated=yes` switches the reporting on. `debug=yes` writes each status message to the log. `dontSend=yes` prepares and logs the messages but does not send them (useful for testing). `delay` is the pause between two status reports, a duration: the shipped bare `120` means **120 hours**, whereas the code fallback is 5 minutes. Write the unit, for example `5m`.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activated` | `false` | `no` | [MonitorManager:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L72) |
| `debug` | `false` | `no` | [MonitorManager:78](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L78) |
| `delay` | `300000` ms (duration fallback) | `120` | [MonitorManager:75](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L75) |
| `dontSend` | `false` | `no` | [MonitorManager:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/monitor/MonitorManager.java#L81) |

### [MQTTActivity]

Bounded database-backed MQTT publication history, independent of OpenTelemetry.
Updates are coalesced by a background worker; database failures do not retry MQTT publication.
By default, the dashboard retains up to 2,000 publications for 24 hours and 8 MiB of metadata.
The regular database purge also removes expired history for inactive Masters.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `owner` | `[Login] root`, then `[Login] hostName`, then `master` | Not set | [MasterServer:240](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L240) |
| `maxEntries` | `2000` | `2000` | [MQTTActivity:59](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MQTTActivity.java#L59) |
| `maxBytes` | `8388608` | `8388608` | [MQTTActivity:60](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MQTTActivity.java#L60) |
| `retentionHours` | `24` | `24` | [MQTTActivity:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MQTTActivity.java#L61) |

All limits must be positive integers. `maxEntries` must be below 2,147,483,647;
`retentionHours` must not exceed 2,147,483,647. `maxBytes` is a signed 64-bit byte
count measuring serialized UTF-8 metadata, not total heap or database storage.
Larger limits increase memory use, database storage and restart recovery work.
Oldest entries are evicted when count or byte limits are exceeded.
Age is measured from the publication's last update. Each row stores its expiry so
the regular purge honors each Master's retention, including inactive Masters.
After a retention change, retained rows receive their new expiry when that Master
loads and persists history; already deleted history cannot be recovered.
The dashboard's **All retained history** time window covers the configured age limit.

Keep `owner` stable across failover and run only one active Master per database,
regardless of owner. The owner must contain 1-255 characters. Changes require a
Master restart. See
[Monitoring publication activity](../notifications/mqtt-dissemination.md#monitoring-publication-activity).

### [NetworkWeather]

Upper limits for the Network Weather feature (see [transfer network statistics](../monitoring/transfer-statistics.md)). The limits protect the Master from oversized configurations: `maxSources` (sources), `maxSelectedPaths` (selected network paths), `maxCandidates`, `maxProbePolicies` (probe policies) and `maxHostChoices` are counts; `maxConfigurationBytes` and `maxControlResponseBytes` are bytes (`49152` and `65536`). The feature itself is switched on in the Monitor; these options only bound the work the Master accepts.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `maxCandidates` | `500` | `500` | [WeatherLimits:40](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L40) |
| `maxConfigurationBytes` | `49152` | `49152` | [WeatherLimits:41](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L41) |
| `maxControlResponseBytes` | `65536` | - | [WeatherLimits:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L53) |
| `maxHostChoices` | `5000` | `5000` | [WeatherLimits:40](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L40) |
| `maxProbePolicies` | `50` | `50` | [WeatherLimits:40](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L40) |
| `maxSelectedPaths` | `50` | `50` | [WeatherLimits:39](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L39) |
| `maxSources` | `20` | `20` | [WeatherLimits:39](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/weather/WeatherLimits.java#L39) |

### [OpenTelemetry]

Master-only log, metric and trace SDK defaults. Metric intervals/timeouts and log/trace schedule delays are milliseconds; queue/batch limits count records or spans, and sample ratio is 0-1. `tlsVerify` (`yes` or `no`) controls the validation of the certificate of the OTLP collector; keep it `yes` in production, because `no` exposes tokens and data to anyone who can intercept the connection (host-name checks remain), and `no` cannot be combined with client TLS credentials. Standard JVM/environment SDK settings override these defaults. With log journaling enabled, log queue/batch values govern only in-memory fail-open delivery, not the database backlog.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `logsMaxExportBatchSize` | `512` | `512` | [OperationalEvents:155](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L155) |
| `logsMaxQueueSize` | `2048` | `2048` | [OperationalEvents:154](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L154) |
| `logsScheduleDelayMillis` | `1000` | `1000` | [OperationalEvents:156](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L156) |
| `metricsEnabled` | `false` | `no` | [TransferMetrics:68](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/TransferMetrics.java#L68) |
| `metricsExportIntervalMillis` | `60000` | `60000` | [TransferMetrics:75](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/TransferMetrics.java#L75) |
| `metricsExportTimeoutMillis` | `30000` | `30000` | [TransferMetrics:76](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/TransferMetrics.java#L76) |
| `tracesEnabled` | `false` | `no` | [TransferTracing:88](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L88) |
| `tracesMaxExportBatchSize` | `512` | `512` | [TransferTracing:100](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L100) |
| `tracesMaxQueueSize` | `2048` | `2048` | [TransferTracing:99](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L99) |
| `tracesSampleRatio` | `0.01` | `0.01` | [TransferTracing:98](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L98) |
| `tracesScheduleDelayMillis` | `1000` | `1000` | [TransferTracing:101](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L101) |
| `tlsVerify` | `yes` | `yes` | [TelemetryTls:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TelemetryTls.java#L61) |

### [OperationalEvents]

Independent Splunk-file and native OpenTelemetry event outputs. Journaling persists events before OTLP delivery; install the journal schema before enabling it. `journalOwner` must remain stable and distinguish independent Masters.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `journalCriticalOldestAgeMillis` | `1800000` | `1800000` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalCriticalPendingCount` | `10000` | `10000` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalEnabled` | `false` | `no` | [OperationalEvents:104](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L104) |
| `journalMaxEventBytes` | `65536` | `65536` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalMaxMemoryBytes` | `16777216` | `16777216` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalMaxMemoryEvents` | `4096` | `4096` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalMaxPayloadBytes` | `134217728` | `134217728` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalMaxPendingEvents` | `50000` | `50000` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalOwner` | `Cnf.at("Login", "root", Cnf.at("Login", "hostName", "master"))` | - | [OperationalEvents:143](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L143) |
| `journalWarningOldestAgeMillis` | `300000` | `300000` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `journalWarningPendingCount` | `1000` | `1000` | [OperationalEvents](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java) |
| `openTelemetryEnabled` | `false` | `no` | [OperationalEvents:101](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L101) |
| `splunkEnabled` | `true` | `yes` | [OperationalEvents:100](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L100) |

The warning and critical thresholds are positive values, and each warning value
must be lower than its corresponding critical value. They are loaded at Master
startup. Reaching either the pending-count or oldest-admission-age threshold
raises the corresponding alert on the journal page.

`journalMaxMemoryEvents` and `journalMaxMemoryBytes` bound the in-memory admission
queue before database persistence (defaults: 4,096 events and 16 MiB).
`journalMaxPendingEvents` and `journalMaxPayloadBytes` bound persisted pending
records for the journal owner (defaults: 50,000 events and 128 MiB).
Byte limits measure serialized UTF-8 telemetry, not source-file sizes or total
Java heap/database storage. New events are dropped when capacity is exhausted;
existing pending records are not purged automatically.

All five limits must be positive; event-count limits must be below 2,147,483,647.
Changes require a **Master restart**. `journalMaxEventBytes` defaults to 65,536
bytes (64 KiB) and cannot exceed 16,777,215 bytes, the MEDIUMTEXT column limit.
The effective single-event ceiling is the smallest of this setting and the two
queue byte limits. Database packet and Collector limits remain separate. Raising
memory limits increases potential heap usage and telemetry lost
on a crash. See [Database-backed event journal](../event-logging/overview.md)
for delivery guarantees and operational guidance.

### [Operator]

The template of the one-line message that the Master writes to the `OperatorLogs` log for each transfer operation. Placeholders such as `$destination[name]`, `$dataFile[metaTime]` or `$host[login]` are replaced by the values of the transfer. There is no built-in default: when the option is absent, no operator line is written.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `template` | `null` (no reader fallback) | `$destination[name]: $dataFile[metaTime]-$dataFile[metaStream]($dataFile[timeStep]) -> $dataTransfer[target]($dataFile[formatSize]) $system[message] on $transferMethod[name]://$host[login]@$host[host]($host[nickname];$host[networkCode]) $dataTransfer[comment]` | [TransferScheduler:3382](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3382) |

### [OpsViewManager]

The Master launcher reads `/etc/ecpds/master.cnf` and propagates a nonempty
`OPSVIEW_HOST` as `-Dopsview.host`, also enabling Opsview publication.
The shipped template explicitly configures every endpoint, including
`urlNotes=https://${opsview.host}/rest/notes/service`, so it does not need a
`url` setting. A JVM started directly from an IDE does not read
the shell file: supply `-Dopsview.host` and `-Dopsview.activated=yes` as VM
arguments instead. Individual endpoint options remain configurable. An omitted
endpoint uses its REST path under the optional `url` base, whose code fallback
is `https://localhost:1443`.

The `ECPDS_OPSVIEW_PASSWORD` environment variable, when nonempty, overrides
the configured `password`. Supply credentials at deployment time rather than
putting them in an RPM or image. Environment variables may be visible to
privileged users and container administrators; protect access accordingly.

OpsView publication endpoints, credentials, filters and TLS verification. URLs default relative to `url`; filter names differ by acquisition/dissemination/other roles. `trustAllCerts=true` skips certificate validation.

For temporary HTTP diagnostics, set `debugHttp=yes` in `[OpsViewManager]` and
restart the Master. Requests and responses, including login, status updates,
notes, host synchronization and reloads, are logged at **WARN** so the normal
Master logging configuration captures them without enabling general DEBUG logs.
Paired records share a trace ID and include method, sanitized endpoint, supplied
query parameters, headers, timeout, response status, elapsed time and complete,
untruncated bodies. JSON is compacted; non-JSON responses are included with
line breaks escaped. Malformed authentication bodies are omitted.

Passwords, tokens, authorization headers and cookies are redacted; URL
credentials and embedded URL queries are omitted. Operational payloads, including
notes and contact information, are still sensitive. Restrict access to these
logs, allow for substantial log volume and overhead, and disable the flag after
the investigation. The default is `no`; disabled tracing does not parse or
format payloads for logging. This setting is read at JVM startup.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `acquisitionFilterName` | `ECPDS_Acquisition` | - | [OpsViewManager:134](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L134) |
| `activated` | `true` | `${opsview.activated}` | [OpsViewManager:88](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L88) |
| `debugHttp` | `false` | `no` | [OpsViewManager:90](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L90) |
| `disseminationFilterName` | `ECPDS_Dissemination` | - | [OpsViewManager:130](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L130) |
| `filterName` | No direct literal reader; template entry | `ECPDS_Destinations` | [Template:462](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L462) |
| `options` | Empty string | - | [OpsViewManager:95](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L95) |
| `otherFilterName` | `ECPDS_Other` | - | [OpsViewManager:138](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L138) |
| `password` | Empty string | `Protected value/reference` | [OpsViewManager:127](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L127) |
| `trustAllCerts` | `true` | `yes` | [OpsViewManager:163](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L163); [OpsViewManager:246](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L246) |
| `url` | `https://localhost:1443` | - | [OpsViewManager:100](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L100) |
| `urlDetail` | `URL + "/rest/detail"` | `https://${opsview.host}/rest/detail` | [OpsViewManager:120](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L120) |
| `urlHost` | `URL + "/rest/config/host"` | `https://${opsview.host}/rest/config/host` | [OpsViewManager:106](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L106) |
| `urlLogin` | `URL + "/rest/login"` | `https://${opsview.host}/rest/login` | [OpsViewManager:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L103) |
| `urlNotes` | `URL + "/rest/notes/service"` | `https://${opsview.host}/rest/notes/service` | [OpsViewManager:114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L114) |
| `urlReload` | `URL + "/rest/reload"` | `https://${opsview.host}/rest/reload` | [OpsViewManager:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L117) |
| `user` | Empty string | `grid-apiconfig` | [OpsViewManager:123](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L123) |

### [Other]

Shared utilities. `buffer` is an I/O buffer size in bytes; `ticketWaitDuration` is a raw millisecond timeout. `ecauthTokenCache` enables token caching. `dontCheckIp` bypasses the provider's client-address check during subscription. `tmp` appears in the templates but has no effect; the launcher sets the JVM temporary directory.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `buffer` | `65536` | `131072` | [CurrentContext:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/CurrentContext.java#L84); [ECpdsPlugin:3218](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L3218) |
| `dontCheckIp` | `false` | `yes` | [ECaccessProvider:292](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L292) |
| `ecauthTokenCache` | `true` | - | [ECauthTokenManager:52](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECauthTokenManager.java#L52) |
| `ticketWaitDuration` | `120000` | - | [AttachmentAccessImpl:387](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AttachmentAccessImpl.java#L387) |
| `tmp` | No direct literal reader; template entry | `${master.tmp}` | [Template:534](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L534) |
| `trace` | `false` | - | [MonitorCall:50](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MonitorCall.java#L50) |

### [PasswordProbe]

Master side of the host-password probe used by credential rotation. `dispatchEnabled` (default `true`; the template does not set it) lets the Master send probe requests to a Mover; set it to `false` to refuse them. The options `enabled`, `dynamicApprovals` and `relayEnabled` of this section are read by the Mover; see [Data Mover configuration](mover.md#feature-specific-sections). Restart the Master after changing it. See [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `dispatchEnabled` | `true` | `true` | [HostPasswordProbeDispatch:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HostPasswordProbeDispatch.java#L63) |

### [PluginList]

Network services started by this process, one key per service name. The value is the Java class of the plugin, optionally followed by `@` and the path of its JAR, then comma-separated plugin options (`maxConnections`: maximum simultaneous client connections; `inverseResolution`: `yes` (the default) resolves client host names, `no` avoids the reverse-DNS cost; no connection limit is set when `maxConnections` is absent). A service that is not listed is not started. Restart the Master after changing this section.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `ecpds` | No plugin definition | `ecmwf.ecpds.master.plugin.ecpds.ECpdsPlugin@${master.lib}/plugin/ecpds.jar,maxConnections=1000,inverseResolution=no` | [Template:52](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L52) |
| `ftp` | No plugin definition | `ecmwf.common.ftpd.FtpPlugin@${master.lib}/plugin/ftp.jar,maxConnections=50,inverseResolution=no` | [Template:53](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L53) |

### [Ports]

The TCP ports of the Master's services, written once here and referenced from the listener sections with `${Ports[name]}`: `ecpds` (the ECpds listener, [`[ECpdsPlugin]`](#ecpdsplugin)), `ftp` ([`[FtpPlugin]`](#ftpplugin)) and `callBack` ([`[CallBack]`](#callback)). The shipped values come from the launcher settings (`${port.ecpds}`, `${port.ftp}`, `${port.callback}`); change the port there (see [File location and configuration layers](#file-location-and-configuration-layers)) rather than here. Only `ecpds` has a built-in default (`6640`).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `callBack` | No direct literal reader; template entry | `${port.callback}` | [Template:47](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L47) |
| `ecpds` | `6640` | `${port.ecpds}` | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |
| `ftp` | No direct literal reader; template entry | `${port.ftp}` | [Template:46](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L46) |

### [ProxySocket]

Proxy data/control socket settings. `plainText` chooses non-TLS transport and otherwise depends on the connection's addresses. `host`/`port` select the control endpoint; `dataHost`/`dataPort` can select the data endpoint separately. `cipherSuites` is the TLS suite list. Also accepts named socket options.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cipherSuites` | Empty list | `SSL_RSA_WITH_NULL_MD5` | [ProxySocket:447](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L447) |
| `cipherSuites` | `null` (no reader fallback) | `SSL_RSA_WITH_NULL_MD5` | [ProxySocket:447](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L447) |
| `dataHost` | `Cnf.at("ProxySocket", "host", socketConfig.getPublicAddress())` | - | [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:546](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L546) |
| `dataHost` | `null` (no reader fallback) | - | [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:546](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L546) |
| `dataPort` | `Cnf.at("ProxySocket", "port", 646)` | - | [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545) |
| `host` | `localName` | `${Login[hostName]}` | [ProxySocket:188](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L188) |
| `host` | `socketConfig.getPublicAddress()` | `${Login[hostName]}` | [ProxySocket:188](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L188); [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:544](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L544); [ProxySocket:577](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L577); [ProxySocket:599](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L599); [ProxySocket:714](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L714); [ProxySocket:714](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L714) |
| `plainText` | `localAddress.equals(definedAddress)` | - | [ProxySocket:195](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L195) |
| `port` | `646` | - | [ProxySocket:239](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L239); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:578](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L578); [ProxySocket:600](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L600); [ProxySocket:715](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L715); [ProxySocket:715](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L715) |

### [RMIClientSocketFactory]

Socket settings for the RMI connections this process opens to other OpenECPDS services. `listenAddress` and `publicAddress` are the local and advertised addresses (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.
Keep the read timeout suitable for synchronous Master-to-Mover retrieval calls,
which can wait while an entire file is downloaded. ECCMD directory and discovery
deadlines are configured separately in their provider sections; they must not be
implemented by shortening this shared timeout.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:427](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L427) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:428](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L428) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:425](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L425) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:426](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L426) |

### [RMIServerSocketFactory]

Socket settings for the RMI server sockets this process exposes to other OpenECPDS services. `listenAddress` is the address the sockets bind to and `publicAddress` the address advertised to clients (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:420](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L420) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:421](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L421) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:418](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L418) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:419](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L419) |

### [RequestParser]

Optional parser-backed ECpds ingestion. `parserDir` holds parser files; `requestSize` is parser worker count, `requestDelay` is milliseconds and `maxAuthorisedSize` bounds pending requests. `logRequests` controls request logging, not operational-event platform selection.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `clean` | `true` | - | [ECpdsPlugin:384](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L384) |
| `lastTimeStamp` | `-1` | - | [ECpdsPlugin:383](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L383) |
| `logRequests` | `false` | `yes` | [ECpdsPlugin:135](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L135) |
| `maxAuthorisedSize` | `1000` | - | [ECpdsParser:338](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsParser.java#L338) |
| `parserDir` | `null` (no reader fallback) | - | [ECpdsPlugin:381](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L381) |
| `ratio` | `1` | - | [ECpdsPlugin:383](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L383) |
| `requestDelay` | `1000` | - | [ECpdsParser:336](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsParser.java#L336) |
| `requestSize` | `25` | - | [ECpdsParser:335](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsParser.java#L335) |
| `useParser` | `false` | `no` | [ECpdsPlugin:382](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L382) |

### [ResourceTracker]

Shared runtime-resource diagnostics. `defaultDebugFrequency` counts resource-close events between debug reports; it is not a time interval.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `defaultDebugFrequency` | `10000` | - | [ResourceTracker:45](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ResourceTracker.java#L45) |
| `enabled` | `true` | - | [ResourceTracker:42](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ResourceTracker.java#L42) |

### [Scheduler]

How often each Master worker (scheduler) runs, how many threads it may use and how long it may take. Each worker is switched on or off in [`[Server]`](#server).

- A key named after the worker (for example `acquisitionScheduler`) is the **pause between two runs** of that worker. It is a duration, so write a unit (`1s`, `5m`).
- `*JammedTimeout` is a duration. When one run of the worker lasts longer than this, the worker is reported as **JAMMED** (red) in the monitoring pages. It does not stop the worker.
- `*TimeRanges` is a comma-separated list of daily windows such as `22:00-23:30,01:00-02:00`. The worker only runs inside those windows. **Empty means it runs all day.**
- `max*Threads` is the maximum number of work items processed at the same time by that worker (a count, not a duration). Higher values increase database, memory and Mover load.
- `timeOut*Thread` is a duration: the longest time one work item of that worker may run before it is interrupted. A negative value (the code fallback `-1`) means no limit. For acquisition, the same limit is `maximumDurationAcquisitionThread`, applied only when `interruptSlowAcquisitionThread=yes`.
- `cacheRatio` is a multiplier: the dissemination download worker reads `cacheRatio` x `maxDownloadThreads` waiting transfers from the database in one batch.
- `maxPresetPerDestination` is the maximum number of waiting transfers of one destination that the acquisition download worker reads from the database in one batch.
- `purgeDataBase` and `updateECUsers` are **hours** between two runs (a plain integer, not a duration with a unit). They only run at all when at least one clock time is listed in `purgeDataBaseTime` or `updateECUsersTime` (format `HH:mm:ss`, for example `00:15:00`): the first run happens at that time of day and the task then repeats every `purgeDataBase` or `updateECUsers` hours. With an empty list the task is never scheduled.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `acquisitionScheduler` | `1000` ms (duration fallback) | `1s` | [MasterServer:929](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L929) |
| `acquisitionSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [AcquisitionScheduler:164](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AcquisitionScheduler.java#L164) |
| `acquisitionSchedulerTimeRanges` | Empty list | - | [AcquisitionScheduler:165](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AcquisitionScheduler.java#L165) |
| `aiApiTrafficScheduler` | `60000` ms (duration fallback) | - | [AiApiTrafficScheduler:65](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/AiApiTrafficScheduler.java#L65) |
| `aiApiTrafficSchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [AiApiTrafficScheduler:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/AiApiTrafficScheduler.java#L66) |
| `backupScheduler` | `5000` ms (duration fallback) | `1m` | [MasterServer:915](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L915) |
| `backupSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [BackupScheduler:78](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/BackupScheduler.java#L78) |
| `backupSchedulerTimeRanges` | Empty list | - | [BackupScheduler:79](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/BackupScheduler.java#L79) |
| `cacheRatio` | `40` | `80` | [DissDownloadScheduler:41](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DissDownloadScheduler.java#L41) |
| `dataTransferCheck` | `300000` ms (duration fallback) | `5m` | [MasterServer:8760](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8760) |
| `dataTransferCheckJammedTimeout` | `600000` ms (duration fallback) | `30m` | [MasterServer:8761](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8761) |
| `dataTransferCheckTimeRanges` | Empty list | - | [MasterServer:8762](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8762) |
| `debug` | `false` | - | [DownloadScheduler:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L81); [ProxyScheduler:74](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyScheduler.java#L74) |
| `destinationThread` | `1000` ms (duration fallback) | `1s` | [TransferScheduler:3202](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3202) |
| `destinationThreadJammedTimeout` | `300000` ms (duration fallback) | `5m` | [TransferScheduler:3203](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3203) |
| `downloadScheduler` | `1000` ms (duration fallback) | `1s` | [DownloadScheduler:114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L114) |
| `downloadSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [DownloadScheduler:115](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L115) |
| `downloadSchedulerTimeRanges` | Empty list | - | [DownloadScheduler:116](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L116) |
| `eventScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:840](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L840) |
| `eventSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [EventScheduler:95](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventScheduler.java#L95) |
| `eventSchedulerTimeRanges` | Empty list | - | [EventScheduler:96](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventScheduler.java#L96) |
| `eventScriptFile` | Empty string | `${master.etc}/event.js` | [MasterServer:673](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L673); [MasterServer:673](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L673) |
| `exportDataBase` | No direct literal reader; template entry | `0` | [Template:363](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L363) |
| `failOnMissingSourceFile` | `false` | - | [DownloadScheduler:1150](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L1150) |
| `filterScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:957](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L957) |
| `filterSchedulerJammedTimeout` | `300000` ms (duration fallback) | `5m` | [FilterScheduler:76](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/FilterScheduler.java#L76) |
| `filterSchedulerTimeRanges` | Empty list | - | [FilterScheduler:77](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/FilterScheduler.java#L77) |
| `hostCheckScheduler` | `300000` ms (duration fallback) | `5m` | [MasterServer:866](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L866) |
| `hostCheckSchedulerJammedTimeout` | `1800000` ms (duration fallback) | `30m` | [HostCheckScheduler:67](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HostCheckScheduler.java#L67) |
| `hostCheckSchedulerTimeRanges` | Empty list | - | [HostCheckScheduler:68](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HostCheckScheduler.java#L68) |
| `interruptSlowAcquisitionThread` | `true` | `yes` | [AcquisitionScheduler:139](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AcquisitionScheduler.java#L139) |
| `interruptSlowDownloadThread` | No direct literal reader; template entry | `yes` | [Template:333](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L333) |
| `maxAcquisitionThreads` | `100` | `140` | [AcquisitionScheduler:132](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AcquisitionScheduler.java#L132) |
| `maxBackupThreads` | `15` | `15` | [BackupScheduler:56](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/BackupScheduler.java#L56) |
| `maxDownloadThreads` | `60` | `${retrieval.maxPoolSize}` | [DownloadScheduler:75](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L75) |
| `maxEventThreads` | `200` | `50` | [EventScheduler:73](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventScheduler.java#L73) |
| `maxFilterThreads` | `15` | `100` | [FilterScheduler:54](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/FilterScheduler.java#L54) |
| `maxPresetPerDestination` | `60` | - | [AcqDownloadScheduler:41](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AcqDownloadScheduler.java#L41) |
| `maxProxyThreads` | `15` | `150` | [ProxyScheduler:71](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyScheduler.java#L71) |
| `maxPurgeThreads` | `50` | `250` | [PurgeScheduler:50](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/PurgeScheduler.java#L50) |
| `maxReplicateThreads` | `200` | `200` | [ReplicateScheduler:60](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ReplicateScheduler.java#L60) |
| `maxReplicateThreadsPerMover` | `10` | `15` | [ReplicateScheduler:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ReplicateScheduler.java#L63) |
| `maximumDurationAcquisitionThread` | `600000` ms (duration fallback) | `10m` | [AcquisitionScheduler:135](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AcquisitionScheduler.java#L135) |
| `maximumDurationDownloadThread` | No direct literal reader; template entry | `25m` | [Template:330](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L330) |
| `minimumDurationDownloadThread` | No direct literal reader; template entry | `5m` | [Template:331](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L331) |
| `minimumRateDownloadThread` | No direct literal reader; template entry | `2359296` | [Template:332](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L332) |
| `moverAvailabilityScheduler` | `60000` ms (duration fallback) | - | [MasterServer:992](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L992) |
| `moverAvailabilitySchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [MoverAvailabilityScheduler:49](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/MoverAvailabilityScheduler.java#L49) |
| `portalBytesScheduler` | `30000` ms (duration fallback) | - | [MasterServer:980](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L980) |
| `portalBytesSchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [PortalBytesScheduler:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/PortalBytesScheduler.java#L53) |
| `portalTrafficScheduler` | `60000` ms (duration fallback) | - | [MasterServer:964](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L964) |
| `portalTrafficSchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [PortalTrafficScheduler:46](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/PortalTrafficScheduler.java#L46) |
| `processChecksum` | `true` | - | [DownloadScheduler:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DownloadScheduler.java#L84) |
| `proxyScheduler` | `5000` ms (duration fallback) | - | [MasterServer:922](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L922) |
| `proxySchedulerJammedTimeout` | `600000` ms (duration fallback) | - | [ProxyScheduler:96](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyScheduler.java#L96) |
| `proxySchedulerTimeRanges` | Empty list | - | [ProxyScheduler:97](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyScheduler.java#L97) |
| `purgeDataBase` | `24` | `24` | [ECaccessServer:209](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L209) |
| `purgeDataBaseTime` | Empty list | `00:15:00` | [ECaccessServer:207](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L207) |
| `purgeScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:936](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L936) |
| `purgeSchedulerJammedTimeout` | `600000` ms (duration fallback) | - | [PurgeScheduler:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/PurgeScheduler.java#L72) |
| `purgeSchedulerTimeRanges` | Empty list | - | [PurgeScheduler:73](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/PurgeScheduler.java#L73) |
| `removeExpiredDataTransfers` | No direct literal reader; template entry | `1` | [Template:357](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L357) |
| `removeExpiredRoots` | No direct literal reader; template entry | `1` | [Template:358](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L358) |
| `replicateScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:908](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L908) |
| `replicateSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [ReplicateScheduler:85](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ReplicateScheduler.java#L85) |
| `replicateSchedulerTimeRanges` | Empty list | - | [ReplicateScheduler:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ReplicateScheduler.java#L86) |
| `timeOutBackupThread` | `-1` ms (duration fallback) | `20m` | [BackupScheduler:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/BackupScheduler.java#L53) |
| `timeOutEventThread` | `-1` ms (duration fallback) | `5m` | [EventScheduler:70](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventScheduler.java#L70) |
| `timeOutFilterThread` | `-1` ms (duration fallback) | - | [FilterScheduler:51](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/FilterScheduler.java#L51) |
| `timeOutProxyThread` | `-1` ms (duration fallback) | - | [ProxyScheduler:68](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyScheduler.java#L68) |
| `timeOutPurgeThread` | `-1` ms (duration fallback) | - | [PurgeScheduler:47](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/PurgeScheduler.java#L47) |
| `timeOutReplicateThread` | `-1` ms (duration fallback) | `20m` | [ReplicateScheduler:57](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ReplicateScheduler.java#L57) |
| `transferScheduler` | `2000` ms (duration fallback) | `1s` | [TransferScheduler:194](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L194) |
| `transferSchedulerJammedTimeout` | `300000` ms (duration fallback) | `5m` | [TransferScheduler:195](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L195) |
| `transferSchedulerTimeRanges` | Empty list | - | [TransferScheduler:196](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L196) |
| `updateECUsers` | `24` | `24` | [ECaccessServer:205](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L205) |
| `updateECUsersTime` | Empty list | `00:15:00` | [ECaccessServer:203](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L203) |

### [ScriptManager]

Settings of the JavaScript engine (GraalVM) that runs the event script and the other user scripts. `runningTimeout` is the longest time, in milliseconds, that a script may run (default `10000`). `longRunningTime` is the duration in milliseconds above which a script is reported as slow in the debug log (default `1000`). `resourceLimits` is the maximum number of statements a script may execute; `0` means no limit. `useSharedEngine`, `engineCompilation` and `allowVirtualThread` are independent on/off switches for advanced tuning; leave them at their defaults unless support advises otherwise.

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

Passwords, secret protection and TLS for the Master's own connections. The `SSL*` options describe the keystore (`SSLKeyStore`, the Master's certificate and private key, shipped as `${master.etc}/ecpds-master.pfx`) and the truststore (`SSLTrustStore`) used for TLS between OpenECPDS components; when an option is absent, the matching Java system property `javax.net.ssl.*` is used. `SSLVersion` is the TLS version (`TLSv1.3`). `checkCertificates=no` turns off the verification of the certificates of the other side and weakens security. The `JCE*` options configure the key used to protect secrets stored by the Master; they are not TLS settings. `check=yes` makes the Master test at start-up that this key works (it encrypts and decrypts a test word) and refuse to start if it does not. `ejbUser`, `ejbPassword` and `jaasModule` are template entries that the Master does not read by name. `cliSharedSecret` is the shared secret of the command-line client. See [TLS certificates](../administration/certificates.md) and [Mover control channel security](../administration/mover-control-channel-security.md) before changing these values.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `JCEAlias` | `SecretWriting.class.getName()` | - | [SecretWriting:96](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L96) |
| `JCECipherAlgorithm` | `DES/ECB/PKCS5Padding` | - | [SecretWriting:151](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L151) |
| `JCEKeyStore` | `null` (no reader fallback) | - | [SecretWriting:95](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L95) |
| `JCEKeyStoreAlgorithm` | `DES` | - | [SecretWriting:166](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L166) |
| `JCEKeyStorePassword` | `null` (no reader fallback) | - | [SecretWriting:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L94) |
| `JCEKeyStoreSize` | `-1` | - | [SecretWriting:170](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L170) |
| `JCEKeyStoreType` | `JCEKS` | - | [SecretWriting:97](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SecretWriting.java#L97) |
| `SSLKeyStore` | `System.getProperty("javax.net.ssl.keyStore")` | `${master.etc}/ecpds-master.pfx` | [SSLSocketFactory:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L64) |
| `SSLKeyStoreAlgorithm` | `System.getProperty("sun.SSL.keymanager.type", "SunX509")` | - | [SSLSocketFactory:76](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L76) |
| `SSLKeyStorePassword` | `System.getProperty("javax.net.ssl.keyStorePassword")` | `Protected value/reference` | [SSLSocketFactory:68](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L68) |
| `SSLKeyStoreType` | `System.getProperty("javax.net.ssl.keyStoreType", "PKCS12")` | - | [SSLSocketFactory:72](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L72) |
| `SSLTrustStore` | `System.getProperty("javax.net.ssl.trustStore", KEY_STORE_PATH)` | - | [SSLSocketFactory:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L80) |
| `SSLTrustStoreAlgorithm` | `System.getProperty("sun.SSL.trustmanager.type", KEY_STORE_ALGORITHM)` | - | [SSLSocketFactory:92](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L92) |
| `SSLTrustStorePassword` | `System.getProperty("javax.net.ssl.trustStorePassword", KEY_STORE_PASSWORD)` | - | [SSLSocketFactory:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L84) |
| `SSLTrustStoreType` | `System.getProperty("javax.net.ssl.trustStoreType", KEY_STORE_TYPE)` | - | [SSLSocketFactory:88](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L88) |
| `SSLVersion` | `TLSv1.3` | - | [SSLSocketFactory:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L61) |
| `check` | `false` | - | [ECaccessServer:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L190) |
| `checkCertificates` | `true` | - | [SSLSocketFactory:373](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/SSLSocketFactory.java#L373) |
| `cliSharedSecret` | Empty string | `Protected value/reference` | [SimplePlugin:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/SimplePlugin.java#L62); [ProxySocket:82](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L82); [ECpdsClient:108](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L108) |
| `ejbPassword` | No direct literal reader; template entry | `Protected value/reference` | [Template:397](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L397) |
| `ejbUser` | No direct literal reader; template entry | `${Login[hostName]}` | [Template:396](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L396) |
| `jaasModule` | No direct literal reader; template entry | `ecmwf` | [Template:395](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L395) |

### [Server]

Switches, local paths and general behaviour of the Master process. Read at start-up; a restart is needed. The options are explained in the table "Meaning of the `[Server]` options" after the reference table. The Globe cache settings are read by the Monitor, not by the Master.

Each `*Scheduler` and `*Repository` option is a `yes`/`no` switch that starts or stops one internal worker; all are `yes` when absent. The timing of the schedulers is set in [`[Scheduler]`](#scheduler). Units: `providerMBeanTimeout` is milliseconds; `systemTopologyProbeTimeout` is a duration (a bare number is hours, so give a unit such as `3s`; the code fallback is 3 seconds).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `acqDownloadScheduler` | `true` | - | [MasterServer:943](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L943) |
| `acquisitionScheduler` | `true` | `yes` | [MasterServer:929](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L929) |
| `aiApiTrafficScheduler` | `true` | - | [MasterServer:972](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L972) |
| `allowPasswordOn` | `"(" + getRoot() + "\|" + Format.getHostAddress(getRoot()) + ")"` | - | [MasterServer:685](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L685) |
| `anonymousPass` | `anonymous` | - | [MasterServer:8048](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8048) |
| `anonymousUser` | `anonymous` | - | [MasterServer:6735](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L6735); [MasterServer:6995](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L6995); [MasterServer:6995](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L6995); [MasterServer:6995](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L6995) |
| `anonymousUser` | `"anonymous".equals(user)` | - | [MasterServer:6995](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L6995) |
| `attachments` | `/tmp/ecpds-attachments` | `${master.data}/attachments` | [AttachmentAccessImpl:85](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AttachmentAccessImpl.java#L85); [ManagementImpl:193](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L193) |
| `backupScheduler` | `true` | `yes` | [MasterServer:915](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L915) |
| `checkFileName` | `ecpds.tst` | - | [HostCheckScheduler:69](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HostCheckScheduler.java#L69) |
| `containersToNotify` | `"ECpdsMonitor/" + getRoot()` | `ECpdsMonitor/(.*)` | [MasterServer:681](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L681) |
| `dataTransferCheck` | `true` | - | [MasterServer:874](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L874) |
| `defaultTransferGroup` | `null` (no reader fallback) | `internet` | [DataBaseImpl:2527](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DataBaseImpl.java#L2527); [TransferServerProvider:1274](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1274) |
| `dissDownloadScheduler` | `true` | - | [MasterServer:950](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L950) |
| `dontRecordActions` | `"output", "report"` | `output,report` | [MasterServer:7968](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7968) |
| `dontRecordTransferActions` | `true` | `yes` | [MasterServer:7895](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7895) |
| `downloadScheduler` | No direct literal reader; template entry | `yes` | [Template:195](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L195) |
| `ecauth` | `Cnf.at("ECauthSession", "cmd")` | `ecauth` | [ECauthTokenGenerator:47](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECauthTokenGenerator.java#L47) |
| `email` | Empty string | Empty string | [MasterServer:7845](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7845) |
| `eventRepository` | `true` | `yes` | [MasterServer:836](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L836) |
| `eventScheduler` | `true` | `yes` | [MasterServer:840](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L840) |
| `filterScheduler` | `true` | `yes` | [MasterServer:957](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L957) |
| `geoip2DataFile` | `null` (no reader fallback) | `${master.conf}/GeoLite2-City.mmdb` | [GeoIP2Helper:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/GeoIP2Helper.java#L81) |
| `groupNameTranslationList` | Empty list | - | [MasterServer:7614](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7614) |
| `historyRepository` | `true` | `yes` | [MasterServer:829](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L829) |
| `hostCheckScheduler` | `true` | `no` | [MasterServer:866](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L866) |
| `hostoutputs` | `null` (no reader fallback) | `${master.data}/hostoutputs` | [MasterServer:249](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L249) |
| `liveTransferMonitoringForceEnabled` | `false` | - | [MasterServer:800](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L800) |
| `mailRepository` | `true` | `${mail.activated}` | [MasterServer:851](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L851) |
| `mailSubjectTag` | `getRoot()` | - | [MasterServer:706](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L706); [ECpdsPlugin:178](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L178) |
| `maxIncomingConnections` | `10` | - | [ECtransOptions:1826](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/ECtransOptions.java#L1826) |
| `monitoring` | Empty string | `https://${Login[hostName]}` | [MasterServer:7774](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7774) |
| `monitoringTaskScheduler` | No direct literal reader; template entry | `no` | [Template:208](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L208) |
| `moverAvailabilityScheduler` | `true` | - | [MasterServer:992](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L992) |
| `notificationRepository` | `true` | `yes` | [MasterServer:859](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L859) |
| `notifyLocalContainer` | `true` | `no` | [MasterServer:676](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L676) |
| `portalBytesScheduler` | `true` | - | [MasterServer:980](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L980) |
| `portalTrafficScheduler` | `true` | - | [MasterServer:964](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L964) |
| `providerMBeanTimeout` | `120000` | `180000` | [ECaccessProvider:550](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L550) |
| `proxyHostRepository` | `true` | - | [MasterServer:822](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L822) |
| `proxyScheduler` | `true` | - | [MasterServer:922](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L922) |
| `purgeScheduler` | `true` | - | [MasterServer:936](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L936) |
| `replicateScheduler` | `true` | `yes` | [MasterServer:908](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L908) |
| `sendMailNotificationsForTransfers` | `true` | - | [MasterServer:702](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L702) |
| `systemTopologyProbeTimeout` | `3000` ms (duration fallback) | - | [ManagementImpl:215](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L215) |
| `testPhrase` | `Test transfer file` | - | [HostCheckScheduler:70](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HostCheckScheduler.java#L70) |
| `ticketRepository` | `true` | `yes` | [MasterServer:808](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L808) |
| `transferRepository` | `true` | `yes` | [MasterServer:815](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L815) |
| `transferScheduler` | `true` | `yes` | [MasterServer:801](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L801) |
| `useDataProxy` | No direct literal reader; template entry | `no` | [Template:215](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L215) |

Meaning of the `[Server]` options:

| Option | What it does |
|--------|--------------|
| `transferScheduler` | Worker that sends the queued transfers to their Destinations (Data Transfer Scheduler). |
| `acquisitionScheduler` | Worker that connects to the Acquisition Hosts, lists remote directories and registers the files to retrieve. |
| `acqDownloadScheduler`, `dissDownloadScheduler` | Workers that retrieve the content of acquired files and of dissemination files (fetch mode) into the Data Store. |
| `downloadScheduler` | Template entry only: the Master does not read it. Use the two options above. |
| `filterScheduler` | Worker that compresses files for Transfer Groups where filtering is enabled. |
| `replicateScheduler` | Worker that copies files between the Data Movers of a Transfer Group. |
| `backupScheduler` | Worker that copies files to the Backup Host of a Transfer Group. |
| `proxyScheduler` | Worker that pre-replicates files to Continental Data Movers through Proxy Hosts. |
| `eventScheduler` | Worker that runs the event script and publishes the MQTT notifications of completed transfers. |
| `purgeScheduler` | Worker that removes expired files from the Data Movers. |
| `hostCheckScheduler` | Worker that periodically tests that Hosts can be reached. It is switched off in the shipped file. |
| `dataTransferCheck` | Worker that looks for transfers that are not done by their expected date and raises an event for each of them. |
| `moverAvailabilityScheduler`, `portalTrafficScheduler`, `portalBytesScheduler`, `aiApiTrafficScheduler` | Workers that write statistics to the database: Data Mover availability, Data Portal traffic, Data Portal and Destination byte counters, and the calls made with personal access tokens. |
| `transferRepository`, `ticketRepository`, `historyRepository`, `eventRepository`, `notificationRepository`, `mailRepository`, `proxyHostRepository` | Workers that save transfers, tickets, history, events, notifications and e-mails to the database in the background, and (`proxyHostRepository`) cancel the transfers running on a Proxy Host that stops sending its status in time. `mailRepository` follows `${mail.activated}` in the shipped file. The size and delay of each one is set in [`[StorageRepository]`](#storagerepository). |
| `monitoringTaskScheduler`, `useDataProxy` | Template entries only: the Master does not read them. |
| `allowPasswordOn` | Regular expression that the origin of the request must match for the local password to be accepted when a user re-authenticates to rotate a Host credential (see `[HostPasswordRotation] reauthentication`). Default: only the Master's own host name or IP address. |
| `anonymousUser`, `anonymousPass` | Name and password of the anonymous Web User (both `anonymous` by default). This user signs in with this fixed password instead of a stored one. Its actions are not recorded, and it cannot use browser (single sign-on) login or create access tokens. |
| `attachments` | Directory where uploaded attachments are stored. The shipped value is `${master.data}/attachments`. |
| `hostoutputs` | Directory where the lists of remote files found on each Acquisition Host are stored. No fallback: keep it set (the shipped value is `${master.data}/hostoutputs`). |
| `checkFileName`, `testPhrase` | Name (`ecpds.tst`) and content (`Test transfer file`) of the test file that the Host check uploads. |
| `containersToNotify`, `notifyLocalContainer` | `containersToNotify` is a regular expression: the Master sends its change events to every connected client whose name matches it (code default `ECpdsMonitor/` followed by the Master's name; shipped `ECpdsMonitor/(.*)`, which matches every Monitor). `notifyLocalContainer` tells whether the Master also sends the events to the plug-ins it runs itself (`yes` in the code, `no` in the shipped file). |
| `defaultTransferGroup` | Name of the Transfer Group used when none is given (shipped: `internet`). |
| `groupNameTranslationList` | Comma-separated list of `from=to` text replacements applied to a transfer group name received from a client before it is looked up. When the group is not found, the first Transfer Group of the list is used. Empty means no replacement. |
| `dontRecordActions` | Comma-separated list of management action names (default `output,report`) that are not recorded in the database history. |
| `dontRecordTransferActions` | `yes` (default) does not record the management actions made on data transfers in the database history. |
| `ecauth` | Executable that generates ECauth tokens (shipped: `ecauth`). |
| `email` | Address(es) added to every notification e-mail, in addition to the destination owners. Empty means none. |
| `mailSubjectTag` | Text put in the subject of notification e-mails (the Master's name by default). |
| `sendMailNotificationsForTransfers` | `yes` (default) sends e-mail notifications for transfers; `no` turns them off. |
| `monitoring` | Base web address of the Monitor, used to build the links in notification e-mails (shipped: `https://` followed by the Master's host name). Empty gives links without a prefix. |
| `geoip2DataFile` | Path of the GeoLite2 City database used to locate network addresses (shipped: `${master.conf}/GeoLite2-City.mmdb`). |
| `liveTransferMonitoringForceEnabled` | `yes` keeps the live transfer feed of the Live Earth page on even when no browser is connected: every Data Mover then sends the state of its transfers to the Master every 2 seconds, and the transfers in progress are always available (for example to `ecpds_get_live_kpis`). The cost grows with the number of simultaneous transfers. Default `no`: the feed runs only while a Live Earth page is open. See [Live Earth](../monitor-ui/monitoring.md#live-earth). |
| `maxIncomingConnections` | Default number of simultaneous connections allowed for a Data User when the user has no setting of its own (`10`). |
| `providerMBeanTimeout` | Time, in milliseconds, after which a connected Monitor or Data Mover that has sent no update is considered gone (code default `120000`, shipped `180000`). |
| `systemTopologyProbeTimeout` | Duration to wait for each live check of a Data Mover or Monitor when the System Topology is built (`3s` by default; the Master then gives up on that component instead of blocking the page). |

### [SessionCache]

Shared session cache logging and minimum pause (milliseconds). Debug frequency is a diagnostic event-count interval.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `activityLogger` | `true` | - | [SessionCache:84](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L84) |
| `debug` | `false` | - | [SessionCache:90](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L90) |
| `debugFrequency` | `1000000` | - | [SessionCache:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L81) |
| `minimumPause` | `15000` | - | [SessionCache:87](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/SessionCache.java#L87) |

### [SocketConfig]

Default settings for the network sockets of the Master. Buffer sizes are in bytes (`-1` keeps the operating-system default). `soTimeOut` (read timeout) and `connectTimeOut` are in milliseconds. `backLog` is the number of pending incoming connections the system may queue. `keepAlive` switches on TCP keep-alive probes (it does not pool connections). A section named after a component (for example `[CallBack]`) can override these defaults; see [Named socket sections](#named-socket-sections) for the full list of overridable options.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `backLog` | `100` | `10000` | [SocketConfig:158](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L158) |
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

### [SshPlugin]

The SSH/SFTP listener belongs to the Data Mover; see the [Data Mover reference](mover.md#sshplugin) for its host keys, banner and session limits. In the Master's file only `hidden` is read: a comma-separated list of virtual domain names (see [`[FtpDomainList]`](#ftpdomainlist)) that are not shown in the SFTP root directory listing. Empty (the default) hides nothing. It applies only if an SSH plug-in is listed in [`[PluginList]`](#pluginlist).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `hidden` | Empty list | - | [MinaFileSystemAccessor:873](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L873); [MinaFileSystemAccessor:1177](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L1177) |

### [StoragePolicy]

Storage lifecycle worker. `batchSize` counts files, `maxRelatedTransfers` bounds related records and other timing settings are durations. `enabled` is off by default; the worker applies ENFORCE policies only when it is on. See the lifecycle policy guide before activation. `batchSize` is limited to 1 to 5000 and `maxRelatedTransfers` to at least 1. `stepBudget` is at least 1 second. `maxUsageAge` is the age after which a Mover's storage-volume usage report is no longer used. `enabled`, `batchSize`, `stepBudget` and `maxRelatedTransfers` are read at every worker step; `interval`, `jammedTimeout` and `timeRanges` are read once when the Master starts.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `batchSize` | `100` | `100` | [StorageLifecycleScheduler:121](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L121) |
| `enabled` | `false` | `no` | [StorageLifecycleScheduler:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L86) |
| `interval` | `30000` ms (duration fallback) | `30s` | [StorageLifecycleScheduler:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L80) |
| `jammedTimeout` | `600000` ms (duration fallback) | - | [StorageLifecycleScheduler:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L81) |
| `maxRelatedTransfers` | `10000` | `10000` | [StorageLifecycleScheduler:170](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L170) |
| `maxUsageAge` | `120000` ms (duration fallback) | - | [MasterServer:3813](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L3813) |
| `stepBudget` | `10000` ms (duration fallback) | `10s` | [StorageLifecycleScheduler:128](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L128) |
| `timeRanges` | Empty list | - | [StorageLifecycleScheduler:82](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L82) |

### [StorageRepository]

Background saving of data to the database. The Master collects changes (transfers, history, events, notifications, tickets) in memory and writes them with a small number of worker threads. The `*Repository` switches in [`[Server]`](#server) turn each repository on or off. `*Size` is the **number of worker threads** of that repository, not a queue capacity or a batch size. `*Delay` and `ticketTimeOut*` are milliseconds (for example `ticketTimeOut=18000000` is 5 hours). `*MaxAuthorisedSize` caps the number of entries kept in memory (`0` means no cap). An option only has an effect when the corresponding repository is switched on.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `eventDelay` | `30000` | `1000` | [EventRepository:49](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventRepository.java#L49) |
| `eventMaxAuthorisedSize` | `0` | - | [EventRepository:50](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventRepository.java#L50) |
| `eventSize` | `5` | `15` | [EventRepository:48](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/EventRepository.java#L48) |
| `historyDelay` | `30000` | `1000` | [HistoryRepository:56](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HistoryRepository.java#L56) |
| `historyMaxAuthorisedSize` | `0` | - | [HistoryRepository:57](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HistoryRepository.java#L57) |
| `historySize` | `5` | `15` | [HistoryRepository:55](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HistoryRepository.java#L55) |
| `notificationDelay` | `1000` | `45000` | [NotificationRepository:43](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/NotificationRepository.java#L43) |
| `notificationSize` | `5` | `25` | [NotificationRepository:42](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/NotificationRepository.java#L42) |
| `providerDelay` | `30000` | `1000` | [ECaccessProvider:509](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L509) |
| `providerSize` | `0` | `5` | [ECaccessProvider:508](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L508) |
| `proxyHostDelay` | `15000` | - | [ProxyHostRepository:43](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyHostRepository.java#L43) |
| `proxyHostSize` | `2` | - | [ProxyHostRepository:42](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ProxyHostRepository.java#L42) |
| `storageRepositoryDelay` | `3600000` | `45000` | [StorageRepository:159](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/StorageRepository.java#L159) |
| `storageThreadDelay` | `15000` | `45000` | [StorageThread:126](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/StorageThread.java#L126) |
| `ticketDelay` | `60000` | `45000` | [TicketRepository:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L61) |
| `ticketSize` | `0` | `1` | [TicketRepository:60](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L60) |
| `ticketTimeOut` | `18000000` | - | [TicketRepository:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L62) |
| `ticketTimeOutAfterCompletion` | `180000` | - | [TicketRepository:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L63) |
| `transferDelay` | `250` | `1000` | [TransferRepository:46](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/TransferRepository.java#L46) |
| `transferSize` | `5` | `25` | [TransferRepository:46](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/TransferRepository.java#L46) |

### [StreamPlug]

Shared stream-copy buffer size in bytes.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `buffSize` | `65536` | - | [StreamPlugThread:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/StreamPlugThread.java#L64) |

### [TOTP]

Settings of the bundled one-time-passcode (TOTP) login provider, which asks an external token service to check a user's password or passcode. `active=yes` switches it on (when `[AuthenticationExtension] class` is empty). `url` is the address of the token service. The client identifier and secret used to ask the service are separate for passwords (`clientIdForPassword`, `clientSecretForPassword`) and for passcodes (`clientIdForPasscode`, `clientSecretForPasscode`). `grantType` is the OAuth grant type sent (`password`) and `expectedStatus` the HTTP status that means success (`200`). With `active=no` (default) the provider is not used, and selecting a passcode in the login form does not turn it on. Keep the secrets in a protected override file.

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

### [TransferScheduler]

How the Data Transfer Scheduler works through the Destinations. `poolSize` is the maximum number of Destinations processed at the same time (`0` means no limit; a warning is logged when the limit is reached). `queueSize` is the number of waiting transfers read from the database for one Destination in one pass. `delay` is milliseconds. `monitoringCache=yes` keeps the data of the Destination monitoring pages in memory; `monitoringTimeout` is in **minutes**; `monitoringSubscribeFrequency` is a duration (write a unit). For the frequency of the scheduler itself, see `transferScheduler` in [`[Scheduler]`](#scheduler).

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `delay` | `1000` | - | [TransferScheduler:2280](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L2280) |
| `monitoringCache` | `true` | `yes` | [TransferScheduler:2941](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L2941) |
| `monitoringSubscribeFrequency` | `600000` ms (duration fallback) | - | [TransferScheduler:3118](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3118) |
| `monitoringTimeout` | `10` | `10` | [TransferScheduler:2971](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L2971) |
| `poolSize` | `400` | `0` | [TransferScheduler:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L169) |
| `queueSize` | `20` | `55` | [TransferScheduler:172](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L172) |

### [TransferServerProvider]

How the Master chooses the Data Mover for a transfer (see [Data Mover allocation](../architecture/datamover-allocation.md)). `usageUpdaterFreqInSec` is the number of **seconds** between two refreshes of the usage of the Movers, and `startUsageUpdater=no` stops that refresh. `cvThreshold` (coefficient of variation) and `fileSizePenaltyFactor` are plain numbers without unit that tune the selection. `debug=yes` writes the allocation decisions to the log.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cvThreshold` | `0.03` | - | [TransferServerProvider:1458](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1458) |
| `debug` | `false` | - | [TransferServerProvider:2173](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L2173) |
| `fileSizePenaltyFactor` | `1.0` | - | [TransferServerProvider:1464](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1464) |
| `startUsageUpdater` | `true` | - | [TransferServerProvider:1490](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1490) |
| `usageUpdaterFreqInSec` | `2` | - | [TransferServerProvider:1760](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1760) |

### Named socket sections

Any section whose name is used by a network component can override the socket defaults of [`[SocketConfig]`](#socketconfig). The code that reads them is [`SocketConfig.load`](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L246). It reads the following keys from the component's named section. Common section names for this service are `CallBack`, `RMIServerSocketFactory`, `RMIClientSocketFactory`, `ECpdsPlugin`, `FtpPlugin`, `FTPPassiveSocket`, `FTPActiveSocket`, `ProxySocket` and `ManagementEXEC`; transfer/helper code can also use `ECauthModule`, `FtpPASV`, `FtpPORT`, `FtpOPEN`, `HTTPSocketConfig`, `GCSSocketConfig`, `S3SocketConfig`, `WebDavModule`, `JSftp`, `TelnetWrapper` and `ECios`.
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

### Master-managed maps

These sections accept names determined by users, services or network addresses,
so there is no finite list of key names:

| Section / key pattern | Default when absent | Meaning |
|-----------------------|---------------------|---------|
| `[API] <clientId>` | Empty definition | Startup API client provisioning: `secret:service-name-regex`. Treat values as credentials, not public examples. |
| `[Services] <serviceName>` | Service unavailable | External execution endpoint in `host:port` form. Uses `[ManagementEXEC]` socket settings. |
| `[Restricted] <user>` | No configured root restriction | Comma-separated regular expressions matched against the connecting root's resolved hostname. |
| `[Roots] <user>` | Empty value | Static authentication credential for that user; **not a filesystem-root path**. Keep this secret. |
| `[NetworkWeatherRelay] <sourceId>` | No approved relay mapping | Active Proxy Host ID approved to relay that Network Weather source. |
| `[GeoIP] forced.<address-or-prefix>` | Normal GeoIP resolution | Forced `latitude,longitude[,continent,country,city]` for matching addresses (see [`[GeoIP]`](#geoip)). |
| `[PasswordProbeHosts] <Host ID>` | No static approval | Approved endpoint for password rotation of one Host (used when `[HostPasswordRotation] selfServiceApprovalEnabled=no`). The value is the transfer-module class followed by the endpoint settings, for example `ecmwf.common.ectrans.module.JSftpModule sftp.example.org 22 feed SHA256:<fingerprint> /ecpds-probe`. See [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement). |
| `[PasswordProbeArchives] <Host ID>` | Empty | Optional path of the JAR file that holds the transfer module named in `[PasswordProbeHosts]` for that Host. |
| `[PasswordDeliveryRelayMovers] <Proxy Host ID>` | No relay | Name of the final Data Mover that receives a rotated password for a Host reached through that Continental Proxy Host. Without an entry the delivery is refused. |
| `[DestinationTypes] <position>.<id>.<category>` | Built-in Destination types | Additional Destination type labels, in `position.id.category=label` form. |

Forced GeoIP entries are checked before database lookup. Local/private addresses
otherwise skip GeoIP lookup; this does not prevent name resolution.
See [Live Earth monitoring](../monitor-ui/monitoring.md).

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

<!-- END PROPERTY CATALOGUE -->
