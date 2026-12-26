# Protocols & Connections

OpenECPDS interacts with a variety of environments and supports multiple standard
protocols. The software is modular, supporting new protocols through extensions (see
[Transfer Modules](../transfer-modules/index.md)).

## Outgoing connections

Used by the **Data Acquisition** and **Data Dissemination** services:

- FTP
- SFTP
- FTPS
- HTTP / HTTPS
- WebDAV
- Amazon S3
- Azure Blob Storage
- Google Cloud Storage
- ECauth (SSH or Telnet authentication transport)
- FDB (remote FDB GRIB archive)
- ECaccess (external ECaccess gateway; optional extension)

Two further modules do not contact a remote system: **Portal** (stages files locally for
retrieval through the Data Portal) and **Test** (simulates transfers for benchmarking).
Two module classes are not registered by default and are used by ECaccess gateways: `SftpModule`
(a variant of the SFTP module) and `ExecModule` (stores the file in a directory, then runs a local
script on it). See [Transfer Modules](../transfer-modules/index.md#other-module-classes).

## Incoming connections

Used by the **Data Portal**:

- FTP
- FTPS (explicit TLS on the FTP port; optional separate implicit-TLS listener)
- SFTP
- SCP
- HTTPS
- WebDAV
- S3

See [incoming FTP/FTPS configuration](../use-cases/data-portal.md#ftp-and-ftps).
The [standalone container](../getting-started/standalone.md#ftps) requires
explicit FTPS and encrypted passive data connections.

## Authentication & connection methods

Protocol configurations vary based on authentication and connection methods, for example:

- **Password** vs. **key-based** authentication.
- **Parallel** vs. **serial** connections.

Each [transfer module](../transfer-modules/index.md) exposes its own set of options to
fine-tune these aspects. See the individual module pages:

| Protocol | Module page |
|----------|-------------|
| FTP | [FTP](../transfer-modules/ftp.md) |
| FTPS | [FTPS](../transfer-modules/ftps.md) |
| SFTP | [SFTP](../transfer-modules/sftp.md) |
| HTTP/HTTPS | [HTTP/HTTPS](../transfer-modules/http.md) |
| WebDAV | [WebDAV](../transfer-modules/webdav.md) |
| Amazon S3 | [Amazon S3](../transfer-modules/s3.md) |
| Google Cloud Storage | [GCS](../transfer-modules/gcs.md) |
| Azure Blob Storage | [Azure](../transfer-modules/azure.md) |
| SSH/Telnet auth | [ECauth](../transfer-modules/ecauth.md) |
| ECaccess gateway (optional) | [ECaccess](../transfer-modules/ecaccess.md) |
| FDB | [FDB](../transfer-modules/fdb.md) |
| Local staging for the Data Portal | [Portal](../transfer-modules/portal.md) |
| Simulation and benchmarking | [Test](../transfer-modules/test.md) |

## Related

- [OpenECPDS Entities](entities.md) — Transfer Methods and Hosts
- [Object Storage](object-storage.md)
- [Transfer Modules](../transfer-modules/index.md)
- [Plugin Infrastructure](plugin-infrastructure.md) — adding new outgoing and incoming protocols
