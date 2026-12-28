# Documentation guide

The guides and references describe the current OpenECPDS release, with all
components running that release.

Use this guide to find the right part of the OpenECPDS documentation. Start with
a common task below, or browse the section summaries to see what each area covers.

| I want to… | Start here |
|---|---|
| Try the full stack without building it | [Run the standalone container](getting-started/standalone.md) |
| Bring data in, send data out, or let partners exchange files | [Acquisition](use-cases/acquisition.md), [Dissemination](use-cases/dissemination.md), or the [Data Portal](use-cases/data-portal.md) |
| Find out why a transfer failed or took too long | [Data transfers](monitor-ui/data-transfers.md) (status, history and delivery trace of one transfer), [Transfer history](monitor-ui/transfer-history.md), then [transfer network statistics](monitoring/transfer-statistics.md) |
| Look inside a file without downloading it | [Inspecting files in the Data Portal](use-cases/data-portal.md#inspecting-files) or the [File Inspector in the Monitor](monitor-ui/data-files.md#file-inspector) |
| Ask an AI client which destinations need attention, or why a transfer is late | [Operate with an AI client](mcp.md), [daily operations](use-cases/ai-operations.md) and the [personal access tokens](mcp.md#personal-access-tokens) |
| Let users pair the OpenECPDS mobile application with their account | [Pairing a mobile application](mcp.md#pairing-a-mobile-application) |
| Look up the meaning of a word used in the documentation | [Glossary](glossary.md) |
| Notify consumers, replay events, or replicate a destination | [MQTT dissemination](notifications/mqtt-dissemination.md), [notification history and replay](notifications/history.md), or [one-way replication with Aviso](notifications/aviso-acquisition.md) |

## Learn and deploy

- **[Home](index.md) and [Why OpenECPDS](why-openecpds.md):** Understand what the platform does, who it's for, and how it compares with managed file transfer platforms.
- **[Getting Started](getting-started/requirements.md):** Check system requirements, try the standalone image, or follow [installation](getting-started/installation.md) and [first run](getting-started/first-run.md). For development, see [IDE setup](getting-started/ide-setup.md). For a secured standalone evaluation, see [standalone security](getting-started/standalone-security.md) and [SFTP host keys](getting-started/sftp-host-keys.md).
- **[Architecture](architecture/overview.md):** See how the Master, Monitor, Data Movers, and database work together. Use the architecture guides to understand the [components](architecture/components.md), [Data Mover allocation](architecture/datamover-allocation.md), [Continental Data Movers](architecture/continental-data-movers.md), the [database](architecture/database.md), [dependencies](architecture/dependencies.md), the [transfer lifecycle](architecture/data-transfer-lifecycle.md), [failover](architecture/failover.md), [data ownership and catalogue](architecture/data-ownership-and-catalogue.md) and [centralised vs. federated deployments](architecture/federation-vs-centralization.md).
- **[Deployment](deployment/kubernetes.md):** Find deployment guidance for [Kubernetes](deployment/kubernetes.md) or [physical infrastructure](deployment/infrastructure.md), as well as [container registry and release instructions](deployment/release.md). For secrets, see [standalone Vault modes](deployment/standalone-vault.md) and [standalone OpenBao](deployment/standalone-openbao.md).
- **[Concepts](concepts/entities.md):** Learn what Hosts, Destinations, and other entities represent. Look here for [protocols](concepts/protocols.md), [object storage](concepts/object-storage.md), and how [Destination](concepts/destination-options.md) and [Host](concepts/host-options.md) options shape transfers. The [host types](concepts/host-types.md), the [plugin infrastructure](concepts/plugin-infrastructure.md) and the list of [additional features](concepts/additional-features.md) are also here.
- **[Global Reach](global-reach.md):** See where the platform is used and the scale of its delivery network.

## Configure data exchange

- **Use Cases:** Follow [acquisition](use-cases/acquisition.md) to pull files from providers, [dissemination](use-cases/dissemination.md) to push products to destinations, or the [Data Portal](use-cases/data-portal.md) to let remote users upload and download. The user guides distinguish [data users](use-cases/data-users.md) from [web users](use-cases/web-users.md). Options are in [acquisition options](use-cases/acquisition-options.md) and [Data User options](use-cases/data-portal-user-options.md); the [ECPDS CLI](use-cases/ecpds-cli.md) page covers command-line submission in a use-case context.
- **[Transfer Modules](transfer-modules/index.md):** Choose a protocol or storage backend and look up its options. Start with [ECtrans common options](transfer-modules/ectrans.md) for settings shared across modules.
- **[Host Directory](host-directory/index.md):** Find out what the Directory field means for a given Host type and where to use acquisition, dissemination, or replication scripts.
- **[Notifications](notifications/mqtt-overview.md):** Follow the MQTT guides for [real-time dissemination](notifications/mqtt-dissemination.md), [event-driven acquisition](notifications/mqtt-acquisition.md), or optional [WMO WIS2 integration](notifications/wmo-wis2.md). See [implementation details](notifications/implementation.md) for MQTT configuration and access control. Use [notification history](notifications/history.md) for persisted events and Aviso watch and replay, or the [Aviso replication guide](notifications/aviso-acquisition.md) to configure additive, one-way destination replication.

## Operate and troubleshoot

- **[Monitor UI](monitor-ui/overview.md):** Find the screens for [destinations](monitor-ui/destinations.md), [transfer hosts](monitor-ui/hosts.md), [data transfers](monitor-ui/data-transfers.md), [transfer history](monitor-ui/transfer-history.md), [data files](monitor-ui/data-files.md), [users](monitor-ui/users.md), [monitoring pages such as Live Earth and System Topology](monitor-ui/monitoring.md), [transfer methods and modules](monitor-ui/transfer-methods-modules.md) and [administration](monitor-ui/admin.md). Start here for day-to-day work in the web interface.
- **Administration:** Configure services using the `ecmwf.properties` references for the [Master](configuration/master.md), [Monitor](configuration/monitor.md), and [Data Mover](configuration/mover.md). Use the administration guides for [TLS certificates](administration/certificates.md), [login configuration](administration/openid-connect.md), and [storage lifecycle policies](administration/storage-lifecycle-policies.md). Other administration guides cover [system messages](administration/system-messages.md), [destination metadata](administration/destination-metadata.md), [product descriptions](administration/product-descriptions.md), [product status messages](administration/product-status-messages.md), the [Critical Password](administration/critical-password.md), [purging data](administration/purge.md), [local passwords](administration/local-passwords.md), [TOTP](administration/totp.md), [login page content](administration/login-page-content.md), [Mover control channel security](administration/mover-control-channel-security.md) and the [ECaccess user directory](administration/ecaccess-identity.md). Per-user settings are in [Web User options](concepts/web-user-options.md).
- **Monitoring:** Diagnose transfer performance with [network statistics](monitoring/transfer-statistics.md), monitor services with [JMX, Hawtio, and Prometheus](monitoring/jmx-export.md), [profile the Master](monitoring/profiling.md), show [physical system locations](monitoring/physical-locations.md) on the maps, or set up [delay notifications](monitoring/delay-notification.md). This is separate from the Monitor UI's guide to screens and controls.
- **[Event Logging](event-logging/overview.md):** Look up structured event categories and the meaning of individual fields, including upload history, errors, and notification outcomes.

## Integrate and find reference material

- **[ECPDS CLI](getting-started/ecpds-cli.md):** Install the command-line client and submit files from scripts or a terminal.
- **[REST API](rest-api.md) and [Java API Reference](api-reference.md):** Use the REST reference for HTTP integrations that manage users, destinations and data files, and the Javadocs for Java classes and methods. To list, search, download or upload files as a Data User, see the [Data Portal REST routes](use-cases/data-portal-rest-api.md).
- **[Operate with an AI client (MCP)](mcp.md):** Let an AI command-line client or a script read destination status, transfers and the documentation with a personal [access token](mcp.md#personal-access-tokens). Each Web User creates tokens on the **Access tokens (AI & API)** page of the Monitor; an administrator can limit them per user with the [Web User options](concepts/web-user-options.md#access-tokens-ai-cli-and-rest-api).
- **[Model and chat assistant](assistant.md):** Set up the optional chat widget in the Monitor that answers questions about destinations and transfers.
- **[Support](support.md) and [Contributing](contributing.md):** Find support resources and guidance for working on the project.
- **[Changelog](changelog.md) and [Glossary](glossary.md):** See what changed in a release or look up a term used in the documentation.
