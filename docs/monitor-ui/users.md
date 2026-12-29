# Users & Access Control

Access Control separates three kinds of identity:

- **Data Users** (`IncomingUser`) — external users who access data through the Data Portal
- **Web Users** — operators and administrators who access the monitoring interface
- **API Clients** — applications using the Master REST API with service permissions

Access is further controlled by **Web Categories**, **Data Policies** and **Web Resources**.

All pages of this chapter are in the **Access Control** section of the menu (`/do/user`). The section, and each
entry in it, is shown only to Web Users whose categories grant the matching URL path (see
[Web Resources](#web-resources)). The **Create**, **Edit** and **Delete** buttons of a page appear only when your
categories also grant the path of the corresponding edit action (for example `/do/user/user/edit/`).

| Menu entry | Path | Section of this page |
|---|---|---|
| **Web Users** | `/do/user/user` | [Web Users](#web-users) |
| **Rotation Grants** | `/do/user/rotationGrants/` | [Rotation Grants](#rotation-grants) |
| **Web Categories** | `/do/user/category` | [Web Categories](#web-categories) |
| **Web Resources** | `/do/user/resource` | [Web Resources](#web-resources) |
| **Web Events Log** | `/do/user/event` | [Event logs](#event-logs) |
| **Data Users** | `/do/user/incoming` | [Data Users](#data-users) |
| **Data Policies** | `/do/user/policy` | [Data Policies](#data-policies) |
| **Data Events Log** | `/do/user/history` | [Event logs](#event-logs) |
| **API Clients** | `/do/user/api` | [API Clients](#api-clients) |
| **API Events Log** | `/do/user/api/events` | [Event logs](#event-logs) |

The list pages share the same controls: a page-size menu (10, 25, 50, 100 or 250 rows), a **Cols** menu
(**Auto**, **All**, **Compact** or **Custom**, to choose the columns), a search box and a **Create** button.


## Data Users

Menu: **Access Control → Data Users** (`/do/user/incoming`). The page lists all Data Portal users. Each user has a
login, associated destinations (their accessible data), a portal service mode (**Standard Login**, **Open Access**
or **Self-Service**), and optional quotas and geo-blocking rules. For the meaning of the portal service modes and
of the `portal.*` options, see [Data Users](../use-cases/data-users.md).

Columns: **Data Login** (a warning icon marks users whose Properties contain errors), **Comment**, **Country**,
**Enabled**, **TOTP**, **Portal Service** and **Sessions** (the number of live sessions), then the action buttons.

Controls above the table:

- **Unassigned only**: shows only the users that cannot reach any destination (neither directly nor through a Data
  Policy). When this filter is on and you may delete Data Users, a **Delete All (n)** button appears; it deletes
  the listed users after confirmation.
- **Pending Registrations** (with a counter): shows the disabled Self-Service users that wait for approval.
- **Filter**: a query builder with the fields Destination, Policy, **Live session protocol**, Comment (wildcards
  `*` and `?`), Country, Enabled, Portal Service, TOTP and **Properties editor** (users with errors). **Apply & Search**
  runs the filter, **Clear** empties it, and a badge on the button shows how many conditions are set.
- The search box filters the login names in the list.

The **Live session protocol** selector shows only users with at least one
current FTP, SFTP, HTTPS/Data Portal, MQTT/MQTTS, WebDAV or S3 session matching
the selection. It combines with the other filters and is preserved in the page
URL. It checks current connections, not connection history, subscriptions or
protocol permissions. **Any** imposes no session requirement. Session counts
still include all protocols; reload the list to refresh the session snapshot.

To create a Data User, select **Create**, fill in the form and select **Process**:

1. **Data Login**: a unique name that starts and ends with a letter or digit. The form checks whether it is free.
2. **Portal Service**: **Standard Login**, **Open Access** or **Self-Service**.
3. **Comment** and **Country** (the country only selects a flag).
4. **Permissions**: **None** (the user cannot log in until permissions are added), **All** or **Read Only**.
5. **Enabled**, and for Standard Login either **External authentication** (the Master authentication provider checks
   the credentials) or **Or password** (a local password; **Generate** creates a random one). An existing password
   is never displayed; leave the field empty to keep it.
6. Under **S3 signing secret**, keep the current secret (**Leave unchanged**), set a separate S3 secret, or
   **Disable signed S3 access**.
7. Add **Data Policies**, **Permissions** and **Destinations** with the chooser lists (**Add**, **Add Selected**,
   **Select All**, **Remove All**; the **Presets** menu of the permissions offers **Add All** and **Read Only**).
   A user with no permission, or with no destination (direct or through a policy), is denied at login.
8. Optionally set the upload and download limits, the **Properties** (`portal.*` options, **Format** tidies the
   text, **Clear** empties it) and the **Authorized SSH Keys** for SFTP.

![Data Users](img/incoming-users.png)



## Data User Detail

Click a login to open the detail page (`/do/user/incoming/<login>`). It shows the portal settings, the
Data Policies, permissions and destinations of the user, the Properties and the authorized SSH keys, the live
sessions, the connection history and, for Self-Service users, the subscribers. The **Portal Service Guide** button
explains each portal service mode. The Properties editor accepts `portal.*` options to configure quotas, CORS,
branding, and path permissions. The edit and delete buttons of the page lead to the form described above and to a
delete confirmation page.

**Portal subscribers** (`/do/user/incoming/subscribers/<login>`). For a Self-Service user, the subscriber page lists the visitors who registered with their email
address, with their **Email**, **Name**, **Country**, **Status** and registration time (UTC). A subscriber is **Pending Email**
(the verification link has not been opened), **Awaiting Approval** (email verified, waiting for an administrator),
**Active** (can log in) or **Deactivated**. Use the activate and deactivate icons of the **Actions** column to change the
status, the delete icon to remove a subscriber for good, and **Create Subscriber** (email address and full name
required, country optional) to register a visitor yourself. **Back to Data User** returns to the user.


![Data User Detail](img/incoming-detail.png)


### Current Sessions

The Data User detail page includes a **Current Sessions** table showing all live portal connections for that user, updated each time the page is loaded.

| Column | Description |
|--------|-------------|
| **Session ID** | Internal session identifier |
| **Protocol** | Connection protocol: `https`, `sftp`, `ftp`, `mqtt`, `webdav` or `s3` |
| **Remote IP** | Client IP address |
| **Data Mover** | Which Data Mover is serving the session |
| **Subscriber** | Shown only for Self-Service Registration users. |
| **Start Time (UTC)** | When the session was opened (UTC) |
| **Duration** | Time the session has been open, measured by the Data Mover when it last reported the session (it can be up to a few seconds old) |
| **Downloads** | Active and total download stream counts in `active/total` format (e.g. `1/5`). The active count is shown in blue when non-zero. Tracked for HTTPS, SFTP, FTP, WebDAV and S3 sessions. |
| **Uploads** | Active and total upload stream counts (same format and protocols). |
| **Bytes In** | Accumulated bytes received from the client (uploads) |
| **Bytes Out** | Accumulated bytes sent to the client (downloads) |
| **Client** | Client software reported by the connection: `User-Agent` for HTTPS/WebDAV/S3, the SSH client version string for SFTP, the optional `CLNT` command value for FTP. Shown as a dash when not reported. |
| **Action** | **Disconnect session** button (shown to users who may edit the Data User). **Close All** above the table disconnects every session of the user after confirmation. |

#### Show Stuck filter

The **Show Stuck** button filters the table to show only sessions that are suspected to be stuck: HTTPS/HTTP sessions open for more than 30 seconds that have **never started any transfer stream**. Sessions with non-zero stream counts or non-HTTP protocols are never flagged.

!!! note
    Bytes and stream counts are tracked for **HTTPS/HTTP**, **SFTP**, **FTP**, **WebDAV**, and **S3** (incoming API) sessions. MQTT and other protocol sessions show zero.


## Web Users

Menu: **Access Control → Web Users** (`/do/user/user`). The page lists all monitoring interface users. Each user belongs to one or more categories that determine which destinations they can see and which management actions they can perform.

Columns: **Web Login**, **Comment**, **Enabled**, **Categories** and **Monitor** (a classification described below), then the action buttons.
Controls above the table:

- **Filter**: a query builder with **Enabled** (Any, Yes, No), **Properties editor** (Any, Has errors) and **Monitor status**
  (Any, Not a monitor user, Monitor - OK, Monitor - no destination). **Apply & Search** runs it and **Clear** empties it.
  The choice is remembered in your browser.
- **Monitor, no destination**: shows only the monitor users that have no destination category. A monitor user is a
  user whose categories are all from the monitoring set (`mstate`, `monitoring`, `transfers`, `requirements`),
  optionally with destination categories (`<destination> operations`). Such a user can open the monitoring pages but sees
  no destination. When this filter is on and you may delete Web Users, a **Delete All (n)** button appears; it deletes
  the listed users after confirmation.

For a full reference including authentication options and access-control details, see [Web Users](../use-cases/web-users.md).


![Web Users](img/web-users.png)

To create a Web User, select **Create** and fill in the form (**Process** saves it):

1. **Web Login**: the unique user name. It must start and end with a letter or digit and may contain single `.`
   separators (for example `john.doe`). The form tells you when the name is already taken.
2. **Password** (**Generate** creates a random one). It is used for local sign-in when no external authentication
   provider is active; when a provider is active, the provider checks the credentials and this password is not a fallback.
   An existing password is never displayed; leave the field empty to keep it.
3. **Comment** (free text, for example the full name) and **Enabled** (a disabled user cannot sign in).
4. **Associated Web Categories**: pick categories from the list and select **Add**. The **Presets** menu offers
   **Admin Users** and **Monitor Users** (the sets of categories of an administrator and of a monitoring-only user);
   for monitor users, also add at least one destination: tick the destinations and select **Add Selected**.
   **Remove All** empties the list. A user with no category cannot use the Monitor.
5. Under **AI & API access** and **Properties**, set the optional limits and `monitor.*` options described below.

Open a Web User (`/do/user/user/<uid>`) to inspect its assigned Web Categories.
The **Properties** field of the user holds optional `monitor.*` settings, written
one per line as `name = "value"`:
`monitor.shareFeedback` (show or hide the **Share Feedback** button) and, for the
user's [access tokens](../mcp.md#limits-of-a-web-user), `monitor.apiEnabled`,
`monitor.apiMaxConcurrent`, `monitor.apiMaxActiveTokens` and `monitor.apiMaxTokenDays`.
Setting `monitor.apiEnabled = "no"` refuses new access tokens and makes the user's
existing tokens stop working. Each option, its default and its limits are described
in [Web User Options](../concepts/web-user-options.md).

The page has an **AI & API Guide** button, which explains the tokens, their limits and the
traffic page, and an **AI & API Traffic** icon that opens the calls this user made with
access tokens, day by day (see [AI & API Traffic](data-files.md#ai-api-traffic); the same page
for all users is under **Data Storage**). Both are also on the edit page, next to the
**Properties** field where the limits are set.

The detail page also lists the **Access Tokens (AI & API)** of the user: the limits that apply,
the calls of the last 24 hours and, for each token, its name, creation, expiry, last use and status.
A token's secret is never shown: it is displayed once, to its owner, when it is created. Administrators
can revoke one token, or all the active ones (for example when a person leaves or a token leaks); the
clients stop working within a few seconds and the Master logs who revoked whose token. Administrators
cannot create a token for another user, because a token acts as its owner. The section is shown, and
the revoke buttons work, for the Web Categories that give access to the Monitor resource `/do/user/`
(administrators in the default setup). Viewing and revoking share that permission; to open the section
to others, add a resource such as `/do/user/user/apitokens/` to their category. The Master checks the permission
again before it lists or revokes anything.

On the edit page, the **AI & API access** fields set the limits of the user: whether tokens are allowed
(**Refused** disables them), the calls at the same time, the active tokens and the longest lifetime. They write
the `monitor.api*` lines of the **Properties** field, so both views stay in step.

Each Web User manages its own tokens from the user menu entry
**Access tokens (AI & API)** (`/do/mcptokens`, see [MCP](../mcp.md); the entry
appears only when that feature is configured), and can check what its account may
open and see with **My access**.

Categories control which
destinations and operations are available; a Web User is not a Data Portal account.

![Web User detail showing assigned categories](img/web-user-detail.png)

## API Clients

Menu: **Access Control → API Clients** (`/do/user/api`). The list shows application identities separately from human Web Users
and Data Users: **Client ID**, **Comment**, **Country**, **Enabled**, **Created**, **Last Used** and **Last IP**. The
**No permissions only** button shows the clients that have no service permission yet (they cannot call any service). A client
authenticates to the [REST API](../rest-api.md) with HTTP Basic Authentication (`clientId:secret`). Clients that
are defined in the `[API]` section of the Master configuration file are created in the database when the Master starts.

To create a client, select **Create**, enter a **Client ID** (1 to 64 characters: letters, digits, `-` and `_`),
optionally a **Comment** and **Country**, keep **Active** ticked and select **Create**. The Monitor shows the generated
secret once: copy it immediately. Then open the client and add its service permissions, because a client without any
permission cannot call any service.

![API Clients list](img/api-clients.png)

The detail page (`/do/user/api/<client>`) groups identity, status and **Service Permissions**.
**Reset Secret** invalidates the current secret and shows a new one once. **View Events** opens the
[API Events Log](#event-logs) for this client. In **Service Permissions**, tick the services the client may call
(the quick buttons **Grant all** and **Revoke all**, and the **all** and **none** links of each group, change several at once),
or add a **Custom regex pattern** (for example `.*` for full access or `datafile(.*)` for all datafile services) and
select **Apply Changes**. A client is allowed when any permission matches the service name. A service covered by a
custom pattern is shown ticked and greyed out; remove the pattern first to untick it. The **Permission Guide** button explains
each pattern.
The initial standalone client shown below has broad access; applications should
receive only the permissions they need.

![API Client detail showing status and service permission patterns](img/api-client-detail.png)

A client secret is shown only when created or reset. It is not recoverable from
the detail page, and resetting it invalidates the previous credential.
See [REST API authentication](../rest-api.md) for client usage.



## Web Categories

Menu: **Access Control → Web Categories** (`/do/user/category`). Categories are the primary access-control mechanism for Web Users. A category grants access to a set of destinations and a set of resources (URL paths). Users assigned to a category inherit all its permissions. The list shows **Name**, **Description** and **Resources**.

To create a category, select **Create**, type a **Name** (the form checks that it is free) and a **Description**, add **Web Resources** from the
chooser list (**Add**; **Remove All** empties the list) and select **Process**. The detail page of a category
lists its **Associated Web Resources** and **Associated Web Users**.

![Categories](img/categories.png)



## Data Policies

Menu: **Access Control → Data Policies** (`/do/user/policy`). Policies group destinations for assignment to Data Portal users. Instead of assigning destinations one by one, an operator creates a policy and assigns it to a Data User. The list shows **Name**, **Associated Destinations**, **Enabled** and **Comment**.

To create a policy, select **Create**, type a **Name**, an optional **Comment**, tick **Enabled**, add the **Destinations**
(**Add Selected**, **Select All**, **Remove All**) and optionally **Properties**, then select **Process**. A Data User that depends only on a
policy without destinations is denied access. The detail page shows the destinations of the policy.

![Policies](img/policies.png)



## Web Resources

Menu: **Access Control → Web Resources** (`/do/user/resource`). Resources map URL path patterns to access-control entries. They are assigned to categories to grant Web Users access to specific monitoring pages or management actions. The list shows the **Resource Path** and its **Categories**.

To create a resource, select **Create**, type the **Resource Path** (for example `/do/transfer/data`), choose the **Web Categories** that
get it and select **Process**. The detail page of a resource has an **Access Detailer** button
(`/do/user/detailer?page=<path>`) that lists the categories granting the path and the Web Users who therefore have access to it.

The dedicated `/do/user/rotationGrants/` resource permits managing Host password
rotation grants through **Rotation Grants**. Assign it only to trusted grant
administrators; they can grant any Web User, including themselves, rotation for
destinations that user can view when they have an eligible dedicated SFTP Host.
**Grant all eligible visible destinations** grants the current eligible set only.
Losing destination visibility permanently removes the grant;
restoring visibility does not restore it. Rotation still requires the destination's
Operations permission and its separate activation safeguards. The Monitor and Master connection must
use a configured callback policy, and the Monitor page requires HTTPS. Plaintext
rotation callbacks are allowed by default when TLS is not required; they do not
protect credentials or authenticate callback peers. Set
`[HostPasswordRotation] allowPlaintextCallbacks=no` to prohibit them.


![Resources](img/resources.png)

---

## Event logs

Three pages under **Access Control** record who did what. Each page shows one day
at a time: use the date selector to move between days, the page-size selector
(10 to 250 rows) to set the table length, and **Cols** to choose the visible columns.

| Menu entry | Content | Filters |
|---|---|---|
| **Web Events Log** (`/do/user/event`) | Audit log of the significant actions performed by Web Users (login and logout events are not listed). Columns: Time, Web User, Action, Status, Entity (the affected object, with a link while it exists), Detail and Ref. The last 14 days are kept, one day at a time. | **Web User** box and search box (Action, Status or Entity ID) |
| **Data Events Log** (`/do/user/history`) | Data Portal and protocol transfers by Data Users. Columns: Data User, Destination, Transfer Server, Protocol, File Name, Start Time, Finish Time and Mbits/s. The last 14 days are kept, one day at a time. | Search box on the file name (case-sensitive) |
| **API Events Log** (`/do/user/api/events`) | One row per access check made by an API client. Columns: Time, Client, Service, Host, Result (authorised or denied) and Message (the reason for a denial, empty on success). The last 14 days are kept, one day at a time. | **Client ID** box and search box (client, service, host or message) |

To see the events of one Web User only, open the user and select **Web Event Logs for <login>** (`/do/user/event/<login>`):
the table shows **Time**, **Host**, **Action**, **Comment** and a link to the related object.

## Rotation Grants

Opened from **Access Control → Rotation Grants** (`/do/user/rotationGrants/`). Lists
which Web Users may rotate Host passwords for which destinations. Enter a
**Web User login** and select **Show grants** to see that user's grants. To add a
grant, type a destination name in the **Destination** box and select **Grant**;
**Grant all eligible visible destinations** grants every eligible destination in one step,
**Revoke** removes a grant and **Revoke all** removes every grant of the user after confirmation. A grant does not give access to view a destination or to
its Destination Operations. It requires at least one eligible dedicated SFTP Host (shared
Hosts cannot be rotated). The **Rotation Grants Guide** button opens a longer reference.
See also [Web Resources](#web-resources) for the permission that protects this page.


## TOTP Authentication

OpenECPDS can delegate Web User and Data User credential validation to a configured
Master authentication provider. The bundled ECMWF provider supports passwords and
Time-based One-time Password (TOTP) passcodes.

- **Web Users** — a configured provider validates credentials for all users;
  local passwords are not a login fallback.
- **Data Users** — enable **External authentication** per user to use the provider.
  Without a configured provider, that user's login fails.

The ECMWF provider detects a **one-time passcode** (exactly 6 or 8 digits) or
a **password** and routes it to the endpoint client that handles that kind of credential. Other providers
may use different rules.

For full configuration details and a behaviour reference table, see the [TOTP Authentication](../administration/totp.md) administration page.
