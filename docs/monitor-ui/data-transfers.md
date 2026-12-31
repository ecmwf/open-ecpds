# Data Transfers

The **Data Transfers** page lists individual transfer requests from all
destinations in one place. Use it to answer questions such as "Which transfers are running
right now?", "Which transfers failed today?" or "Where is the file called `forecast_00.grib`?".

A **data transfer** is one request to move one data file, either to a remote site
(dissemination) or from a remote source (acquisition). Several data transfers can point to the
same data file, for example when two destinations receive the same product. See
[Entities](../concepts/entities.md#data-files-and-data-transfers) and the
[Glossary](../glossary.md).

Open the page from **Transmission → Data Transfers** (URL path `/do/transfer/data`).
To see the transfers of a single destination only, use the destination page instead
(see [Destinations](destinations.md#filtering-the-queue)).

## Who can open the page

Access is decided by the **Web Categories** assigned to your Web User. Each category grants a
list of Web Resources, and each resource is a URL path
(see [Users & Access Control](users.md)). You can open a page when one of your categories
grants its path.

| What you want to do | Path that your category must grant |
|---|---|
| Open the list | `/do/transfer/data` |
| Use the search box, the query builder and the type filter | `/do/transfer/history` (in addition) |
| Open the detail page of a transfer | `/do/transfer/data/<id>`, and read access to the transfer's destination |
| Delete, download, requeue, interrupt or schedule a transfer | The matching destination operation path (see [Actions](#actions-on-a-transfer)) |

If you may open the list but not `/do/transfer/history`, the search form is not displayed:
you see the status tabs and the table only. If a transfer belongs to a destination you may not
read, the detail page reports "not found".

## Choose what to list

The page shows one **status** on one **date** at a time.

### Date

The row of date buttons at the top lists today and the eight previous days. All times on the page
are in UTC (Coordinated Universal Time). The date selects transfers by the *product date* of
the file, which can differ from the day on which the transfer is scheduled. The **Sched. Time** column
therefore always shows the full scheduled date and time.

### Status tabs

The coloured status buttons are in three groups. The default status is **Transferring**.
The status buttons follow the transfer life cycle described in
[Data transfer lifecycle](../architecture/data-transfer-lifecycle.md).

| Group | Button | Internal code | Meaning |
|---|---|---|---|
| Submission | **Arriving** | `INIT` | The file is being uploaded to the data store (push mode). |
| Submission | **Preset** | `SCHE` | The file will be retrieved later (fetch mode); it waits for the Data Retrieval Scheduler. |
| Submission | **Fetching** | `FETC` | The Data Retrieval Scheduler is retrieving the file now. |
| Processing | **StandBy** | `HOLD` | The transfer was submitted with the standby option. The Data Transfer Scheduler ignores it, so it waits to be downloaded from the Data Portal. |
| Processing | **Queued** | `WAIT` | The transfer waits until its scheduled time and for the Data Transfer Scheduler to pick it up. |
| Processing | **Transferring** | `EXEC` | The file is being sent to the remote site. |
| Processing | **Done** | `DONE` | The transfer completed (sent to the remote site, or downloaded from the Data Portal). |
| Failure handling | **ReQueued** | `RETR` | An error occurred that is not unrecoverable, so the transfer was queued again for a retry. An operator can also requeue a transfer by hand. |
| Failure handling | **Stopped** | `STOP` | The transfer was stopped by an operator, by an unrecoverable error, or because the maximum number of retries was reached. |
| Failure handling | **Failed** | `FAIL` | The delivery to the remote site failed. |
| Failure handling | **Interrupted** | `INTR` | Processing was interrupted, for example by a restart of the destination or of OpenECPDS. |

Click the information button (a circle with an "i") next to the tabs to show this legend
inside the page.

### Automatic refresh

The buttons on the right (**Off**, **30s**, **1m**, **5m**, **10m**) reload the page at the chosen
interval. The default is **Off**.

## The transfer table

| Column | Meaning |
|---|---|
| **Destination** | The destination that owns the transfer. It is a link when you may open the destination. |
| **Transfer Host** | The host used for the delivery. A dash means that the transfer was not sent to a remote host (for example a Data Portal download). Hover over the name to see which Data Mover carried the transfer. |
| **Sched. Time** | The scheduled date and time (UTC) of the transfer. |
| **Target** | The requested file name. Click it to open the transfer detail page. A red name means that the transfer was deleted. Hover over it to see the file size. |
| **Delivered** | The file name recorded after a successful delivery. Hidden by default (see below). |
| **%** | Progress, from 0 to 100. |
| **Mbits/s** | Transfer rate in megabits per second. A dash means that the rate does not apply, and `< 0.01` means that some bytes were transferred but too slowly to give a rate, which is normal for a very small file (the time is the connection, not the data). Hover over the value for the exact rate. |
| **Prior** | Priority of the transfer, from 0 to 99. |

Click a column title to sort. The page-size menu offers 10, 25, 50, 100 or 250 rows.

The **Cols** menu (labelled **Auto** at first) controls which columns are shown:

| Mode | Effect |
|---|---|
| **Auto** | Hides columns on narrow screens. |
| **All** | Shows every column. |
| **Compact** | Hides **Transfer Host**, **Sched. Time**, **Mbits/s** and **Prior**. |
| **Custom** | Lets you tick the columns to show. **Destination** and **Target** are always shown. **Delivered** is only available here. |

### Delivered

**Target** is the name that was requested. **Delivered** is the name that the transfer module
reported after a successful delivery. It is filled only for **Done** transfers. For other statuses it is empty.
When no different name was recorded, it shows the Target. For examples and details, see
[Delivered filename](destinations.md#delivered-filename).

## Search and filter

The search form is shown to users who hold the `/do/transfer/history` path (see
[Who can open the page](#who-can-open-the-page)). The search applies to the selected status and date.

Type in the search box and press **Search** (or Enter). A word without a prefix
matches the **Target** name. Wildcards are `*` (any number of characters) and `?` (exactly one
character). Examples:

| Search text | Finds |
|---|---|
| `forecast*` | Targets that start with `forecast`. |
| `target=*.grib2 size>=10mb` | GRIB2 files of at least 10 MB. |
| `source=/tmp/* case=i` | Source paths that start with `/tmp/`, ignoring upper and lower case. |
| `asap=yes expired=no` | Urgent transfers that have not expired. |
| `mover=mover1 method=Sftp` | Transfers carried by the Data Mover `mover1` using the transfer method `Sftp`. |

The supported keywords are `target`, `delivered`, `source`, `ts` (transfer size, numeric),
`size` (file size, with the units `b`, `kb`, `mb` and `gb`), `priority` (0 to 99), `groupby`,
`identity`, `checksum`, `mover`, `method`, and the yes/no flags `replicated`, `asap`, `deleted`,
`expired`, `proxy` and `event`. Comparison operators for numeric keywords are `=`, `>`, `>=`, `<`
and `<=`. Put a value between double quotes when it contains a space or an equals sign. Add
`case=i` for a case-insensitive search (the default is case-sensitive).

The full syntax is described in [Filtering the queue](destinations.md#filtering-the-queue). The
syntax help of this page does not list the `meta.` rules for searching on the metadata of the files; they are
described, for the destination page, in
[Searching on the metadata of the files](destinations.md#searching-on-the-metadata-of-the-files).

Other controls in the form:

- **Type** menu (tag icon): limits the list to one category of destinations. The first entry is
  **All Categories**. The other entries depend on how your destinations are categorised, for example
  **All Acquisition** or **All Dissemination**. Choosing an entry reloads the page.
- **Filter** button: opens a visual query builder with one field for each keyword. A live preview
  shows the search text it builds. **Apply & Search** runs it and **Clear** empties it. A badge on
  the button shows how many conditions are set.
- Information button (a circle with an "i") next to **Filter**: shows a short syntax summary.

If the search text is not valid, a red message explains the error and repeats the rules. If nothing
matches, the page shows "No Data Transfers found. Default search is by target."

### Task: find all failed transfers of today for one file name

1. Open **Transmission → Data Transfers**.
2. Click today's date in the date row.
3. Click **Failed**.
4. Type part of the file name followed by `*`, for example `forecast*`, and press Enter.
5. Click a **Target** to open the detail page and read the reason (see the next section).

## Transfer detail page

Click a **Target** to open the page `/do/transfer/data/<id>`. The page title shows the transfer
number and its destination. A button with an arrow at the left of the header returns to the list
(shown when you may open the list).

### Actions on a transfer

The buttons in the header appear only when your categories grant the matching path. On narrow screens
they are collected under a three-dot menu.

| Button | What it does | When it is available |
|---|---|---|
| **Delete** | Opens a confirmation page to delete the transfer. | Disabled ("Already deleted") when the transfer is deleted. |
| **Download** | Downloads the data file. | Disabled when the file cannot be downloaded. |
| Inspect (eye icon) | Opens the [File Inspector](data-files.md#file-inspector). | When the file can be inspected. |
| **Schedule Now** | Makes the transfer eligible to start now instead of at its scheduled time. | Only for **Queued** or **ReQueued** transfers whose scheduled or queue time is still in the future. |
| **Requeue** | Puts the transfer back in the queue for a new attempt. | Only when the transfer can be requeued and the destination has at least one active dissemination host. |
| **Interrupt Retrieval** | Stops a retrieval that is in progress. | Only for **Fetching** transfers. |

### Sections of the page

| Section | Content |
|---|---|
| Progress bar | Progress in percent, duration and rate. For **Arriving**, **Fetching** and **Transferring** transfers the values refresh every 3 seconds, and a **Live** badge appears. |
| **Transfer Details** | Transfer ID, Data File ID, destination, status, dissemination host, Data Mover, whether the transfer is on a proxy, **Target**, **Delivered name**, bytes sent, size, product, product time, and the flags **Expired**, **Deleted**, **Replicated** and **Backup**. The **Comment** shows the last message recorded for the transfer (for example the error text). **Original** shows the original name of the file. |
| **Times (UTC)** | Scheduled time (labelled **Initial Sch. Time** after a requeue), **ASAP**, earliest and latest times, start time, retry time, finish time, expiry date and the predicted and target times. |
| **Statistics** | Socket statistics of each network connection used by the transfer, grouped by attempt, for retrieval and for dissemination. Each row shows the duration, round-trip time (RTT), bytes sent and received, delivery rate and related TCP values. The help button in the section explains how the values are collected. |
| **Delivery trace** | What the transfer module reported about the delivery attempts (the most recent first, up to 20): for each, whether it failed, when, the protocol and the transfer server, and the trace text (protocol library lines, negotiated algorithms, authentication methods tried, steps with their time in milliseconds, how it ended, socket statistics). Recorded for the failed attempts (host option `ectrans.trace`: `off`, `failures`, `all`), SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth only, kept 14 days. Shown only to users who may open the destination's unsuccessful-transfers page. |
| **Transfer History** | The events of this transfer, one row for each status change: **Err** (OK or Err), **Event Time**, **Status**, **Transfer Host** and **Comment**. A user icon on a status means that a person triggered it. This is the first place to look when a transfer failed. |
| **Transfers for this identity** | Other transfers of the same identity, so you can compare with earlier deliveries. The identity is the target name by default; destinations can remove dates and times from it so that recurring files share one identity. |
| Storage lifecycle | The storage policies that apply to the data file, and the dates until which the file can be requeued and from which copies can be removed. |

### Task: find out why a transfer failed

1. Open **Transmission → Data Transfers**, select the date, and click **Failed** (or **Stopped**).
2. Click the **Target** of the transfer.
3. Read the **Status** and the **Comment** in **Transfer Details**. The comment holds the last error message.
4. In **Transfer History**, find the rows whose **Err** value is **Err**. Read their **Comment** column
   to see what happened at each attempt and on which host.
5. Check **Statistics** if the error looks like a network problem (connections that closed early, long
   round-trip times).
6. Open the host (click its name) to check its configuration or run the network report; see
   [Transfer Hosts](hosts.md#network-report).
7. If the cause is fixed, click **Requeue** to try again.

### Task: read the delivery trace of a failed transfer

1. Open the transfer and scroll to the **Delivery trace** card. Each entry is one delivery attempt.
2. Read the trace text of the most recent failed entry: the last lines say how the attempt ended, and the step times
   show where the time was spent (for example a slow connection or a refused login).
3. If the card shows "No delivery trace is stored for this transfer", the host option `ectrans.trace` is `off`, the
   module is not one of those listed above, the transfer succeeded (only failures are recorded by default), or the
   trace is older than 14 days. Set `ectrans.trace=all` in the **Properties** of the host and retry the transfer.
4. If the card shows "The delivery traces of this destination are shown to the users who may open its unsuccessful
   transfers", ask an administrator to grant your category the path `/do/monitoring/unsuccessful/<destination>`.

### Task: send a waiting transfer immediately

1. Open the transfer, which must be **Queued** or **ReQueued**.
2. Click **Schedule Now**. The button is only active when the transfer is scheduled in the future.

## Related pages

- [Transfer History](transfer-history.md): the event log of a destination.
- [Destinations](destinations.md): the queue of one destination, bulk operations and metadata search.
- [Data transfer lifecycle](../architecture/data-transfer-lifecycle.md): all statuses and how a transfer moves between them.
