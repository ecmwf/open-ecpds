# Monitor UI Overview

The OpenECPDS Monitor is a web-based management interface for operators and administrators.
It provides real-time visibility into destinations, hosts, data files, transfer history,
and system health, as well as management of users and configuration.

Three accounts are pre-configured in the standalone container with generated
passwords. Retrieve them using the [standalone access instructions](../getting-started/standalone.md#access).

| Account | Role |
|---|---|
| `admin` | Full administrator — all destinations, all management operations |
| `monitor` | Restricted user — limited destinations, read-only monitoring |
| `operator` | Operator — all destinations, operational views, no administration |

These accounts demonstrate the three typical access profiles. Access is controlled by
*categories* assigned to each web user (see **Access Control**), so any real deployment can
define its own variants.

| Profile | Account | Categories | What the user sees |
|---|---|---|---|
| **End user** | `monitor` | `mstate`, `monitoring`, `transfers`, `hourly_aq operations` | Only the destination(s) granted to the user (here `hourly_aq`), with their own transfers and status. No **Operations** section, no administration. |
| **Operator** | `operator` | `operator`, `administrator`, `monitoring`, `transfer info`, `transfers`, `operations` | **All destinations**, the **Operations** section (Monitoring Overview, Dissemination, Acquisition, Live Earth, System Topology, MQTT Activity, OpenTelemetry Journal, Delay Notification) and transfer information. OpenTelemetry Journal includes audited collection/delivery pause and resume controls. |
| **Administrator** | `admin` | all of the above plus `admin`, `datafile`, `transfer admin`, `mstate` | Everything, including managing destinations, hosts, users, categories, resources and the global configuration of the application. |

Destination access is granted by per-destination categories (for example `hourly_aq operations`)
or by the global `operations` category, which gives access to all destinations. The
**Operations** section requires both `monitoring` and `transfer info`.

The monitor is accessible at `https://<host>:8443`.

!!! note
    The screenshots show the standalone instance in **dark theme**.
    Unless noted otherwise, they use the `admin` account. Stopped destinations
    and standby uploads are intentional; they do not represent failed transfers.

## Navigation structure

The start page and navigation menu provide these main areas:

| Section | Purpose |
|---|---|
| **Operations** | Monitoring Overview, Dissemination, Acquisition, Live Earth, System Topology, MQTT Activity, Delay Notification and OpenTelemetry Journal |
| **Transmission** | [Data Transfers](data-transfers.md), [Destinations](destinations.md), [Transfer Hosts](hosts.md), [Transfer History](transfer-history.md), [Transfer Methods and Transfer Modules](transfer-methods-modules.md) |
| **Data Storage** | Data Files, Meta Data, Transfer Groups, Data Movers, Retrieval Rates, Download Activity, Data Rates, Portal Traffic and AI & API Traffic |
| **Access Control** | Web Users, Rotation Grants, Web Categories, Web Resources, Web Events Log, Data Users, Data Policies, Data Events Log, API Clients and API Events Log |
| **Administrative Tools** | Outstanding Transfers, Scheduler Traffic, Network Weather, Upload Files, Compress Files, User Feedback and Purge All Data |
| **System Configuration** | Metadata Fields, Storage Lifecycle Policies, TLS Certificates, Critical Password, Origin Location, Product Descriptions, Product Messages, Monitoring Status Colors, Operational Event Routing, System Messages and Login Page Content |
| **Assistant** | Chat assistant, shown only when it is enabled and you may open the **Operations** section (see [Assistant](../assistant.md)) |

Each section appears in the menu only if the signed-in user may open at least one of its pages.
The user menu in the page header offers **My access**, which shows your account, your profiles, the areas of the Monitor you may open and the destinations you can see, and **Access tokens (AI & API)**, which let external AI
tools and scripts read destinations (status, queues, transfers, hosts, traffic, changes) and the OpenECPDS documentation (see [MCP](../mcp.md)). The **Access tokens** entry appears only when personal tokens are configured. **Sign Out** ends your session.

The buttons at the right of the page header are:

| Button | Purpose |
|---|---|
| Moon/sun icon | Switches between the light and dark theme. |
| Book icon (first) | Opens this documentation (the copy embedded in the Monitor when available, otherwise the online one). |
| Speech-bubble icon | **Share feedback**. Shown only to signed-in users for whom feedback is enabled; an administrator can hide it for a Web User with the option [`monitor.shareFeedback`](../concepts/web-user-options.md). |
| Book icon (second) | Opens the **Interface Guide**, a side panel that explains the current page. Shown only when you are signed in. |
| Information icon | Opens the **About OpenECPDS** window. |

To connect the OpenECPDS mobile application to your account, open the pairing page
`/do/mobilepairing` of the Monitor and type the code shown by the application. The steps are in
[Pairing a mobile application](../mcp.md#pairing-a-mobile-application).

The Operations page is a useful starting point for investigating live status:

![Operations page with monitoring and activity views](img/operations.png)

For comparison, the restricted standalone `monitor` account sees only its
authorised destination, `hourly_aq`, in the destination list:

![Restricted user's destination list](img/destinations-monitor.png)

## Contextual help

Information buttons beside card titles expand explanatory panels with a neutral
background and a blue top border. This shared appearance is used across detail,
edit, administration and monitoring pages in both light and dark themes.
Field-level **?** tips explain individual settings, while **Guide** buttons open
longer references in side panels. Operational warnings, errors and status notices
retain their distinct alert colours.

Guide controls use a book icon and a topic-specific name, such as **Module Guide**,
**Limits & Failover Guide** or **Alias Routing Guide**, with an **Open [Topic] Guide**
tooltip and accessible label. On small screens, header buttons show only the book
icon while retaining their full accessible name; dense tables also use icon-only
controls. **Properties Reference** remains a separate option lookup rather than a
procedural guide.

## Session expiry

Across the Monitor UI, an asynchronous request that discovers an expired session
reloads the current page through the normal login flow, returning to that page
after authentication. This covers both Fetch and XMLHttpRequest (including jQuery
AJAX). Permission denials and genuine network/server errors do not trigger this
reload. Unsaved edits are not preserved.

## Slow database queries

Each list page asks the database for its rows, and a query may run for 10 seconds by default
(`defaultQueryTimeout` in the `[DataBase]` section of the Master configuration; see
[Master configuration](../configuration/master.md)). When the database stops a query because it
took longer, the page shows a message such as "The database took too long to answer, so the data could
not be loaded. Nothing is missing: please narrow the filters or the dates, or try again in a moment."
On the search pages of Data Transfers, Destinations and Transfer Hosts, and on the transfer queue of a destination, the message title is **Query stopped**
instead of **Error in your query**.

An empty list with this message does not mean that there is no data. To fix it:

1. Choose a shorter period, or a single status or destination.
2. Add a more precise search term (see [Data Transfers](data-transfers.md#search-and-filter)).
3. Try again after a minute, when the database is less busy.
4. If the message appears on every attempt, ask the administrator to check the load of the database.
