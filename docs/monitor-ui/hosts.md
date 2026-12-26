# Transfer Hosts

A **host** describes one remote system that OpenECPDS connects to. It combines a host name or
IP address, a transfer method (the protocol), login credentials, a directory rule and limits for
retries and connections. A destination uses its hosts to deliver files (dissemination
hosts) or to collect files (acquisition hosts). See [Host Types](../concepts/host-types.md) for
the six host types and [Glossary](../glossary.md) for the terms.

Open the host pages from **Transmission → Transfer Hosts** (URL path `/do/transfer/host`).

## Who can use the pages

Access is decided by the **Web Categories** assigned to your Web User. Each category grants
URL paths (see [Users & Access Control](users.md)).

| Path granted by one of your categories | What it allows |
|---|---|
| `/do/transfer/host` | Open the host list and the host detail pages. |
| `/do/transfer/history` (in addition) | The full host list (search, filters and **Type** menu) and the host actions **Duplicate**, **Clean Options** and **Reset Stats**. |
| `/do/transfer/host/edit/` | Create, edit and delete hosts. |
| `/do/transfer/host/edit/getOutput/` | Open the Acquisition Console. |

Without the `/do/transfer/history` path, the list shows only the hosts that are authorised for your Web User,
with no search box and no filters. The **Change Log** button is also hidden for Proxy hosts.

## Host list

![Host List](img/hosts.png)

Each row is one host.

| Column | Meaning |
|---|---|
| (flag) | The country flag of the host's location. A grey globe means that no location is known. Hover over the flag to see the location text. |
| **Host** | The nickname of the host, with the following markers. The host identifier is shown in grey after the nickname when it differs from it. |
| **Hostname/IP** | The DNS name or IP address used for the connection. |
| **Transfer Group** | The transfer group of the host. It decides which Data Movers can reach the host. See [Data Files & Infrastructure](data-files.md). |
| **Network** | The network label of the host: Internet, RMDCN, Leased Line, LAN or ECaccess. |
| **Destinations** | The destinations that use the host. One destination is shown as a link. When there are several, a menu shows how many; open it to pick one. **none** means that no destination uses the host. |

Markers shown in the **Host** column:

| Marker | Meaning |
|---|---|
| Red crossed circle, and a struck-through name | The host is disabled. |
| Icon after the name | The host type: paper plane (Dissemination), cloud download (Acquisition), database (Source), copy (Replication), archive (Backup), double arrow (Proxy). Hover over the icon to see the type. |
| Blue **method** badge | The transfer method, for example `Sftp`. |
| Yellow triangle | The Properties of the host contain unrecognised options (see [Host Options](../concepts/host-options.md)). |
| Folder | A Directory rule is set. |
| Braces `{}` | A JavaScript is configured in the options. |
| Grey text under the name | The comment of the host. |

Click a column title to sort. The page-size menu offers 10, 25, 50, 100 or 250 rows. The **Cols** menu
(**Auto**, **All**, **Compact**, **Small** and **Custom**) selects which columns are shown;
**Compact** hides **Transfer Group** and **Network**, and **Small** shows only the icon and the host.

### Search and filters

The search form is displayed when your categories include `/do/transfer/history`.

A word typed without a prefix matches the host **nickname**. Wildcards are `*` (any number of
characters) and `?` (exactly one character). Combine several terms with spaces. Values with a
space or an equals sign need double quotes. By default the search is case-sensitive;
add `case=i` to ignore case.

| Keyword | Matches | Example |
|---|---|---|
| `nickname=` | The nickname. | `nickname=Test_0?` |
| `hostname=` | The host name or IP address. | `hostname=*.example.org` |
| `method=` | The transfer method name. | `method=*Ftp` |
| `id` | The host identifier, as a number. Operators `=`, `>`, `>=`, `<`, `<=`. | `id>=100` |
| `login=` | The login name. | `login=ecpds*` |
| `dir=` | The Directory text. | `dir=*/in/*` |
| `comment=`, `email=` | The comment, or the notification address. | `comment=*backup*` |
| `options=` | The Properties and JavaScript text. | `options=*mqtt*` |
| `enabled=` | `yes` or `no`. | `enabled=no` |

Example: `hostname=*.example.org method=*Ftp enabled=yes case=i`.

The **Type** menu (tag icon) next to the search box limits the list to one host type. The **Filter**
button opens a query builder with one field for each keyword and these extra filters, which work
independently of the search text:

- **Group**: one transfer group.
- **Label**: one network label.
- **Compression**: hosts that use a given data compression method.
- **Properties editor**: any, or only hosts whose properties have errors.
- **Directory editor**: any, or only hosts whose Directory is set.
- **JavaScript editor**: any, or only hosts that have a JavaScript.

A badge on the **Filter** button counts the active conditions. **Clear** removes them and
**Apply & Search** runs the search. The information button next to **Filter** shows the syntax.

### Map

Click **Map** (next to **List**) to see the hosts on a world map. A host appears at the location
recorded for it (see [Location](#location)). Close hosts are grouped into a numbered circle; click it
or zoom in to separate them. The filters and the search of the list also apply to the map.

| Marker | Meaning |
|---|---|
| Blue circle | Dissemination host. |
| Green circle | Acquisition host. |
| Orange circle | Source host. |
| Grey circle | Disabled host (any type). |
| Cloud badge (AWS, Google, Azure) | A host that is served by one of these public clouds. |

Click a marker to open a side panel with the nickname, identifier, host name, network, method, location and
comment of the host, and a button **Open host page**. Click a group to list its hosts.

![Hosts on the map](img/hosts-map.png)

### Task: find all disabled SFTP hosts

1. Open **Transmission → Transfer Hosts**.
2. Type `method=*Sftp enabled=no` in the search box and press Enter.
3. Disabled hosts show a red crossed circle. Click a nickname to open the host.

## Host detail

![Host Detail](img/host-detail.png)

The header shows the nickname, the type badge and the method badge. Click the type badge to list all hosts of the same type,
or the method badge to list all hosts that use the same method. For an Acquisition host, a warning badge **Size verification
bypassed** appears when the options of the host bypass size verification.

The header buttons (collected in a menu on narrow screens) are:

| Button | What it does |
|---|---|
| Arrow | Back to the host list. |
| House | The host main page. A badge shows when the Properties contain errors. |
| **Create Host**, **Edit Host**, **Delete Host** | Open the forms described below. Available with `/do/transfer/host/edit/`. |
| **Duplicate Host** | Creates a copy of the host. You can give a nickname for the copy. For Dissemination, Acquisition and Proxy hosts, you can also choose a destination to which the copy is attached; the menu proposes the related destinations first. |
| **Change Log** | Shows the changes made to the host (see below). |
| **Acquisition Console** | For Acquisition hosts only (see below). |
| **Network Info** | Opens the [network report](#network-report). |
| **Module Guide** | Opens the reference of the options of the host's transfer module. |
| **Clean Options** | After confirmation, removes the option values that equal the default values from the host's Properties. |
| **Reset Stats** | After confirmation, permanently resets the transfer statistics of the host. |

The page is divided into sections.

| Section | Content |
|---|---|
| **Identity** (top) | Hostname/IP, label, login, transfer group, a masked password (`****`), **Max Connections** and the **Filter Name** (data compression). |
| **Location** | Latitude and longitude, whether they were found automatically or set by hand, and the estimated location with its country flag. See [Location](#location). |
| **Directory** | The rule that says where files are read from or written to on the remote system. Its meaning depends on the host type; see [Host Directory](../host-directory/index.md). **Test on Server** runs the rule with the same connection settings as a real transfer (available for Acquisition and Dissemination hosts). |
| **Options** | The Properties (`key=value` lines for the transfer module) and an optional JavaScript. **Module Guide** documents the options; **Memory Estimator** is available for S3 and Azure hosts and estimates the peak memory that an upload needs for the current options. |
| **Acquisition Console** | Acquisition hosts only: a preview of the last acquisition run and a **Running** or **Idle** badge. **Open Console** opens the full console. |
| **Statistics** | Retry frequency, total data sent, connections, total time taken, retry count and bandwidth in Mbits/s. |
| **Monitoring** | Check, check time and frequency, acquisition time and frequency, notification settings and whether the host is valid. |
| **Destination(s) using this Host** | The destinations that use the host, each with a link. A rotate-credential icon links to the password rotation of the destination when you are allowed to use it. |

The meaning of the Properties is given in [Host Options](../concepts/host-options.md), and each
protocol is described in [Transfer modules](../transfer-modules/index.md).

### Location

OpenECPDS shows each host on the map and on the network report. There are two modes.

- **Automatic**: OpenECPDS looks up the location of the host's name or IP address (GeoIP lookup). The result
  is only an estimate.
- **Manual**: you give the latitude and longitude, or click a point on the map in the edit form. Manual
  coordinates are always used as they are.

## Create or edit a host

Use **Create Host** or **Edit Host**. The form has these groups of fields.

| Group | Fields |
|---|---|
| **Identity** | **ID** (set at creation), **Comment**, **Type** (Dissemination, Acquisition, Source, Replication, Backup or Proxy), **Label/Network** (used only for the display in the monitor), **Transfer Group** (the Data Movers from which the host can be reached). |
| **Connection** | **Transfer Protocol** (the transfer method), **Hostname/IP** (DNS name, IPv4 or IPv6 address), **Nickname** (required; letters and digits, with `-`, `_` or `.` between them, 128 characters at most; it is the name shown on the destination page), **Login** and **Password**. |
| **Throughput** | **Max Connections** (parallel connections allowed at one time on this host), **Retry Count** (consecutive unsuccessful transfers allowed before the next host is used and this host is declared not valid), **Retry Frequency** (time to wait before a failed transfer is retried on this host), **Data Compression**. |
| **Directory** | The directory rule, as Plain Text, JavaScript or Python, with **Test on Server** and the **Directory Guide**. See [Host Directory](../host-directory/index.md). |
| **Options** | **Properties** and **JavaScript**, each with a **Format** button, and the **Module Guide**. |
| **Location** | **Automatic Location** (tries to find the latitude and longitude from the IP address) or manual values with **Pick on map**. |
| **Monitoring** | **Check** (tests the host regularly by transferring a temporary test file), **Check Frequency** (delay between two checks), **Check Filename** (name of the test file), **Notify Once** (notify only once for consecutive errors), **Acquisition Frequency** (for acquisition hosts, delay between two listings of remote files). |
| **Notifications** | **Owner**, **Mail Address** (one or more addresses separated by `;`), **Mail on Success**, **Mail on Error**. |
| **Status** | **Enabled**: a disabled host is never used. |

**Max Connections** applies separately to each destination by default. To share the limit
between all destinations of the same Master, set `ectrans.sharedConnectionLimit="true"` in the
Properties. The limit of the destination still applies.

Save with the button at the bottom of the form. Changes to a host are recorded in its change log.

### Delete a host

**Delete Host** opens a confirmation page that lists the destinations that are affected. Click
**Permanently Delete** to proceed. A host cannot be deleted while a password rotation or other
credential work is active or pending for it. Finish or cancel that work first.

## Change log

**Change Log** lists each change with the date and time, the Web User who made it, and the
differences. Choose **vs Previous** to compare a change with the version before it, or **vs Current**
to compare it with the host as it is now. The page size can be 2, 5, 10, 25, 50, 100 or 250.

## Acquisition Console

For Acquisition hosts, **Acquisition Console** shows the output of the last acquisition run:
the **process output** (what the listing script or the transfer module wrote while it ran on the Data Mover) and the
**listing output** (each file that was found, matched and queued). The console can start a run
(**Run Now**) or cancel a run that is in progress. **Run Now** is disabled while the acquisition
scheduler cannot work, for example when no associated destination is active and running. See
[Acquisition Directory](../host-directory/acquisition.md).

## Network report

**Network Info** (opened from the host detail page) runs an MTR report (a combination of traceroute
and ping) and an Nmap port scan from the OpenECPDS server to the host. It shows the network path hop
by hop, with packet loss and round-trip time for each hop. This helps you to see where a connection
problem starts without leaving the Monitor.

| View | Content |
|---|---|
| **Raw** | The plain text output. |
| **Chart** | The latency and the loss of each hop. |
| **Map** | The route on a world map. The hop locations come from IP geolocation and are approximate. |

**Refresh** runs the report again and **Copy** copies the text.

![Network report](img/host-report.png)

### Task: find out why a host cannot be reached

1. Open the host from the host list.
2. Check the header: a red crossed circle means that the host is disabled.
3. Open **Network Info** and read the first hops. High loss on one hop and all the following hops shows where the
   path breaks.
4. In **Statistics** and **Monitoring** of the host page, read the retry count and whether the host is valid.
5. Open the destination from **Destination(s) using this Host**, and look at the host status there
   (see [Destinations](destinations.md#host-activity-and-discovery)).
6. For an Acquisition host, open the **Acquisition Console** to read the error of the last run.
7. To see what happened during each delivery attempt (protocol messages, authentication methods tried, time of each
   step), open a failed transfer and read its **Delivery trace** card (see [Data Transfers](data-transfers.md#sections-of-the-page)).
   By default only failed attempts are recorded. Set `ectrans.trace=all` in the **Properties** of the host to record successful
   attempts too, or `ectrans.trace=off` to record nothing.
