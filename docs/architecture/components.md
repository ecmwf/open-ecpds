# Components

OpenECPDS is composed of several cooperating services. This page describes the role of
each. For how they fit together, see the [Architecture Overview](overview.md).

## Master Server

The **Master Server** is the central coordinator of OpenECPDS. It:

- Authenticates clients (for example, the [`ecpds` command-line tool](../use-cases/ecpds-cli.md)).
- Registers metadata and allocates a **Data File ID** for each file.
- Assigns a **Data Mover** to receive or serve content, balancing load across available
  movers and source hosts.
- Runs the schedulers that drive processing (see the table below).
- Records the requests and tracks their [lifecycle](data-transfer-lifecycle.md).
- Provides the virtual FTP server that gives access to the files of a host (see the `master.homeDir`
  option in [Host Options](../concepts/host-options.md)).

### Master schedulers

Each scheduler runs inside the Master. Its interval and thread limits are set in the
`[Scheduler]` section of the Master configuration (see [Master configuration](../configuration/master.md)).

| Scheduler | What it does |
|-----------|--------------|
| **Data Transfer Scheduler** | One scheduler per Destination. Sends the queued transfers to the Dissemination Hosts, applying priorities, parallel transmissions, retries and [failover](failover.md). |
| **Data Retrieval Scheduler** | Retrieves the content of files registered in [Fetch Mode](data-transfer-lifecycle.md#fetch-mode) and of acquired files into the Data Store. |
| **Acquisition Scheduler** | Connects to the Acquisition Hosts, lists the remote directories and registers the files to retrieve. |
| **Filter Scheduler** | Compresses files for Transfer Groups where filtering is enabled. |
| **Replicate Scheduler** | Copies files between the Data Movers of a Transfer Group. |
| **Backup Scheduler** | Copies files to the [Backup host](../concepts/host-types.md#backup) of a Transfer Group. |
| **Proxy Scheduler** | Pre-replicates files to [Continental Data Movers](continental-data-movers.md) through Proxy Hosts. |
| **Event Scheduler** | Runs the event script and publishes the MQTT notifications of completed transfers. |
| **Host Check Scheduler** | Periodically tests that the Hosts can be reached. |
| **Purge Scheduler** | Removes expired files from the Data Movers. |

The Monitor and regular Movers communicate with the Master through internal RMI
interfaces. The Monitor exposes the authenticated HTTPS REST API for external
clients, while HTTP-tunneled Movers use the configured REST control channel.
The `ecpds` command-line client uses its separate socket protocol; see the
[CLI connection guidance](../getting-started/ecpds-cli.md).

## Mover Server (Data Mover)

The **Mover Server**, or **Data Mover**, is responsible for moving bytes. It:

- Connects to remote systems using the [transfer module](../transfer-modules/index.md)
  that matches the protocol defined in the host configuration.
- Receives file content (push), retrieves it (acquisition/fetch), or streams it for
  dissemination.
- Stores content in the Data Store and replicates it across file systems and locations.

In the Data Portal workflows, two roles are distinguished:

- The **User Data Mover** is the server where the customer connects (FTP/FTPS, SFTP, SCP,
  HTTPS, WebDAV or S3) to upload or download a file. In a multi-mover setup it is selected by a
  Load Balancer.
- The **Target Data Mover** is the server where the file is stored. It is allocated by
  the Master Server, considering available storage and system load.

The User Data Mover and Target Data Mover may not be the same. See the
[Data Portal use case](../use-cases/data-portal.md).

A [Continental Data Mover](continental-data-movers.md) is essentially a standard Data
Mover with limited functionalities and an alternative communication module designed to
receive instructions from the Master Server.

## Monitor Server

The **Monitor Server** provides the web-based monitoring and management interface
(available on port 3443 in the default setup). Through it, authorised users can:

- View the status of destinations and review the progress of data transmission.
- Manage destinations — request data transfers, change priorities, and start or stop
  transmissions.
- Inspect hosts, transfer methods, and data transfers.
- Create personal [access tokens](../mcp.md#personal-access-tokens) (page **Access tokens (AI & API)**) that let
  an AI command-line client or a script read operational data through the
  [read-only MCP service](../mcp.md), which runs inside the Monitor. The same Monitor also offers
  an operational REST API and, when an administrator switches it on, the
  [pairing of the OpenECPDS mobile application](../mcp.md#pairing-a-mobile-application) with a user account.

### Operations API

The Monitor offers one **read-only operations API** to everything that is not a person at the web interface. It has
two doors that lead to the same place:

| Client | How it connects | Where it is described |
|---|---|---|
| The [OpenECPDS iPhone application](../mobile-app.md) | REST routes under `/api/operations/v1/` | [OpenAPI file](../operations-api.openapi.json) |
| Your own scripts | The same REST routes | [OpenAPI file](../operations-api.openapi.json) |
| AI clients (for example Claude Code) | MCP tools | [MCP and the Operations API](../mcp.md) |

Both doors ask the same operations service, which builds each answer from the data of the Master and applies the
permissions of the user. A route and the MCP tool that matches it therefore return the same result, and
[each field is described once](../responses/index.md). Nothing in the API changes the system, and a personal access
token never gives more than its owner may already read in the Monitor.

## Data Portal

The **Data Portal** is a passive service that provides interactive, incoming access to
the Dissemination and Acquisition services. Remote sites connect to it using `ftp`,
`sftp`, `scp`, `s3`, `webdav`, and `wget`/`curl` to push or pull data. Incoming connections
support FTP/FTPS, SFTP, SCP, HTTPS, WebDAV, and S3. See the
[Data Portal use case](../use-cases/data-portal.md).

## Database

The database persists the system's metadata: [destinations and aliases](../concepts/entities.md#destinations-and-aliases),
[hosts](../concepts/entities.md#dissemination-and-acquisition-hosts),
[data files and data transfers](../concepts/entities.md#data-files-and-data-transfers),
schedules, and history. In the default development setup it runs as a MariaDB container
(running `make mariadb` in `run/bin/ecpds` opens a session).

In ECMWF's production infrastructure, databases use three-node MariaDB Galera
clusters distributed across two data halls and a separate third zone (the DHS zone). See
[ECPDS infrastructure at ECMWF](overview.md#ecpds-infrastructure-at-ecmwf) for the
physical deployment, cross-hall Data Mover replication, and the distinction between
performance provisioning and high availability.

## Related

- [Architecture Overview](overview.md)
- [Failover Mechanism](failover.md)
- [Continental Data Movers](continental-data-movers.md)
- [OpenECPDS Entities](../concepts/entities.md)
