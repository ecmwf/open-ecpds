# Object Storage

OpenECPDS stores data as **objects**, combining data, metadata, and a globally unique
identifier. It employs a file-system-based solution with replication across multiple
locations to ensure continuous data availability. For example, data can be replicated
across local storage systems and cloud platforms to bring data closer to users and
enhance performance.

## Hierarchy-free with emulated structure

The object storage system in OpenECPDS is **hierarchy-free** but can **emulate directory
structures** when necessary, based on metadata provided by data providers. OpenECPDS
presents different views of the same data, depending on user preferences.

When the [Data Portal](../use-cases/data-portal.md) is used to pull data, a destination
with no dissemination hosts can be seen as:

- A **bucket** (in Amazon S3 terms), or
- A **blob container** (in Microsoft Azure terms).

See [OpenECPDS Entities](entities.md#destinations-and-aliases) for how destinations relate
to this model.

## Cloud object storage backends

OpenECPDS can exchange data with major cloud object storage platforms: a Data Mover
sends files to them (dissemination) and fetches files from them (acquisition) through the
transfer modules below. The Data Store itself, where the Data Movers keep the files they
hold, is file-system based; no cloud platform is used as a Data Store backend.

| Platform | Module |
|----------|--------|
| Amazon S3 | [Amazon S3 Transfer Module](../transfer-modules/s3.md) |
| Google Cloud Storage | [Google Cloud Storage Transfer Module](../transfer-modules/gcs.md) |
| Azure Blob Storage | [Azure Blob Storage Transfer Module](../transfer-modules/azure.md) |

## Data integrity & lifecycle

- **Data Checksumming** — MD5 for data integrity checks on remote sites, and ADLER32 for
  data integrity checks in the Data Store. When a file is acquired, its checksum is
  SHA-256 instead of ADLER32 if at least one destination that receives the file has
  `scheduler.gribIndex` enabled; the stored value then starts with `sha256:`.
- **Data Compression** — supports lzma, zip, gzip, lbzip2, lz4, snappy and zstd. It is selected per Destination or Host and can be limited to files by name pattern and minimum size (`ectrans.filterpattern`, `ectrans.filterMinimumSize`).
- **Garbage Collection** — automatically removes expired data. Each Data Transfer has an
  expiry time; once it has passed, the Data Transfer is marked as deleted, and a Data File
  is removed when none of its Data Transfers remains. An operator can extend the expiry
  time of a Data Transfer.
- **Data Backup** — a [Backup host](host-types.md#backup) can hold an extra copy of the
  files of a Transfer Group on separate storage.

See [Additional Features](additional-features.md) for more on these capabilities.

## Related

- [Protocols & Connections](protocols.md)
- [Additional Features](additional-features.md)
- [Transfer Modules](../transfer-modules/index.md)
