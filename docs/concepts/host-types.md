# Host Types

OpenECPDS defines six host types (the **Type** field of a host). Each type has a distinct role in the data lifecycle and
a different relationship with [Destinations](entities.md#destinations-and-aliases).

## Overview

| Type | Role | Linked to Destination? | Direction |
|------|------|------------------------|-----------|
| [Dissemination](#dissemination) | Push files to external recipients | Yes — many-to-many | Outbound |
| [Acquisition](#acquisition) | Pull files from remote sources | Yes — many-to-many | Inbound |
| [Proxy](#proxy) | Pre-replicate to a Continental Data Mover | Yes — many-to-many | Outbound pre-staging |
| [Source](#source) | Retrieve the content of files registered in fetch mode (and re-fetch a file that is missing) | Yes — via the Destination's **Host For Sources** field | Inbound retrieval |
| [Backup](#backup) | Keep a backup copy of files outside the Data Movers | Via the Transfer Group's **Host For Backup** field | Internal |
| [Replication](#replication) | Replicate data to an internal Data Mover | No — via each Data Mover's **Host For Replication** field | Internal |

A host has exactly one type, chosen when the host is created in the Monitor
(**Hosts** page). The type decides which fields apply and where the host can be used.

---

## Dissemination

A **Dissemination** host pushes data files to an external recipient system. It is the
primary mechanism for delivering data from the OpenECPDS Data Store to a remote site.

### Relationship with Destinations

One or more Dissemination hosts are associated with a Destination through the
**Association** table. A single Dissemination host can serve multiple Destinations with
independently configurable priorities. When a transfer is dispatched, hosts are evaluated
in ascending priority order (lower number = higher precedence). If the highest-priority
host fails, the system automatically falls back to the next one (see
[Failover Mechanism](../architecture/failover.md)).

This many-to-many relationship makes it possible to share a common host definition
(e.g. an institutional FTP server) across many Destinations without duplication.

### Key configuration

- **Transfer Method** — the protocol module used for the connection (FTP, SFTP, FTPS,
  HTTP/S, WebDAV, S3, Azure, GCS, ECauth, FDB and others). See [Transfer Modules](../transfer-modules/index.md).
- **Login / Password / Key** — credentials for authenticating to the remote server.
- **Directory** — target-path template applied to every transfer, supporting variable
  substitution and selector syntax. See [Dissemination Directory](../host-directory/dissemination.md).
- **Priority** — evaluated per Association; controls failover order within a Destination.
- **Properties** — fine-tuned options such as Data Mover allocation rules and upload
  settings. See [Host Options](host-options.md).

### When to use

Use a Dissemination host whenever you need to deliver files to an external system as part
of a scheduled or triggered dissemination workflow. This is the most common host type.

---

## Acquisition

An **Acquisition** host pulls files from a remote source on behalf of a Destination. It
drives the inbound data pipeline: OpenECPDS periodically connects to the remote system,
discovers new files according to the configured listing rules, and retrieves them into
the Data Store.

### Relationship with Destinations

Like Dissemination hosts, Acquisition hosts are linked to Destinations via the
**Association** table (many-to-many with priority). If a Destination has both Acquisition
and Dissemination hosts, OpenECPDS can automatically retrieve data from one place and
disseminate it to another — a popular ingest-and-forward pattern.

Multiple Acquisition hosts on the same Destination are contacted **simultaneously** (not
sequentially); priority has no effect on acquisition scheduling but is shown for
reference.

### Key configuration

- **Transfer Method** — protocol used to connect to the remote source.
- **Login / Password / Key** — credentials for the remote source.
- **Directory** — listing specification: one or more remote directories to scan, with
  rich filtering rules for file name, date, size, and more. JavaScript and Python scripts
  are supported for dynamic listing logic. See
  [Acquisition Directory](../host-directory/acquisition.md).
- **Properties** — options for Data Mover selection and virtual FTP home directory. See
  [Host Options](host-options.md) and [Acquisition Options](../use-cases/acquisition-options.md).

### When to use

Use an Acquisition host whenever OpenECPDS needs to pull files from a remote site
rather than receive a push. See also [Acquisition](../use-cases/acquisition.md).

---

## Proxy

A **Proxy** host associates a **Continental Data Mover** with a Destination for
pre-replication. Before the scheduled dissemination time, OpenECPDS proactively replicates
data from an internal Data Mover to the Continental Data Mover. When the schedule arrives,
the Continental Data Mover delivers directly to the target, reducing latency for
geographically distributed users. If the Continental Data Mover is unavailable, the
system falls back to a standard internal Data Mover.

### Relationship with Destinations

Proxy hosts use the same **Association** table as Dissemination and Acquisition hosts
(many-to-many with priority). A single Proxy host can be shared across multiple
Destinations.

### Key configuration

- **Transfer Method** — the protocol used by the Continental Data Mover to deliver files
  to the target.
- **Directory** — base path on the Continental Data Mover. See
  [Replication, Source, Backup & Proxy Directory](../host-directory/replication.md).
- **Properties** — `proxy.*` options control the HTTP URL, retry modulo, timeout, and
  filter reuse. See [Host Options](host-options.md).

### When to use

Use a Proxy host when you have a Continental Data Mover deployed near your users' region
and want to pre-stage data there before dissemination. See
[Continental Data Movers](../architecture/continental-data-movers.md) for a full
architectural description.

---

## Source

A **Source** host is the remote system from which OpenECPDS retrieves the content of a file
whose metadata was registered first (see
[Fetch Mode](../architecture/data-transfer-lifecycle.md#fetch-mode)). The Data Retrieval
Scheduler connects to the Source host and downloads the file into the Data Store. The same
host is used to re-fetch a file when its content has to be obtained again.

### Relationship with Destinations

A Source host is referenced directly in the **Destination** record through the Destination's
**Host For Sources** field (Destination edit page) — not through the Association table. A
given Source host can be referenced by several Destinations, but each Destination holds only
one Source host reference at a time. Files registered by an Acquisition host are retrieved
from that Acquisition host instead.

### Key configuration

- **Transfer Method** — protocol used to retrieve the file from the source system.
- **Login / Password / Key** — credentials for the source system.
- **Directory** — base path on the source system. See
  [Replication, Source, Backup & Proxy Directory](../host-directory/replication.md).
- **Properties** — `ecpds.moverListForSource` selects the Data Movers that download the
  files. See [Host Options](host-options.md).

### When to use

Use a Source host when a Destination receives files in fetch mode: the producer registers
the file (name, size, metadata) and OpenECPDS downloads the content later from an upstream
server.

---

## Backup

A **Backup** host is a storage system, outside the Data Movers, that holds an extra copy of
data files. It is configured per **Transfer Group**.

### Relationship with Destinations

Backup hosts are **not** linked to Destinations through the Association table. The
relationship has two parts:

1. The Transfer Group names the Backup host in its **Host For Backup** field and has
   **Enable backup for this Transfer Group** switched on.
2. Each Destination whose files should be copied has its **Backup** checkbox switched on
   (Destination edit page; "request storage on the backup system if available for the
   Transfer Group").

When both are on, the Master's backup scheduler copies the files of that Destination to the
Backup host. The copy can later be used as a source when the file content is needed again.
The option `ecpds.moverListForBackup` selects the Data Movers that perform the copy.

### Key configuration

- **Transfer Method** — protocol used to connect to the backup storage system.
- **Login / Password / Key** — credentials for the backup system.
- **Directory** — base path on the backup system. See
  [Replication, Source, Backup & Proxy Directory](../host-directory/replication.md).
- **Properties** — `ecpds.moverListForBackup`. See [Host Options](host-options.md).

### When to use

Use a Backup host when you want an independent copy of the files of a Transfer Group, held
on a separate storage system.

---

## Replication

A **Replication** host defines how files are copied **to one Data Mover**. It operates at
the infrastructure level and is managed by platform administrators.

### Relationship with Destinations

Replication hosts are **not linked to any Destination**. Each Data Mover (Monitor → Data Storage >
Data Movers > Edit) has a **Host For Replication** field. It selects the Replication host
that another Data Mover uses to copy a file into this Data Mover's file repository.
Copies between the Data Movers of a Transfer Group are made when the Transfer Group
has **Replicate data across Data Movers in this group** switched on.

### Key configuration

- **Transfer Method** — the protocol module used to reach the target Data Mover's
  file repository (for example FTP, as in the standalone container's sample Replication host).
- **Directory** — base path on the target Data Mover. See
  [Replication, Source, Backup & Proxy Directory](../host-directory/replication.md).

### When to use

Replication hosts are created and managed by platform administrators when setting up
multi-mover environments. They are not typically created or edited by end users.

---

## Choosing the right host type

| Scenario | Recommended type |
|----------|-----------------|
| Deliver files to an external FTP/SFTP/WebDAV/S3/Azure/GCS site | **Dissemination** |
| Pull files from a remote server into the Data Store | **Acquisition** |
| Speed up delivery to geographically distant users | **Proxy** (with a Continental Data Mover) |
| Download the content of files registered in fetch mode from an upstream server | **Source** |
| Keep a backup copy of a Transfer Group's files on separate storage | **Backup** |
| Replicate data between internal Data Movers | **Replication** |

---

## Related

- [OpenECPDS Entities](entities.md) — foundational concepts (Destinations, data files, data transfers)
- [Failover Mechanism](../architecture/failover.md) — how Dissemination host failover works
- [Continental Data Movers](../architecture/continental-data-movers.md) — Proxy host architecture
- [Host Directory Field](../host-directory/index.md) — how the Directory field is interpreted per type
- [Host Options](host-options.md) — Properties field reference
- [Transfer Modules](../transfer-modules/index.md) — available protocol implementations
- [Acquisition](../use-cases/acquisition.md) — acquisition use-case walkthrough
- [Dissemination](../use-cases/dissemination.md) — dissemination use-case walkthrough
