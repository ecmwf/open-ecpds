# Users & Access Control

Access Control separates three kinds of identity:

- **Data Users** (`IncomingUser`) — external users who access data through the Data Portal
- **Web Users** — operators and administrators who access the monitoring interface
- **API Clients** — applications using the Master REST API with service permissions

Access is further controlled by **Categories**, **Policies**, and **Resources**.


## Data Users

Lists all Data Portal users. Each user has a login, associated destinations (their accessible data), a portal service mode (Standard Login, Open Access, or Self-Service Registration), and optional quotas and geo-blocking rules. Click a user to edit their properties and destination associations.

The **Filter → Live session protocol** selector shows only users with at least one
current FTP, SFTP, HTTPS/Data Portal, MQTT/MQTTS, WebDAV or S3 session matching
the selection. It combines with the other filters and is preserved in the page
URL. It checks current connections, not connection history, subscriptions or
protocol permissions. **Any** imposes no session requirement. Session counts
still include all protocols; reload the list to refresh the session snapshot.


![Data Users](img/incoming-users.png)



## Data User Detail

The detail page shows the user's current portal settings, associated destinations, connection history, and subscriber list (for MQTT notification subscriptions). The Properties editor accepts `portal.*` options to configure quotas, CORS, branding, and path permissions.


![Data User Detail](img/incoming-detail.png)


### Current Sessions

The Data User detail page includes a **Current Sessions** table showing all live portal connections for that user, updated each time the page is loaded.

| Column | Description |
|--------|-------------|
| **Session ID** | Internal session identifier |
| **Protocol** | Connection protocol: `https`, `sftp`, `ftp`, `mqtt` or `webdav` |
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
| **Action** | **Disconnect session** button (shown to users who may edit the Data User) |

#### Show Stuck filter

The **Show Stuck** button filters the table to show only sessions that are suspected to be stuck: HTTPS/HTTP sessions open for more than 30 seconds that have **never started any transfer stream**. Sessions with non-zero stream counts or non-HTTP protocols are never flagged.

!!! note
    Bytes and stream counts are tracked for **HTTPS/HTTP**, **SFTP**, **FTP**, **WebDAV**, and **S3** (incoming API) sessions. MQTT and other protocol sessions show zero.


## Web Users

Lists all monitoring interface users. Each user belongs to one or more categories that determine which destinations they can see and which management actions they can perform.

For a full reference including authentication options and access-control details, see [Web Users](../use-cases/web-users.md).


![Web Users](img/web-users.png)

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

The API Clients list shows application identities separately from human Web Users
and Data Users. Open a client to inspect its active state, usage and service permissions.

![API Clients list](img/api-clients.png)

The detail page groups identity, status and **Service Permissions**. The permission
picker and guide explain which Master REST services each pattern grants.
The initial standalone client shown below has broad access; applications should
receive only the permissions they need.

![API Client detail showing status and service permission patterns](img/api-client-detail.png)

A client secret is shown only when created or reset. It is not recoverable from
the detail page, and resetting it invalidates the previous credential.
See [REST API authentication](../rest-api.md) for client usage.



## Categories

Opened from **Access Control → Web Categories**. Categories are the primary access-control mechanism for Web Users. A category grants access to a set of destinations and a set of resources (URL paths). Users assigned to a category inherit all its permissions.


![Categories](img/categories.png)



## Policies

Opened from **Access Control → Data Policies**. Policies group destinations for assignment to Data Portal users. Instead of assigning destinations one by one, an operator creates a policy and assigns it to a Data User.


![Policies](img/policies.png)



## Resources

Opened from **Access Control → Web Resources**. Resources map URL path patterns to access-control entries. They are assigned to categories to grant Web Users access to specific monitoring pages or management actions.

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
| **Web Events Log** | Audit log of the significant actions performed by Web Users (login and logout events are not listed). Columns: Time, Web User, Action, Status, Entity (the affected object, with a link while it exists), Detail and Ref. The last 14 days are kept, one day at a time. | **Web User** box and search box (Action, Status or Entity ID) |
| **Data Events Log** | Data Portal and protocol transfers by Data Users. Columns: Data User, Destination, Transfer Server, Protocol, File Name, Start Time, Finish Time and Mbits/s. The last 14 days are kept, one day at a time. | Search box on the file name (case-sensitive) |
| **API Events Log** | One row per access check made by an API client. Columns: Time, Client, Service, Host, Result (authorised or denied) and Message (the reason for a denial, empty on success). The last 14 days are kept, one day at a time. | **Client ID** box and search box (client, service, host or message) |


## Rotation Grants

Opened from **Access Control → Rotation Grants** (`/do/user/rotationGrants/`). Lists
which Web Users may rotate Host passwords for which destinations. Enter a
**Web User login** and select **Show grants** to see that user's grants. To add a
grant, type a destination name in the **Destination** box and select **Grant**;
**Grant all eligible visible destinations** grants every eligible destination in one step,
**Revoke** removes a grant and **Revoke all** removes every grant of the user after confirmation. A grant does not give access to view a destination or to
its Destination Operations. It requires at least one eligible dedicated SFTP Host (shared
Hosts cannot be rotated). The **Rotation Grants Guide** button opens a longer reference.
See also [Resources](#resources) for the permission that protects this page.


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
