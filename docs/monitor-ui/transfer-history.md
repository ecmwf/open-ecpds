# Transfer History

The **Transfer History** page is the event log of one destination. Each time a transfer changes
status (for example from **Queued** to **Transferring**, or from **Transferring** to **Failed**),
OpenECPDS records an event with the time, the new status, the host involved and a comment. This page
lists those events for one destination and one day.

Use it to audit what a destination did, or to find out what happened at a given time. To look
at the transfers themselves (one row per transfer, not one row per event), use
[Data Transfers](data-transfers.md) or the destination page ([Destinations](destinations.md)).

Open the page from **Transmission → Transfer History** (URL path `/do/transfer/history`). The destination page
also has a Transfer History button (clock icon) in its header, which opens this page for that destination.

![Transfer History](img/transfer-history.png)

## Who can use the page

Access is decided by the **Web Categories** assigned to your Web User (see
[Users & Access Control](users.md)).

| Your categories grant | What you see |
|---|---|
| The page path `/do/transfer/history` and the Data Transfers path `/do/transfer/data` | Every destination. Event times are links to the event detail page. Status badges show the user who triggered a change. |
| The page path `/do/transfer/history` and read access to some destinations only | Only those destinations are offered in the destination search. The list is limited to events recorded from the scheduled time of each transfer onward. Event times are not links. |

If you choose a destination that you may not read, the page answers "not found" (HTTP 404); the list of events answers
"forbidden" (HTTP 403).

## Choose a destination and a day

1. Type the start of a destination name (or a word from its comment) in the **Search destination...** box. A list
   of matching destinations opens.
2. Pick one with the mouse, or with the arrow keys and Enter. The page reloads for that destination.
   You can also type a full name and click **Search**.
3. Click one of the date buttons above the table to choose a day. The row lists today and the eight previous days.
   All times are in UTC.

The **x** button next to **Search** clears the destination. The destination is remembered while you stay signed in:
when you return to the page without choosing, the last destination is shown again. When none was chosen
yet, the first destination available to you is used.

### History Date and Product Date

The menu on the left of the page (or the page header on small screens) offers two ways to choose events for the selected day:

| Mode | Events shown |
|---|---|
| **History Date** (default) | Events recorded on the selected day. |
| **Product Date** | Events of the transfers whose file has the selected day as product date, whenever the events were recorded. |

## The event table

| Column | Meaning |
|---|---|
| **Error** | A green **OK** badge when the event is normal, a red **Err** badge when it records an error. |
| **Event Time** | The time of the event (UTC). It is a link to the event detail page when your categories allow it. |
| **Status** | The status of the transfer after the event, as a coloured badge (see below). A person icon means that a user triggered the change. Hover over the badge to see who. |
| **Transfer Host** | The host involved in the event. It is a link when you may open the host. |
| **Comment** | A message describing the event, for example the error text of a failed delivery. |

Click **Error**, **Event Time**, **Status** or **Transfer Host** to sort. The default order is the newest event first.
The page-size menu offers 10, 25, 50, 100 or 250 rows.

The columns menu (labelled **Auto** at first) controls which columns are shown:

| Mode | Effect |
|---|---|
| **Auto** | Hides **Error** on medium screens, and **Error** and **Transfer Host** on small screens. |
| **All** | Shows every column. |
| **Compact** | Hides **Error** and **Transfer Host**. |
| **Custom** | Lets you tick the columns to show. **Event Time** and **Status** are always shown. |

Your choices for the page size and the columns are saved in the browser.

### Status badges

| Colour | Statuses |
|---|---|
| Green | **Done** |
| Blue | **Arriving**, **Fetching**, **Transferring** |
| Yellow | **Preset**, **StandBy**, **Queued**, **ReQueued** |
| Red | **Failed** |
| Grey | **Stopped**, **Interrupted** and any other status |

The meaning of each status is given in
[Data transfer lifecycle](../architecture/data-transfer-lifecycle.md) and in the
[status table of Data Transfers](data-transfers.md#status-tabs).

## Event detail page

Click an **Event Time** to open the page `/do/transfer/history/<id>`. It shows:

| Field | Meaning |
|---|---|
| **Event Time** | When the event was recorded. |
| **Status** | The status after the event. |
| **Error** | Yes or No. |
| **Sent** | The number of bytes sent at that point. |
| **Comment** | The full message. Links in the message open the related page. |
| **Data Transfer**, **Data File**, **Transfer Host** | Links to the related records, when you may open them. |

The **Full Transfer History** link at the bottom returns to the list for the same destination and day.

## Delivered filename

The **Delivered** column of the transfer list is described in
[Data Transfers](data-transfers.md#delivered) and in
[Delivered filename](destinations.md#delivered-filename).

## Task: find out what happened to a destination yesterday at 14:00

1. Open **Transmission → Transfer History**.
2. Type the destination name and pick it from the list.
3. Click yesterday's date.
4. Sort by **Event Time** if needed, and go to the 14:00 rows.
5. Look for rows with a red **Err** badge in **Error** or a red **Failed** badge. Read the **Comment**.
6. Click the **Event Time** to see the full message, then follow **Data Transfer** to open the transfer.
