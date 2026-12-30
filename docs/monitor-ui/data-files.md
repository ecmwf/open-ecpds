# Data Files & Infrastructure

The **Data Storage** section of the menu (`/do/datafile`) provides visibility into the data objects stored by
OpenECPDS and the infrastructure components (Data Movers, Transfer Groups) that
handle them. Each entry is shown only to Web Users whose categories grant its path:

| Menu entry | Path |
|---|---|
| **Data Files** | `/do/datafile/datafile` |
| **Meta Data** | `/do/datafile/metadata` |
| **Transfer Groups** | `/do/datafile/transfergroup` |
| **Data Movers** | `/do/datafile/transferserver` |
| **Retrieval Rates** | `/do/datafile/monitoring` |
| **Download Activity** | `/do/datafile/moverdownloads` |
| **Data Rates** | `/do/datafile/datarates` |
| **Portal Traffic** | `/do/datafile/portaltraffic` |
| **AI & API Traffic** | `/do/datafile/apitraffic` |

The **Create**, **Edit** and **Delete** buttons appear only when your categories also grant the matching
`.../edit/` path (see [Users & Access Control](users.md#web-resources)).


## Data Files

Opened from **Data Storage → Data Files** (`/do/datafile/datafile`). Lists data files known to the system. Each file can
have multiple associated transfer requests across destinations. Select a date and use the original-name
filter (wildcards `*` and `?`, button **Search**) to narrow the list. The **Field** and **Value** pickers of the page restrict the list to the files that carry a given metadata field and value. The columns are **Original** (the original file name), **Product Time** (UTC), **Size** and
**TS** (the time step of the file); the **Cols** menu (**Auto**, **All**, **Compact**, **Custom**) chooses which are shown, and **Compact** hides
**Product Time** and **TS**.


![Data Files](img/datafiles.png)

When you open a Data File (`/do/datafile/datafile/<id>`), the detail page shows its size and flags (**Delete Original**,
**Deleted**, **Removed**), the **File Details** (ID, source, checksum, storage path, group-by and additional information),
the **Times (UTC)** (product date, generation date, arrival date, earliest, latest, timestep and predicted times), the
**Acquisition** information (where the file was pushed to or retrieved from, remote host, who submitted it and from
where), its **Meta Data** (select a name to list all the values recorded for it), the storage lifecycle status
(policies, requeue window, replica removal date, hold) and the table **Transfers for this datafile**. Select a **Target** in that table to open
the [transfer](data-transfers.md#transfer-detail-page).

To delete a Data File, select the delete button of the page and confirm on the next page (**Permanently Delete**).
The action cannot be undone: the Data File and all its Data Transfers on all destinations are marked deleted, and the
physical files are removed from all Data Movers.

The list shows original names and sizes, while the
[destination page](destinations.md#destination-detail) shows the corresponding
transfer status. A stored file and its transfer requests are separate objects.

### File Inspector

Use the eye action beside an eligible transfer on a destination, Data Transfer
or Data File detail page to inspect its file. On a Data File page, choose the
specific transfer in the transfers table. Access follows the transfer's
destination permissions and download restrictions.

On a destination page, the **Inspector Guide** button, to the left of the column
selector, opens the same Guide as the Data Portal, with one tab per family of
formats. Beside the name of a supported target, the eye inspects the file and, for
the formats that carry a geographic extent, the map icon shows that extent on a
map, as in the Data Portal. The map is drawn over a basemap served by the Monitor.

The inspector supports meteorological, tabular, structured-text, geospatial, image,
archive and document formats, among them GRIB, BUFR, NetCDF/HDF5, ODIM, CSV,
Parquet, JSON, GeoTIFF and ZIP; Zarr stores are inspected from the Data Portal only.
It reads metadata on the server rather than downloading the whole file to the
browser. Results are a best-effort overview, not a complete validity check;
unsupported or incomplete scans are identified. CSV previews may include cell
values. See the [Data Portal inspector](../use-cases/data-portal.md#inspecting-files)
for format coverage and limitations.

The Monitor scans the file using version-checked ranges routed by the Master to
the Data Movers. Inspection does not complete the transfer. By default, each
request is limited to 60 seconds or 100,000 scanner records; reaching a limit
reports a partial result. NetCDF-4/HDF5 inspection runs in a separate worker on
the Data Mover serving the file and may return partial results when its limits
are reached. See the [Data Portal guide](../use-cases/data-portal.md#inspecting-files)
for format coverage and limitations. Administrators can configure
[inspection limits](../configuration/mover.md#inspection).


## Meta Data

Opened from **Data Storage → Meta Data** (`/do/datafile/metadata`). Lists the
metadata attributes attached to data files and transfers, with a **Name** and a
**Value** column. Select an attribute name to list every value recorded for it.
Use the page-size selector (10 to 250 rows) to control the length of the list. The
delete button of an attribute asks for confirmation and then removes it.
To search data files on their metadata values, see
[Searching on the metadata of the files](destinations.md#searching-on-the-metadata-of-the-files).


## Transfer Groups

Transfer groups pool Data Movers. When a transfer is scheduled, the master selects an available mover from the group. Open the page from **Data Storage → Transfer Groups**. The list has the columns **Name**, **Comment**, **Cluster**, **Enabled**, **Replicate**, **Filter**, **Backup**, **Movers** (the member movers), **Disk Usage** and **Actions**.

To create or edit a Transfer Group (**Create**, or the edit button), fill in these fields and select **Process**:

| Field | Meaning |
|---|---|
| **Name** | Letters, digits, `_` and `-`, for example `group-1`. Must be free. |
| **Comment**, **Enabled** | A free text, and whether the group is used. |
| **Replicate**, **Min. Replication Count**, **Volume Count** | Whether data is replicated across the Data Movers of the group, how many Data Movers must hold a copy (0 or more, not more than the number of active Data Movers) and over how many storage volumes the data is spread (1 or more). |
| **Filter**, **Min. Filtering Count** | Whether compression/filtering is enabled on the group, and on how many active Data Movers (0 or more). |
| **Backup**, **Host For Backup** | Whether backup is enabled, and the Host used for it. |
| **Cluster Name**, **Cluster Weight** | The cluster the group belongs to and its weight (0 or more): a higher weight gives the group proportionally more traffic when the load is balanced across clusters. |

The detail page (`/do/datafile/transfergroup/<name>`) lists the same values and the member Data Movers, and shows the
disk usage in two views: **Worst-case** (per volume, the highest used bytes of all Data Movers against the smallest capacity,
which is the limit used when volumes are selected) and **Average** (the mean used bytes and capacity). With a single Data Mover both views are identical.
To delete a group, first remove its Data Movers. Deleting a group unassigns its Hosts and Destinations, and files stored only on its
Data Movers that cannot be retrieved from a source host become unavailable.


![Transfer Groups](img/transfer-groups.png)



## Data Movers

Open the page from **Data Storage → Data Movers**. It lists all registered Data Mover servers with the columns **Name**, **Host / Port**, **Group** (the transfer group), **Enabled**, **Replicate**, **Check**, **Last Update** (UTC), **Disk Usage** and **Actions**. **Check** says whether the mover may run the periodic host connectivity checks that test whether destination hosts are reachable.

Disk usage and device/mount details come from background snapshots, so opening
or refreshing this page does not directly contact the Movers. Values are
approximate and may change during transfers. The Monitor marks data older than
two minutes **Stale**; if a refresh fails, it keeps the last snapshot.
Disabled Movers and inactive transfer groups are not polled.

To register or change a Data Mover (**Create**, or the edit button), fill in these fields and select **Process**:

| Field | Meaning |
|---|---|
| **Name** | Letters, digits, `_` and `-`, for example `server-1`. Must be free. |
| **Transfer Group** | The group the Data Mover belongs to. |
| **Hostname**, **Port** | The address of the Data Mover. |
| **Host For Replication** | The Host used to replicate data to this Data Mover. |
| **Enabled**, **Check**, **Replicate** | Whether the Data Mover is used, whether it runs the host connectivity checks and whether it takes part in replication. |

The detail page (`/do/datafile/transferserver/<name>`) shows the identity, the connection (including the physical location read
by SNMP, see [Physical locations](../monitoring/physical-locations.md)), the options, an **Availability** chart (choose the period 24h, 3d, 7d, 30d, 90d,
180d or 1y) and the **Disk Usage** of each storage volume. Select a volume to see its device and paths. **Disable** stops new routing to that volume
(running transfers finish and replication is paused for that volume); **Re-enable** makes it available again. Disabling a volume does not
disable the Data Mover. Deleting a Data Mover asks for confirmation on a separate page.


![Data Movers](img/transfer-servers.png)



## Data Rates

The global Data Rates page combines daily transfer figures across destinations.
The summary cards show volume, average rate and file counts for the selected
period. Volume bars and the rate line make it easier to distinguish a busy day
from a slow delivery period; rate is computed from bytes and cumulative transfer
duration, not from the length of the day.


![Data Rates](img/datarates.png)

Choose **30d**, **90d**, **180d**, **1y** or **All**, or set a **Custom range**, to focus on a period.
Switch to **Table** to read the daily figures (and back to **Chart**); the period controls update the
cards, chart and table together. The up/down arrow button reverses the date order, and **Always start rate axis at zero**
forces the rate axis of the chart to begin at 0. For the custom range, pick the start and end dates in the two calendars
and select **Apply** (both days are included; **Reset** shows the full period). Individual destinations also have a Traffic view.


## Portal Traffic

Displays upload and download activity through the Data Portal, aggregated across
Data Users. Open a Data User's Portal Traffic page for that user's figures.

The Connections chart shows daily authenticated connections alongside denied access attempts (DEA) from portal authentication and access checks. Other charts show upload/download rates in Mbps and upload/download volumes for the selected period. The same charts are available for an individual Data User's Portal Traffic page.


![Portal Traffic](img/portal-traffic.png)

Read the charts together: **Connections** shows demand and denied attempts,
**Transfer Rates** compares upload and download throughput, and **Volume** shows
the bytes moved in each direction. More connections do not necessarily mean
more transferred data. Use the same period and custom-range controls as Data Rates.



## AI & API Traffic

Opened from **Data Storage → AI & API Traffic**. Displays, day by day, the calls that
Web Users made with their [personal access tokens](../mcp.md#personal-access-tokens),
from AI clients and from scripts, aggregated across all Web Users. Open the **AI & API
Traffic** icon on a Web User's page for that user's figures.

The summary cards show the total number of calls, the failed calls (with their share),
the calls refused because the user had too many calls at the same time (these are also
counted as failed), the average time per call and the busiest day. The first chart shows the calls with the failed and refused ones; the
second shows the average time per call in milliseconds. Use the same period and custom-range
controls as Portal Traffic, and switch to **Table** for a sortable list of the daily figures.

A call counts when it reads operational data: the calls of the documentation tools are not
counted. Today's figures appear within a minute, past days are kept indefinitely and the
hourly detail is kept 7 days. Many refused calls mean that a client or script sends too many
calls at once: lower its parallelism, or raise `monitor.apiMaxConcurrent` for that user
(see [Web Users](users.md#web-users)). Many failed calls that are not refused usually mean
that the user asks for destinations or pages it may not read.

## Mover Downloads

Opened from **Data Storage → Download Activity**. A real-time matrix of the files currently being
downloaded onto each Data Mover. A download here is the fetch of a new data file onto a Data Mover,
triggered either by an acquisition host discovering the file or by a retrieval following a
registration with the `ecpds` command. Each row is a Data Mover, grouped by Transfer Group; each
column is a volume (filesystem index) on that mover; each cell is the number of files currently
being downloaded on that volume (0 is idle; 1 low, 2-4 moderate, 5-7 high, 8 or more very high).
The matrix refreshes every second and the group selector restricts the rows shown.


![Mover Downloads](img/mover-downloads.png)


## Retrieval Rates

Opened from **Data Storage → Retrieval Rates** (`/do/datafile/monitoring`). Analyses the transfer
rates of the Data Retrieval Mechanism over a date range, with an optional time window within each day.
Results are broken down by Transfer Group, or by individual Data Mover when **Per Data Mover** is
ticked (a specific Data Mover can then be selected to see rates per data disk). **Caller** filters on
the process that submitted the retrieval request (`*` for all) and **Source Host** on the host that ran
the `ecpds` command, which may differ from the host that actually retrieved the file. Set the **From Date**, **To Date** and, optionally, the **From Time** and **To Time** of the daily window, then choose
**Launch Data Analysis** to run the query. The result page offers the same period buttons, **Table** and **Chart** views, and a search box as
Data Rates, and **New Search** returns to the form.
