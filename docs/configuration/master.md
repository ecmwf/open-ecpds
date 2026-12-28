# Master: ecmwf.properties

The Master's `ecmwf.properties` controls scheduling, database access, public
services, operational events and shared infrastructure. This reference includes
options read by the implementation even when they are absent from the shipped
file.

Other services have separate references: [Monitor](monitor.md) and
[Data Mover](mover.md).

## Identity extensions

`[AuthenticationExtension] class` and `[UserDirectoryExtension] class` select
trusted Master identity providers. A blank authentication class automatically
selects the bundled ECMWF TOTP adapter when `[TOTP] active=true`; otherwise it
preserves local WebUser password authentication. A nonblank class selects the
configured provider.
Set `[AuthenticationExtension] required=yes` to fail Master startup if no
authentication provider is configured; it defaults to `no`.
Provider-specific options belong in the same section. Configuration is read at
startup and requires a restart; a configured provider that cannot start fails
Master startup. See [Identity extensions](../concepts/plugin-infrastructure.md#identity-extensions)
for installation, lifecycle and authentication precedence.

The optional [ECaccess directory extension](../administration/ecaccess-identity.md)
uses `host`, `port` and its own `requestTimeoutMillis` in `[UserDirectoryExtension]`.
The request deadline defaults to 10,000 milliseconds and accepts 1 through 60,000;
it does not constrain the shared `[RMIClientSocketFactory]` connection/read timeouts.
It does not provide password/passcode authentication.

`[RemoteServiceExtensions]` explicitly maps service IDs to provider configuration
sections. It defaults to no registrations. See
[Remote service extensions](../concepts/plugin-infrastructure.md#remote-service-extensions)
and the optional [ECaccess transfer module](../transfer-modules/ecaccess.md).

`[InteractiveLoginExtension] class` independently enables browser-based Monitor
login. It defaults to blank. `[InteractiveLoginMapping]` maps local WebUser IDs
to JSON objects containing the verified external `issuer` and `subject`.
See [OpenID Connect login](../administration/openid-connect.md) for the bundled
provider, full configuration and account requirements.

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

Optional Master-only SNMP location collection uses `[PhysicalLocation]`,
`[PhysicalLocationSystems]`, `[PhysicalLocationMachine.ID]` and
`[PhysicalLocationProfile.ID]`. It is off by default and uses the physical-location
tables included in the installation schema.
See [Physical system locations](../monitoring/physical-locations.md) for target
mappings, protected credential files, limits and RMI/display behavior.

| Syntax | Meaning |
|--------|---------|
| `[Group]` followed by `key=value` | A case-sensitive section and option name. |
| `# text` | A comment, except recognized directives such as `#include`, `#reload` and `#property`. |
| `${master.data}` | A JVM system property supplied by the launcher. |
| `${Login[hostName]}` | Another option in this configuration. |
| `${fully.qualified.Class.method()}` | A supported static-method substitution used by the templates. |
| `yes` / `no`, `true` / `false` | Boolean values. |
| `30s`, `5m`, `24h`, `7d` | Explicit durations for duration-reading options; ISO-8601 durations are also accepted. |

!!! warning "Duration units depend on the reader"
    Options read as durations treat a bare configured number as **hours**, not
    milliseconds. Plain integer options may instead use milliseconds, seconds,
    minutes, bytes or counts. For example, `[Monitor] delay=120` means 120 hours,
    while `[SocketConfig] connectTimeOut=30000` means 30 seconds.
    Duration defaults passed by the Java implementation are milliseconds;
    the tables below label these separately from configured values.

The catalogue distinguishes **code fallback** (what a particular reader uses
when the option is absent) from **shipped value** (what the template explicitly
sets). They are not necessarily equal. Removing a setting can therefore change
behaviour. A dash in the shipped column means it is not assigned in the template.
`null` means that reader supplies no value, not that the option is safe to omit.
An empty list and an empty string are shown explicitly.

Context-dependent Java expressions are retained rather than replaced by a
guessed constant. Where readers use different fallbacks, they appear on separate
rows with links to their source. File-content options interpret the configured
value as a **path**, but their fallback is **content**. Shipped credentials are
not reproduced here.

Entries marked **template entry** have no direct literal reader in the reviewed
sources. They may be consumed through substitutions; their presence alone is
not evidence of an active runtime switch. Named-socket and open-map readers are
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

These settings are documented with their end-to-end workflows rather than
duplicated here:

| Section | Purpose | Detailed reference |
|---------|---------|--------------------|
| `[OperationalApi]` | Read-only API used by the MCP service; `enabled` defaults to `yes` and `audience` defaults to `<MONITOR_PUBLIC_URL>/mcp/` (`MONITOR_PUBLIC_URL` may list several Monitors, separated by commas). | [Quick start: personal tokens only](../mcp.md#quick-start-personal-tokens-only) (keys `enabled`, `audience`, `personalTokensEnabled`, `personalTokenDefaultDays` (shipped `7`), `personalTokenMaxDays` (shipped `365`), `personalTokenMaxActive` (shipped `10`), `maxConcurrent` (`32`, calls at the same time on this Master; values are limited to 1 to 1024), `maxWaitSeconds` (`3`, how long a call waits for a free place; values are limited to 0 to 8) and `userMaxConcurrent` (`8`, calls at the same time for one web user; values are limited to 1 to 256)) and the settings for pairing the mobile application: `pairingEnabled` (`no`), `pairingSeconds` (`300`), `pairingTokenDays` (`60`), `pairingMaxPending` (`200`), `pairingPerAddressPerHour` (`10`), `mobileRenewPercent` (`30`) and `mobileChainDays` (`365`), explained in [Pairing a mobile application](../mcp.md#pairing-a-mobile-application). The API is active only when an audience is known, that is when `audience` or `MONITOR_PUBLIC_URL` is set. `personalTokenMaxDays` is limited to 1 to 365, `personalTokenDefaultDays` to 1 up to `personalTokenMaxDays`, and `personalTokenMaxActive` to 1 to 100. If a key is removed from the file, the code falls back to `30` days for `personalTokenMaxDays` and `10` for `personalTokenMaxActive`. |
| `[HostPasswordRotation]` | Stopped-destination credential rotation settings. Keys (code fallback equals the shipped value): `secretStore` (`database`; or `openbao`; any other value stops the Master from starting), `monitorEnabled`, `selfServiceApprovalEnabled`, `allowPlaintextCallbacks`, `deliveryEnabled`, `activationEnabled` and `retirementEnabled` (all `yes`) and `reauthentication` (`LOCAL_PASSWORD`; the other accepted value is `FRESH_MFA`). | [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement) |
| `[OpenBao]` | Optional vault client of the Master, used only when `[HostPasswordRotation] secretStore=openbao`. Keys: `enabled` (`no`), `address` (empty; the URL of the vault), `mount` (`ecpds`; the name of the secret engine mount) and `tokenFile` (empty; path of the file holding the vault token, normally written by the OpenBao Agent). | [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement) |
| `[NotificationHistory]` | Native notification history, retention, replay and MQTT CloudEvents. Keys (code fallback equals the shipped value): `enabled` (`yes`), `revisionFencing` (`yes`; it requires `enabled=yes`, otherwise the Master does not start), `retention` (`7d`), `maxPayloadBytes` and `maxOutboxBytes` (`1073741824` bytes each), `checkpointRetention` (`30d`) and `mqttTopicPrefix` (`open-ecpds/notifications`; it must not be empty, start with `$`, end with `/`, contain `+` or `#`, or exceed 300 characters). An invalid value disables the history; with `revisionFencing=yes` it stops the Master from starting. | [Notification history and replay](../notifications/history.md#enable-history) |

<!-- BEGIN PROPERTY CATALOGUE -->

### [API]

No clients are shipped in this section. Configured entries are imported into
the database on startup; manage clients in the Monitor UI and remove plaintext
configuration entries after verifying the import.

### [CallBack]

Exported callback endpoint. `serverFactory` and `clientFactory` are Java socket-factory classes. See [callback TLS setup](../use-cases/data-portal.md#direct-upload-data-path). This section also accepts the named socket overrides described below.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `clientFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:115](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L115) |
| `requireTrustedTls` | `false` | `yes` | [CallBackObject](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:402](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L402) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:403](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L403) |
| `port` | `9000` | `${Ports[callBack]}` | [CallBackObject:54](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L54) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:398](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L398) |
| `requireMutualTls` | `false` | - | [CallBackObject:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L66); [ConnectionManager:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ConnectionManager.java#L190) |
| `serverFactory` | `null` (no reader fallback) | `ecmwf.common.rmi.TrustedRmiTlsSocketFactory` | [CallBackObject:117](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L117) |

### [Command]

External helper commands. `ecauth` overrides the token-generation executable; `sh` selects the ECios shell command.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `ecauth` | `Cnf.at("Server", "ecauth", Cnf.at("ECauthSession", "cmd"))` | - | [ECauthTokenGenerator:46](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECauthTokenGenerator.java#L46) |
| `sh` | `null` (no reader fallback) | - | [ForkECios:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ForkECios.java#L169) |

### [DataBase]

The `ECPDS_DATABASE_PASSWORD` environment variable, when nonempty, overrides
the password file specified by `ECPDS_DATABASE_PASSWORD_FILE` or the
`database.passwordFile` JVM property, then the configured `password`. Password
files must contain a nonempty single-line value without a trailing newline.
Supply credentials at deployment time rather than
putting them in an RPM or image. Environment variables may be visible to
privileged users and container administrators; protect access accordingly.

Database broker and JDBC configuration. `cacheStatistics=yes` enables the Hibernate cache counters (also switchable at run time through the database MBean); leave it off unless profiling. `initSleep` is seconds; `purge` is hours and `maxTransferLife` is days. `defaultQueryTimeout` is the maximum duration of a database query in seconds, used when a query does not set its own limit (see [Database](../architecture/database.md)). `fetchSize` is rows; retry delays are milliseconds. Broker-specific flags only apply to that broker. The shipped Hibernate broker deliberately differs from the generic broker fallback.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `alias` | `null` (no reader fallback) | `${database.alias}` | [ECaccessServer:167](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L167) |
| `alias` | `System.getProperty("database.alias", "")` | `${database.alias}` | [ManagementImpl:3465](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L3465) |
| `backup` | No direct literal reader; template entry | `${master.conf}/backup.sql` | [Template:362](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L362) |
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
| `maxIdentityCount` | `7` | `7` | [MasterServer:2311](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L2311) |
| `maxTransferLife` | `210` | `210` | [MasterServer:2312](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L2312) |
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
| `allowPlaintextCallbacks` | `false` | `no` | [CallBackObject:102](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/callback/CallBackObject.java#L102); [MoverProvider:1769](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/mover/MoverProvider.java#L1769) |

### [ECaccessScheduler]

Shared scheduler's minimum wait duration.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `minimumWait` | `1000` ms (duration fallback) | - | [ECaccessScheduler:59](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessScheduler.java#L59) |

### [ECauthModule]

ECauth connection and host-list cache. Durations control connection timeout, refresh polling, refresh frequency and cached-entry lifetime. Credentials here identify the ECauth service account.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `connectionTimeout` | `10000` ms (duration fallback) | - | [Tools:163](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L163); [Tools:253](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L253); [Tools:359](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/Tools.java#L359) |

### [ECauthSession]

Fallback command for ECauth token generation; `[Command] ecauth` and `[Server] ecauth` take precedence.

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
| `cachePause` | `5000` ms (duration fallback) | - | [ECpdsBase:401](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/ECpdsBase.java#L401) |
| `cacheTimeout` | `60000` ms (duration fallback) | - | [ECpdsBase:398](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/ECpdsBase.java#L398) |
| `resultCacheTimeout` | `30000` ms (duration fallback); `0` disables the reuse | `30s` | [ECpdsBase:404](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/ECpdsBase.java#L404) |

### [ECpdsClient]

ECpds socket-client read timeout and verified-upload setting. The timeout is
distinct from the server-side plugin timeout. Direct portal uploads require
verified framing; see the
[Data Portal upload path](../use-cases/data-portal.md#direct-upload-data-path)
for details.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `soTimeOut` | `60000` | - | [ECpdsClient:103](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L103) |
| `verifiedUpload` | `false` | - | [ECpdsClient](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java) |

### [ECpdsPlugin]

Master ECpds listener and request-processing behaviour. `checkPort` requires a privileged client source port when enabled. `SocketSoTimeout` applies to accepted request sockets in milliseconds. `resetDataTransferSchedulesByGroup` resets schedules on group completion. The section also accepts named socket options.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `SocketSoTimeout` | `60000` | - | [ECpdsPlugin:610](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L610) |
| `checkPort` | `true` | `no` | [ECpdsPlugin:777](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L777) |
| `defaultApplication` | `pgen` | - | [ECpdsPlugin:156](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L156) |
| `failOnDestinationNotFound` | `true` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java); [ECpdsPlugin:1989](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L1989); [ECpdsPlugin:2148](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L2148) |
| `forceStandby` | `false` | - | [ECpdsPlugin:138](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L138) |
| `host` | `Cnf.at("Login", "hostName", "localhost")` | - | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `ignoreMissingScheduleTime` | `true` | - | [ECpdsPlugin:1667](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L1667) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[externalAddress]}` | [Template:475](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L475) |
| `maxSourceNameLength` | `255` | - | [ECpdsPlugin:153](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L153) |
| `port` | `Cnf.at("Ports", "ecpds", 6640)` | `${Ports[ecpds]}` | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |
| `port` | `null` (no reader fallback) | `${Ports[ecpds]}` | [ECpdsPlugin:468](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L468) |
| `resetDataTransferSchedulesByGroup` | `false` | `yes` | [ECpdsPlugin:160](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L160) |
| `soTimeOut` | Inherits `[SocketConfig] soTimeOut` | `600000` | [Template:477](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L477) |
| `transferGroup` | `null` (no reader fallback) | - | [ECpdsPlugin:295](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L295) |
| `waitForInitialWait` | `25000` ms (duration fallback) | - | [ECpdsPlugin:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L149) |
| `waitForRefreshInterval` | `15000` ms (duration fallback) | - | [ECpdsPlugin:145](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L145) |
| `waitForReloadInterval` | `5000` ms (duration fallback) | - | [ECpdsPlugin:141](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L141) |

### [ECproxyPlugin]

Mover ECproxy data listener and repository. Explicit TCP options override the accepted socket's existing values. Buffer sizes are bytes; socket timeouts are milliseconds. Also accepts named socket settings.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `repository` | `/tmp` | - | [RegularFile:109](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/RegularFile.java#L109) |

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
| `attachments` | No mapping; uses `*` fallback | `attachments:` | [Template:504](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L504) |
| `countries` | No mapping; uses `*` fallback | `countries:` | [Template:500](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L500) |
| `data` | No mapping; uses `*` fallback | `data:` | [Template:502](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L502) |
| `destinations` | No mapping; uses `*` fallback | `destinations:` | [Template:505](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L505) |
| `hosts` | No mapping; uses `*` fallback | `hosts:` | [Template:501](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L501) |
| `types` | No mapping; uses `*` fallback | `types:` | [Template:503](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L503) |

### [FtpPlugin]

Native Apache FTPServer listener. The options and reader fallbacks are shared
with the [Mover's FtpPlugin reference](mover.md#ftpplugin), including TLS,
keystore, passive-port and active-mode controls. The Master template does not
enable TLS; enabling it requires an existing keystore. These are the Master's
explicit listener values and the TLS defaults. Standalone disables this Master
listener and serves FTPS through the Mover.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `browser` | Empty content | `${master.conf}/ftp/browser.txt` | [FtpPlugin:675](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L675) |
| `dataTimeOut` | `600000` ms | `600000` | [FtpPlugin:462](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L462) |
| `ext` | Empty list | Empty | [Util:190](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/Util.java#L190) |
| `extended` | `true` | `yes` | [FtpPlugin:445](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L445) |
| `hidden` | Empty list | Empty string | [DOMAIN:53](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/DOMAIN.java#L53) |
| `listenAddress` | `0.0.0.0` | `${Login[externalAddress]}` | [FtpPlugin:456](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L456) |
| `passive` | `true` | `yes` | [FtpPlugin:442](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L442) |
| `port` | `21` | `${Ports[ftp]}` | [FtpPlugin:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L110) |
| `requirePrivateData` | `true` | - | [FtpPlugin:432](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L432) |
| `requireTls` | `false` | - | [FtpPlugin:427](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L427) |
| `rest` | `true` | - | [FtpPlugin:446](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L446) |
| `socketBuffer` | `[Other] buffer` (`65536` when absent); `0` is the system default | - | [CurrentContext:87](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/CurrentContext.java#L87) |
| `soTimeOut` | `600000` ms | `600000` | [FtpPlugin:458](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L458) |
| `tlsEnabled` | `false` | - | [FtpPlugin:207](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L207) |
| `tail` | `Direct comments to ecaccess@ecmwf.int` | `FTP Admin Interface` | Not read by the native listener |
| `welcome` | Empty content | `${master.conf}/ftp/welcome.txt` | [FtpPlugin:675](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ftpd/FtpPlugin.java#L675) |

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
| `allowEmptyDataUserPasswords` | `false` | `no` | [MasterServer:1325](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L1325) |
| `hashWritesEnabled` | `true` | `yes` | [BrokerHibernate:1114](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/database/BrokerHibernate.java#L1114) |
| `s3EncryptionKeyAlias` | `s3-signing` | - | [DatabaseEncryption:64](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L64) |
| `s3EncryptionKeyStore` | Empty | - | [DatabaseEncryption:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L62) |
| `s3EncryptionKeyStorePassword` | Empty | - | [DatabaseEncryption:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/security/DatabaseEncryption.java#L63) |

### [Login]

Component identity, registration credential and addresses. `root` defaults to the hostname in normal service readers. Several utility readers use their own hostname/service fallback, so removing identity settings is not recommended. External/internal addresses are primarily consumed through template references and named socket sections.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `externalAddress` | No direct literal reader; template entry | `${Login[hostName]}` | [Template:30](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L30) |
| `hostName` | `InetAddress.getLocalHost().getHostName()` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [ECaccessScheduler:337](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessScheduler.java#L337); [PluginContainer:149](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/plugin/PluginContainer.java#L149) |
| `hostName` | `role` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [TransferTracing:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L110) |
| `hostName` | `null` (no reader fallback) | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [MasterServer:8428](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8428) |
| `hostName` | `master` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [OperationalEvents:144](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L144); [OperationalEvents:144](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/OperationalEvents.java#L144) |
| `hostName` | `localhost` | `${ecmwf.common.ecaccess.ECaccessInit.getHostName()}` | [ECpdsClient:91](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L91) |
| `internalAddress` | No direct literal reader; template entry | `${master.internalAddress}` | [Template:39](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L39) |
| `password` | `null` (no reader fallback) | `Protected value/reference` | [MasterServer:8040](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8040) |
| `root` | `Cnf.at("Login", "hostName", role)` | - | [TransferTracing:110](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/telemetry/TransferTracing.java#L110) |
| `root` | `Cnf.at("Login", "hostName")` | - | [MasterServer:8428](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8428) |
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

SMTP and optional mail-store configuration. `host`/`user` are the shared defaults; `smtpHost` overrides the outgoing host. `starttls`, `tls` and `auth` affect transport/authentication. Store settings apply only to mail retrieval. Keep passwords in protected local configuration.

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

Whether Master registration updates a Mover's ECproxy address and port.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `updateECproxyAddressAndPort` | `false` | - | [MasterServer:4883](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L4883) |

### [MetaData]

Metadata reload duration and notification recipient when contact information is missing.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `missingContactsMail` | Empty string | `${metadata.missingContactsMail}` | [ManagementImpl:215](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L215) |
| `reload` | `86400000` ms (duration fallback) | `24h` | [ManagementImpl:159](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L159) |

### [Monitor]

External service-status integration, independent of the web monitoring UI. `activated` enables it, `debug` logs submissions and `dontSend` suppresses delivery. `delay` is a duration: the template's bare `120` means 120 hours, whereas the code fallback is five minutes.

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
| `owner` | `[Login] root`, then `[Login] hostName`, then `master` | Not set | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxEntries` | `2000` | `2000` | [MQTTActivity](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MQTTActivity.java) |
| `maxBytes` | `8388608` | `8388608` | [MQTTActivity](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MQTTActivity.java) |
| `retentionHours` | `24` | `24` | [MQTTActivity](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MQTTActivity.java) |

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

Network Weather admission/control limits. Values are counts except `maxConfigurationBytes` and `maxControlResponseBytes`, which are bytes. The Monitor controls activation; these settings bound accepted work rather than enabling probes.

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

Transfer-operation message template. `$destination[...]`, `$dataFile[...]` and related placeholders are expanded from transfer context.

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
| `debugHttp` | `false` | `no` | [OpsViewManager](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java) |
| `disseminationFilterName` | `ECPDS_Dissemination` | - | [OpsViewManager:130](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/opsview/OpsViewManager.java#L130) |
| `filterName` | No direct literal reader; template entry | `ECPDS_Destinations` | [Template:460](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L460) |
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
| `tmp` | No direct literal reader; template entry | `${master.tmp}` | [Template:526](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L526) |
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
| `ecpds` | No plugin definition | `ecmwf.ecpds.master.plugin.ecpds.ECpdsPlugin@${master.lib}/plugin/ecpds.jar,maxConnections=1000,inverseResolution=no` | [Template:37](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L37) |
| `ftp` | No plugin definition | `ecmwf.common.ftpd.FtpPlugin@${master.lib}/plugin/ftp.jar,maxConnections=50,inverseResolution=no` | [Template:51](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L51) |

### [Ports]

Template port substitutions. Most keys are only referenced by listener sections and therefore have no independent code default. `ecpds` also has a direct client-reader fallback.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `callBack` | No direct literal reader; template entry | `${port.callback}` | [Template:45](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L45) |
| `ecpds` | `6640` | `${port.ecpds}` | [ECpdsClient:94](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsClient.java#L94) |
| `ftp` | No direct literal reader; template entry | `${port.ftp}` | [Template:44](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L44) |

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
| `port` | `646` | - | [ProxySocket:239](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L239); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:545](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L545); [ProxySocket:578](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L578); [ProxySocket:600](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L600); [ProxySocket:680](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L680); [ProxySocket:715](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/ProxySocket.java#L715) |

### [RMIClientSocketFactory]

Socket settings for the RMI connections this process opens to other OpenECPDS services. `listenAddress` and `publicAddress` are the local and advertised addresses (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.
Keep the read timeout suitable for synchronous Master-to-Mover retrieval calls,
which can wait while an entire file is downloaded. ECCMD directory and discovery
deadlines are configured separately in their provider sections; they must not be
implemented by shortening this shared timeout.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:425](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L425) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:426](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L426) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:423](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L423) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:424](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L424) |

### [RMIServerSocketFactory]

Socket settings for the RMI server sockets this process exposes to other OpenECPDS services. `listenAddress` is the address the sockets bind to and `publicAddress` the address advertised to clients (the internal interface in the shipped file); `keepAlive` (`yes`/`no`) enables TCP keep-alive; `interruptible=yes` allows blocked reads to be cancelled. Values that are absent are inherited from `[SocketConfig]`. Restart the service after changing them.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `interruptible` | Inherits `[SocketConfig] interruptible` | `yes` | [Template:412](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L412) |
| `keepAlive` | Inherits `[SocketConfig] keepAlive` | `yes` | [Template:419](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L419) |
| `listenAddress` | Inherits `[SocketConfig] listenAddress` | `${Login[internalAddress]}` | [Template:416](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L416) |
| `publicAddress` | Inherits `[SocketConfig] publicAddress` | `${Login[internalAddress]}` | [Template:417](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L417) |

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

Worker cadence, concurrency and watchdogs. `*JammedTimeout`, `maximumDuration*` and `timeOut*` read durations; a negative timeout leaves that execution limit unset. `*TimeRanges` accepts configured execution windows. `max*Threads` values are concurrency counts; `cacheRatio` scales prefetch. The `purgeDataBase`/`updateECUsers` intervals are hours, with optional clock-time lists.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `acquisitionScheduler` | `1000` ms (duration fallback) | `1s` | [MasterServer:902](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L902) |
| `acquisitionSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `acquisitionSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `aiApiTrafficScheduler` | `60000` ms (duration fallback) | - | [AiApiTrafficScheduler:65](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/AiApiTrafficScheduler.java#L65) |
| `aiApiTrafficSchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [AiApiTrafficScheduler:66](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/scheduler/AiApiTrafficScheduler.java#L66) |
| `backupScheduler` | `5000` ms (duration fallback) | `1m` | [MasterServer:888](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L888) |
| `backupSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `backupSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `cacheRatio` | `40` | `80` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `dataTransferCheck` | `300000` ms (duration fallback) | `5m` | [MasterServer:8714](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8714) |
| `dataTransferCheckJammedTimeout` | `600000` ms (duration fallback) | `30m` | [MasterServer:8715](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8715) |
| `dataTransferCheckTimeRanges` | Empty list | - | [MasterServer:8716](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8716) |
| `debug` | `false` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java); [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `destinationThread` | `1000` ms (duration fallback) | `1s` | [TransferScheduler:3202](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3202) |
| `destinationThreadJammedTimeout` | `300000` ms (duration fallback) | `5m` | [TransferScheduler:3203](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3203) |
| `downloadScheduler` | `1000` ms (duration fallback) | `1s` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `downloadSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `downloadSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `eventScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:820](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L820) |
| `eventSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `eventSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `eventScriptFile` | Empty string | `${master.etc}/event.js` | [MasterServer:653](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L653); [MasterServer:653](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L653) |
| `exportDataBase` | No direct literal reader; template entry | `0` | [Template:361](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L361) |
| `failOnMissingSourceFile` | `false` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `filterScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:930](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L930) |
| `filterSchedulerJammedTimeout` | `300000` ms (duration fallback) | `5m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `filterSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `hostCheckScheduler` | `300000` ms (duration fallback) | `5m` | [MasterServer:846](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L846) |
| `hostCheckSchedulerJammedTimeout` | `1800000` ms (duration fallback) | `30m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `hostCheckSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `interruptSlowAcquisitionThread` | `true` | `yes` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `interruptSlowDownloadThread` | No direct literal reader; template entry | `yes` | [Template:325](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L325) |
| `maxAcquisitionThreads` | `100` | `140` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxBackupThreads` | `15` | `15` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxDownloadThreads` | `60` | `${retrieval.maxPoolSize}` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxEventThreads` | `200` | `50` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxFilterThreads` | `15` | `100` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxPresetPerDestination` | `60` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxProxyThreads` | `15` | `150` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxPurgeThreads` | `50` | `250` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxReplicateThreads` | `200` | `200` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maxReplicateThreadsPerMover` | `10` | `15` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maximumDurationAcquisitionThread` | `600000` ms (duration fallback) | `10m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `maximumDurationDownloadThread` | No direct literal reader; template entry | `25m` | [Template:322](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L322) |
| `minimumDurationDownloadThread` | No direct literal reader; template entry | `5m` | [Template:323](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L323) |
| `minimumRateDownloadThread` | No direct literal reader; template entry | `2359296` | [Template:324](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L324) |
| `moverAvailabilityScheduler` | `60000` ms (duration fallback) | - | [MasterServer:957](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L957) |
| `moverAvailabilitySchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `portalBytesScheduler` | `30000` ms (duration fallback) | - | [MasterServer:945](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L945) |
| `portalBytesSchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `portalTrafficScheduler` | `60000` ms (duration fallback) | - | [MasterServer:937](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L937) |
| `portalTrafficSchedulerJammedTimeout` | `300000` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `processChecksum` | `true` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `proxyScheduler` | `5000` ms (duration fallback) | - | [MasterServer:895](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L895) |
| `proxySchedulerJammedTimeout` | `600000` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `proxySchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `purgeDataBase` | `24` | `24` | [ECaccessServer:207](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L207) |
| `purgeDataBaseTime` | Empty list | `00:15:00` | [ECaccessServer:207](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L207) |
| `purgeScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:909](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L909) |
| `purgeSchedulerJammedTimeout` | `600000` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `purgeSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `removeExpiredDataTransfers` | No direct literal reader; template entry | `1` | [Template:349](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L349) |
| `removeExpiredRoots` | No direct literal reader; template entry | `1` | [Template:350](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L350) |
| `replicateScheduler` | `5000` ms (duration fallback) | `1s` | [MasterServer:881](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L881) |
| `replicateSchedulerJammedTimeout` | `600000` ms (duration fallback) | `10m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `replicateSchedulerTimeRanges` | Empty list | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `timeOutBackupThread` | `-1` ms (duration fallback) | `20m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `timeOutEventThread` | `-1` ms (duration fallback) | `5m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `timeOutFilterThread` | `-1` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `timeOutProxyThread` | `-1` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `timeOutPurgeThread` | `-1` ms (duration fallback) | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `timeOutReplicateThread` | `-1` ms (duration fallback) | `20m` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `transferScheduler` | `2000` ms (duration fallback) | `1s` | [TransferScheduler:194](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L194) |
| `transferSchedulerJammedTimeout` | `300000` ms (duration fallback) | `5m` | [TransferScheduler:195](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L195) |
| `transferSchedulerTimeRanges` | Empty list | - | [TransferScheduler:196](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L196) |
| `updateECUsers` | `24` | `24` | [ECaccessServer:203](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L203) |
| `updateECUsersTime` | Empty list | `00:15:00` | [ECaccessServer:203](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessServer.java#L203) |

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

Authentication, secret protection, socket TLS and optional HTTPS store defaults. SSL store readers can fall back to JVM `javax.net.ssl.*` properties; HTTPS has its own fallback path. JCE settings protect stored secrets and are not HTTPS cipher settings. `checkCertificates=no` disables certificate checks. See the TLS and control-channel guides before changing these values.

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
| `ejbPassword` | No direct literal reader; template entry | `Protected value/reference` | [Template:389](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L389) |
| `ejbUser` | No direct literal reader; template entry | `${Login[hostName]}` | [Template:394](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L394) |
| `jaasModule` | No direct literal reader; template entry | `ecmwf` | [Template:393](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L393) |

### [Server]

Per-process service switches and local paths of the Master. Each `*Scheduler` and `*Repository` switch (`yes`/`no`) starts or stops one internal worker (for example `transferScheduler`); all are on when absent. `dontRecordActions` and `dontRecordTransferActions` suppress the recording of management actions in the database history, not native telemetry. `providerMBeanTimeout` is in milliseconds; `systemTopologyProbeTimeout` is a duration (a bare number is hours, so give a unit such as `3s`; the code fallback is 3 seconds). The Globe cache settings are read by the Monitor, not by the Master. Read at start-up; a restart is needed.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `acqDownloadScheduler` | `true` | - | [MasterServer:916](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L916) |
| `acquisitionScheduler` | `true` | `yes` | [MasterServer:902](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L902) |
| `aiApiTrafficScheduler` | `true` | - | [MasterServer:958](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L958) |
| `allowPasswordOn` | `"(" + getRoot() + "\|" + Format.getHostAddress(getRoot()) + ")"` | - | [MasterServer:665](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L665) |
| `anonymousPass` | `anonymous` | - | [MasterServer:8022](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L8022) |
| `anonymousUser` | `anonymous` | - | [MasterServer:6709](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L6709); [MasterServer:7008](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7008); [MasterServer:7008](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7008); [MasterServer:7008](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7008) |
| `anonymousUser` | `"anonymous".equals(user)` | - | [MasterServer:7008](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7008) |
| `attachments` | `/tmp/ecpds-attachments` | `${master.data}/attachments` | [AttachmentAccessImpl:85](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/AttachmentAccessImpl.java#L85); [ManagementImpl:155](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L155) |
| `backupScheduler` | `true` | `yes` | [MasterServer:888](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L888) |
| `checkFileName` | `ecpds.tst` | - | [HostCheckScheduler:69](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/HostCheckScheduler.java#L69) |
| `containersToNotify` | `"ECpdsMonitor/" + getRoot()` | `ECpdsMonitor/(.*)` | [MasterServer:661](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L661) |
| `dataTransferCheck` | `true` | - | [MasterServer:854](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L854) |
| `defaultTransferGroup` | `null` (no reader fallback) | `internet` | [DataBaseImpl:2471](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/DataBaseImpl.java#L2471); [TransferServerProvider:1274](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1274) |
| `dissDownloadScheduler` | `true` | - | [MasterServer:923](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L923) |
| `dontRecordActions` | `"output", "report"` | `output,report` | [MasterServer:7942](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7942) |
| `dontRecordTransferActions` | `true` | `yes` | [MasterServer:7869](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7869) |
| `downloadScheduler` | No direct literal reader; template entry | `yes` | [Template:187](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L187) |
| `ecauth` | `Cnf.at("ECauthSession", "cmd")` | `ecauth` | [ECauthTokenGenerator:47](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECauthTokenGenerator.java#L47) |
| `email` | Empty string | Empty string | [MasterServer:7819](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7819) |
| `eventRepository` | `true` | `yes` | [MasterServer:816](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L816) |
| `eventScheduler` | `true` | `yes` | [MasterServer:820](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L820) |
| `filterScheduler` | `true` | `yes` | [MasterServer:930](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L930) |
| `geoip2DataFile` | `null` (no reader fallback) | `${master.conf}/GeoLite2-City.mmdb` | [GeoIP2Helper:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/technical/GeoIP2Helper.java#L81) |
| `groupNameTranslationList` | Empty list | - | [MasterServer:7588](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7588) |
| `historyRepository` | `true` | `yes` | [MasterServer:809](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L809) |
| `hostCheckScheduler` | `true` | `no` | [MasterServer:846](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L846) |
| `hostoutputs` | `null` (no reader fallback) | `${master.data}/hostoutputs` | [MasterServer:246](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L246) |
| `liveTransferMonitoringForceEnabled` | `false` | - | [MasterServer:780](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L780) |
| `mailRepository` | `true` | `${mail.activated}` | [MasterServer:831](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L831) |
| `mailSubjectTag` | `getRoot()` | - | [MasterServer:686](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L686); [ECpdsPlugin:178](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/plugin/ecpds/ECpdsPlugin.java#L178) |
| `maxIncomingConnections` | `10` | - | [ECtransOptions:1823](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ectrans/ECtransOptions.java#L1823) |
| `monitoring` | Empty string | `https://${Login[hostName]}` | [MasterServer:7748](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L7748) |
| `monitoringTaskScheduler` | No direct literal reader; template entry | `no` | [Template:206](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L206) |
| `moverAvailabilityScheduler` | `true` | - | [MasterServer:966](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L966) |
| `notificationRepository` | `true` | `yes` | [MasterServer:839](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L839) |
| `notifyLocalContainer` | `true` | `no` | [MasterServer:656](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L656) |
| `portalBytesScheduler` | `true` | - | [MasterServer:945](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L945) |
| `portalTrafficScheduler` | `true` | - | [MasterServer:937](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L937) |
| `providerMBeanTimeout` | `120000` | `180000` | [ECaccessProvider:550](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L550) |
| `proxyHostRepository` | `true` | - | [MasterServer:802](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L802) |
| `proxyScheduler` | `true` | - | [MasterServer:895](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L895) |
| `purgeScheduler` | `true` | - | [MasterServer:909](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L909) |
| `replicateScheduler` | `true` | `yes` | [MasterServer:890](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L890) |
| `sendMailNotificationsForTransfers` | `true` | - | [MasterServer:682](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L682) |
| `systemTopologyProbeTimeout` | `3000` ms (duration fallback) | - | [ManagementImpl:177](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/ManagementImpl.java#L177) |
| `testPhrase` | `Test transfer file` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `ticketRepository` | `true` | `yes` | [MasterServer:788](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L788) |
| `transferRepository` | `true` | `yes` | [MasterServer:795](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L795) |
| `transferScheduler` | `true` | `yes` | [MasterServer:781](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L781) |
| `useDataProxy` | No direct literal reader; template entry | `no` | [Template:213](https://github.com/ecmwf/open-ecpds/blob/master/etc/master/conf/ecmwf.properties#L213) |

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

SSH/SFTP listener and server identity. `keyPairsDir` stores host keys, `banner` is a file path and `softwareVersion` is the advertised server string. `maxConcurrentSessions=0` means unlimited. `hidden` controls virtual-domain visibility.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `hidden` | Empty list | - | [MinaFileSystemAccessor:873](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L873); [MinaFileSystemAccessor:1177](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ssh/MinaFileSystemAccessor.java#L1177) |

### [StoragePolicy]

Storage lifecycle worker. `batchSize` counts files, `maxRelatedTransfers` bounds related records and other timing settings are durations. `enabled` is opt-in; existing ENFORCE policies take effect when enabled. See the lifecycle policy guide before activation. `batchSize` is limited to 1 to 5000 and `maxRelatedTransfers` to at least 1. `stepBudget` is at least 1 second. `maxUsageAge` is the age after which a Mover's storage-volume usage report is no longer used. `enabled`, `batchSize`, `stepBudget` and `maxRelatedTransfers` are read at every worker step; `interval`, `jammedTimeout` and `timeRanges` are read once when the Master starts.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `batchSize` | `100` | `100` | [StorageLifecycleScheduler:121](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L121) |
| `enabled` | `false` | `no` | [StorageLifecycleScheduler:86](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L86) |
| `interval` | `30000` ms (duration fallback) | `30s` | [StorageLifecycleScheduler:80](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L80) |
| `jammedTimeout` | `600000` ms (duration fallback) | - | [StorageLifecycleScheduler:81](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L81) |
| `maxRelatedTransfers` | `10000` | `10000` | [StorageLifecycleScheduler:170](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L170) |
| `maxUsageAge` | `120000` ms (duration fallback) | - | [MasterServer:3787](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java#L3787) |
| `stepBudget` | `10000` ms (duration fallback) | `10s` | [StorageLifecycleScheduler:128](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L128) |
| `timeRanges` | Empty list | - | [StorageLifecycleScheduler:82](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/storage/StorageLifecycleScheduler.java#L82) |

### [StorageRepository]

Asynchronous persistence. `*Size` means storage-worker thread count, **not queue capacity or batch size**. `*Delay`, idle waits and ticket timeouts are milliseconds. `*MaxAuthorisedSize` caps repository entries (`0` leaves the cap unset). Options only apply to repository types instantiated by this process.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `eventDelay` | `30000` | `1000` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `eventMaxAuthorisedSize` | `0` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `eventSize` | `5` | `15` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `historyDelay` | `30000` | `1000` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `historyMaxAuthorisedSize` | `0` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `historySize` | `5` | `15` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `notificationDelay` | `1000` | `45000` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `notificationSize` | `5` | `25` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `providerDelay` | `30000` | `1000` | [ECaccessProvider:509](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L509) |
| `providerSize` | `0` | `5` | [ECaccessProvider:508](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/ECaccessProvider.java#L508) |
| `proxyHostDelay` | `15000` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `proxyHostSize` | `2` | - | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `storageRepositoryDelay` | `3600000` | `45000` | [StorageRepository:159](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/StorageRepository.java#L159) |
| `storageThreadDelay` | `15000` | `45000` | [StorageThread:126](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/StorageThread.java#L126) |
| `ticketDelay` | `60000` | `45000` | [TicketRepository:61](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L61) |
| `ticketSize` | `0` | `1` | [TicketRepository:60](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L60) |
| `ticketTimeOut` | `18000000` | - | [TicketRepository:62](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L62) |
| `ticketTimeOutAfterCompletion` | `180000` | - | [TicketRepository:63](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/ecaccess/TicketRepository.java#L63) |
| `transferDelay` | `250` | `1000` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |
| `transferSize` | `5` | `25` | [MasterServer](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/MasterServer.java) |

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

### [TransferScheduler]

Destination-dispatch concurrency and monitoring cache. `poolSize=0` means unlimited destinations; `queueSize` is the pending-transfer fetch limit. `delay` is milliseconds, `monitoringTimeout` minutes and subscription frequency a duration.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `delay` | `1000` | - | [TransferScheduler:2280](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L2280) |
| `monitoringCache` | `true` | `yes` | [TransferScheduler:2941](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L2941) |
| `monitoringSubscribeFrequency` | `600000` ms (duration fallback) | - | [TransferScheduler:3118](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L3118) |
| `monitoringTimeout` | `10` | `10` | [TransferScheduler:2971](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L2971) |
| `poolSize` | `400` | `0` | [TransferScheduler:169](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L169) |
| `queueSize` | `20` | `55` | [TransferScheduler:172](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java#L172) |

### [TransferServerProvider]

Mover-selection heuristics and usage updates. Update frequency is seconds; CV threshold and file-size penalty are dimensionless factors. Debug output helps inspect allocation decisions.

| Option | Code fallback when absent | Shipped value | Reader |
|--------|---------------------------|---------------|--------|
| `cvThreshold` | `0.03` | - | [TransferServerProvider:1458](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1458) |
| `debug` | `false` | - | [TransferServerProvider:2173](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L2173) |
| `fileSizePenaltyFactor` | `1.0` | - | [TransferServerProvider:1464](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1464) |
| `startUsageUpdater` | `true` | - | [TransferServerProvider:1490](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1490) |
| `usageUpdaterFreqInSec` | `2` | - | [TransferServerProvider:1760](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/ecpds/master/transfer/TransferServerProvider.java#L1760) |

### Named socket sections

[`SocketConfig.load`](https://github.com/ecmwf/open-ecpds/blob/master/src/main/java/ecmwf/common/rmi/SocketConfig.java#L246) reads the following keys from a
component's named section. Common section names for this service are `CallBack`, `RMIServerSocketFactory`, `RMIClientSocketFactory`, `ECpdsPlugin`, `FtpPlugin`, `FTPPassiveSocket`, `FTPActiveSocket`, `ProxySocket` and `ManagementEXEC`; transfer/helper code can also use `ECauthModule`, `FtpPASV`, `FtpPORT`, `FtpOPEN`, `HTTPSocketConfig`, `GCSSocketConfig`, `S3SocketConfig`, `WebDavModule`, `JSftp`, `TelnetWrapper` and `ECios`.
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
| `[GeoIP] forced.<address-or-prefix>` | Normal GeoIP resolution | Forced `latitude,longitude,region,country,city` for matching addresses. |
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
