# Data Portal

The FTP/FTPS, `sftp`, `scp`, `s3`, and `wget`/`curl` command-line tools can be used to
transfer data to and from OpenECPDS. These standard tools facilitate connections and file
transfers via the OpenECPDS [Data Portal](../architecture/components.md#data-portal). This
page examines the workflow for uploading and downloading files using these methods.

!!! note "Cancelled HTTPS downloads"
    If a client or intermediary closes a connection during a download, the Mover records
    Jetty's connection EOF as a short debug message. This does not mean the download
    completed; the client must retry or resume it.
    Frequent cancellations warrant checking client/proxy timeouts and network stability.
    Other streaming I/O failures are reported normally.

## Data Mover roles

In these workflows:

- The **User Data Mover** is the server where the customer connects using FTP, SFTP, SCP,
  FTPS, HTTPS, WebDAV or S3 to upload or download a file.
- The **Target Data Mover** is the server where the file is stored.

In a multi-mover setup:

- The **User Data Mover** is selected by a Load Balancer, which distributes requests
  across available Data Movers.
- The **Target Data Mover** is allocated by the [Master Server](../architecture/components.md#master-server),
  considering available storage and system load.

Thus, the User Data Mover and Target Data Mover may not be the same.

## Synchronous Push

![Data Portal - Synchronous Push](../img/Figure10.svg){ width="450" }

Workflow steps:

1. The client connects to the **User Data Mover** via FTP, FTPS, SFTP, SCP, HTTPS, WebDAV or S3 and
   uploads a file.
2. The User Data Mover extracts the target path, filename, and metadata (e.g., user ID)
   and sends a request to the Master Server.
3. The Master Server determines the target destination based on the filename and user
   configuration. It then assigns a DataFileID and selects a **Target Data Mover**.
4. The User Data Mover connects to the Target Data Mover and streams the file directly
   from the client.
5. Once the transfer is complete, the Target Data Mover sends an acknowledgment to the
   Master Server.
6. The Master Server notifies the User Data Mover, which then closes the connection with
   the client.

## Synchronous Pull

![Data Portal - Synchronous Pull](../img/Figure11.svg){ width="450" }

Workflow steps:

1. The client connects to the **User Data Mover** via FTP, FTPS, SFTP, SCP, HTTPS, WebDAV, or S3 and
   downloads a file.
2. The User Data Mover extracts the target path, filename, and metadata (e.g., user ID)
   and sends a request to the Master Server.
3. The Master Server determines the target destination and DataFileID based on the
   filename and user configuration, allowing it to locate the **Target Data Mover** where
   the data file is stored.
4. The User Data Mover connects to the Target Data Mover and requests the data file using
   its DataFileID.
5. The Target Data Mover streams the file content to the User Data Mover.
6. The User Data Mover streams the file content directly to the client.

## FTP and FTPS

The Mover embeds Apache FTPServer for FTP and FTP over TLS (FTPS). Authentication,
destination permissions and file streaming use the Data Portal's native backend.
FTPS is distinct from SFTP, which uses SSH.

Configure the Mover's `[FtpPlugin]` section:

```properties
[FtpPlugin]
tlsEnabled=yes
requireTls=yes
requirePrivateData=yes
passivePorts=50000-50100
# Set this to the public IPv4 address advertised in PASV replies behind NAT.
#passiveExternalAddress=192.0.2.10
```

Explicit FTPS uses the configured FTP port: the client negotiates `AUTH TLS`,
then `PBSZ 0` and `PROT P`. With `requireTls=yes`, credentials cannot be sent on
a clear control connection. With `requirePrivateData=yes` (default), TLS sessions
cannot use clear data connections, including directory listings.

The shipped Mover configuration sets `tlsEnabled=yes` and `requireTls=no`,
allowing plain FTP and explicit FTPS on the same port. Set `requireTls=yes`
for secure-only access. Set `tlsEnabled=no` to disable FTPS explicitly.
Without a configured `tlsEnabled` value, the plugin leaves TLS disabled.
TLS configuration errors prevent listener startup; there is no automatic
plaintext fallback.

`keyStore`, `keyStorePassword` and
`keyStoreType` can be set in `[FtpPlugin]`; otherwise the Mover HTTPS/Security
keystore settings are used. An explicitly configured FTP keystore must exist;
when inheriting the shared keystore, the Mover initializes a missing one with a
self-signed certificate. The default type is PKCS12. Supported protocols
are TLSv1.2 and TLSv1.3. Provision a certificate whose SAN covers the public
FTP hostname and whose chain clients trust.

Mover certificate deployment/reload refreshes TLS-enabled FTP listeners. This closes
active FTP/FTPS sessions; clients must reconnect. A separately configured FTP
keystore must be updated independently before requesting reload.

Publish the control port and the configured passive TCP port range through
the firewall/load balancer. Set `passiveExternalAddress` for PASV behind NAT;
EPSV advertises only the port. Encrypted control traffic cannot rely on an
FTP-aware firewall rewriting commands. Active mode is controlled by
`activeEnabled` (default `yes`); data connections are restricted to the
control connection's client address.

Example with a certificate trusted by the client:

```sh
# curl prompts for the Data User password; both channels require TLS.
curl --ssl-reqd --user DATA_USER \
  ftp://portal.example.org:21/DESTINATION/DIR/FILE --output FILE
```

For an optional implicit-TLS listener, set `implicitTlsPort` to a separate
port, such as `990`; `0` disables it. Clients must select implicit FTPS:

```sh
curl --ssl-reqd --user DATA_USER \
  ftps://portal.example.org:990/DESTINATION/DIR/FILE --output FILE
```

The Access Guide selects explicit FTPS when available. `[DataPortal]`
`ftpsPublicHost` and `ftpsPublicPort` override its advertised address, falling
back to the FTP address; `ftpsEnabled=no` hides FTPS instructions.
`ftpEnabled=no` hides plain FTP instructions. These flags affect the guide,
not listener access. FTP/FTPS hints are hidden when the embedded listener is not running.

`portal.disabledProtocols=ftp` disables the entire FTP/FTPS family for a
Data User; `ftps` disables TLS access only. The same family rule applies
to `portal.excludeProtocols`. Permissions and connection/quota limits remain
authoritative on the native backend.

Interrupted transfers return a failure. The native backend may retain a partial
upload; verify or remove it before retrying.

Binary/ASCII transfers, restart offsets, append, directory listings and
native file operations are supported. `DOMAIN`, `ALIAS`, `UMASK`, `ACCT`
and `SET` retain their session controls, including their `SITE` forms.
`SET buffer=N` accepts 1–1048576 bytes. Upload-and-execute, generated temporary
upload names, local filesystem access and clear control-channel downgrade
are not exposed.

## Related

- [ECPDS command-line Tool](ecpds-cli.md)
- [System Messages](../administration/system-messages.md) — service-wide banners shown on the Data Portal
- [Data Users](data-users.md) — Portal Service modes, authentication, admin management
- [Data User Options](data-portal-user-options.md) — per-user `portal.*` configuration
- [Portal Transfer Module](../transfer-modules/portal.md)
- [INH event fields](../event-logging/inh-fields.md) — incoming history records
- [DEA event fields](../event-logging/dea-fields.md) — denied access records
