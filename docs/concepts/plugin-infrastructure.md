# Plugin Infrastructure

OpenECPDS supports complementary extension points for identity and data exchange:

- **Identity Extensions** — alternative Master WebUser authentication and external user lookup
- **Remote Service Extensions** — optional Master-provided services for trusted RMI peers
- **Transfer Modules** — extend *outgoing* connections (acquisition and dissemination)
- **Server Plugins** — extend *incoming* connections (Data Portal)
- **Notification Profiles** — interpret MQTT acquisition messages without owning transport or scheduling

Implement the relevant interface and register its implementation explicitly.
Transfer modules and server plugins are loaded by their own loaders; identity
and remote-service extensions are registered in the configuration at startup only.

## Identity extensions

The `ecmwf.ecpds.extension` package provides the OpenECPDS Extension SPI (service provider interface: the Java interfaces an extension implements):

| Interface | Purpose |
|---|---|
| `AuthenticationProvider` | Validate credentials for Master WebUsers and synchronized transfer-protocol users |
| `UserDirectoryProvider` | Supply a missing ECUser from an external directory |
| `InteractiveLoginProvider` | Browser login returning a verified issuer and subject |
| `Extension` | API-version check, startup and shutdown |

These are **Master-side hooks** for account credential validation.
Authentication does not grant permissions, create a WebUser or bypass the active
WebUser check. The core retains authorization and database persistence.

### Installation and configuration

Compile providers against the matching `ecmwf:ecpds-core` artifact. Do not bundle
copies of OpenECPDS classes in the extension jar. Install trusted provider jars
and their dependencies on the Master application classpath. A `[PluginList]`
entry or transfer-module archive does not make an identity provider available.

Enable providers in the Master's local `ecmwf.properties` override:

```ini
[AuthenticationExtension]
class=org.example.ecpds.CompanyAuthentication
endpoint=https://identity.example.invalid
required=yes

[UserDirectoryExtension]
class=org.example.ecpds.CompanyDirectory
endpoint=https://directory.example.invalid
```

The example class names illustrate administrator-supplied implementations;
they are not bundled providers. The bundled
`ecmwf.ecpds.extension.ecmwf.EcmwfTotpAuthenticationProvider` adapts the ECMWF `[TOTP]` endpoint for Master WebUser and synchronized
FTP/SFTP/Data Portal credential checks. With a blank `class`, that provider is
selected automatically when `[TOTP] active=true`; otherwise blank preserves
local WebUser password validation. Setting a class explicitly replaces the
automatic ECMWF selection. Each provider class must be public, implement the appropriate
SPI interface, and have a public no-argument constructor. Missing or blank
`class` disables an optional role unless documented automatic selection
applies. Installing a jar alone never activates it.

Set `required=yes` in `[AuthenticationExtension]` to fail Master startup if
automatic provider selection leaves authentication unconfigured. It defaults
to `no`; an explicitly configured provider that fails to load always fails
startup regardless of this setting.

Providers receive an immutable configuration snapshot through
`ExtensionContext.option(name)` and the local service identity through `root()`.
Additional keys belong to the provider. Protect configuration containing secrets;
never log credentials or option values.

One instance is created per configured role, even if both roles name the same
class. Authentication starts before the directory; shutdown is in reverse
order. A failed startup closes instantiated providers and fails Master startup,
rather than silently reverting to built-in authentication. An incompatible
`apiVersion()` is rejected before `start` is called.

Providers must be thread-safe, bound their network waits and release resources
in `close`, including resources allocated during failed initialization.
Configuration and implementation changes require a Master restart. Extensions
are trusted in-process Java code, not sandboxed applications.

### Authentication policy

Authentication follows this order:

1. Empty credentials are rejected; the ECUser must exist or be imported, and a
   corresponding active WebUser must already exist locally.
2. Configured static/anonymous and certificate authentication paths
   retain precedence for WebUser login.
3. An active `AuthenticationProvider` validates ordinary WebUser credentials.
   The ECMWF provider auto-selected by `[TOTP] active=true` handles
   password/passcode validation. Otherwise a configured
   provider replaces local WebUser password validation; with no provider,
   local password validation applies.
4. For active synchronized incoming users, credential validation is delegated
   to the same provider. Inactive providers or rejected credentials do not
   fall back to a local password. Self-service subscriber-password handling
   and open-access authentication use their respective policies.

An authentication provider returns `ACCEPTED`, `REJECTED` or `UNSUPPORTED`.
**Only `ACCEPTED` succeeds.** Neither rejection, an unsupported request, a null
result nor a provider outage falls back to a local password. Throw `IOException`
for an outage; return `REJECTED` for invalid credentials. Provider failures are
reported to clients as a generic authentication failure.

During login, directory lookup runs only when the ECUser is missing locally. Return an ECUser
with exactly the requested name, or `null` when absent; throw `IOException` for
an outage. Imported users do not automatically receive a WebUser or permissions.
Providers can override `authenticateIdentity` to return an accepted result with
fresh ECUser data. The core verifies the exact requested name and persists the
update before accepting login; failed persistence fails authentication. Providers
that implement only `authenticate` return only the accept or reject result. Scheduled ECUser refreshes, when configured, also use the directory lookup hook.

### Minimal authentication implementation

```java
public final class CompanyAuthentication implements AuthenticationProvider {
    private IdentityClient client;

    @Override
    public int apiVersion() {
        return API_VERSION;
    }

    @Override
    public void start(ExtensionContext context) throws IOException {
        client = new IdentityClient(context.option("endpoint"));
    }

    @Override
    public Result authenticate(String user, String credentials, String origin)
            throws IOException {
        return client.validate(user, credentials) ? Result.ACCEPTED : Result.REJECTED;
    }

    @Override
    public void close() throws IOException {
        if (client != null) {
            client.close();
        }
    }
}
```

This sketch uses an integration-specific `IdentityClient`; it is not an
OpenECPDS class. Its implementation must set connection/read timeouts and keep
credentials out of logs and exception messages.

### ECaccess integration boundary

The optional `ecpds-ecaccess` module implements ECCMD directory
lookup without copying `MasterServer`. It is built only with the
`ecaccess-extension` Maven profile and a separately extracted client-contract jar.
See [ECaccess directory](../administration/ecaccess-identity.md) for build
and configuration. Credential checks remain with the configured authentication
provider or local authentication; this adapter does not validate passwords or passcodes.
The same optional jar supplies [ECaccess gateway transfers](../transfer-modules/ecaccess.md)
through the independent remote-service SPI below. Gateway operations and ECCMD
wire types remain entirely in that jar; the identity SPI does not dispatch them.

## Remote service extensions

`RemoteServiceProvider` supplies Master-side services needed by trusted Movers.
It extends the same versioned `Extension` lifecycle and returns `java.rmi.Remote`
from `open(target)`. The provider defines and validates the target, and owns its
remote interface and exported objects. Core has no knowledge of the service's
operations, protocol or implementation-specific data types.

Register stable service IDs and their configuration section names explicitly:

```ini
[RemoteServiceExtensions]
company=CompanyService

[CompanyService]
class=org.example.ecpds.CompanyRemoteService
endpoint=...
```

The provider must be public with a public no-argument constructor. Each
registration creates an independent instance with its section's immutable
options and the Master root. IDs match `[A-Za-z][A-Za-z0-9_.-]{0,63}`.
Providers start in service-ID order before Master schedulers start and close in
reverse order, including when startup fails. Missing configuration, an invalid
class or an incompatible API fails startup; remove a registration to disable it.
With no registrations, no provider is loaded.

Movers call `MasterProxy.getExtensionService(serviceId, target)` over Master RMI
and cast the result to the extension's remote interface. Install the trusted
interface jar on both peers' application classpaths; runtime class download is
not required. A provider returns an exported object/stub or `null` for
unavailability; errors fail the request without core retries. Remote operations
are declared on the extension interface, **not** dispatched through reflective
method names or arbitrary class names supplied by callers.

This is a trusted in-process SPI using the existing Master RMI trust boundary,
not a public REST API or an authorization sandbox. The REST Master proxy rejects
this lookup explicitly. Providers must bound waits, support concurrent calls,
and release exports on close and when clients abandon them. The extension
defines its peer-interface compatibility; deploy matching jars on both sides.

## Interactive login extensions

Interactive login is independent of credential validation. An implementation of
`InteractiveLoginProvider` supplies a display name, an HTTPS authorization URL
and protocol validation returning `ExternalIdentity(issuer, subject)`. The identity
can also carry an optional local user ID claim (`userId`, at most 255 characters).

The Master owns random state, nonce, S256 PKCE secrets, expiry (a pending login
expires after 5 minutes; at most 1000 can be pending), single-use
transactions and explicit local-account mapping. The Monitor keeps a random
binding in its HTTPS browser session and uses the management connection to the Master
to start and complete login. Neither the Monitor nor a browser may submit a
trusted username or identity in place of protocol verification.

Enable one provider with `[InteractiveLoginExtension] class` on the Master.
Map verified identities through `[InteractiveLoginMapping]`, with the local
WebUser ID as key and a JSON object containing `issuer` and `subject` as value.
Duplicate identities fail startup. An identity that is not in the mapping can log in
only when the provider returns a local user ID claim (the bundled OIDC provider does
so when `userIdClaim` is set); otherwise it is refused. Missing, disabled or
anonymous local accounts cannot log in. No account provisioning or permission
assignment occurs.

The provider uses the same API-version and startup/shutdown lifecycle as other
identity extensions. It starts after authentication and directory providers.
An active interactive provider supplies a separate sign-in button alongside
credential, certificate and TOTP login. Interactive login deliberately
does not run through the credential-validation SPI or require a local password.

The bundled OIDC provider is
`ecmwf.ecpds.extension.oidc.OidcLoginProvider`, implementing OIDC authorization-code
login. See [OpenID Connect login](../administration/openid-connect.md) for setup,
supported provider features and operational requirements.

Extension implementations receive protocol secrets and are trusted application
code. They must verify the external protocol before returning an identity,
bound network waits and avoid logging codes, tokens or credentials. Local logout
clears the pending browser transaction and the application user; federated
provider logout is not supported by this interface.

## Transfer Modules (outgoing)

Transfer modules plug into the ECtrans transfer engine used by **Data Acquisition** and
**Data Dissemination**. Each module implements a protocol adapter that the engine calls
to connect, authenticate, transfer data, list directories, and clean up.

Built-in modules cover:

| Module | Protocol | Page |
|--------|----------|------|
| `FTP` | FTP | [ftp](../transfer-modules/ftp.md) |
| `FTPS` | FTP over TLS | [ftps](../transfer-modules/ftps.md) |
| `SFTP` | SSH File Transfer | [sftp](../transfer-modules/sftp.md) |
| `HTTP` | HTTP / HTTPS | [http](../transfer-modules/http.md) |
| `WebDAV` | WebDAV (RFC 4918) | [webdav](../transfer-modules/webdav.md) |
| `S3` | Amazon S3 | [s3](../transfer-modules/s3.md) |
| `Azure` | Azure Blob Storage | [azure](../transfer-modules/azure.md) |
| `GCS` | Google Cloud Storage | [gcs](../transfer-modules/gcs.md) |
| `ECauth` | SSH/Telnet session to a remote `ecauth` service | [ecauth](../transfer-modules/ecauth.md) |
| `ECaccess` | External ECaccess gateway (optional extension) | [ecaccess](../transfer-modules/ecaccess.md) |
| `FDB` | Remote FDB GRIB archive | [fdb](../transfer-modules/fdb.md) |
| `Portal` | Local Data Portal staging | [portal](../transfer-modules/portal.md) |
| `Test` | Simulation and benchmarking | [test](../transfer-modules/test.md) |

### Adding a new transfer module

A new outgoing protocol is added by implementing the ECtrans module interface and
referencing the class from a host configuration. No changes to the core platform are
required. The module receives connection parameters, handles the protocol lifecycle, and
returns results to the transfer engine.

### Extension-owned transfer options

Optional modules can define their own typed options without adding constants to
the core `ECtransOptions` enum. Built-ins and extensions share the
`ECtransOptionDefinition` contract, accepted by `ECtransSetup` getters, setters,
script lookup and normalization. Enum-based methods are also available for compiled modules.

Implement `ecmwf.common.ectrans.ECtransOptionProvider` in the extension:

```java
package example.transfer;

import java.time.Duration;
import java.util.List;
import java.util.Properties;
import ecmwf.common.ectrans.*;

public final class ExampleOptions implements ECtransOptionProvider {
    private static final Properties HELP = new Properties();
    static {
        HELP.setProperty("example.timeout.tips", "Maximum time to wait for the remote service.");
        HELP.setProperty("example.token.secured", "true");
    }

    public static final ECtransOption<Duration> TIMEOUT = new ECtransOption<>(
        ECtransGroups.HOST, "example", "timeout", Duration.class,
        List.of(Duration.ofSeconds(30)), List.of(), List.of(), false, HELP);
    public static final ECtransOption<String> TOKEN = new ECtransOption<>(
        ECtransGroups.HOST, "example", "token", String.class,
        List.of(), List.of(), List.of(), false, HELP);

    @Override
    public List<ECtransOptionDefinition> options() {
        return List.of(TIMEOUT, TOKEN);
    }
}
```

In the extension JAR, include
`META-INF/services/ecmwf.common.ectrans.ECtransOptionProvider` containing:

```text
example.transfer.ExampleOptions
```

The module can then use `setup.getDuration(ExampleOptions.TIMEOUT)` and
`setup.getString(ExampleOptions.TOKEN)`. Host Properties remain ordinary
`example.timeout = "PT1M"` and `example.token = "..."` entries.
An empty default list means no default. Choices and `SubOption` definitions
describe validation; the boolean constructor argument enables free-form nested
options. Metadata can instead be loaded from an extension-owned properties
resource using `<module>.<name>.tips`, `.visible` and `.secured` keys.
Mark credentials `.secured=true` so redacted setup output masks them; visibility
alone does not protect a secret.

Install the extension on the **application classpath** of the Master, Monitor
and participating Movers/Proxies, then restart those services. Discovery is
metadata-only and does not activate a transfer module or start external
connections. Providers should therefore have a public no-argument constructor
and avoid operational work or optional server dependencies during initialization.
Archive-only transfer-module loading does not register application-wide options.

`ECtransOptionRegistry.get(group)` supplies the combined, immutable catalogue
for editor completion/help, property validation, hidden-option handling and
normalization; secret redaction also includes registered definitions.
`ECtransOptions.get(group)` returns only built-in enum options.
Discovery uses the core application classloader at first catalogue access and
is cached for the process lifetime, not the request/thread context classloader.
Malformed service providers, invalid names and duplicate group/parameter names
(including attempts to override built-ins) fail discovery.
Use a unique lowercase alphanumeric module name starting with a letter, and
alphanumeric option names starting with a letter.

The ECaccess extension uses this mechanism for its four `ecaccess.*` options.
Their definitions and help are available in the catalogue when the extension is
installed. Discovery does not modify stored properties.

## Notification profiles

`ecmwf.common.ectrans.notification.NotificationProfile` is a small, versioned SPI
for stateless, thread-safe MQTT message interpretation on Movers. A profile provides
`name()` and `decode(topic, payload)`, returning a `Result` with a retrieval URL,
filename, byte length (`-1` if unknown), optional Base64 inline body, and
`AcquisitionNotification` attribution/expected integrity. Return `null` to ignore
a message or throw `IOException` for invalid input. The acquisition engine manages
MQTT connections, file registration and scheduling.

For profile-backed files, the generic acquisition engine carries attribution
through its listing envelope, persists it in the file metadata and verifies the integrity value advertised by the producer during retrieval, in addition to the standard OpenECPDS integrity controls. Profiles use the shared inline-file ingestion path. The
bundled `wis2` implementation is explicitly opt-in; `script` selects custom
message extraction.

For an external implementation, install its trusted JAR and dependencies on each
participating Mover's application classpath, with:

```text
META-INF/services/ecmwf.common.ectrans.notification.NotificationProfile
```

containing the provider's fully qualified class name. Compile against the matching
core artifact, provide a public no-argument constructor, and select its ID using
`http.mqttProfile`. IDs match `[a-z][a-z0-9_-]{0,63}`. Reserved/duplicate IDs or
incompatible API versions fail profile selection.
Instances are created for listing operations.
Changes to installed providers require a Mover restart.

Trusted providers execute directly within the Mover process. Provider options, if needed,
can use the independent typed option-provider mechanism above. The generic MQTT
transport serves the acquisition profiles; destination publication uses its
configured publication scripts.

## Server Plugins (incoming)

Server plugins extend the Data Portal with new *incoming* protocols. Each plugin runs
as an independent server, listening on its own port, authenticating users against the
OpenECPDS user database, and delegating data operations to the mover's virtual
filesystem.

The base classes in `ecmwf.common.plugin` provide:

| Class | Purpose |
|-------|---------|
| `PluginThread` | Base thread lifecycle and caller-injection mechanism |
| `ServerPlugin` | Adds TCP listen loop, per-connection threading, connection limiting, JMX monitoring |
| `SimplePlugin` | Adds command-dispatch loop, HMAC authentication helpers, and stream utilities |

Built-in server plugins on the Data Mover:

| Plugin class | Protocol | Port (key in the `[Ports]` section) |
|---|---|---|
| `ecmwf.common.ftpd.FtpPlugin` | FTP | `ftp` |
| `ecmwf.ecpds.mover.plugin.ssh.SshPlugin` | SFTP / SCP | `ssh` |
| `ecmwf.ecpds.mover.plugin.http.HttpPlugin` | HTTPS / S3 / WebDAV | `https` |
| `ecmwf.ecpds.mover.plugin.mqtt.MqttPlugin` | MQTTS | `mqtts` |
| `ecmwf.ecpds.mover.plugin.ecproxy.ECproxyPlugin` | ECproxy (internal) | `ecproxy` |

Plugins are registered in the Data Mover's `ecmwf.properties` under `[PluginList]`
(the Master has its own `[PluginList]` with the `ecpds` plugin, which serves the
[`ecpds` command-line client](../use-cases/ecpds-cli.md), and the `ftp` plugin, the
virtual FTP server of the Master):

```properties
[PluginList]
http=ecmwf.ecpds.mover.plugin.http.HttpPlugin
mqtt=ecmwf.ecpds.mover.plugin.mqtt.MqttPlugin
ftp=ecmwf.common.ftpd.FtpPlugin,maxConnections=2000,inverseResolution=no
ssh=ecmwf.ecpds.mover.plugin.ssh.SshPlugin
ecproxy=ecmwf.ecpds.mover.plugin.ecproxy.ECproxyPlugin,maxConnections=2000,inverseResolution=no
```

### Adding a new server plugin

To add a new incoming protocol:

1. Extend `ServerPlugin` (or `SimplePlugin` for text-command protocols) from
   `ecmwf.common.plugin`.
2. Implement the required abstract methods:
   - `getPort()` — the TCP port to listen on
   - `newInstance(ref, params, socket)` — factory method called per accepted connection
   - `startConnection(Socket)` — handle one client session
   - `refuseConnection(Socket, int)` — called when connection limits are exceeded
3. Give the class a public constructor with the arguments `(String ref, Map<String, String> params)`;
   `ref` is the key used in `[PluginList]` and `params` holds the `name=value` options
   written after the class name.
4. Register the class in `[PluginList]` in `ecmwf.properties`. A class in an extra
   library is written `class@directory-or-jar`, as in the Master configuration.

Plugins that manage their own listeners (FTP, SFTP/SCP, HTTPS and MQTTS on the Data
Mover) extend `PluginThread` directly; only the ECproxy plugin uses `SimplePlugin`.

The framework handles TCP accept loop, per-connection thread allocation, maximum
connection enforcement, JMX MBean registration, and graceful shutdown automatically.

## Extending OpenECPDS

These extension points are designed to be extended. If you need a protocol that is not
supported — whether outgoing or incoming — ECMWF is happy to help guide or collaborate
on integration and development.

!!! tip "Suggest a new protocol"
    Open a discussion or issue in the
    [GitHub repository](https://github.com/ecmwf/open-ecpds) to suggest a new transfer
    module or server plugin. See [Contributing](../contributing.md) for more details.

## Related

- [Transfer Modules overview](../transfer-modules/index.md)
- [Protocols & Connections](protocols.md)
- [Data Portal](../use-cases/data-portal.md)
- [Architecture Overview](../architecture/overview.md)
- [Contributing](../contributing.md)
