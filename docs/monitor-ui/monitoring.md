# Monitoring

The Monitoring section provides a real-time overview of the OpenECPDS system.
It is the first page shown after login and the primary operational dashboard.

Product summary pages provide an **Email Notifications** card containing two inner
cards: **Delay Notification** on the left and email actions on the right
(stacked below it on narrower screens).
**Products Delay** and **Products Resumed** open Outlook;
direct sending through the Master mail service is available on the
[Delay Notification page](../monitoring/delay-notification.md).
**Copy BCC Emails** copies the explicit contacts, combined across cycles on
all-cycles pages (and across products on the all-products summary). The entire
**Email Notifications** card, including both sets of buttons, is shown only when
explicit contact email addresses are available for the current product/cycle scope.
Registering and tracking notices remains a separate workflow.
Product contacts retain observed product/cycle-to-destination associations for
35 days, resolving the current metadata addresses of active destinations rather
than retaining old email addresses. Inactive and deleted destinations are
excluded. The default contact list includes active destinations whether or not
they show in monitoring. It describes observed receivers, not configured
subscriptions. The [Client API](../rest-api.md#get-v1monitoringcontacts) exposes
the same mapping, with an optional monitored-only filter.
**Register Delay Notice** opens the matrix filtered to that product and, when specified,
that cycle, without applying saved model or generation-timing filters. The **Cycle**
selector can restore all cycles; row selection and bulk actions respect the visible cycle.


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
**Reset to full period** removes the custom range; changing Period also resets it.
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
falling back to the ID when no nickname is configured, with its existing connection
or transfer-status suffix.

**Live Earth** is a real-time 3D globe visualisation of the transfers currently in progress across every Data Mover, available from the Monitoring card on the start page (`/do/monitoring/globe`). An in-page **ⓘ** button next to the page title expands a short built-in explanation of the whole page — the globe itself, its view/filter controls, and every figure shown in the stats panel described below — so this reference doc and the page stay in sync without needing to be read side-by-side. Transfers are aggregated per destination Host: each Host with at least one active transfer is drawn as a single pulsing arc/marker from its origin to that Host, coloured by status (blue while active, red if any of its transfers is failing, green fading out just after completion), with the arc's thickness reflecting the Host's combined throughput and the marker growing slightly with its number of concurrent transfers. A **Host Type filter** (top-right, arrows icon) lets any combination of Dissemination, Acquisition, Replication, Source, Backup and Proxy be shown or hidden independently — Replication/Backup/Proxy Host pushes behave like an ordinary Dissemination push and show as arcs the same way, but are often only relevant when specifically looking for them, since they are usually internal-network/redundancy traffic rather than the final delivery. Clicking a Host marker opens a panel summarising its aggregate activity (active transfer count, protocol(s) in use, total throughput, total bytes transferred, longest-running transfer) together with a per-transfer breakdown table (Data Mover, protocol, rate, bytes, status).

The globe is powered by a lightweight WebSocket feed (`/ws/globe`) pushed from the
Master Server, which aggregates live visualization samples reported periodically
by every Data Mover while at least one globe page is open (or force-enabled).
The continuous byte accounting described below runs independently of these samples.

Live events are identified by transfer, Mover, Host, traffic type and attempt, so
successive replication/dissemination legs and retries do not overwrite one
another. Movers coalesce progress per movement, retain unsent events for at most
60 seconds, and remove only the exact delivered versions after successful
delivery. A newer event arriving during delivery remains queued; transient
delivery/interest-check failures are logged and retried without transfer-thread
network calls. Each Mover queue and Master registry is limited to 20,000
movements; overflow evicts older terminal events first (otherwise the oldest
movement), with a rate-limited warning.

The Master keeps recent DONE/FAILED events visible to all Monitor polls for
15 seconds after their original timestamp, including transfers that finish
between polls. REST relays preserve that timestamp and attempt identity.
Terminal state remains internally for up to 60 seconds to prevent delayed active
updates from reviving finished attempts. On each browser, completion/failure
arcs show for **2.5 seconds from first observation**, then disappear even if
subsequent polls repeat the event. Filtering or switching views does not restart
that interval; terminal events do not contribute to active-transfer counts or
throughput. Visualization delivery is bounded best-effort, not durable history:
old events expire during extended outages and pending state is discarded when
the Master explicitly reports no viewers. Transfer accounting is unaffected.
Replication/Backup/Proxy pushes report completion/failure only, not
in-progress arcs. Dissemination sampling/delivery runs every 2 seconds,
acquisition progress delivery every 5 seconds and Monitor polling every 3 seconds.

Transfers relayed through a ProxyHost (a Continental Data Mover — a Data Mover with no direct RMI connection to the Master Server, reachable only via another Data Mover's REST interface, see [Continental Data Movers](../architecture/continental-data-movers.md)) are included as well: their samples are relayed to the Master Server through that intermediary Data Mover's REST endpoint, exactly like their transfer status and progress updates already are. A Destination associated with a Proxy-type Host has its files replicated from the local Data Movers to that Continental Data Mover first (shown as an arc from the origin to the Proxy Host, under the **Proxy** filter), then disseminated onward from the Continental Data Mover when possible — falling back to a local Data Mover otherwise — shown as a second arc, from the Continental Data Mover to the real target Host, under **Dissemination**. Every currently *enabled* Proxy-type Host gets its own persistent marker (a distinct violet dot) regardless of current traffic, shown dimmed while its Continental Data Mover is not currently connected rather than not shown at all — so a configured-but-offline one stays visible as "known but not currently reachable". For this to work, the Proxy Host's `proxy.root` option must be set to its Continental Data Mover's own `[Login]` `root` value (see [Host Options — `proxy.*`](../concepts/host-options.md#proxy-continental-data-mover-proxy)) — required to tell which Continental Data Mover a given Proxy Host actually points to, since a Continental Data Mover's self-reported identity does not have to match its Proxy Host's own name; with more than one enabled Proxy Host, this must be set on every one of them, or the unconfigured ones simply will not get a marker. A Proxy Host's location on the globe prefers its own stored `HostLocation` (manually entered, or previously auto-resolved and cached — see the [Host Map view](hosts.md#host-map-view)) over a live GeoIP lookup, since `proxy.root`/a Continental Data Mover's root identifier is very often not a resolvable hostname on its own; setting the Host's location manually there is picked up here automatically, typically within a few minutes (the resolved-location cache expires every 5 minutes). Ordinary, directly-connected local Data Movers are not shown as separate markers, since they are considered co-located with the Master Server itself. The map imagery and 3D rendering are provided by a self-hosted copy of [CesiumJS](https://cesium.com/platform/cesiumjs/); no external network access or account/token is required.

A floating stats panel in the bottom-right corner shows active transfers and hosts,
combined throughput, and **24h total**. The latter sums recorded bytes for the
selected Host Types: Dissemination, Acquisition, Replication, Source, Backup and
Proxy. Changing filters updates it immediately, without a database query.
Data Portal uploads and downloads are accounted for separately.

The 24-hour KPI uses **continuous application-stream accounting**, independently
of the viewer-driven samples used for arcs and instantaneous rates.
`[Server] liveTransferMonitoringForceEnabled=yes` is **not required** for this
counter. Every Mover keeps six fixed-size sets of 1,440 minute buckets.
Bytes from retries and partial failed attempts count when observed at the stream
boundary, rather than being inferred from completed file sizes or progress deltas.
Resume offsets are not added again. Host type determines the bucket, including
replication to Proxy Hosts; onward dissemination is a separate movement.
The rolling window has minute precision (up to one minute shorter than 24 hours).

Transfer threads update memory only: no disk, database or remote calls.
Put accounting is enabled through `TransferModule.supportsPutByteAccounting()`,
which defaults to true. Portal publication and simulated Test transfers override
it to false. Custom publication/simulation modules should also opt out this way;
the core does not directly reference plugin classes, which can be loaded separately.
A background scheduler atomically checkpoints the Mover's cumulative buckets,
then sends only changed absolute buckets, every **10 seconds** by default.
Local checkpointing continues while disconnected. Direct Movers defer delivery
until their Master connection is established; REST-connected Movers defer it until
their REST provider and proxy configuration are available. Failed deliveries remain
unacknowledged and are retried.
The Master restores persisted accounting early in startup. Accounting requests
arriving during restoration wait for it to finish; if restoration fails,
subsequent accounting updates or total queries retry it. Updates are not
accepted and totals are not reported until the complete history is restored.
The Master merges maxima per producer/minute/type and persists the changed totals
before acknowledging. Duplicate deliveries,
lost acknowledgements and out-of-order updates do not add bytes twice.
Failed delivery is retried from the retained local cumulative state.
Only checkpointed values are sent, so the Master's acknowledged history cannot
run ahead of the Mover's recovery file. Separate type rows fit the existing TEXT
column; there are at most six changed-row writes per producer per scheduler cycle,
not per transfer. Monitor instances retrieve cached totals in one shared call,
not one database query per browser. Counter arrays are fixed-size per producer;
producer identities survive ordinary restarts. An hourly background sweep removes
expired producer state and its database rows after all its bytes leave the window.
This KPI uses the application-stream counters, not `LiveTransfer` progress samples.

Configure each **Mover**, including Continental Movers, as follows:

```ini
[Server]
trafficAccountingFile=/persistent/ecpds/traffic-accounting.json

[Scheduler]
trafficAccounting=10s
trafficAccountingJammedTimeout=5m
```

The default file is `traffic-accounting.json` inside the Mover's startup-script
temporary directory (`mover.tmp`, falling back to `java.io.tmpdir` when unset).
The explicit `Server.trafficAccountingFile` setting overrides this default.
Temporary-directory cleanup or an ephemeral container mount loses the local checkpoint;
use persistent storage if restart/outage recovery is required.

Use a unique writable file per Mover on persistent storage outside
content-file garbage collection; mount that directory persistently in containers.
Do not copy the file to another Mover or change the Mover's login root while reusing
it. A missing file starts a new producer identity, preserving earlier Master
history without masking newly collected bytes. A corrupt existing file prevents
Mover startup rather than silently resetting accounting. Local checkpoint/delivery
failures are logged and retried; shutdown attempts a final checkpoint.

!!! warning "Accuracy"
    Only Movers providing application-stream counters contribute; progress-sample
    history is not mixed into this counter.
    Allow 24 hours of continuous collection for a full window. Keep host clocks
    synchronized: future-minute snapshots are rejected until time catches up.
    A process crash can lose increments after the last successful local checkpoint
    (normally about 10 seconds; longer during disk failures or scheduler delays).
    A connection outage delays the displayed totals; recovery beyond 24 hours
    cannot recover bytes already outside the rolling window.
    Losing the checkpoint file loses any bytes not yet delivered to the Master.
    This is periodic durability, not a power-loss-proof per-I/O journal.

    Standard streams count bytes before input filters/after output filters;
    optimized modules count bytes consumed/emitted at their supplied streams.
    Module-internal filtering, buffering, prefetching and SDK retries that replay
    internal buffers can differ from the observed stream volume.
    A write that partially succeeds then throws cannot expose its partial
    count through Java's OutputStream API. TCP retransmissions and protocol/TLS
    overhead are not counted, nor does a counted write prove remote receipt.
    External get/put handlers bypass these streams and are excluded with an
    explicit warning in the Mover log. Portal publication's local consume-only
    operation and simulated Test-module transfers are excluded; actual Data Portal
    user traffic remains separate.
    A Monitor receiving no authoritative totals displays **N/A**, not a
    sample total presented as reliable accounting.

A second row of that same panel, **Data Portal**, covers the separate world of end-user Data Portal traffic (FTP, HTTP, SFTP, S3, WebDAV) that the transfer arcs above do not — since incoming/outgoing user sessions are not tied to a specific destination Host and so cannot be drawn as an arc. It shows the number of currently open Data Portal sessions across every Data Mover, plus a data-in and a data-out speed-meter computed from a live 5-second rolling average of bytes uploaded/downloaded by those sessions, all refreshed by the same WebSocket feed and requiring no extra configuration. A fourth tile, **Storage**, uses the same semicircular speed-meter style (rather than a literal capacity/percentage gauge) to show the aggregate used/total disk space across every volume of every Data Mover as a percentage — reusing the same cached figures already shown per-Mover on the Data Movers page, so it never triggers extra disk I/O of its own; hovering the tile reveals the exact used/total figures, and it only turns amber/red once the aggregate crosses 75%/90% respectively, as an early warning that some Data Movers may be running low on space.

By default, the globe is centred on the Master Server's own location, auto-detected via a GeoIP lookup of its hostname. If this location is inaccurate or cannot be resolved (for example, when the Master Server runs behind NAT/VPN or in a cloud/datacenter network range), it can be pinned explicitly with a `forced.<ip-or-prefix>` entry in the `[GeoIP]` section of the **Master Server's** `ecmwf.properties` — the same mechanism already used to force the location of any Host (e.g. for the traceroute/Nmap map on a Host's report page), so no separate/duplicate setting is needed. For example:

```ini
[GeoIP]
forced.<master-hostname-or-ip>=51.505,-0.09,Europe,GB,Reading
```

Local-only addresses (including loopback, private, link-local, IPv6 unique-local
and carrier-grade NAT ranges) are not queried in the GeoIP database.
Hostnames resolving to these addresses also have no automatic geolocation;
use a manual location or a `[GeoIP] forced.*` override where needed.

Because the globe's origin is resolved once by the Master Server itself (not by the Monitor plugin), it stays consistent even when several Monitor plugins are connected to the same Master Server.

The base map imagery is the low-resolution "Natural Earth II" imagery bundled with CesiumJS — sharp for a whole-Earth view, but it blurs once zoomed into a country/region, since no extra detail is bundled. Optionally, the Monitor plugin can transparently build and serve a sharper, higher-resolution layer (Natural Earth's 50m-resolution hypsometric/relief/water raster) instead: on the first "Live Earth" page opened after the Monitor starts, it downloads the (public-domain) source raster and tiles it locally — in pure Java, no GDAL or other native dependency required — into a small (a few MB) tile pyramid cached on disk. This happens entirely in the background and never blocks the page: it simply keeps using the bundled low-resolution imagery until the higher-resolution one finishes building, and silently falls back to it again if it can never be built (e.g. no internet access). If it fails (typically because the Monitor server has no internet access at the time), it keeps retrying every 15 minutes indefinitely, so connectivity becoming available only later is still picked up automatically without needing a restart. The cache location defaults to a subdirectory of the JVM's temp directory, and can be pointed at a persistent location (so it survives restarts and isn't rebuilt every time) with a `globeImageryCacheDir` entry in the `[Server]` section of the **Monitor's** `ecmwf.properties`:

```ini
[Server]
globeImageryCacheDir=/var/lib/ecpds/monitor/globe-imagery
```

Building the higher-resolution tile pyramid briefly needs a few hundred MB of heap (to hold the full source raster and the largest resized zoom level at once), on top of whatever the Monitor plugin otherwise uses. To avoid this optional enhancement ever destabilising a memory-constrained deployment (e.g. the standalone all-in-one image's default 512MB heap per service), it is automatically skipped — falling back to the bundled low-resolution imagery, with a one-off log message — if the JVM's max heap is below a configurable threshold (1024MB by default), set via `globeImageryMinHeapMB` in the same `[Server]` section:

```ini
[Server]
globeImageryMinHeapMB=1024
```

Country and major city names can similarly be shown on the globe, using the same lazy/background/no-account approach: the Monitor plugin downloads Natural Earth's small (public-domain) country boundary and populated-place datasets on first use and converts them into a compact labels file, cached on disk (a few tens of KB). The default whole-globe view shows no names at all to stay uncluttered; country names join in first as the view zooms in a little, then city names join in even later as it zooms in further still (largest cities first, progressively smaller/less populated ones as it gets closer) - the same progressive-reveal technique used by most web map providers, shown as bold, uppercase, amber-bordered pills for countries versus plainer grey pills for cities so the two kinds of labels are easy to tell apart at a glance. Like the imagery layer, this never blocks the page — labels simply appear once (if ever) the background download finishes — and retries indefinitely every 15 minutes if it fails. They are hidden by default; a small tag icon next to the fullscreen button opens a dropdown with independent "Country names" / "Town names" switches, so each user can show either, both, or neither, remembered separately on their browser between visits. Its cache location can likewise be pointed at a persistent path with a `globeLabelsCacheDir` entry in the same `[Server]` section:

```ini
[Server]
globeLabelsCacheDir=/var/lib/ecpds/monitor/globe-labels
```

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
directly on mapped component boxes, with full text and freshness/status in the
click/tap details panel. The same information is available in Data Mover details
under **Connection**. Only the Master polls SNMP, asynchronously; Monitors read
the persisted/cache-backed metadata over RMI. Disabled/unmapped components
do not add clutter, and topology refresh never triggers an SNMP query.

**System Topology** is a live node/edge diagram of the OpenECPDS deployment itself, available from the Monitoring card on the start page (`/do/monitoring/topology`), right next to Live Earth. Where Live Earth visualises data in transit, System Topology visualises the infrastructure that moves it: the Master Server, the database it relies on, every registered Data Mover, and the Monitor instance you are currently using — grouped visually into dashed boxes by host, so it is easy to see at a glance which components share a machine (or container) and which run on separate ones, whatever your specific deployment layout happens to be. An in-page **ⓘ** button next to the title explains the diagram in full, including every symbol and colour used.

![Standalone topology showing Master, Monitor, database and Data Mover](img/topology.png)

The example shows one Data Mover up. Use **Zoom out to see all Data Movers**
to fit the diagram, and select a component for connection details.

Components are drawn as coloured boxes (blue for the Master, cyan for this Monitor, purple for the database, green for an up Data Mover, grey/dashed for a down one), connected by labelled arrows showing the direction of each control connection (Monitor → Master over RMI, Master → Database over JDBC, Master → each Data Mover, labelled with its registration port). Clicking any component opens a details panel with its host, port(s) and status; for the Master and this Monitor, every network plugin currently loaded in that JVM (e.g. `ecpds`, `ftp`, `http`) is listed together with its live port and status, read directly from that JVM's own plugin container — no extra configuration needed. A `15s`/`30s`/`1m`/`5m`/`Off` pill selector (defaulting to `30s`, remembered per-browser) controls how often the diagram re-fetches itself in the background with no page reload; a manual refresh button is also available regardless of that setting. The diagram follows the page's light/dark theme like the rest of the Monitor UI.

All the data behind the diagram is fetched by the Monitor from the Master over the same RMI management interface already used elsewhere in the UI (e.g. for the Data Movers page) — the Monitor never contacts a Data Mover directly. Figures shown for a Data Mover (host, port, enabled flag, up/down state, plus its live per-plugin port list when connected) are all obtained by the Master itself: the up/down state reuses the per-minute availability history already powering the uptime view on the Data Movers page, while the plugin/port list is read by the Master over its existing control connection to that Data Mover. Every connected Monitor is reported through its own existing Master–Monitor RMI connection; each JVM reports its own plugins. Physical-location collection adds an optional Master-to-SNMP management path, separate from those RMI connections.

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
