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

## Inspecting files

The eye icon beside a recognized filename opens a server-side inspector. The
**Inspector Guide** explains the controls and is available independently of the
Access Guide. The extension selects an inspector; the server checks the file
format. Unsupported variants and incomplete scans are identified, and ordinary
downloads remain available.

- **GRIB:** GRIB1/2 framing and selected field metadata. Browse one physical
  message at a time; group field identities by parameter, level or forecast step.
  Common-code meanings are limited and may depend on the originating centre and
  table version. Packed values are not decoded, and maps are not produced.
- **NetCDF / HDF5:** classic CDF-1, CDF-2 and CDF-5 headers, and NetCDF-4/HDF5
  structural metadata, including groups, dimensions, attributes and variables.
  HDF-EOS interpretation and some complex types are partial. The inspector does
  not request ordinary variable data, although the HDF5 reader may read metadata
  stored in datasets while opening a file.
- **BUFR:** editions 3 and 4 framing and identification headers. Descriptor tables
  and observations are not decoded, so results are partial.
- **CSV:** UTF-8 comma, semicolon, tab or pipe delimited records, with a bounded
  preview of cell values. Delimiters are inferred from a sample; ambiguous
  detection and truncated previews are marked partial. Headers and types are not
  inferred.
- **Images:** PNG and JPEG structure and dimensions. Pixel data and EXIF are not
  decoded, and PNG checksums other than the header and end marker are not checked.
  Animated PNG is partial.
- **Video:** compatible MP4-family container and track metadata, including
  duration, dimensions and an estimated average frame rate when available.
  Media samples are not decoded, and fragmented files are partial.

The summary groups reported identities in a chart and searchable table. Choose
a group to filter the table and use the selector to navigate records or messages.
The number of retained identities and cached records is bounded; omitted identities
are marked partial. Selecting outside the cached window starts a new scan.
Inspection can be cancelled. There is no configured record-count or time limit
by default; Data User properties can set limits. Individual scanners may impose
additional parsing and preview bounds. A complete inspection means its supported
scan finished, not that every file byte or data value is valid.

NetCDF-4/HDF5 inspection uses a separate Java worker with a 96 MiB heap, an
8 MiB range-read budget, a 30-second elapsed-time limit and one concurrent
worker per Mover. Oversized or unsupported metadata can therefore produce
partial results. The worker shares the Mover's operating-system resource limits;
its heap limit is not a limit on total process memory or CPU usage.

Inspection does not change the file. Metadata and CSV previews may contain
sensitive information, such as location or device details. Version checks do
not guarantee an immutable snapshot; use the original file and appropriate
tools for authoritative analysis.

Inspection uses the Data Portal's existing permissions and ticketed data
channel. Bytes fetched for inspection are included in configured download
accounting and quotas. See
[Data User Options](data-portal-user-options.md#upload-download-quotas) for quota
requirements and [File Inspection](data-portal-user-options.md#file-inspection)
for inspection limits. Quotas are checked against previously recorded traffic;
bytes fetched by an active inspection are recorded when it closes, so that
inspection can exceed the remaining quota.

## Acquired GRIB index generations

Set `scheduler.gribIndex="yes"` in the destination editor's **Options** to index
acquired GRIB files. The default is `no`. This option reserves names ending in
`.index`. Enabling it is rejected if the destination already contains such a
target, including deleted transfers. The storage Mover attempts inline index
construction with bounded streaming, and verifies the acquired SHA-256
before publication. A background job on the Master stores metadata only and
asks that Mover to prepare the artifact; the Mover can build it locally in the
background for existing files or recovery. An indexing failure does not affect
the ordinary GRIB.

Inline parsing has a cumulative producer-wait budget of 50 milliseconds per
acquisition, including final parser completion, and at most four parsers per
Mover (fewer on systems with fewer processors). If capacity is busy or the
budget is exhausted, acquisition continues without publishing a partial index.
The Master job requests local recovery from the completed file; it does not
refetch the remote source. Recovery requires that ordinary local source to
remain available until its immutable artifact is prepared.
The Mover configuration section `[GribIndex]` accepts `inlineWaitBudget`, for
example `PT0.05S`; `PT0S` requests background-only construction. This budget
limits parser backpressure, not operating-system file I/O latency or SHA-256
work. Do not raise it without considering acquisition latency.

Completion schedules index work only for destinations whose parsed Options
enable it. Recovery discovery and job cleanup advance through bounded pages
on a 30-second maintenance cadence rather than scanning the catalogue before
every job. Recovery after a missed enqueue or restart can therefore take
multiple maintenance cycles on a large catalogue.

Index generation uses the independent pure-Java `ecmwf.common.grib` API;
it requires neither the FDB module nor an FDB server.

Acquisitions requesting index capture record an explicitly tagged SHA-256
file-content checksum. Ordinary legacy checksums retain their Adler-32
interpretation, and checksum verification recognizes the stored algorithm
for both original and filtered copies.

When a generation is available, the inspector window offers downloads for the
immutable index and its paired GRIB, plus **Inspect indexed metadata**. This
view reads the Java-generated index incrementally and displays at most 100
messages; use the index download for the complete result. These records
describe the immutable copy, not the current ordinary file.

The portal API's `grib-pairs/<base64url-original-path>/latest` endpoint returns
generation-qualified `source.index` and `source.grib2` URLs. Encode the decoded
portal-relative path as UTF-8 using unpadded Base64URL. Browser and open-access
portals can use `home/<user>/grib-pairs/<base64url-original-path>/latest`.
Both URLs require
permission to read the original path. They refer to the same immutable
captured bytes, not necessarily the current ordinary GRIB. Earlier generations
are retained until the source transfer's expiry as recorded at capture, even
if the ordinary file is renamed or removed. Each request still requires an
active account, access to the destination and current read permission for the
generation's original path.
The qualified `source.grib2` route is a transport name for either GRIB edition;
it does not convert GRIB1 to GRIB2. Browser downloads retain the original
GRIB filename and suggest its corresponding `.index` filename.
The Mover retains the immutable source as a same-volume hardlink and the index
as a sidecar in per-volume private `.grib-index` storage, with a registry in
the repository's `.grib-index`. Both are retained until the generation's
expiry; provision and monitor that storage. Local POSIX same-volume hardlink
support is required: failure prevents index publication, not ordinary
acquisition. Shared-volume usage counts the retained source inode once while
accounting separately for each index sidecar; removing the ordinary file does
not free blocks still retained by a generation. The database holds
generation and ownership metadata, not source or index payloads. Portal
downloads and ranges use a ticketed data-plane stream directly from the
owning Mover, without passing payload through the Master. A replica or another
Mover cannot substitute a different generation: if the owning Mover or the
same immutable artifact is unavailable, the request fails closed.
Snapshot connection slots require their matching release tokens; ordinary
connection heartbeats and timeouts do not free them. A lost release request
can leave a slot reserved until the Master restarts, without automatic orphan
recovery. Heartbeat accounting can temporarily count a snapshot stream twice,
reducing available connection capacity rather than bypassing its limit.
Direct pushes and sources acquired before the option was enabled do not have
the acquisition digest and are not indexed automatically.

Index construction uses the pure-Java metadata parser and does not decode
packed forecast values or require a native ecCodes runtime. GRIB1 support and
GRIB2 product, local-definition, level and parameter interpretation are
restricted to supported contexts. Unsupported or ambiguous metadata prevents
publication of an index rather than guessing; complete IFS/AIFS coverage is
not guaranteed. Index construction and downloads use bounded buffers without
loading the entire file into memory.

### GRIB definition overrides

Java GRIB readers and index generation use packaged definitions by default.
Administrators can replace individual files under the service's `conf/grib/`,
relative to the directory containing its `ecmwf.properties` configuration:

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

Alternatively, set the JVM property `-Decmwf.grib.definitions=/absolute/path`.
Each supplied file replaces its complete packaged counterpart; absent files
retain their packaged defaults. An explicitly configured directory must exist.
Empty, unreadable, malformed or oversized files are rejected rather than ignored.

GRIB1 short names use resource-backed `.def` rules for the supported ECMWF
table-128 profile, not hardcoded parameter names. The concept evaluator accepts
integer, integer-array and `missing()` predicates; unsupported expressions or
unresolved competing predicates fail closed. Definitions do not add support
for otherwise unsupported message layouts or products.

Definitions are captured together in a bounded immutable snapshot on first Java
GRIB use. Origins and SHA-256 fingerprints are logged. Apply changes by restarting
the affected services, and use consistent definitions wherever GRIB metadata is
interpreted. Already published immutable indexes are not rewritten. Keep override
directories administrator-owned and readable by the service account.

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
the firewall/load balancer. By default, passive sockets bind to the control
connection's local address; `passiveAddress` overrides the bind address.
Set `passiveExternalAddress` for PASV behind NAT;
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
