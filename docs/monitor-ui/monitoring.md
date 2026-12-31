# Monitoring

The Monitoring section provides a real-time overview of the OpenECPDS system.
Open it from **Operations** in the menu. The Operations page lists these views:

| Menu entry | What it shows |
|---|---|
| **Monitoring Overview** | Product and destination status together, with arrival and transfer information for each cycle (a forecast run, for example 00 or 12 UTC). Use it to identify delays. |
| **Dissemination** | Outgoing product deliveries to destinations, from queued transfers through completion or failure. Open a product or destination to see the transfers. |
| **Acquisition** | Incoming data retrieval and acquisition activity across products and destinations. Use it to find missing or delayed data. |
| **Live Earth** | Active and recently completed transfers on a global map (see [Live Earth](#live-earth)). |
| **System Topology** | The Master, Monitor and Data Movers grouped by host (see [System Topology](#system-topology)). |
| **MQTT Activity** | Notification publications and broker outcomes (see [MQTT Activity](#mqtt-activity)). |
| **Delay Notification** | Notices for delayed products (see [Delay Notification](../monitoring/delay-notification.md)). |
| **OpenTelemetry Journal** | Health of the telemetry queue (see [OpenTelemetry Journal](admin.md#opentelemetry-journal)). |

The **Operations** section is shown only to Web Users whose categories grant both the path `/do/monitoring` and
the path `/do/transfer/history/` (in the standalone installation, the categories `monitoring` and `transfer info`;
see [Monitor UI overview](overview.md)). Each entry also needs its own path: for example **Live Earth** needs
`/do/monitoring/globe`, **System Topology** `/do/monitoring/topology`, **MQTT Activity** `/do/monitoring/mqtt` and
**Delay Notification** `/do/monitoring/delaynotification`. The monitoring views show only the destinations that
your Web User may see. When monitoring is switched off on the server, the overview shows the message
"Monitoring is not enabled on this server".

## Monitoring Overview

Open **Operations → Monitoring Overview** (`/do/monitoring`). **Dissemination** and **Acquisition** in the menu open the same
page with a filter on the destination types (dissemination types, or acquisition types). The page is one grid:
each row is a destination, each product column is one product of one cycle (for example the 00 UTC run of a forecast).

![Operations page with monitoring and activity views](img/operations.png)

**Destination columns.** Each row starts with the destination, and the columns show:

| Column | Meaning |
|---|---|
| **Host** | The Host and network currently used for the destination. |
| **Dest** | The destination name, as a link to its [detail page](destinations.md#destination-detail). |
| **Outs** | The number of outstanding files (transfers in error or in retry); click it to open the [outstanding transfers](#outstanding-transfers). |
| **Q'd** | The number of queued files. |
| **Last Tr** | The time (UTC) of the last successful transfer, as a link to it. |
| **Last Er** | The time (UTC) of the last transfer error, as a link to it. |
| **OV** | The status sent to the external monitoring tool (OpsView): green for OK, yellow for warning, red for critical, grey for unknown, and a dimmed dot when it is disabled. |

**Product cells.** Each cell holds two letters: **a** (arrival of the file at OpenECPDS) and **t** (transfer to the destination).
Their colour tells how early or late they are compared with the schedule or the prediction: the **Legend** button lists every colour with its
meaning, for the arrival, the transfer, the product generation and the OV status (the lateness of a transfer is measured in multiples of
the predicted range). A grey letter means that there is no data yet. Click **a** to open the [Arrival Chart](#arrival-chart-and-transfer-chart) and **t** to open the
Transfer Chart of that destination, product and cycle. The product titles above the columns open the
[product summary](#product-summary); their colour shows the state of the product generation.

**Controls** in the toolbar:

| Control | What it does |
|---|---|
| **Show/Hide** (chips **Status**, **Type**, **Network**) | Choose which destinations are listed: click a chip to hide or show it, then **Apply**. **Show All** and **Hide All** change all chips. |
| **Products** | Click a product to show or discard it (green: shown, struck through: discarded), then **Apply**. **Show All** and **Discard All** change all products. |
| **Cols** | Maximum number of product columns per line: **Auto** (fits the screen), 5, 8, 10, 15, 20 or **All**. |
| **Sort by** | Orders the products: **Natural**, **Name**, **Time**, **Scheduled**, **Last update**, **Arrival** or **Status**. |
| **Single** / **Split** | **Single** puts all rows in one table; **Split** shows side-by-side tables. The choice is remembered in your browser. |
| Refresh buttons **30s**, **1m**, **5m**, **10m**, **Off** | Reload the grid automatically. |
| **All Cycles** and **All Cycles and Products** | Open the product summary for all cycles of a product, or for all products. |
| Links **Destinations** and **Transfer Hosts** | Open the destination list and the host list. |

All times are in UTC.

## Product summary

Open a product title of the overview (`/do/monitoring/summary/<product>/<time>`). The top of the page shows the **Product Time**,
the **Scheduled** time, the **Last Update** and the **Arrival** time (UTC) of the cycle, and its **Status**. The table then
lists the entries of the cycle with the columns **Prod** (product), **T** (time), **Step**, **Type**, **Notif.** (notification),
the arrival time, **Sched.** (scheduled time) and **Before**. The marks **Didn't Arrive Yet** and **Notification Missing** show what is
missing. **All cycles** and **All Cycles and Products** show the wider view. When no information exists the page says "No information
about this product and cycle yet."

### Email Notifications card

The product summary page has an **Email Notifications** card with two inner cards: **Delay Notification** on the left and
**Legacy Email Actions** on the right (stacked below it on narrow screens). The whole card is shown only when explicit contact
email addresses are known for the product and cycle being displayed.

- **Delay Notification** has two buttons. **Register Delay Notice** opens the
  [Delay Notification page](../monitoring/delay-notification.md) filtered to this product and, when a cycle is shown, to this cycle (saved model or
  generation-timing filters are not applied). **Register Resumed Notice** registers that the delay is resolved. The **Cycle** selector of that page
  can restore all cycles; row selection and bulk actions respect the visible cycle.
- **Legacy Email Actions** (the label shown in the Monitor) are two buttons that open your own mail program (for example Outlook) with a
  prepared message: **Products Delay** and **Products Resumed**. You review and send the message yourself. To send through the Master's
  mail service instead, use the Delay Notification page. The text of the prepared messages is set in
  [Product Messages](../administration/product-status-messages.md).
- **Copy BCC Emails** copies the contact addresses, combined across cycles on all-cycles pages and across products on the all-products summary.

The contacts are the destinations that were observed receiving the product and cycle during the last 35 days. For each one, the current
metadata address of the destination is used (not an old address). Inactive and deleted destinations are excluded, and active destinations are
included whether or not they are shown in monitoring. The list describes observed receivers, not configured subscriptions. The
[Client API](../rest-api.md#get-v1monitoringcontacts) exposes the same mapping, with an optional monitored-only filter.

## Arrival Chart and Transfer Chart

The **a** and **t** letters of the overview open one chart for a destination, a product and a cycle. Each file is one row. The letters on a row
mark: **S** scheduled, **E** earliest, **L** latest, **T** target, **P** predicted and **A** actual arrival (or actual transfer) time; the
**E → L window** is the period in which the file may arrive. Use **Chart** or **Table** to switch views, **CSV** to export the rows, and the
**+** and **-** buttons (or the scroll wheel) to zoom the time axis. Drag to pan; click a row to open the data file or the transfer. The product
times of the cycle are listed under **Times** in the navigation panel.

## Transfer Timeline

Open it with the **Timeline** button of a destination, or from the navigation panel entry **Transfer Timeline**
(`/do/monitoring/timeline/<destination>`). It shows every transfer of the destination for one day. In **Chart** view each transfer is one
horizontal bar on a shared time axis, coloured by status (**Done**, **Executing**, **Stopped**, **Retrying** or **Other**); click a bar to open
the transfer. **Table** view lists **#**, **ID**, **Label**, **Target**, **Status**, **Tries**, **Start**, **End**, **Duration**, **Size**, **Host**
and **Priority**, and **CSV** exports the rows. See [Transfer Timeline search](destinations.md#transfer-timeline-search).

## Outstanding transfers

Open **Outstanding** in the destination header or navigation panel, or click a number in the **Outs** column of the overview
(`/do/monitoring/unsuccessful/<destination>`). The page lists the transfers of the destination that are in an error or retry state and may need
attention: **Failed**, **Stopped** (by the system, not by a user), **Queued** (waiting for a retry after a failed attempt) and **ReQueued** (by the scheduler).
Deleted transfers and transfers stopped or requeued by a user are excluded. The columns are **Host**, **Target**, **Status**, **%**, **B/s**,
**Priority** and **Comment**. The buttons **Requeue all** (path `/do/admin/requeue`) and **Delete all** (path `/do/admin/delete`) act on all listed transfers after a
confirmation (**Confirm Requeue**, **Confirm Delete**) and are shown only to users whose categories grant these paths. The same list for all destinations is
**Administrative Tools → Outstanding Transfers** (see [Administration](admin.md)).

## Chart and table filters

**Arrival Chart**, **Transfer Chart** and **Transfer Rates** results have a search box, marked with
a magnifying glass, that filters both Chart and Table views as you type. Switching
views keeps the search. Use **i** for examples and **×** to clear it; a matching
count remains visible in both views.

Searches match literal text, ignoring case. They do not support wildcards,
regular expressions or comma-separated lists.

| Page | Searchable fields / example |
|---|---|
| Arrival Chart | Original filename or arrival status label, e.g. `.grib` or `done` |
| Transfer Chart | Original filename or displayed status, e.g. `done` |
| Transfer Rates results | Group/filesystem, mover when available, transfer count or formatted volume/duration/rate (not dates) |

Arrival/Transfer CSV exports use the matching rows. Changing their search resets
chart zoom. When no rows match, an explanation is shown; clear the search to
restore the chart.

**Destination Traffic**, **Global Data Rates**, **Portal Traffic** and **Transfer Rates**
have a **Custom range** button beside the **Period** presets at the top.
It opens two calendars (stacked on narrow screens). Choose the start and end dates,
then **Apply**; both endpoints are included. Click the same day twice for a single day.
Use the month selector or arrows to navigate; dates outside the loaded data's
selected Period are disabled. The button displays the applied dates.
**Reset** removes the custom range; changing Period also resets it.
Closing the popup without applying leaves the previous range unchanged.

The range filters Chart, Table and summary cards together, and survives switching views,
sorting and pagination. The three date-only traffic pages use date filters, without a text search.
On Transfer Rates the separate text search intersects the date range. Charts aggregate only matching rows:
searching for one group or mover does not include other groups or movers on the
same day. Table sorting and pagination remain available; charts retain date order.

## Live Earth

Live Earth places transfer endpoints on a globe and draws directional routes
between them and the OpenECPDS origin. The KPI panel combines current transfer
activity, 24-hour volume, Data Portal activity and storage usage.

The 24-hour volume, the Data Portal activity and the storage are always known to the Master. The transfers in progress and
their rates are different: the Data Movers report them only while at least one Live Earth page is open, and stop about 15
seconds after the last page closes. Other readers of these figures, such as the
[MCP tool `ecpds_get_live_kpis`](../mcp.md#tools), therefore see no transfers in progress when no page is open. To report
them all the time, set `liveTransferMonitoringForceEnabled=yes` in the `[Server]` section of the Master's `ecmwf.properties`
and restart the Master (see [Master configuration](../configuration/master.md)). Every Data Mover then sends the state of
its transfers to the Master every 2 seconds, so the cost grows with the number of transfers running at the same time:
measure it on your system before using it in production. Several people watching the page at once add almost nothing, because the
Monitor asks the Master once every 3 seconds and shares the answer.

![Live Earth with acquisition and dissemination routes in dark theme](img/live-earth.png)

Use the **Transfer Host type** filter to focus on acquisition, dissemination
or another Host type. **Per host / Per country** changes the grouping; select
a marker to inspect its transfers and protocols.

![Live Earth flat-map view with transfer routes](img/live-earth-map.png)

The map button switches between the 3D Earth and the flat map without leaving
the page. This silent recording shows the two views while transfer rates update:

<video controls preload="metadata" width="100%" aria-label="Live Earth transfer routes and flat-map view">
  <source src="../img/live-earth.webm" type="video/webm">
  Your browser cannot play this video; use the screenshots and instructions above.
</video>

Cloud hosts have provider-coloured outlines: AWS orange, GCS green and Azure (AZ)
blue. Clusters containing multiple providers use equal ring segments for each
provider present, not proportions of hosts or traffic. The centre colour still
indicates transfer status. Hover lists the providers; clicking opens a host
selector with provider labels and the selected host's details.
In **Per country** view, each country marker also shows the host count and
provider ring, including multiple providers. Its tooltip and details pane list
the represented cloud providers.

Nearby Proxy and Target Hosts share a counted marker when their screen positions
are within 28 pixels. The host count is centred inside the marker bubble.
Click the bubble to select a host from the
details pane. Groups split as you zoom in; hosts at identical coordinates remain
individually selectable. A Proxy Host that is also a transfer target is counted
once, with its transfer activity included in its details.
Grouped markers retain status colours: failed transfers take precedence over
active transfers; otherwise a Proxy-only group is violet, dimmed when all members
are disconnected. Groups without transfers in progress that include Target Hosts
use the completed-transfer green.

The scrollable details pane sits beside the globe on desktop, leaving the country
table and KPIs in the globe area. On narrow screens it becomes a bottom sheet,
with the globe above it. Close the pane to restore the full globe area.

Hovering over a Proxy Host's Continental Mover marker shows its configured nickname and ID,
falling back to the ID when no nickname is configured, with its connection
or transfer-status suffix.

Proxy routes may appear as separate legs to and from the Proxy Host. Enabled
Proxy Hosts remain visible when offline, with a dimmed marker. Set `proxy.root`
to identify its Continental Data Mover; see [Host Options](../concepts/host-options.md#proxy-continental-data-mover-proxy).

A floating stats panel in the bottom-right corner shows active transfers and hosts,
combined throughput, and **24h total**. The latter sums recorded bytes for the
selected Host Types: Dissemination, Acquisition, Replication, Source, Backup and
Proxy. Changing filters updates it immediately.
Data Portal uploads and downloads are accounted for separately.

The **24h total** is based on bytes observed in transfer streams and is separate
from the globe's live activity. It can include retries and partial failed
attempts; resumed bytes are not counted twice. It records bytes handled by the
application, not proof that a remote system received them. Some external
transfer handlers do not provide these totals. If reliable totals are not
available, the Monitor shows **N/A**. Data Portal traffic is reported separately.

To preserve totals across Mover restarts, set a persistent, writable
`trafficAccountingFile` path unique to each Mover:

```ini
[Server]
trafficAccountingFile=/persistent/ecpds/traffic-accounting.json
```

The default location is temporary and may not survive a restart. Do not copy
the file between Movers. An unreadable or corrupt accounting file prevents the
Mover from starting; see the [Mover configuration](../configuration/mover.md#server)
for all related settings.

!!! warning "Accuracy"
    Allow 24 hours of collection to fill the rolling window. A Mover crash can
    lose bytes not yet saved to its local checkpoint; a connection outage can
    delay displayed totals. These totals are periodically saved, not a
    per-transfer audit log.

The separate **Data Portal** row shows active portal sessions, upload/download
rates and aggregate storage usage across the Data Movers.

The globe uses the Master Server's detected location as its origin. If it is
incorrect or cannot be resolved, set a `forced.<ip-or-prefix>` entry in the
Master Server's `[GeoIP]` section:

```ini
[GeoIP]
forced.<master-hostname-or-ip>=51.505,-0.09,Europe,GB,Reading
```

Local-only addresses do not have an automatic location; use a manual location
or a `[GeoIP] forced.*` entry when needed.

The bundled world map works without internet access. Optional higher-detail
imagery and labels use public Natural Earth data and are prepared in the
background. If that data is unavailable, the map remains usable without the
enhancements. To keep generated files across restarts, set the cache locations
in the Monitor's `[Server]` section:

```ini
[Server]
globeImageryCacheDir=/var/lib/ecpds/monitor/globe-imagery
globeImageryMinHeapMB=1024
globeLabelsCacheDir=/var/lib/ecpds/monitor/globe-labels
```

The Monitor skips higher-detail imagery when its maximum heap is below
`globeImageryMinHeapMB` (default `1024` MB).

Country and town labels are hidden by default. Use the label controls beside
the fullscreen button to show either or both; each choice is saved in your
browser. Set `globeLabelsCacheDir` to keep the generated labels across restarts.

### Network Weather overlay

When an administrator has activated Network Weather collection, a
<i class="bi bi-cloud-lightning-rain"></i> icon appears in the globe toolbar. Click
it to show (highlighted) or hide recent delivery conditions for the paths you are
allowed to see; it is off by default and the choice is remembered in your browser.
The icon is hidden, and the overlay cleared, while collection is not active.
Gray or missing evidence means no coverage, not a healthy path. See
[Live Earth weather overlay](admin.md#live-earth-weather-overlay) for details.


### Globe flyover

The airplane action icon starts a camera tour in **3D Earth mode**. It flies between
distinct resolved locations with active transfers, respecting the Host Type filter.
When there is no active transfer activity, it visits the central location and
configured Proxy Host locations in random order, including offline proxies.
At least two distinct locations are required; the control is disabled in flat-map mode.
The route is refreshed from the latest live snapshot at each stop.

Click the stop icon, press **Escape**, or drag, touch or zoom the globe to interrupt
the tour immediately. Re-centering, flying to a country, switching to map mode or
leaving the page also stops it. The tour never starts automatically.
The action toolbar remains available at the top right in fullscreen, including
the flyover start/stop, filters, labels, map/Earth mode and exit-fullscreen controls.

## System Topology

Optional [physical system locations](../monitoring/physical-locations.md) appear
on mapped components. Select a component to see its location and status.

**System Topology** is a live diagram of the Master, database, Data Movers and
the Monitor you are using. Open it from **Operations → System Topology**.
Components are grouped by host; select one to see its connection details.

![Standalone topology showing Master, Monitor, database and Data Mover](img/topology.png)

Use **Zoom out to see all Data Movers** to fit the diagram. Select a component
for its host, status and available connection details. Use the refresh control
to choose how often the diagram updates or turn automatic updates off.

## MQTT Activity

Open **Operations → MQTT Activity** to follow a notification from its publication
queue to the Data Mover's broker. The summary cards, publication timeline, outcome
distribution and recent-publications table share the same filters.

![MQTT Activity showing upload notifications and broker outcomes](img/mqtt-activity.png)

Choose a **Time window**, **Destination**, topic fragment or **Outcome**, then
**Apply filters**. **Pause updates** freezes the five-second refresh while you
inspect a result. **View** opens publication metadata and each broker's outcome:

![MQTT publication details with per-broker acceptance](img/mqtt-details.png)

**Broker accepted** does not confirm delivery to a subscriber. The details
show metadata and processing outcomes, not the notification's payload or credentials.
The following silent recording opens and closes one publication's details:

<video controls preload="metadata" width="100%" aria-label="Inspecting MQTT publication and broker details">
  <source src="../img/mqtt-activity.webm" type="video/webm">
  Your browser cannot play this video; follow the written steps above.
</video>

The [standalone MQTT example](../getting-started/standalone.md#try-mqtt-upload-notifications)
explains how to create notifications with local uploads while leaving `mqtt_demo` stopped.

## Related

- [Product Descriptions](../administration/product-descriptions.md)
- [System Messages](../administration/system-messages.md)
- [Data Ownership & Catalogue](../architecture/data-ownership-and-catalogue.md)
- [REST API — Monitoring](../rest-api.md#monitoring)
- [Data Files & Infrastructure](data-files.md)
- [Transfer History](transfer-history.md)
