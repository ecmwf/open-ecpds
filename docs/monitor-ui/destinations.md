# Destinations

A **Destination** is the core scheduling unit in OpenECPDS. It represents a
named data feed — either a dissemination target (data is pushed to it) or an acquisition
source (data is pulled from it). Each destination has a queue of transfer requests,
one or more associated hosts, and a set of options that control scheduling behaviour.


## Destination List

Open the list from **Transmission → Destinations** (`/do/transfer/destination`). Each row is one destination.
The table has these columns:

| Column | Meaning |
|---|---|
| (flag) | The flag of the destination's country, when a country is set. |
| **Destination** | The destination identifier, as a link to its detail page. A disabled destination shows a red "disabled" symbol and a struck-through name. Badges next to the name show the category (for example Gold, Silver, Bronze or Basic) when one is set, an eye-slash symbol when the destination is not shown in the Monitor display, and the compression used. |
| **Name** | The destination identifier as plain text (hidden by default in **Auto** mode). |
| **Status** | The current state of the destination (for example Running, Idle, Stopped or Failed). The **Status** filter offers all possible values. |
| **Aliases** | The destinations that are an alias for this destination: **none**, the single alias as a link, or a menu such as "2 aliases" (see [Aliases](../concepts/entities.md#aliases)). |
| **Category** | The category of the destination, when one is set. |
| **Compression** | The compression applied before delivery, or **None**. |
| **Enabled** | Whether the destination takes part in scheduling. |
| **Acquisition** | Whether the destination acquires data. |
| **Monitor** | Whether the destination is shown in the Monitor display. |

The **Cols** menu (labelled **Auto** at first) chooses the columns, as on the [Data Transfers](data-transfers.md#the-transfer-table)
page. The page-size menu offers 10, 25, 50, 100 or 250 rows (default 25). The **Split** button, shown when the
result has at least four rows on a wide screen, shows the list in two columns. The line above the table shows the
number of destinations found. Users who may open the **Create** page see a **Create** button.

The search form is shown only to users whose categories also grant `/do/transfer/history`. It has a search box (the
default search is on the destination name), a **Type** menu (**All Categories**, then the destination types), a
**Filter** button and a syntax help button. The search keywords are `name`, `comment`, `country` (ISO code), `email`,
`options` (all with `*` and `?` wildcards), the yes/no flags `enabled`, `monitor`, `backup` and `forceproxy`, and
`case=i` for a case-insensitive search. Example: `name=efas_* enabled=yes monitor=yes case=i`. The **Filter**
panel also has the drop-downs **Status**, **Compression**, **Aliases** (**All Destinations**, **Aliased From ...**,
**Aliases To ...**), **Data Users** (**Any**, **With Data Users**, **Without Data Users**), **Properties editor**
(**Has errors**) and **JavaScript editor** (**Is configured**).

!!! note "Standalone container"
    The four provider examples acquire data from external sources when started.
    `aviso_demo` and `mqtt_demo` are separate upload demonstrations.


![Destination List](img/destinations.png)



## Destination Detail

The destination detail page (`/do/transfer/destination/<name>`) is the working page of a destination. It shows the
state of the destination, the queue of its transfer requests, its Hosts and the actions that an operator can take.
Use the status and production-date buttons to narrow the table, or enter a query and press Enter.

The header shows the destination name, its country flag, its type, its state (for example **Running**, **Waiting**,
**Stopped** or **Failed**) and, on the right, a row of icon buttons that open the other pages of the destination.
On narrow screens the buttons are collected under a three-dot menu. The section **Transmission** of the navigation panel
also lists the same pages. Each button is shown only when your categories grant the matching path.

| Button (tooltip) | Navigation panel entry | Opens |
|---|---|---|
| Arrow | | The list of all destinations. |
| House (**Destination Main Page**) | **Destination** | The page described on this page. |
| Speech bubble (**Ask assistant**) | | The [Assistant](../assistant.md) for this destination, when the assistant is enabled. |
| Plus (**Create new destination**) | **Create** | The empty creation form. |
| Pencil (**Edit this destination**) | **Edit** | The edit form (see [Editing a Destination](#editing-a-destination)). |
| Bin (**Delete this destination**) | **Delete** | A confirmation page (**Permanently Delete**). Deleting a destination also deletes its traffic history. |
| Copy (**Duplicate this destination**) | **Duplicate** | The creation form pre-filled with the settings of this destination. |
| Sliders (**Parameters**) | **Parameters** | The settings of the destination in read-only form (a red badge shows errors in its Properties). |
| People (**Data Users**) | **Data Users** | The Data Users that may use this destination, directly or through a Data Policy, with a link **Manage in Data Users**. |
| Graph (**Traffic**) | **Data Rates** | Daily volume, rate and number of files of this destination, with the same period buttons, **Chart** and **Table** views as [Data Rates](data-files.md#data-rates). |
| Clock (**Change Log**) | **Changes Log** | The [Change Log](#change-log). |
| Calendar (**Timeline**) | **Transfer Timeline** | The [timeline](monitoring.md#transfer-timeline) of the transfers of the day (see [Transfer Timeline search](#transfer-timeline-search)). |
| Hourglass (**Outstanding**) | **Outstanding** | The transfers of this destination that are not yet successful (a red counter shows how many). Needs the path `/do/monitoring/unsuccessful/<name>`. |
| Clock-history (**Transfer History**) | **Transfer History** | The [Transfer History](transfer-history.md) of this destination. |
| Paperclip (**Metadata**) | **Metadata** | The [destination metadata](../administration/destination-metadata.md) form (notes written in Markdown, exported as JSON). |
| Diagram (**Alias Graph**) | **Alias Graph** | The alias diagram. Click a destination node to explore the graph hop by hop; **LR** and **TD** choose the layout direction, **All**, **Up** and **Down** show all links, only the upstream or only the downstream ones, and **Depth** limits the number of hops. |
| Left arrow (**Aliases From**) | **Aliased From** | The destinations that route their data into this one (with their type, status, rules and comment). |
| Right arrow (**Aliases To**) | **Aliases To** | The destinations to which this destination routes its data. |

When products are monitored, the navigation panel also lists **Products** (one coloured arrival and transfer letter
per product) and **Times** (the product times) that open the [product charts](monitoring.md#arrival-chart-and-transfer-chart).

The address of the page ends with the destination name (`/do/transfer/destination/<name>`). If no destination has that
name, for example because the name is mistyped or the destination was deleted, every page of a destination shows a
**Not found** page (HTTP status 404) that says the destination does not exist. If the destination exists but your
account cannot read it, the page is refused instead.


![Destination Detail](img/destination-detail.png)

Here, example files were uploaded to `aviso_demo`. The destination is
stopped and the requests are in **StandBy**, awaiting manual queueing; no
external delivery is implied. The header shows the destination state, and the
table shows each target, scheduled time and status.

!!! note "What a restricted user sees"
    A user who cannot open the [Data Transfers](data-transfers.md) page
    (`/do/transfer/data`) sees in the transfer list, and in the status counters
    above it, only the transfers whose scheduled time has already passed or that
    are flagged **ASAP** (as soon as possible). A transfer scheduled for a later
    time is hidden until that time is reached, and is shown as **Planned** on its
    detail page. Users who can open Data Transfers see every transfer.

Transfer lists and basket selections are restricted to destinations the user can
view. Before a bulk action starts, every selected transfer is checked. If any
selected transfer is missing or belongs to another destination, the action is
rejected before execution.

Use the eye action beside an eligible transfer to open the
[File Inspector](data-files.md#file-inspector).

### Queue controls

Above the transfer table, the icons at the left control the destination and its queue. They are shown only to users
whose categories grant the destination operation path `/do/transfer/destination/operations/<name>/requeue/`. Each action
asks for a confirmation.

| Icon (tooltip) | What it does |
|---|---|
| Red bin (**Clean all transfers**) | Removes all data transfers from the destination (and stops it first when it is running). Needs the path `/do/transfer/history/`. |
| Light red bin (**Clean expired transfers**) | Removes the deleted, expired, stopped and failed transfers (and stops the destination first when it is running). Needs the path `/do/transfer/history/`. |
| Green play (**Start destination**) | Shown when the destination is stopped, initialised, without hosts, interrupted or failed. Starts it. |
| Circular arrow (**Restart destination**) | Restarts a running destination. Ongoing transfers and acquisition listings are allowed to finish. |
| Lightning (**Immediate restart**) | Restarts the destination at once. Ongoing transfers and acquisition listings are interrupted. |
| Pause (**Hold destination**) | Puts the destination on hold. Ongoing transfers and acquisition listings are allowed to finish. |
| Red stop (**Immediate hold**) | Puts the destination on hold at once. Ongoing transfers and acquisition listings are interrupted. |
| **Dirty** badge | The configuration changed after the destination started: restart the destination to apply the changes (or tick **Restart on Update** in its edit form). |

At the right of the same row, the buttons **Off**, **1m**, **5m** and **10m** reload the page automatically at that interval.
A line below shows the last transfer, the last error (links to the transfers), the start time of the destination, its compression
filter, **Parallel** (the **Max Connections** value, or **Disabled** when it is 1 or less), whether **Acquisition** is on and
whether the destination is **Monitored**. All times are in UTC.

### The transfer table

Rows of pills above the table narrow the list: **Dissem. Stream**, **Data Stream** and **Base Time** (when the transfers carry
these labels), **Status** (with the number of transfers in each status) and **Prod. Date** (the product date: **All**, or today and the six previous days). The search box
and the **Filter** button work as on the [Data Transfers](data-transfers.md#search-and-filter) page.

| Column | Meaning |
|---|---|
| **Err** | A green check when the transfer has no error, a red cross when it failed. |
| **Host** | The Host used, or a dash when the transfer was not sent to a remote host. |
| **Sched. Time**, **Start Time**, **Finish Time** | The dates (UTC) of the transfer. |
| **Target** | The requested file name, as a link to the [transfer detail page](data-transfers.md#transfer-detail-page). Hover to see the size. The eye button opens the [File Inspector](data-files.md#file-inspector). |
| **Delivered** | See [Delivered filename](#delivered-filename). Available in **Custom** mode only. |
| **TS** | The size of the transfer. |
| **%** | The progress. |
| **Mbits/s** | The rate in megabits per second; `< 0.01` for a very small file transferred too slowly to give a rate. Hover over the value for the exact rate. |
| **Size** | The size of the file (hidden by default). |
| **Status** | The status as a coloured badge. A person icon means that a user triggered the change. |
| **Tries** | See [Transfer tries](#transfer-tries). Available in **Custom** mode only. |
| **P** | The priority (0 to 99; 0 is the highest). |
| **Actions** | The buttons described below (shown only with the queue permission). |
| Star | Adds the transfer to the basket (see below). |

The **Cols** menu offers **Auto**, **All**, **Compact** (hides **Err**, **Host**, **Sched.**, **TS**, **%**, **Mbits/s** and **Prior**), **Small**
(shows only **Target**, **Status** and **Actions**) and **Custom**. The page-size menu offers 10, 25, 50, 100 or 250 rows.

Buttons of the **Actions** column:

| Button (tooltip) | What it does |
|---|---|
| **Download** | Downloads the file. |
| **Requeue** | Puts the transfer back in the queue. Disabled with the message "Requeue unavailable: no active dissemination hosts" when the destination has no active dissemination Host. |
| **Stop** | Stops the transfer. |
| Up arrow (**Increase priority**) | Lowers the priority number by 1 (more urgent). Disabled at 0. |
| Down arrow (**Decrease priority**) | Raises the priority number by 1 (less urgent). Disabled at 99. |

The other actions (**Schedule Now**, **Interrupt Retrieval**, **Delete**) are on the transfer detail page. Deleted and expired transfers
are shown as "[deleted]" or "[expired]" without buttons.

**Basket.** To act on several transfers at once, tick the star of each transfer (the star in the column header selects or unselects the
whole page). **A**, **N** and **R** select all, unselect all or reverse the selection across all pages that match the current filter.
Then open the basket (the basket icon of the toolbar). The basket page lists the selected transfers and offers **Requeue**, **Stop**,
**Delete**, **Priority** (enter a value and select **Set**) and **Extend** (adds days to the expiry date). **All**, **None** and **Invert**
change the selection, **Clean** empties it and **Back** returns to the destination without clearing it. Before an action starts, every selected
transfer is checked; if one is missing or belongs to another destination, the whole action is refused.

### Filtering the queue

Type a search in the box above the table and press Enter. A word without a prefix matches the **Target**. The
search applies to the selected status and production date. Terms can be combined in any order.

| Rule | Meaning |
|---|---|
| `target=`, `delivered=`, `source=` | File name, delivered name (**Done** transfers only) and source path. `*` matches any characters, `?` exactly one. |
| `mover=`, `identity=`, `groupby=`, `checksum=` | Data Mover name, identity, group-by value and checksum. |
| `priority=` | Priority, 0 to 99. |
| `ts>10`, `ts<=99` | Transfer size (numeric). |
| `size>=700kb` | File size, with the units `b`, `kb`, `mb` and `gb`. |
| `asap=`, `deleted=`, `expired=`, `replicated=`, `proxy=`, `event=` | Flags: `yes` or `no`. |
| `meta.<name>=` | Metadata of the file (see [Searching on the metadata of the files](#searching-on-the-metadata-of-the-files)). |
| `case=i` | Case-insensitive search (the default is case-sensitive). |

Example: `target=*.bufr expired=no size>=1mb case=i`. The **Filter** button opens a visual query builder with a field for each
rule; **Apply & Search** runs it and **Clear** empties it. The information button next to it shows this syntax. To restore the
full list, clear the box and press Enter.

The recording below types `target=forecast*`, presses Enter to show the matching requests, then clears the box and presses Enter
to restore the list.

<video controls preload="metadata" width="100%" aria-label="Filtering and clearing the destination transfer queue">
  <source src="../img/destination-filter.webm" type="video/webm">
  Your browser cannot play this video; follow the written steps above.
</video>

### Host activity and discovery

The **Dissemination Host(s)** and **Acquisition Host(s)** sections have an **i**
button that expands an explanation of their scheduling, indicators and limits.
The information/warning icon beside each Host name explains that Host's limit
scope and the upper bound for this Destination.

| Indicator | Meaning |
|---|---|
| Steady green dot | The Host is enabled, not necessarily reachable or healthy. |
| Disabled symbol and struck-through name | The Host is administratively disabled. |
| Pulsing green dot | Counted outgoing transfer activity for dissemination, or counted Master-scheduled retrieval activity for acquisition. |
| `N active` | This Destination's active outgoing transfers on that dissemination Host. |
| `selected` with retry usage | The dissemination Host selected for new dispatches, with its current Host retry usage. |
| `N retrieving` | This Destination's active Master-scheduled retrieval jobs through that acquisition Host. |
| Discovery running/stop indicator | A directory-listing and file-discovery cycle is running; this is separate from file retrievals. |

Counts represent scheduled jobs, not physical sockets. Zero-count activity pills
are hidden. For a shared acquisition Host limit, the retrieval pill's tooltip also
shows combined Host slot usage across Destinations on the same Master.

Activating or deactivating a Host requires it to be associated with the current
Destination. The Host's enabled state is global, so this also affects any other
Destinations that share it.

**Dissemination** uses Host priority and failover settings. Lower priority numbers
take precedence, but the scheduler can remain on a working fallback Host rather
than returning to the primary for every transfer. The selected Host receives new
dispatches; transfers already running on another Host can still finish there.

**Acquisition discovery** lists remote directories and evaluates entries against
the Host's rules. Eligible Hosts are processed independently and can run in
parallel, subject to acquisition timing and scheduler capacity; the Priority
column does not create an acquisition failover chain.
Users with the required permission can use the play button to request discovery
now, or the stop button to interrupt the current discovery cycle. Stopping
discovery does **not** cancel retrievals already scheduled or running.
Network Weather probes are separate from both discovery and file retrieval.

**File retrieval** is scheduled separately for files selected for queueing.
Host and Destination connection limits apply to Master-scheduled acquisition,
along with the download scheduler's pool limit. The Destination maximum caps
retrievals and outgoing dissemination as **two independent pools**: a setting of
5 allows up to 5 retrievals and 5 outgoing transfers, not 5 combined.
Directory listings, probes and idle connections are excluded.
Mover-side on-the-fly recovery of a missing file bypasses the acquisition limits
and retrieval pill, while an outgoing transfer served by that recovery still
occupies its dissemination slots.
See [File-transfer connection limits](../host-directory/index.md#file-transfer-connection-limits).

On acquisition Destinations, Host status is refreshed approximately every four
seconds while the page is visible. On dissemination-only Destinations it is
loaded when the page opens. If a status request fails, stale activity badges are
replaced with an unavailable warning and activity pulsing stops; this means
status is unknown, not that the Host is idle or down.

### Host actions in a destination

The **Dissemination Hosts**, **Acquisition Hosts** and proxy host tables of the detail page list the Hosts of the destination with their
priority and status. Users whose categories grant the path `/do/transfer/destination/operations/<name>/activateHost/` see these buttons:

| Button (tooltip) | What it does |
|---|---|
| Stop or circular arrow (**Deactivate host**, **Activate host**) | Disables an enabled Host (after a confirmation), or enables a disabled one. The state is global: other destinations that share the Host are affected. A green dot before the name means that the Host is enabled; a red disabled symbol and a struck-through name mean that it is disabled. |
| Up and down arrows (**Increase priority**, **Decrease priority**) | Moves the Host up or down in the priority order of this destination. |
| Copy (**Duplicate host**) | Creates a copy of the Host and associates it with this destination (after a confirmation). Needs the path `/do/transfer/history/`. |
| Key (**Rotate credential**) | Opens the password rotation dialog of the Host (see [Rotate the credential of a Host](hosts.md#rotate-the-credential-of-a-host)). Shown only when you hold a [rotation grant](users.md#rotation-grants), the page uses HTTPS and the Host is eligible; otherwise the button is greyed out with the reason as its tooltip. |
| Play and stop (acquisition Hosts) | Run a discovery cycle now, or interrupt the running one. |
| Host name (tooltip **Host details**) | Opens the [Host page](hosts.md), when you may open it. |

### Editing a Destination

Open the form with the pencil button of the destination page, or select **Create** in the destination list. In the
creation form, **Destination creation mode** offers three choices:

- **Create from Scratch**: fill in the form below.
- **Copy from Existing**: choose a **Source Destination** (type to filter the list), enter a **New Name** and a **Comment**, and select **Process**.
  **Clone Shared Hosts**: when ticked, every Host of the source that is shared with another destination is cloned and renamed, so that the
  new destination shares no Host.
- **Export to Master**: copy a destination to another Master. Choose the **Source Destination**, an optional **Alternative Name** (leave
  it empty to keep the name) and the target **Master**. With **Clone Shared Hosts** ticked, all Hosts are cloned on the target; otherwise a Host
  that already exists there (same nickname) is reused.

The edit form groups settings into **Identity**, **Delivery**, **Limits**,
**Directory**, **Notifications**, **Flags** and **Options**, alongside Host,
user, policy, alias and metadata associations. Each card's **i** button expands
contextual help in the shared neutral panel with a blue top border.
Field-level **?** tips explain individual settings. Select **Process** to save and **Cancel** to leave without saving.

| Card | Fields |
|---|---|
| **Identity** | **Name** (up to 32 characters: letters and digits, with single `-` or `_` between them; it cannot be changed later), **Type** (the kind of destination), **Comment**, **Transfer Group** (the Data Movers that store the files), **Country** (only selects a flag) and **Owner** (informational: the person shown in the header). |
| **Delivery** | **On Host Failure** (`Next and stay`: after a failure, use the next Host and keep using it while it works; `Next and retry`: after a failure, use the next Host but return to the primary Host later), **If Target Exists** (`Overwrite` or `Resume` a file that already exists on the remote site), **Delete From Spool** (`On expiration` or `On success`: when the file is removed from the Data Mover), **Data Compression** (optional), **Host For Sources** (a Host used to recover a missing file on the fly). |
| **Limits** | **Max Connections** (1 to 150), **Retry Count** (-1 to 10; -1 turns it off), **Retry Frequency**, **Max Start** (0 to 30), **Start Frequency**, **Max Requeue** (0 to 10), **Max Pending** (0 to 100000), **Max File Size** (-1 turns it off), **Reset Frequency** and **Max Inactivity**. Durations are entered in milliseconds (60,000 ms = 1 minute). The [Limits & Failover Guide](../architecture/failover.md#destination-retry-controls) explains each field. |
| **Directory** | **Group By Date** and **Date Format** (a Java `SimpleDateFormat` pattern such as `yyyyMMdd`; a preview is shown). |
| **Notifications** | **Mail Address** (several addresses separated by semicolons), **Mail on Update**, **Mail on Start**, **Mail on End** and **Mail on Error**. |
| **Flags** | **Restart on Update**, **Acquisition**, **Enabled**, **Show In Monitor** and **Backup**. |
| Associations | **Hosts** (dissemination Hosts, acquisition Hosts and proxy Hosts, each with a priority; removing an association does not delete the Host), **Authorized Web Users**, **Authorized Data Policies**, **Destination Aliases** and **Metadata Files** (existing entries can be removed). Each card has a search box, **Add** and **Remove All**. |
| **Options** | **Properties** (advanced options; **Format** tidies the text, **Clear** empties it, `Ctrl+Space` suggests option names) and **JavaScript** (custom processing; **Test** checks the script before you save). The **Properties Reference** button lists the supported keys and their defaults. |

The **Max Connections** tip and Limits information panel explain the independent
retrieval and dissemination pools. **Enabled** controls scheduler participation;
**Show In Monitor** controls visibility rather than enabling or disabling work.
Acquisition requires both the **Acquisition** flag and an associated Acquisition
Host. The Directory card controls the date-directory view for incoming FTP/SFTP
users, not remote acquisition listing paths or dissemination target paths.

Use the **Limits & Failover Guide** in Delivery or Limits for concurrency,
Host retry budgets, Destination holds, individual transfer delays/failures and
queue troubleshooting. See also [Destination retry controls](../architecture/failover.md#destination-retry-controls).
The **Alias Routing Guide** in Destination Aliases explains outgoing link
direction, fan-out, chains and conditional routing. Use the detail page's
**Aliased From**, **Aliases To** and alias diagram to check routing relationships
before changing them; see [Aliases](../concepts/entities.md#aliases).
Options provides a separate **Properties Reference** for supported option keys
and defaults. Guide buttons retain their full accessible names when displayed
as book-only controls on small screens.

Host deletion removes its endpoint approval history. It is rejected while a
password rotation, active rotated credential, unresolved delivery or credential
retirement is present. Other retained records can also prevent deletion; a
failed deletion leaves the Host and its associations unchanged.

### Change Log

The **Change Log** records Destination settings and Host changes made through
authenticated Master session actions, with the user and time of each successful
change. Host entries distinguish allocation, removal, priority changes, global
enable/disable and global deletion. Copying a Host into a Destination or copying a
Destination also records the resulting Host allocations. Backup imports through
the API record allocations with an `API/<client ID>` actor, never the API secret.

An enable/disable or deletion of a shared Host appears in every Destination
associated with it at the time of the action, not only the Destination from which
the action was requested. Entries retain the Host ID, nickname, address and
Destination-specific priority, so removing or deleting the Host does not erase
that identity. These snapshots do not include Host credentials.

Host events show **vs Previous** only: comparing an association or a global Host
state with the current Destination settings would be misleading. Ordinary
Destination settings retain both comparison tabs. Unchanged priorities/states and
failed actions do not create Host-change entries. Changes made by other means
are not recorded and cannot be reconstructed.
Actions by the anonymous user and actions listed in the `dontRecordActions`
setting of the `[Server]` section are not recorded. If the database cannot record an entry, the failure is logged
and the completed configuration change is kept.

### Transfer Timeline search

The destination's **Timeline** has a shared **Search transfers** box for Chart and
Table views. It filters as you type, ignoring case, by target filename/path,
label (`cycle-product-type`), status code or host name. Enter one word or phrase,
for example `GENFO`, `.grib`, a host name, or `RETR` for retrying transfers.
Other status codes include `DONE`, `EXEC` and `STOP`.

The **i** button beside the box explains the search with examples. Matching is
literal: wildcards, regular expressions and comma-separated lists are not
supported. Clear the box or use **×** to restore all transfers. The matching count
is shown in both views; switching views keeps the search, and CSV exports only
matching transfers. Changing the search resets chart zoom.

### Transfer tries

Choose **Cols → Custom → Tries** to show the number of attempts to reach each
transfer's current status, using the same count as the destination timeline:
requeues plus one. A value of **1** means no requeue. The column supports numeric
sorting and is hidden by default; it is available only in Custom mode.

### Delivered filename

**Target** remains the requested filename. Host settings can change the filename
or path actually used by a delivery module. The transfer detail page shows
**Delivered name** when the module reports a different name after successful
delivery. It is shown only for transfers whose current status is **DONE**.
The display falls back to **Target** when no different name is recorded.
Comparison is exact and case-sensitive; names are not inferred from comments.

In the destination queue, choose **Cols → Custom** and enable **Delivered**
to display it immediately after **Target**. The column is not included in Auto, All, Compact or Small modes.

Use `delivered=*/in/*` to search this field, or combine it with other conditions,
for example `target=*.dat delivered=archive/* case=i`. Wildcards, quoting and
`case=` work as for `target=`. The same filter applies to transfer rows, counts
and filtered basket selection. Only **DONE** transfers match `delivered=`.
When their stored delivered name is NULL, `delivered=` searches **Target** instead.
Sorting uses the same effective filename. This does not change stored values.
Failed, queued, running and other non-DONE transfers show an empty Delivered
value and do not match a delivered filename filter, even if a name from an earlier attempt remains
stored. DONE transfers without a reported name use the Target fallback;
unrecorded remote filenames cannot be recovered.

The field describes the latest delivery attempt, not a history of remote names.
It is cleared when a new Mover delivery attempt starts and populated on success.
Only successful delivery reports populate this field.

The delivered name is stored with the transfer record. The text field is
not indexed. Searching or sorting it can cost more on large result
sets; destination and time/status filters still constrain the existing queries.

### Searching on the metadata of the files

The producer can attach `key=value` metadata to each file (for example `stream`,
`type`, `time`, `step`). Use `meta.<name>` rules in the search box to select the
transfers whose file carries matching metadata:

```
meta.stream=oper meta.type=fc meta.step>=24 meta.step<=48
```

- Operators: `=`, `!=`, `>`, `>=`, `<`, `<=`. All rules must match, and they combine with the other conditions
  (`target=`, `ts=` and so on). At most eight `meta.` rules can be used.
- `=` and `!=` accept `*` and `?` wildcards and ignore case. A number also equals its zero-padded form (`meta.step=24` finds `024`).
- `>`, `>=`, `<` and `<=` compare numbers; files whose value is not a number never match.
- `!=` also matches files that do not have the attribute at all.
- The visual query builder has a "Metadata" row for the same rules.

The Data Portal offers the same search in each destination (**Metadata search**) and the Client REST API
as `GET /ecpds/data/search/<destination>?q=<rules>&from=<date>&to=<date>&limit=<n>` (see [Data Portal REST Routes](../use-cases/data-portal-rest-api.md#search-by-metadata)). The search covers
the most recent days only, seven by default and at most `[DataFileAccess] searchMaxDays` days (default 31, upper
limit 366), and returns at most `[DataFileAccess] searchMaxResults` files (default 1000, upper limit 10000).

