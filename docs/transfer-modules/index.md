# Transfer Modules

OpenECPDS is built around a **modular transfer system** (also called *ECtrans modules*;
ECtrans is the name of the transfer framework, see the [glossary](../glossary.md)). Each module implements a specific network protocol or storage
backend, and is selected for a transfer based on the [Transfer Method](../concepts/entities.md#transfer-methods)
configured on a [Host](../concepts/entities.md#dissemination-and-acquisition-hosts).
Because the system is modular, new protocols can be added through extensions without
changing the core of OpenECPDS (see [Plugin Infrastructure](../concepts/plugin-infrastructure.md)).

A module is responsible for the low-level operations of a transfer:

- **connect** — establish a connection (or authenticate) to the remote system.
- **put / get** — upload or download file content.
- **size** — verify the size of a transferred object.
- **del** — delete a remote object (where supported).
- **copy** — server-side or simulated copy (where supported).

## Supported protocols & backends

| Module | Protocol / backend | Direction | Page |
|--------|--------------------|-----------|------|
| FTP | File Transfer Protocol | Dissemination & Acquisition (also incoming Data Portal) | [FTP](ftp.md) |
| FTPS | FTP over TLS/SSL | Dissemination & Acquisition | [FTPS](ftps.md) |
| SFTP | SSH File Transfer Protocol | Dissemination & Acquisition | [SFTP](sftp.md) |
| HTTP / HTTPS | HyperText Transfer Protocol (with embedded MQTT client) | Dissemination & Acquisition | [HTTP/HTTPS](http.md) |
| WebDAV | Web Distributed Authoring and Versioning (RFC 4918) | Dissemination & Acquisition (also incoming Data Portal) | [WebDAV](webdav.md) |
| S3 | Amazon S3 object storage | Dissemination & Acquisition | [Amazon S3](s3.md) |
| GCS | Google Cloud Storage | Dissemination & Acquisition | [Google Cloud Storage](gcs.md) |
| Azure | Azure Blob Storage | Dissemination & Acquisition | [Azure Blob Storage](azure.md) |
| ECauth | SSH/Telnet authentication transport | Dissemination & Acquisition | [ECauth](ecauth.md) |
| ECaccess (optional extension) | External ECaccess gateway through ECCMD | Dissemination & Acquisition | [ECaccess](ecaccess.md) |
| FDB | Remote FDB GRIB archive and retrieval | Dissemination & Acquisition | [FDB](fdb.md) |
| Portal | No-op local staging for Data Portal pull | Dissemination | [Portal](portal.md) |
| Test | Simulation / benchmarking | Dissemination | [Test](test.md) |

The module class that each name refers to is registered in the Transfer Module list of the Monitor
(see [Transfer Methods and Modules](../monitor-ui/transfer-methods-modules.md)). The default list is:
`fdb`, `ftp`, `ftps`, `http`, `portal`, `s3`, `sftp`, `test`, `webdav`, `azure` and `gcs`. The ECauth
module and the optional ECaccess extension are not in the default list: register them as described on their pages.

For a higher-level discussion of incoming and outgoing protocols, see
[Protocols & Connections](../concepts/protocols.md).

### Other module classes

Two further classes exist in the code. They are not registered by default and are meant for ECaccess gateways:

- `SftpModule` is a variant of the SFTP module used by ECaccess gateways. It accepts the same `sftp.*`
  options as the [SFTP module](sftp.md).
- `ExecModule` stores the received file in a directory and then runs a local script on it (its delivery
  trace shows the script name, the exit code against the expected one and, for a failure, the end of the
  script's error output; never the arguments, which can hold a password). It is used
  by ECaccess gateways. Its defaults are set in the `[ExecModule]` section of the
  [Mover configuration](../configuration/mover.md), and the Host option `exec.returnCode` (default `0`)
  sets the exit code that counts as success.

## Option syntax

Each module exposes a set of configuration options. Options are written as
`key=value` pairs, one per line, in the Host's option editor: in the Monitor, open the Host and expand **Options → Properties**. Every option is
namespaced with the module's prefix — for example `ftp.port`, `sftp.cipher`,
`s3.bucketName`, `http.*`, `test.bytesPerSec`. Options that are not relevant to the
selected module are ignored.

In addition to module-specific options, a set of [ECtrans common options](ectrans.md)
(`ectrans.*`) applies to every module and controls shared behaviour such as connection
retries, timeouts, stream buffering, compression, external handlers, notifications,
and TCP-level tuning.

```properties
# Example: a few SFTP options
sftp.port = "22"
sftp.cipher = "aes128-ctr"
```

Values commonly accept human-friendly notation:

- **Byte sizes** — e.g. `10MB`, `1GB`. The units `KB`, `MB`, `GB` and so on are powers of 1,024.
- **Durations** — e.g. `30s`, `5m`, `PT1H30M`. Accepts shorthand suffixes (`s`=seconds, `m`=minutes, `h`=hours, `d`=days, `w`=weeks, `y`=years) or full ISO-8601 notation (e.g. `PT30S`, `PT0.5S`).
- **Booleans** — `yes`/`no` or `true`/`false`. Any other value is read as `false`.

## Where modules fit

- The [Mover Server (Data Mover)](../architecture/components.md#mover-server-data-mover)
  loads the module selected by the Host's Transfer Method at transfer time.
- The [Directory field](../host-directory/index.md) of a host controls *where* the
  file is read from or written to on the remote system, independently of the module.
- The [data-transfer lifecycle](../architecture/data-transfer-lifecycle.md) describes
  how transfers move through their statuses, including failures and retries handled at
  the module level.

## Password rotation capability

Password rotation is available for the modules listed below.

| Module | Rotated credential | Encrypted connection |
|---|---|---|
| `JSftpModule`, `SftpModule` | Password | Pinned SSH host key |
| `FtpsModule` | Password | Explicit FTPES or implicit FTPS, verified certificate and private data channel |
| `HttpModule` | Basic password or bearer token | Verified HTTPS file endpoint: PUT, HEAD and DELETE |
| `WebDavModule` | Password | Verified HTTPS WebDAV |
| `AmazonS3Module` | Access-key pair, optionally a session token | Verified HTTPS, fixed origin/region/bucket, path-style addressing |
| `AzureModule` | Shared account key, OAuth access token or direct SAS token | Verified HTTPS, fixed origin/container |
| `GcsModule` | Complete service-account key or OAuth access token | Verified HTTPS, fixed API origin/project/bucket and approved token endpoint |

These are opt-in connection paths that accept only supported module options.
`JSftpModule` uses the Host's SFTP connection settings, the configured port,
SSH pinning and password-only authentication. Dynamic allocation, login or
password overrides, and private-key authentication are not supported for
password rotation. The other adapters
use dedicated clients, bypass reusable session caches and configured credential
overrides, reject scripts/unsupported Host options, and require confirmed
resource closure before releasing a tracked session. Redirects and resumable
upload locations cannot send credentials to an unapproved origin.

Plain FTP and Telnet are not eligible. Local files, executable/test/portal
modules have no applicable remote credential. ECauth remains outside per-Host
rotation: its shared control account and Master-issued delegated tokens are
different identities, not the Host password. Managed identities, default
cloud credential providers and S3 AssumeRole are not fallback authentication
paths for a rotated credential.

On the Master and final Movers, each `[PasswordProbeHosts]` value starts with
the module implementation class, followed by that module's endpoint format:

```properties
[PasswordProbeHosts]
42=ecmwf.common.ectrans.module.JSftpModule feed.example.org 22 feed SHA256:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA /probe
43=ecmwf.common.ectrans.module.FtpsModule {"host":"feed.example.org","port":21,"login":"feed","probeDirectory":"/probe","mode":"explicit"}
44=ecmwf.common.ectrans.module.HttpModule {"host":"feed.example.org","port":443,"login":"feed","probeDirectory":"/probe","authentication":"basic"}
45=ecmwf.common.ectrans.module.WebDavModule {"host":"feed.example.org","port":443,"login":"feed","probeDirectory":"/probe","path":"/dav"}
46=ecmwf.common.ectrans.module.AmazonS3Module {"host":"s3.eu-west-1.amazonaws.com","port":443,"login":"existing-host-login","probeDirectory":"/probe","bucket":"feed-bucket","region":"eu-west-1","prefix":"delivery"}
47=ecmwf.common.ectrans.module.AzureModule {"host":"feedaccount.blob.core.windows.net","port":443,"login":"existing-host-login","probeDirectory":"/probe","account":"feedaccount","container":"delivery"}
48=ecmwf.common.ectrans.module.GcsModule {"host":"storage.googleapis.com","port":443,"login":"existing-client-id","probeDirectory":"/probe","project":"feed-project","bucket":"feed-bucket","account":"feed@feed-project.iam.gserviceaccount.com"}
```

For FTPS, use `mode:"implicit"` with the port of the server's implicit-TLS service
(usually 990). HTTPS bearer mode uses `authentication:"bearer"`. WebDAV `path`
defaults to `/`; optional S3/GCS `prefix` defaults to empty. Endpoint login
must match the Host login, even when a replacement cloud key ID changes.
The standard method is
`$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target`;
WebDAV also accepts `$msuser[host]`.

The approved JSON fields are authoritative for rotated connections. Preserve
the intended bucket, prefix and WebDAV base path explicitly when approving an
Host; arbitrary settings from configured-credential connections are not
inherited. WebDAV/GCS
embedded authentication options can be drained, but are never used as fallback
for the replacement. These adapters put only a full-configuration digest in
rotation snapshots, not the embedded option values.

### Credential bundles

Stage a raw password for password modes, or a raw bearer token for HTTPS
bearer mode. Cloud credentials are compact JSON strings in the same encrypted,
one-use handoff:

```json
{"accessKeyId":"REPLACEMENT_ID","secretAccessKey":"REPLACEMENT_SECRET","sessionToken":"OPTIONAL_SESSION_TOKEN"}
```

```json
{"type":"shared_key","accountName":"feedaccount","accountKey":"BASE64_ACCOUNT_KEY"}
```

```json
{"type":"sas","sasToken":"sv=VERSION&spr=https&se=EXPIRY&sp=PERMISSIONS&sr=c&sig=ENCODED_SIGNATURE"}
```

```json
{"type":"access_token","accessToken":"REPLACEMENT_TOKEN","expiresAt":"2030-01-01T00:00:00Z"}
```

The last form applies to Azure and GCS. Omit `sessionToken` for an S3 static
key pair. Azure account-key bundles must match the approved account. Direct
SAS tokens require an explicit future expiry, `spr=https`, and permissions
covering probe write/stat/delete and actual transfers; a remote SAS-fetch API
is not used for a staged replacement. Tokens need more than 60 seconds remaining
when connected; expiring static tokens are not silently refreshed.

For GCS service accounts, stage the service-account JSON containing
`type:"service_account"`, `client_id`, `client_email`, `project_id`,
`private_key_id` and `private_key`. Client ID, email and project must match the
approval. If present, `token_uri` must equal the approved `tokenEndpoint`
(default `https://oauth2.googleapis.com/token`). An explicit alternate token
endpoint must also be verified HTTPS; the Google SDK retains its Google OAuth
JWT audience. Credentials cannot supply a different issuer URL.

All credential strings are limited to **4096 characters**, including JSON
escaping. Larger bundles are rejected, not truncated. The probe creates a
random small object in the approved probe directory/prefix, checks its size,
deletes it and closes the isolated session. It does not create buckets,
containers or directories, nor change cloud lifecycle policies. A failed
cleanup or uncertain closure never passes.

The pin above is illustrative, not a usable server identity. Optional
`[PasswordProbeArchives]` entries use the same Host keys to select the module's
installed archive. Loading uses the normal transfer-module loader. The approved
class/archive must match the Host's declared module, and both are bound into
the endpoint fingerprint. Probe proofs also bind the current method template
and Host options, so changing a protocol or its configuration invalidates them.

Credential rotation is enabled by default. It requires authorization, explicit
endpoint approval, stopped-destination activation and evidence-based retirement.
Hosts that are not enrolled in rotation can continue using their configured
credentials. This workflow stages and switches credentials;
it does not create replacement cloud keys or revoke them at the remote service.
Provider-side revocation remains an operator action after the relevant grace
period. See [Credential rotation enablement](../deployment/kubernetes.md#credential-rotation-enablement)
for configuration, operating constraints and failure handling.

## Related

- [ECtrans Common Options](ectrans.md)
- [OpenECPDS Entities](../concepts/entities.md)
- [Protocols & Connections](../concepts/protocols.md)
- [Plugin Infrastructure](../concepts/plugin-infrastructure.md) — adding new outgoing and incoming protocols
- [Object Storage](../concepts/object-storage.md)
- [Host Directory Field](../host-directory/index.md)
