# Glossary

Key terms used in the OpenECPDS documentation and Monitor UI, grouped by topic.
For help finding a guide rather than a definition, see the [Documentation Guide](documentation-guide.md).

## Data, users and workflows

| Term | Definition |
|------|------------|
| **Alias** | A directional link that also queues transfers from one Destination at another. Conditions can limit which transfers are routed. See [Aliases](concepts/entities.md#aliases). |
| **Data Acquisition** | The service that automatically discovers and retrieves files from providers. See [Acquisition](use-cases/acquisition.md). |
| **Data Dissemination** | The service that automatically delivers data products to remote sites. See [Dissemination](use-cases/dissemination.md). |
| **Data File** | The record of a product, including its size and provider metadata. Several Data Transfers can reference the same Data File. See [Entities](concepts/entities.md#data-files-and-data-transfers). |
| **Data File ID** | The unique identifier assigned by the Master to a registered file. See [ECPDS command-line tool](use-cases/ecpds-cli.md). |
| **Data Portal REST routes** | The HTTP routes under `/data/` that a Data User calls to list, search, download and upload files. They are separate from the management REST API. See [Data Portal REST Routes](use-cases/data-portal-rest-api.md). |
| **Data Portal** | The service through which remote users initiate uploads or downloads, using protocols such as FTP/FTPS, SFTP, HTTPS, WebDAV, or S3. See [Data Portal](use-cases/data-portal.md). |
| **Data Store** | The OpenECPDS repository. It manages file metadata and can store file contents itself or retrieve them from a source when needed. See [Architecture Overview](architecture/overview.md). |
| **Data Transfer** | A transfer request linked to a unique data file, with schedule, priority, status, rate, errors, and history. See [Entities](concepts/entities.md#data-files-and-data-transfers). |
| **Data User (Incoming User)** | An account used to upload or download files through the Data Portal. See [Data Users](use-cases/data-users.md). |
| **Data Portal bucket** | A Destination used by the Data Portal as a storage area: a Data User uploads files into it and downloads files from it, and no Dissemination Host is needed. See [Data Portal](use-cases/data-portal.md). |
| **Portal Service mode** | The setting of a Data User that decides how visitors sign in: **Standard Login** (login and password), **Open Access** (no login) or **Self-Service** (visitors register with an email address and receive personal credentials). See [Portal Service modes](use-cases/data-users.md#portal-service-modes). |
| **Product** | A named flow of Data Files whose arrival the Monitor follows against a schedule. Administrators can describe it in **Product Descriptions**. See [Product Descriptions](administration/product-descriptions.md). |
| **Map viewer** | The part of the File Inspector that draws the area covered by a geospatial or gridded file on a map. See [Map viewer](use-cases/data-portal.md#map-viewer). |
| **Retrieval by chunks** | Retrieval of one large file in several pieces at the same time, each piece over its own connection, then reassembled in order. See [Retrieval by Chunks](use-cases/acquisition-options.md#retrieval-by-chunks). |
| **Destination Metadata** | Free-form information that an administrator attaches to a Destination, such as owners, contacts and escalation steps. See [Destination Metadata](administration/destination-metadata.md). |
| **File Inspector** | A viewer, in the Monitor and the Data Portal, that shows the content and structure of a supported file format without a separate download. See [File Inspector](monitor-ui/data-files.md#file-inspector). |
| **Destination** | A logical queue and configuration for acquisition, dissemination, or Portal access. It can serve as a Portal bucket without a dissemination Host. See [Destinations](concepts/entities.md#destinations-and-aliases). |
| **ECtrans** | The transfer framework used for outgoing connections to remote systems. See [ECtrans common options](transfer-modules/ectrans.md). |
| **Fetch Mode** | Submission mode in which metadata is registered first and content is retrieved asynchronously. See [Transfer Lifecycle](architecture/data-transfer-lifecycle.md#fetch-mode). |
| **Host** | A configured endpoint and its connection, transfer, or file-selection rules. A Host is a configuration record, not necessarily a physical server. See [Host Types](concepts/host-types.md). |
| **Host Directory** | A Host field whose meaning depends on its type: for example, a remote path or a script. See [Host Directory](host-directory/index.md). |
| **Acquisition Directory** | The Directory field of an acquisition Host: the remote path to scan, one entry per line, with optional per-line options. See [Acquisition Directory](host-directory/acquisition.md). |
| **Dissemination Directory** | The Directory field of a dissemination Host: a target-path template applied to every transfer, with variables replaced when the transfer runs. See [Dissemination Directory](host-directory/dissemination.md). |
| **Proxy Directory** | The Directory field of a Replication, Source, Backup or Proxy Host: a fixed base path on the Data Mover or remote server. See [Replication, Source, Backup & Proxy Directory](host-directory/replication.md). |
| **Transfer Host** | The Host used for one delivery, as shown in the Monitor on the transfer page and in the Transfer History. A dash means that the transfer was not sent to a remote Host, for example a Data Portal download. See [Data Transfers](monitor-ui/data-transfers.md). |
| **Transfer History** | The list of status changes of the transfers of one Destination on one day, with time, status, Host, Data Mover and comment. See [Transfer History](monitor-ui/transfer-history.md). |
| **Delivery Trace** | A record that the Transfer Module keeps for a delivery attempt: protocol versions, negotiated algorithms, authentication methods tried, steps with their duration and how the attempt ended. It is controlled by the Host option `ectrans.trace` (`off`, `failures` by default, or `all`) and kept for 14 days. It is shown on the Data Transfer page and returned by the MCP and REST tool `ecpds_get_delivery_trace`. See [Data Transfers](monitor-ui/data-transfers.md#sections-of-the-page) and [ECtrans common options](transfer-modules/ectrans.md). |
| **Host Options, Destination Options, Data User Options, Web User Options** | Settings written as `key=value` lines in the **Properties** field of a Host, a Destination, a Data User or a Web User. See [Host Options](concepts/host-options.md), [Destination Options](concepts/destination-options.md), [Data User Options](use-cases/data-portal-user-options.md) and [Web User Options](concepts/web-user-options.md). |
| **Push Mode** | Submission mode in which metadata and file content are supplied directly. See [Transfer Lifecycle](architecture/data-transfer-lifecycle.md#push-mode). |
| **Standby** | A state in which a transfer is not picked up by the dissemination scheduler until activated. See [Transfer Lifecycle](architecture/data-transfer-lifecycle.md#data-portal). |
| **Metadata search** | A search for the Data Files of a Destination by their metadata (`stream`, `type`, `time`, `step` and any other `key=value` pair that the producer attached). It is available in the Data Portal, in the Monitor Destination page and as a REST route. See [Data Portal](use-cases/data-portal.md). |
| **Time base** | The reference date and time of a product, in UTC (for example the start of a forecast cycle). It is stored with the Data File and appears as `TimeBase` in event logs. Metadata search uses it for its From and To period. See [Data Portal REST Routes](use-cases/data-portal-rest-api.md). |
| **Transfer Method** | The configuration selected on a Host that identifies which Transfer Module to use. See [Transfer Methods](concepts/entities.md#transfer-methods). |
| **Transfer Module (ECtrans module)** | A pluggable implementation for an outgoing protocol or backend, such as FTP, SFTP, WebDAV, or S3. See [Transfer Modules](transfer-modules/index.md). |
| **ECauth** | The built-in Transfer Module that delivers files over an interactive SSH or Telnet session to a remote system running the `ecauth` service. See [ECauth](transfer-modules/ecauth.md). |
| **ECaccess** | An optional extension that looks up users in an external ECaccess directory and transfers files through an ECaccess gateway. It is not installed by default. See [ECaccess gateway transfers](transfer-modules/ecaccess.md). |
| **Managed Identity / Microsoft Entra ID** | Two of the four ways to authenticate to Azure Blob Storage, next to Shared Key and SAS token: an identity assigned to the machine, or a service principal registered in Microsoft Entra ID. See [Azure](transfer-modules/azure.md). |
| **Web User** | An account that uses the Monitor web interface; its permissions govern which data and actions it can access. See [Web Users](use-cases/web-users.md). |
| **Data Policy** | A named group of Destinations that an operator assigns to a Data User, instead of associating the Destinations one by one. See [Data Users](use-cases/data-users.md). |
| **Web Category** | A named group of Monitor permissions assigned to Web Users. See [Web Users](use-cases/web-users.md). |
| **Rotation Grant** | A separate permission, given to one Web User for one Destination, to rotate the SFTP password of that Destination's dedicated Host. See [Credential rotation](deployment/kubernetes.md#credential-rotation-enablement). |
| **Web Resource** | A URL path pattern of the Monitor, for example `/do/transfer/destination/MYDEST`. Web Resources are assigned to Web Categories and decide which Monitor pages a Web User can open. See [Web Users](use-cases/web-users.md#resources). |
| **Portal Subscriber** | A visitor who registered through a Data User in Self-Service mode. Administrators review subscribers on the **Portal Subscribers** page of the Data User. See [Portal Subscribers](use-cases/data-users.md#portal-subscribers). |
| **Transfer status** | The state of one Data Transfer, shown in the Monitor as a coloured button: Arriving, Preset, Fetching, StandBy, Queued, Transferring, Done, ReQueued, Stopped, Failed or Interrupted. See [Status tabs](monitor-ui/data-transfers.md#status-tabs). |
| **Destination status** | The state of the scheduler of one Destination: Initialized, Running, Sleeping, Idle, Waiting, Resending, Retrying, Restarting, Interrupted, NoHosts, Failed or Stopped. It is separate from the status of its transfers. See [Destination statuses](architecture/data-transfer-lifecycle.md#destination-statuses). |
| **StandBy** | The transfer status of a transfer that was submitted with the standby option. The Transfer Scheduler ignores it, so the file waits to be downloaded from the Data Portal. See [Status tabs](monitor-ui/data-transfers.md#status-tabs). |
| **Test on Server** | A button of the Host editor that runs the current Directory content on a Data Mover, in the environment of a real transfer, and shows the result before you save. See [Acquisition Directory](host-directory/acquisition.md#test-on-server). |
| **Acquisition Console** | The Monitor page of an Acquisition Host that shows the last acquisition run and whether the Host is running or idle. See [Transfer Hosts](monitor-ui/hosts.md). |
| **Network Info** | The Monitor page of a Host that runs an MTR report (traceroute and packet loss per hop) from a Data Mover to the Host. See [Transfer Hosts](monitor-ui/hosts.md#network-report). |
| **Memory Estimator** | A tool of the Host editor, for S3 and Azure Hosts, that estimates the peak memory that an upload needs with the current options. See [Transfer Hosts](monitor-ui/hosts.md). |

## Architecture, scheduling and storage

| Term | Definition |
|------|------------|
| **Acquisition Host** | A Host that discovers and retrieves files from a source system using configured selection rules. See [Acquisition Hosts](concepts/host-types.md#acquisition). |
| **Acquisition Scheduler** | The scheduler that triggers remote file discovery on Acquisition Hosts. See [Discovery](use-cases/acquisition.md#discovery). |
| **Continental Data Mover** | A Data Mover deployed near receiving sites to shorten the final delivery path. See [Continental Data Movers](architecture/continental-data-movers.md). |
| **Dissemination Host** | A Host that defines where and how a Destination sends files to a target system. See [Dissemination Hosts](concepts/host-types.md#dissemination). |
| **ETag (entity tag)** | A string that identifies one version of an object's content, used by S3 and HTTP clients to detect changes. See [Object Storage](concepts/object-storage.md). |
| **Host Failover** | Switching to another eligible Host when a connection fails. It is not whole-platform high availability. See [Failover](architecture/failover.md). |
| **Master Server** | The central coordinator: authentication, metadata, scheduling, Data Mover allocation. See [Components](architecture/components.md#master-server). |
| **Monitor Server** | The service that provides the web interface for monitoring and managing OpenECPDS. See [Components](architecture/components.md#monitor-server). |
| **Mover Server / Data Mover** | The service that transfers, stores, and streams file content. See [Components](architecture/components.md#mover-server-data-mover). |
| **Object Storage** | Storage that treats files as objects and uses metadata to present directory-like views. See [Object Storage](concepts/object-storage.md). |
| **Proxy Host** | A Host that associates a Continental Data Mover with a Destination for pre-replication and delivery. See [Proxy Hosts](concepts/host-types.md#proxy). |
| **Replication Host** | A Host that defines a location for additional copies of files. See [Replication Hosts](concepts/host-types.md#replication). |
| **Source Host** | A Host from which the Data Retrieval Scheduler downloads the content of a file whose metadata was registered first (fetch mode). See [Source Hosts](concepts/host-types.md#source). |
| **Backup Host** | A storage system outside the Data Movers that holds an extra copy of Data Files. It is set per Transfer Group. See [Backup Hosts](concepts/host-types.md#backup). |
| **Standalone image** | The single Docker image that holds the Master, the Data Mover, the Monitor, the database and the vault, ready for evaluation. See [Standalone Container](getting-started/standalone.md). |
| **Master** | Short name of the Master Server. |
| **Monitor** | Short name of the Monitor Server, and the web interface it serves. |
| **Retrieval Scheduler** | Scheduler that retrieves file content for registered transfers (fetch mode and acquisition). See [Lifecycle](architecture/data-transfer-lifecycle.md). |
| **RMDCN** | Regional Meteorological Data Communication Network, a dedicated network used for institutional data exchange. See [Continental Data Movers](architecture/continental-data-movers.md). |
| **Server Plugin** | A pluggable implementation of a service that accepts incoming connections, such as HTTP or SSH. See [Plugin Infrastructure](concepts/plugin-infrastructure.md#server-plugins-incoming). |
| **Storage Lifecycle Policy** | Rules for managing redundant stored copies while protecting originals and active work. See [Storage Lifecycle Policies](administration/storage-lifecycle-policies.md). |
| **Storage Volume** | A filesystem location a Data Mover uses to store content. See [Volume Allocation](architecture/datamover-allocation.md#volume-filesystem-allocation). |
| **Target Data Mover** | In Data Portal workflows, the Data Mover where the file is stored. See [Data Portal](use-cases/data-portal.md). |
| **Transfer Group** | A named group of Data Movers used during allocation. See [Transfer Group Resolution](architecture/datamover-allocation.md#transfer-group-resolution). |
| **Transfer Scheduler** | The per-Destination scheduler that controls priorities, parallel transmissions, and retries. See [Destinations](concepts/entities.md#destinations-and-aliases). |
| **User Data Mover** | In Data Portal workflows, the Data Mover the remote user connects to. See [Data Portal](use-cases/data-portal.md). |
| **ADC (Application Delivery Controller)** | The load balancer in front of the User Data Movers. It chooses the User Data Mover that accepts a client connection, before the Master allocates a Target Data Mover. See [Data Mover allocation](architecture/datamover-allocation.md). |
| **Galera** | The MariaDB clustering technology used for the production database, with several nodes (three in the ECMWF production infrastructure) that hold the same data. See [Database](architecture/database.md). |
| **FDB (Fields DataBase)** | The ECMWF object store for meteorological fields. The FDB transfer module can write GRIB fields to it. See [FDB](transfer-modules/fdb.md). |
| **ReQueued** | The status of a transfer that failed with an error that is not final and was queued again for a new attempt. See [Data transfer lifecycle](architecture/data-transfer-lifecycle.md). |

## Notifications and event-driven acquisition

| Term | Definition |
|------|------------|
| **Acquisition Checkpoint** | Saved progress on the receiving Master, used to resume one-way Aviso replication after a restart. See [Aviso Replication](notifications/aviso-acquisition.md). |
| **Aviso** | The interface through which authorised clients can watch or replay OpenECPDS file-availability events for an opted-in Destination. See [Aviso Client API](notifications/history.md#aviso-client-api). |
| **CloudEvents** | A standard format for event metadata and payloads, used for native file-availability events. See [Notification History](notifications/history.md). |
| **MQTT** | Lightweight publish/subscribe messaging used for OpenECPDS notifications and acquisition. See [MQTT Overview](notifications/mqtt-overview.md). |
| **MQTT Broker** | The server that receives MQTT messages from publishers and delivers them to matching subscribers. See [MQTT Overview](notifications/mqtt-overview.md). |
| **Notification History** | Bounded database storage for native file-availability events that can be replayed. It is separate from pending MQTT deliveries. See [Notification History and Replay](notifications/history.md). |
| **Notification Outbox** | Database-backed queue for pending native MQTT deliveries and retries. Delivery can produce duplicates. See [MQTT CloudEvents](notifications/history.md#mqtt-cloudevents). |
| **Notification Profile** | Rules that interpret incoming MQTT notifications for acquisition, such as the generic script profile or the WIS2 profile. See [Notification Profiles](concepts/plugin-infrastructure.md#notification-profiles). |
| **QoS (Quality of Service)** | MQTT delivery semantics. QoS 1 is at least once, so a client may receive a message more than once. See [MQTT CloudEvents](notifications/history.md#mqtt-cloudevents). |
| **Retain Flag** | Asks an MQTT broker to store the published message as the retained message for its topic and deliver it to new matching subscribers. It does not provide event history. See [Retained Messages](notifications/mqtt-overview.md#retained-messages-in-mqtt). |
| **Strict Capture** | A notification mode in which the transfer update and native event capture commit together before the Master acknowledges the update. See [Strict Capture](notifications/history.md#strict-capture). |
| **Topic / Topic Filter** | A topic names the address of a published MQTT message. Subscribers match topics using filters, which can include `+` and `#` wildcards. See [MQTT Overview](notifications/mqtt-overview.md). |
| **WIS2** | The WMO Information System 2.0, with which OpenECPDS integrates via MQTT. See [WMO WIS2](notifications/wmo-wis2.md). |

## Operations, security and integration

| Term | Definition |
|------|------------|
| **Delay Notification** | The Monitor workflow for preparing notifications about late or potentially late products. See [Delay Notification](monitoring/delay-notification.md). |
| **Live Earth** | The Monitor page that shows active and recently completed transfers as routes on a 2D or 3D globe. See [Live Earth](monitor-ui/monitoring.md#live-earth). |
| **System Topology** | The Monitor page that shows the Master, the Monitor and the Data Movers grouped by the machine they run on. See [System Topology](monitor-ui/monitoring.md#system-topology). |
| **System Messages** | Banners with a start and an end time that an administrator shows to all Monitor and Data Portal users, for example to announce maintenance. See [System Messages](administration/system-messages.md). |
| **Critical Password** | A second password of the administrators, separate from the login, that must be entered to confirm irreversible operations such as Purge All Data. See [Critical Password](administration/critical-password.md). |
| **ECPDS CLI** | The command-line client for submitting files to OpenECPDS. See [ECPDS CLI](getting-started/ecpds-cli.md). |
| **Event Categories (PRS, RET, UPH, INH, ERR, CPY, DEA, DUP, NTF)** | Identifiers for structured operational log records. `NTF`, for example, records MQTT notification outcomes. See [Event Categories](event-logging/overview.md#event-categories). |
| **MCP (Model Context Protocol)** | A protocol that lets a client call a service's tools. OpenECPDS offers a read-only MCP service that lets an AI client read destination status, queues, transfers, failure analysis, delivery traces, configuration changes, traffic, product arrivals, accounts, event logs and the OpenECPDS documentation, authenticated with personal access tokens. See [Operate with an AI client](mcp.md). |
| **Hawtio** | A web console for browsing and managing Java components exposed through JMX. See [JMX Monitoring](monitoring/jmx-export.md). |
| **JMX (Java Management Extensions)** | The Java interface used to expose service metrics and management operations. See [JMX Monitoring](monitoring/jmx-export.md). |
| **Management REST API** | The versioned JSON API under `/ecpds/v1/`, protected by Basic authentication, for managing users, destinations, metadata, monitoring data and Data Files. See [REST API](rest-api.md). |
| **Network Weather** | Optional diagnostics that combine transfer observations with network probes on approved paths. See [Network Weather](monitor-ui/admin.md#network-weather). |
| **OpenID Connect (OIDC)** | An optional way to sign in to the Monitor through an external identity provider. See [OpenID Connect Login](administration/openid-connect.md). |
| **OpenTelemetry (OTel)** | A standard way to collect and export logs, metrics, and traces. OTLP is the protocol used to send that telemetry. See [Event Logging](event-logging/overview.md). |
| **Operational Event Routing** | The Monitor page (**System Configuration**) that selects, for each event category, whether events go to the Splunk file, to OpenTelemetry, or to both. See [Per-category routing](event-logging/overview.md#per-category-routing). |
| **OpenTelemetry Journal** | An optional bounded database buffer that lets the service retry delivery of persisted operational events. It is not an audit trail or the Notification Outbox. See [Durable Database Journal](event-logging/overview.md#durable-database-journal). |
| **Personal access token** | A token a Monitor user generates to give an MCP client such as Claude Code read-only access to the destinations that user can access, and to the OpenECPDS documentation. See [Personal access tokens](mcp.md#personal-access-tokens). |
| **Access token** | Another name for a personal access token: a secret that a Web User creates on the **Access tokens (AI & API)** page of the Monitor. It lets an AI command-line client or a script call the read-only MCP service and the read-only REST adapter, with the permissions of its owner. An administrator can refuse or limit tokens per Web User. See [Personal access tokens](mcp.md#personal-access-tokens) and [Web User Options](concepts/web-user-options.md#access-tokens-ai-cli-and-rest-api). |
| **Pairing** | The steps that connect the OpenECPDS mobile application to a Web User account: the application shows a short code, the user types it on the Monitor page `/do/mobilepairing` and approves, and the application receives its own access token. It is off by default, except in the standalone image. See the [iPhone application](mobile-app.md) and [Pairing a mobile application](mcp.md#pairing-a-mobile-application). |
| **Paired device** | A phone whose application was paired. It holds an access token named `Mobile: <device name>`, listed on the **Access tokens (AI & API)** page, where the user can revoke it. |
| **Capabilities** | The answer to `GET /api/operations/v1/capabilities` (tool `ecpds_get_capabilities`): which kinds of information the token's owner can read now, when the token expires and which tools can be called. It grants nothing; every call is checked again. |
| **REST API for operations** | The read-only HTTP routes under `/api/operations/v1/` on the Monitor that return the same operational observations as the MCP tools, for scripts that do not speak MCP. They accept the same personal access token. See [Operate with an AI client](mcp.md#connect-a-client). |
| **RATE_LIMITED** | The error (HTTP `429` with a `Retry-After` header) returned when a Web User already has as many calls running as its limit allows. Wait and retry. See [Limits of a web user](mcp.md#limits-of-a-web-user). |
| **UNAVAILABLE** | The error (HTTP `503`) returned when the Master itself has no capacity left to answer a call. It is different from `RATE_LIMITED`, which depends on the limits of one Web User. See [Limits of a web user](mcp.md#limits-of-a-web-user). |
| **Prometheus** | A monitoring system that scrapes service metrics, including those exposed by the JMX exporter. See [JMX and Prometheus](monitoring/jmx-export.md). |
| **Model and chat assistant** | An optional, separate service shown as a widget in the Monitor. It answers a signed-in user's questions about destination status, recent transfer problems and how OpenECPDS works, using an approved language model and the read-only MCP service, linked to that user's web session. See [Assistant](assistant.md). |
| **REST API** | The versioned HTTP interface for programmatic access to OpenECPDS resources. OpenECPDS has two: the [management REST API](rest-api.md) and the [Data Portal REST routes](use-cases/data-portal-rest-api.md). |
| **TLS (Transport Layer Security)** | The protocol used to encrypt and authenticate supported connections, including HTTPS. See [TLS Certificates](administration/certificates.md). |
| **TOTP (Time-based One-Time Password)** | A short-lived code generated by an authenticator app. The configured authentication provider determines how it is used. See [TOTP Authentication](administration/totp.md). |
| **HMAC (hash-based message authentication code)** | A value computed from a message and a shared secret. It proves that the sender knows the secret without sending it. See [Mover control channel security](administration/mover-control-channel-security.md). |
| **Jolokia** | A Java agent that exposes JMX data over HTTP. Hawtio uses it to read the services. See [JMX Monitoring](monitoring/jmx-export.md). |
| **OpenBao** | The secret store (an open-source fork of HashiCorp Vault) that can hold the credentials of Hosts and other secrets instead of the database. See [Standalone with OpenBao](deployment/standalone-openbao.md). |
| **PKCE (Proof Key for Code Exchange)** | An extension of the OAuth 2.0 authorization-code flow that stops a stolen authorization code from being used. OpenECPDS requires the S256 method. See [OpenID Connect](administration/openid-connect.md). |
| **PKCS#12** | A file format (`.p12`, `.pfx`) that holds a private key and its certificate chain in one password-protected file. See [TLS Certificates](administration/certificates.md). |
| **CSR (Certificate Signing Request)** | A file that asks a certificate authority to issue a certificate for a key. See [TLS Certificates](administration/certificates.md). |
| **SAN (Subject Alternative Name)** | The list of host names and addresses a TLS certificate is valid for. A client rejects a certificate whose SAN list does not contain the name it connected to. See [TLS Certificates](administration/certificates.md). |
| **MQTTS** | MQTT over TLS. See [MQTT overview](notifications/mqtt-overview.md). |
| **RMI (Remote Method Invocation)** | The Java mechanism the Master, Monitor and Data Movers use to call each other. Its connections are protected with TLS. See [Architecture overview](architecture/overview.md). |
| **SPI (service provider interface)** | The Java interfaces that an extension implements to add behaviour, such as a login provider. See [Plugin infrastructure](concepts/plugin-infrastructure.md). |
| **Splunk** | A log-search platform that can receive OpenECPDS events. See [Event Logging](event-logging/overview.md). |
| **Fluent Bit** | A log forwarder that can receive OpenECPDS events over OTLP. See [Event Logging](event-logging/overview.md). |
| **Simplified Collector** | The readable form of an OpenTelemetry event used in the examples of the event-logging pages. It is not the raw OTLP payload. See [Event Logging](event-logging/overview.md). |
| **Sensitive Fields** | Values of the REST API that hold credentials, such as a Host password or a destination-metadata field of type `password`. They are left out of the answer unless the API client has the `showSensitiveInfo` service permission. See [REST API](rest-api.md#sensitive-fields). |
| **Purge All Data** | The administrator action that permanently deletes every transfer record, data file, transfer history entry and delivery trace on all destinations and Data Movers. See [Purge All Data](administration/purge.md). |
| **Product Status Messages** | The two Outlook email texts offered on a product's monitoring page (Products Delay and Products Resumed), which administrators can customise under System Configuration, Product Messages. See [Product Status Messages](administration/product-status-messages.md). |

## Related

- [OpenECPDS Entities](concepts/entities.md)
- [Architecture Overview](architecture/overview.md)
- [Transfer Modules](transfer-modules/index.md)
