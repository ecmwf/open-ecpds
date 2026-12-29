---
title: REST API
---

# REST API Reference (v1)

OpenECPDS exposes a versioned JSON REST API that allows external systems to manage incoming users, destinations, metadata, monitoring data, and data files programmatically.

This is the management API. To list, search, download or upload files as a Data User, see
[Data Portal REST Routes](use-cases/data-portal-rest-api.md).

The optional [read-only MCP integration](mcp.md) uses a separate authentication boundary (a personal access token) for its
operational observations; it does not change this API's
authentication or permissions.

## Base URL

```
https://<host>/ecpds/v1/
```

All endpoints are mounted under the `/ecpds/` context of the Monitor/Master server. The API version prefix `v1` is part of every path.

!!! warning "HTTPS only"
    Every API call **must** be made over HTTPS. Requests over plain HTTP are rejected with `403 Forbidden`.

---

## Authentication

All endpoints (except `GET /v1/version`) require HTTP **Basic Authentication**.

The user name is the **Client ID** of an *API client* and the password is its **secret**. An API client is an
account created for programs, not for people: it is neither a Web User nor a Data User. Create one before you
call the API (see [Permission Configuration](#permission-configuration)).

Supply the credentials in the `Authorization` header:

```
Authorization: Basic <base64(client-id:secret)>
```

!!! note "Colons"
    The Client ID and the secret are separated by a colon, so neither of them can contain a colon (`:`). A value
    that contains one is not accepted and the call is answered with `401 Unauthorized`.

=== "curl"

    ```bash
    curl -u apiuser:secret https://<host>/ecpds/v1/version
    ```

    !!! tip "Filter JSON responses"
        API JSON responses are indented by default. Use [`jq`](https://jqlang.github.io/jq/)
        to filter or reshape the output, for example to select fields from each entry:

        ```bash
        curl -sk -u apiuser:secret https://<host>/ecpds/v1/monitoring/summary \
          | jq '.stepStatusList[] | {product, time, step, type, status}'
        ```

=== "Python"

    ```python
    import requests
    resp = requests.get(
        "https://<host>/ecpds/v1/version",
        auth=("apiuser", "secret"),
        verify=True,
    )
    print(resp.json())
    ```

If the `Authorization` header is missing or malformed, the API returns `401 Unauthorized` with the plain-text
body `Operation only available to registered users`. If the Client ID is unknown, the secret is wrong, the client is
disabled or the client may not use the service, the call is answered with HTTP `200` and a JSON error (see
[Response Format](#response-format)).

---

## Permission Configuration

Create and manage API clients in the Monitor under Access Control > API Clients
(`/do/user/api`). To create a client:

1. Click **Create** and fill in **Client ID**, **Comment**, **Active** and **Country**. Save.
2. Copy the secret that is shown. It is displayed only once; only its hash is stored in the database.
   To get a new secret later, use **Reset Secret** on the client page.
3. On the client page, tick the services the client may call (the **Permission Guide** button lists them),
   or enter a permission pattern, then click **Apply Changes**.

Permissions and secrets can be changed without a server restart; the change applies at once.

API clients can also be defined in the `[API]` section of the Master's
configuration file. These entries are imported into the database at startup.
Once you have checked on `/do/user/api` that the clients and permissions were
imported, remove the entries from the file: they hold plaintext secrets and are
used as a fallback if a database lookup fails. Change the imported secrets
through the Monitor UI.

A permission written as a regular expression, such as `.*`, matches every service
name that fits it. Review such patterns when you restrict access.

**Service names** are the internal method names listed in each endpoint's description below. A permission matches a
service when its pattern matches the **whole** service name.

| Service name | Endpoint(s) |
|---|---|
| *(none)* | `GET /v1/version`, `GET /v1/destination/type/list`, `GET /v1/destination/{name}` (any active API client) |
| `incomingUserAdd`, `incomingUserAdd2`, `incomingUserList`, `incomingUserDel` | `incoming/user/*` |
| `incomingCategoryAdd`, `incomingAssociationAdd`, `incomingAssociationDel`, `incomingAssociationList` | `incoming/category/add`, `incoming/association/*` |
| `webUserAdd`, `webUserAdd2`, `webUserList`, `webUserDel` | `web/user/*` |
| `hostPasswordGrantList`, `hostPasswordGrantAdd`, `hostPasswordGrantDelete` | `web/user/rotation-grants` |
| `destinationList`, `destinationCountryList` | `destination/list`, `destination/country/list` |
| `getDestinationMetaFields`, `getDestinationMetaValuesByDestination`, `setDestinationMetaValues` | `destination/metadata/fields`, `destination/{name}/metadata` |
| `destinationBackupList`, `putDestinationBackup` | `destination/backup` |
| `updateHostOption` | `host/option` |
| `monitoringSummaryList`, `monitoringContactsList` | `monitoring/summary*`, `monitoring/contacts` |
| `datafilePut`, `datafileSize`, `datafileDel` | `datafile/*` |
| `showSensitiveInfo` | not an endpoint: see below |

!!! note "No permissions = no access"
    A disabled client or a request that does not match an allowed service pattern is rejected.

!!! note "`showSensitiveInfo` — a special, non-gating permission"
    Unlike every other service name, `showSensitiveInfo` doesn't gate access to an endpoint - it controls
    whether sensitive fields are *included* in responses the client is already permitted to receive. It's
    disabled by default. See [Sensitive Fields](#sensitive-fields) below.

---

## Response Format

API responses normally use JSON objects. Successful responses include `"success": "yes"`:

```json
{ "success": "yes" }
```

Application errors include `"success": "no"` and an `"error"` field:

```json
{ "success": "no", "error": "User not authorized" }
```

Application errors can have HTTP status `200`, so check `success` as well as the
HTTP status. Some HTTP-level errors, such as malformed authentication headers or
missing parameters, return a non-2xx status with a plain-text body.

Typical application errors (HTTP `200`, `success` is `no`):

| `error` text | Cause |
|---|---|
| `User not authorized: Invalid credentials` | The Client ID exists but the secret is wrong. |
| `User not authorized: Client disabled` | The API client is not **Active**. |
| `User not authorized: Service not permitted` | No permission pattern of the client matches the service name of the endpoint. |
| `User not authorized` | The Client ID is unknown. |
| `User <id> not found` | The incoming user or web user does not exist. |
| `Destination <name> not found` | The destination does not exist. |
| `Country <iso> not found` | The ISO country code is unknown. |

Other errors are explained with the endpoint they belong to. Every call is recorded in the **API Events Log**
(Monitor → Access Control → API Events Log) with the client, the service and whether it was allowed.

---

## Sensitive Fields

Some objects returned by this API carry credentials or other sensitive values: a `Host`'s password
(`GET /v1/destination/backup[/{name}]`) and any destination-metadata field configured with type
`password` — both its stored value (`GET /v1/destination/{name}/metadata`) and its field-level
`defaultValue` (`GET /v1/destination/metadata/fields`).

By default, these values are omitted from the JSON response even when the client is otherwise permitted to
call the endpoint. To include them, grant the client the `showSensitiveInfo` service permission (a checkbox
in the **Data Visibility** group on `/do/user/api/{clientId}`, or an existing `.*` permission). This permission
is independent from — and does not replace — the permission needed to call the endpoint itself; it only
changes what an already-successful response contains.

---

## Endpoints

### System

#### `GET /v1/version`

Returns the current OpenECPDS version. No authentication required.

**Parameters:** none

**Response:**
```json
{ "success": "yes", "version": "<version>-<build>" }
```

**Service name:** *(none — open to all)*

---

### Incoming Users

These endpoints manage incoming user accounts (data consumers/publishers) and their category and destination associations.

#### `POST /v1/incoming/user/add`

Creates a new incoming user with a password, or updates an existing one. A new user receives the read
permissions `dir`, `get`, `mtime` and `size`.

!!! warning "Password in URL"
    `pass` is a query parameter, not a request-body field. URLs can be recorded
    in shell history, access logs, proxies and diagnostics. Do not put a real
    or reusable password in a URL. For new users, prefer `incoming/user/add2`,
    which generates a password without putting it in the request URL.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Username of the incoming user. It must not be empty and must not contain `-`. If the user already exists, the call updates it |
| `pass` | No (give it when creating) | Password. On update, an omitted value leaves the password unchanged |
| `email` | No (give it when creating) | Email address, stored as the user's comment. On update, an omitted value leaves it unchanged |
| `iso` | No (give it when creating) | ISO country code (2 letters). An unknown code is rejected with `Country <iso> not found` |
| `portalService` | No | Data Portal access mode: `standard-login`, `open-access`, or `self-service`. Defaults to `standard-login` on creation; on update, an omitted/empty value leaves the existing mode unchanged. See [Data Users — Portal Service modes](use-cases/data-users.md#portal-service-modes) |
| `active` | No | `true`/`false`. Whether the user is active (allowed to authenticate/be associated with destinations). Defaults to `false` on creation; on update, an omitted/empty value leaves the existing flag unchanged. Equivalent to (and overridden by) the `incoming/category/add` "ECPDS" marker convention described below |

**Service name:** `incomingUserAdd`

**Response:**
```json
{ "success": "yes" }
```

---

#### `POST /v1/incoming/user/add2`

Creates a new incoming user with a generated password. An existing user ID is
rejected; this endpoint does not update users.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Username. Letters, digits, `_` and `.` only |
| `email` | Yes | Email address, stored as the user's comment |
| `iso` | Yes | ISO country code |
| `portalService` | No | Data Portal access mode: `standard-login`, `open-access`, or `self-service`. Defaults to `standard-login` if omitted |
| `active` | No | `true`/`false`. Whether the user is active. Defaults to `true` if omitted |

**Service name:** `incomingUserAdd2`

**Errors:** `Id <id> already exists (active)` or `Id <id> aready exists (inactive)` (sic) when the user exists;
`Userid <id> not valid (only letters, digits, '_' and '.' are allowed)`; `Country <iso> not found`;
`Portal service <value> not valid (expected one of [standard-login, open-access, self-service])`.
A missing `id`, `email` or `iso` is answered with HTTP `412` and `Missing parameter: <name>`.

**Response:** JSON containing the generated password in `pass`. Treat the
response as a credential: protect it from logging or unauthorized access.

```json
{ "success": "yes", "pass": "<generated-password>" }
```

---

#### `GET /v1/incoming/user/list`

Lists all incoming users, optionally filtered by destination.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `destination` | No | Filter users associated with this destination name |

**Service name:** `incomingUserList`

Passwords are never returned, even with the `showSensitiveInfo` permission.
`userList` contains user objects; the example shows an empty list.

**Response:**
```json
{
  "success": "yes",
  "userList": []
}
```

---

#### `DELETE /v1/incoming/user/del/{id}`

Deletes an incoming user. The account is deactivated and then removed from the database together with its
destination associations, permissions, policy memberships, portal subscribers and portal traffic statistics.
This cannot be undone.

**Path parameters:**

| Parameter | Description |
|---|---|
| `id` | Username of the incoming user to delete |

**Service name:** `incomingUserDel`

**Errors:** `User <id> not found`.

**Response:**
```json
{ "success": "yes" }
```

---

#### `POST /v1/incoming/category/add`

Assigns one or more categories to an incoming user. The request body is a JSON array of category names.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Username of the incoming user |

**Request body:** `Content-Type: application/json`

```json
["category1", "category2"]
```

**Service name:** `incomingCategoryAdd`

**Response:**
```json
{ "success": "yes" }
```

!!! warning "Activation required before associating a destination"
    A user created with `incoming/user/add` is **inactive** by default unless
    `active=true` is passed. `incoming/user/add2` defaults to active. Calling
    `incoming/association/add` on an inactive user fails with `User <id> not found/active`.

    The simplest way to activate a user is the `active` parameter on `incoming/user/add`/`add2` (see
    above), either at creation time or in a follow-up call to `incoming/user/add`.

    Alternatively, `incoming/category/add` can also activate/deactivate a user as a side effect: passing
    a category name that contains `ECPDS` (case-insensitive), e.g. `["ECPDS"]`, activates the user — this
    is a special marker, not an actual category that needs to exist in the category list
    (the list itself is not stored). Omitting an `ECPDS` marker deactivates the user again.
    Prefer the explicit `active` parameter for controlling activation.

---

#### `POST /v1/incoming/association/add`

Associates an incoming user with a destination.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Incoming username |
| `destination` | Yes | Destination name |

**Service name:** `incomingAssociationAdd`

**Response:**
```json
{ "success": "yes" }
```

---

#### `DELETE /v1/incoming/association/del`

Removes the association between an incoming user and a destination.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Incoming username |
| `destination` | Yes | Destination name |

**Service name:** `incomingAssociationDel`

**Response:**
```json
{ "success": "yes" }
```

---

#### `GET /v1/incoming/association/list`

Lists all destination associations for an incoming user.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Incoming username |

**Service name:** `incomingAssociationList`

**Response:**
```json
{
  "success": "yes",
  "associationList": ["destination_a", "destination_b"]
}
```

---

### Web Users

These endpoints manage **web (admin console) user** accounts — the identity used to log into the
ECPDS web interface itself, gated by its own Category/Resource ACL. This is a distinct concept from
an *Incoming User* (a data-portal/dissemination account, managed above): a web user's password lets
someone sign in to the console, but a freshly created one is granted **no ACL category**, so it
cannot access anything there until an administrator assigns it a role from `/do/user/user` — these
endpoints create/list/delete the account only, never its roles.

#### `POST /v1/web/user/add`

Creates a new web user with a password, or updates an existing one.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Username for the web user |
| `pass` | Yes on creation, no on update | Password. Required when creating a new user; on update, an omitted/empty value leaves the existing password unchanged |
| `name` | No | Common (display) name. On update, an omitted/empty value leaves it unchanged |
| `active` | No | `true`/`false`. Whether the user can authenticate. Defaults to `false` on creation; on update, an omitted/empty value leaves the existing flag unchanged |

**Service name:** `webUserAdd`

**Response:**
```json
{ "success": "yes" }
```

---

#### `POST /v1/web/user/add2`

Creates a new web user with a generated password. Fails if the id already exists.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Username |
| `name` | No | Common (display) name |
| `active` | No | `true`/`false`. Whether the user can authenticate. Defaults to `false` if omitted |

**Service name:** `webUserAdd2`

**Response:**
```json
{ "success": "yes", "pass": "aB3xQ9zK" }
```

---

#### `GET /v1/web/user/list`

Lists all active web users, optionally filtered by ACL category.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `category` | No | Filter to users granted this ACL category id |

**Service name:** `webUserList`

Passwords are never returned, even with the `showSensitiveInfo` permission.
`userList` contains user objects; the example shows an empty list.

**Response:**
```json
{
  "success": "yes",
  "userList": []
}
```

---

#### `DELETE /v1/web/user/del/{id}`

Deletes a web user account, with its category assignments and its activity log. Destinations and Hosts owned by
the user are given to the `anonymous` user.

**Path parameters:**

| Parameter | Description |
|---|---|
| `id` | Username of the web user to delete |

**Service name:** `webUserDel`

**Errors:** `User <id> not found`.

**Response:**
```json
{ "success": "yes" }
```

---

#### `GET /v1/web/user/rotation-grants`

Lists the destinations for which a Web User may rotate the password of the destination's Host. Host password
rotation is explained in [Transfer Hosts](monitor-ui/hosts.md#rotate-the-credential-of-a-host).

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `user` | Yes | Web User login |

**Service name:** `hostPasswordGrantList`

**Response** (sent with `Cache-Control: no-store`):
```json
{ "success": "yes", "destinations": ["dest_a", "dest_b"] }
```

#### `POST /v1/web/user/rotation-grants`

Allows a Web User to rotate the Host password of a destination. Repeating a grant that exists is harmless.

**Query parameters:** `user` (required, Web User login) and `destination` (required, destination name).

**Service name:** `hostPasswordGrantAdd`

**Response:** `{ "success": "yes" }`

**Errors:** a missing parameter gives HTTP `412` (`Missing parameter: user`). The grant is refused, with HTTP `200`
and `Host password grant failed; the destination must be visible to the user and have an eligible dedicated SFTP
Host. Shared Hosts cannot be rotated.`, when the Web User or the destination does not exist, when the user cannot see
the destination, or when the destination has no eligible dedicated SFTP Host.

#### `DELETE /v1/web/user/rotation-grants`

Revokes a grant. Revoking a grant that does not exist is harmless.

**Query parameters:** `user` (required) and `destination` (required), as above.

**Service name:** `hostPasswordGrantDelete`

**Response:** `{ "success": "yes" }`

These three permissions apply to all destinations and require an enabled API client that is stored in the
database. They do not give access to Destination Operations and do not bypass the rotation safeguards.

---

### Destinations

#### `GET /v1/destination/list`

Returns a list of destinations, optionally filtered.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `iso` | No | ISO country code filter |
| `id` | No | Incoming username — returns only destinations associated with this user |
| `type` | No | Destination type filter (integer) |

**Service name:** `destinationList`

**Response:**
```json
{
  "success": "yes",
  "destinationList": [
    { "name": "dest_a", "type": 0, "countryIso": "DE", ... },
    ...
  ]
}
```

---

#### `GET /v1/destination/{name}`

Returns details for a single destination.

**Path parameters:**

| Parameter | Description |
|---|---|
| `name` | Destination name |

**Service name:** *(Basic authentication with a valid, active API client — no per-service check)*

**Response:**
```json
{
  "success": "yes",
  "destination": { "name": "dest_a", "type": 0, ... }
}
```

---

#### `GET /v1/destination/type/list`

Returns all available destination types as ID-to-label entries. The example
shows an empty list.

**Parameters:** none

**Service name:** *(basic auth only)*

**Response:**
```json
{
  "success": "yes",
  "typeList": []
}
```

---

#### `GET /v1/destination/country/list`

Returns country objects for countries that have at least one destination
associated. The example shows an empty list.

**Parameters:** none

**Service name:** `destinationCountryList`

**Response:**
```json
{
  "success": "yes",
  "countryList": []
}
```

---

### Destination Metadata

The metadata endpoints allow reading and writing structured metadata fields attached to destinations. Fields are defined globally via the Metadata Field Definitions admin page (`/do/admin/metafields`). All metadata is grouped by **category** (e.g. `General`, `Contacts`, `Data`, `Storage`, `Documentation`, `Procedures`, `Alerts`) in both GET responses and PUT request bodies.

See [Destination Metadata](administration/destination-metadata.md) for why this feature exists, the field types available, and how the `defaultValue`/`editable` locking mechanism is meant to be used.

#### `GET /v1/destination/metadata/fields`

Returns all **active** metadata field definitions (name, label, type, category, default value, etc.). Use this as a reference catalogue of all available field names, their types, and their current default values.

**Parameters:** none

**Service name:** `getDestinationMetaFields`

**Response:**
```json
{
  "success": "yes",
  "fields": [
    {
      "id": 1,
      "name": "organisationWebPage",
      "label": "Organisation Web Page",
      "type": "url",
      "category": "General",
      "tooltip": "The organisation's public web page",
      "defaultValue": null,
      "editable": true,
      "maxOccurs": 1,
      "position": 0,
      "active": true
    },
    {
      "id": 8,
      "name": "computerOperations",
      "label": "Computer Operations",
      "type": "contact",
      "category": "Contacts",
      "tooltip": null,
      "defaultValue": null,
      "editable": true,
      "maxOccurs": -1,
      "position": 1,
      "active": true
    },
    {
      "id": 12,
      "name": "opsviewNotes",
      "label": "Opsview Notes",
      "type": "markdown",
      "category": "Documentation",
      "tooltip": "Information for operators, rendered as HTML and included in the Opsview note when flagged",
      "defaultValue": "# Operational Notes\n\n_Nothing recorded yet._",
      "editable": true,
      "maxOccurs": 1,
      "position": 0,
      "active": true
    },
    ...
  ]
}
```

`defaultValue` is the value used to seed a field the first time it's associated with a destination; `editable` says
whether a destination can override it (`false` means the field is locked and always shows/exports this
`defaultValue`, kept live in sync with it — see `PUT /v1/destination/{name}/metadata` below). A `password`-type
field's `defaultValue` is redacted (`null`) unless the client has the `showSensitiveInfo` permission (see
[Sensitive Fields](#sensitive-fields)).

**Field types:**

| Type | Description |
|---|---|
| `text` | Plain text |
| `textarea` | Multi-line text |
| `markdown` | Markdown source, rendered to a restricted, safe HTML subset (headings, bold/italic, lists, links, code, tables) wherever it's exported (e.g. Opsview notes) |
| `url` | URL string |
| `email` | Email address |
| `phone` | Phone number |
| `password` | Stored encrypted |
| `contact` | JSON object `{"name","email","phone","fax"}` |
| `mail-group` | JSON object `{"name","email"}` |
| `switchboard` | JSON object `{"name","phone"}` |

---

#### `GET /v1/destination/{name}/metadata`

Returns all metadata values for a destination grouped by category. Fields with no value are included as `null`. Multi-value fields (e.g. multiple contacts) are returned as arrays. A field that is not editable at the destination level (see `editable` under `GET /v1/destination/metadata/fields`) always reflects that field definition's current `defaultValue` here, live — never a stale or stored per-destination value.

A separate `includeInNotes` object, grouped the same way as `metadata`, says which fields are currently flagged to
be included when this destination's metadata is exported to Opsview as notes (see
`POST` on the Destination Metadata page's **Export Notes** button) — `true`/`false` per field name.

**Path parameters:**

| Parameter | Description |
|---|---|
| `name` | Destination name |

**Service name:** `getDestinationMetaValuesByDestination`

Fields of type `password` are included only if the client also has the `showSensitiveInfo` permission
(see [Sensitive Fields](#sensitive-fields)) — omitted entirely otherwise.

**Response:**
```json
{
  "success": "yes",
  "destination": "hourly_aq",
  "exportedAt": "2026-07-13T09:00:00Z",
  "metadata": {
    "General": {
      "organisationWebPage": "https://www.example.org/",
      "SADNumber": null,
      "contractId": null,
      "generalComments": null
    },
    "Contacts": {
      "computerOperations": [
        { "name": "Alice Smith", "email": "alice@example.org", "phone": "+44 1234 567890", "fax": null },
        { "name": "Bob Jones",  "email": "bob@example.org",   "phone": null,               "fax": null }
      ],
      "meteorologists": null,
      "switchboard": { "name": "Switchboard", "phone": "+44 1234 000000" },
      "mailGroup": { "name": "ops-list", "email": "ops@example.org" }
    },
    "Documentation": {
      "documentationUrl": "https://docs.example.org/",
      "opsviewNotes": "# Operational Notes\n\n_Nothing recorded yet._"
    }
  },
  "includeInNotes": {
    "General": { "organisationWebPage": false, "SADNumber": false, "contractId": false, "generalComments": false },
    "Contacts": { "computerOperations": false, "meteorologists": false, "switchboard": false, "mailGroup": false },
    "Documentation": { "documentationUrl": false, "opsviewNotes": true }
  }
}
```

!!! note
    Structured field types (`contact`, `mail-group`, `switchboard`) are returned as nested JSON objects rather than raw strings. The exact keys available depend on the field type (see the table under `GET /v1/destination/metadata/fields`). `markdown` fields are returned as their raw Markdown source (not pre-rendered HTML).

---

#### `PUT /v1/destination/{name}/metadata`

Replaces **all** metadata values for a destination. Existing values are removed and replaced atomically. The request body must use the same grouped-by-category structure as the GET response — you can GET, modify values, and PUT back without any format transformation.

Fields set to `null` or omitted are skipped (no value stored). Multi-value fields accept either a single value or an array.

A field that is not editable at the destination level (`editable: false`) silently ignores any value submitted for
it in `metadata` (logged server-side, not an error) and always keeps using the field definition's current
`defaultValue` instead — consistent with it being shown read-only on the Destination Metadata page. Its
`includeInNotes` flag can still be set even though its content cannot be customised per destination.

`includeInNotes` is optional and, like `metadata`, follows this endpoint's full-replace semantics: a field name
*absent* from it is saved with the flag **off**, so a GET → edit → PUT round trip must resend `includeInNotes`
exactly as returned by the GET if you want to preserve it — omitting it entirely clears every field's flag for
that destination.

**Path parameters:**

| Parameter | Description |
|---|---|
| `name` | Destination name |

**Request body:** `Content-Type: application/json`

```json
{
  "metadata": {
    "General": {
      "organisationWebPage": "https://www.example.org/",
      "generalComments": "Updated via REST API"
    },
    "Contacts": {
      "computerOperations": [
        { "name": "Alice Smith", "email": "alice@example.org", "phone": "+44 1234 567890" },
        { "name": "Bob Jones",   "email": "bob@example.org" }
      ],
      "mailGroup": { "name": "ops-list", "email": "ops@example.org" }
    },
    "Documentation": {
      "opsviewNotes": "# Operational Notes\n\n- Maintenance window: Sundays 02:00-04:00 UTC"
    }
  },
  "includeInNotes": {
    "Documentation": { "opsviewNotes": true }
  }
}
```

| Body field | Type | Description |
|---|---|---|
| `metadata` | object | Required. Top-level object keyed by category name |
| `metadata.<category>` | object | Field name → value mapping for that category |
| `metadata.<category>.<fieldName>` | string / object / array / null | Value(s) for the field. Use field names from `/v1/destination/metadata/fields`. Structured types (`contact` etc.) are JSON objects. `markdown` fields are plain Markdown source strings. Multi-value fields accept an array. `null` means no value. Ignored for a field with `editable: false`. |
| `includeInNotes` | object | Optional. Same category/field-name grouping as `metadata`. Field name → `true`/`false`. Omitted fields are saved as `false`. |

**Service name:** `setDestinationMetaValues`

**Response:**
```json
{
  "success": "yes",
  "destination": "hourly_aq",
  "count": 3
}
```

!!! tip "Round-trip workflow"
    The simplest way to update metadata is: `GET` the current values, edit the returned `metadata` (and
    `includeInNotes`) object(s), then `PUT` them back together. The format is identical in both directions — but
    remember to resend `includeInNotes` too, since omitting it clears those flags (see above).

---

### Destination Backups

Destination backup operations allow exporting and restoring destination configurations.

#### `GET /v1/destination/backup`

Returns backup data for a set of destinations, optionally filtered.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `iso` | No | ISO country code filter |
| `id` | No | Incoming username filter |
| `type` | No | Destination type filter (integer) |

**Service name:** `destinationBackupList`

**Response:** the `backup` object holds four lists: `destinations` (each destination with its host associations),
`aliases`, `methods` (transfer methods) and `ecusers`. The same object is the body of `PUT /v1/destination/backup`,
so a backup taken on one system can be restored on another.

```json
{ "success": "yes", "backup": { "destinations": [ ... ], "aliases": [ ... ], "methods": [ ... ], "ecusers": [ ... ] } }
```

Each host's `passwd` field is included only if the client also has the `showSensitiveInfo` permission
(see [Sensitive Fields](#sensitive-fields)) — omitted otherwise.

---

#### `GET /v1/destination/backup/{name}`

Returns backup data for a single destination.

**Path parameters:**

| Parameter | Description |
|---|---|
| `name` | Destination name |

**Service name:** `destinationBackupList`

Same `showSensitiveInfo` behaviour for host passwords as above.

---

#### `PUT /v1/destination/backup`

Restores one or more destinations from a backup JSON structure.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `copySharedHost` | No | If `true`, also copies shared hosts referenced by the destinations |

**Request body:** `Content-Type: application/json`

```json
{
  "backup": { "destinations": [ ... ], "aliases": [ ... ], "methods": [ ... ], "ecusers": [ ... ] }
}
```

Use the content of the `backup` field of a `GET /v1/destination/backup` response. A destination that already exists
is not replaced.

**Service name:** `putDestinationBackup`

**Response:**
```json
{
  "success": "yes",
  "message": "Number of Destination(s) created: 3"
}
```

---

### Hosts

#### `POST /v1/host/option`

Sets a configuration option on a host. The `name` parameter uses dot-notation `<module>.<key>`.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `hostid` | Yes | The host ID |
| `name` | Yes | Option name in `<module>.<key>` format (e.g. `FTP.passive`) |

**Form body:** `Content-Type: application/x-www-form-urlencoded`

| Field | Required | Description |
|---|---|---|
| `value` | Yes | The new option value |

**Service name:** `updateHostOption`

**Response:**
```json
{ "success": "yes" }
```

---

### Monitoring

#### `GET /v1/monitoring/contacts`

Returns products and their contact email addresses, grouped by cycle, using the
same resolver as monitoring and Delay Notification. Product/cycle-to-destination
associations are retained for 35 days after their last observation. Addresses
come from the destinations' current metadata; inactive and deleted destinations
are excluded. This is observed receiving history, not a configured subscription list.

Requires HTTPS, Basic authentication and the dedicated `monitoringContactsList`
permission. Enable **monitoringContactsList** on the API-client permission page
(for example `/do/user/api/ops`); monitoring-summary permission alone is insufficient.

| Parameter | Default | Description |
|---|---|---|
| `product` | All products | Exact, case-insensitive product name |
| `time` | All cycles | Exact, case-insensitive cycle, e.g. `00` |
| `monitoredOnly` | `false` | `true` limits destinations to those showing in monitoring; only `true` and `false` are accepted |

```bash
curl --user apiuser \
  'https://<host>/ecpds/v1/monitoring/contacts?product=GWAVE&monitoredOnly=true'
```

```json
{
  "success": "yes",
  "productContacts": [
    {
      "product": "GWAVE",
      "emails": ["operations@example.org"],
      "cycles": [
        {"time": "00", "emails": ["operations@example.org"], "destinations": ["wave_feed"]}
      ]
    }
  ],
  "exportedAt": "2026-12-07T12:00:00Z"
}
```

Each product's `emails` is the deduplicated union of its returned cycles.
Known cycles without eligible contact addresses have empty email lists. No
matches returns `productContacts: []`. Responses are snapshots, not an atomic
transaction across monitoring and metadata. Successful responses use
`Cache-Control: no-store`; errors follow the Client API's `success: "no"` convention,
with HTTP authentication and invalid-parameter errors retaining their HTTP status.

#### `GET /v1/monitoring/summary`

Returns the merged step-status list for **every product and cycle** currently known (the same data shown in the
web interface's "All Cycles and Products" view at `/do/monitoring/summary/`), optionally narrowed down with the
query filters below.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `product` | No | Product name filter (exact match, case-insensitive) |
| `time` | No | Cycle/reference time filter (exact match, case-insensitive, e.g. `00`, `12`) |
| `step` | No | Step filter (integer, as string) |
| `type` | No | Step type filter (e.g. `FC`), case-insensitive |
| `status` | No | Raw generation status code filter (e.g. `DONE`, `INIT`), case-insensitive |

**Service name:** `monitoringSummaryList`

**Response:**
```json
{
  "success": "yes",
  "stepStatusList": [
    {
      "product": "DisseminationProducts", "time": "00", "buffer": 0, "step": 0, "type": "FC",
      "status": "Done", "statusCode": "DONE", "statusLevel": 1,
      "arrivalTime": 1732012345, "scheduledTime": 1732012000, "lastUpdate": 1732012345,
      "productTime": 1731984000, "minutesBeforeSchedule": 5
    },
    ...
  ]
}
```

---

#### `GET /v1/monitoring/summary/{product}`

Returns the merged step-status list for **every cycle** currently known for one product (the same data shown in
the web interface's "All Cycles" view at `/do/monitoring/summary/{product}`), optionally narrowed down with the
query filters below.

**Path parameters:**

| Parameter | Description |
|---|---|
| `product` | Product name (e.g. `DisseminationProducts`) |

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `time` | No | Cycle/reference time filter (exact match, case-insensitive) |
| `step` | No | Step filter (integer, as string) |
| `type` | No | Step type filter, case-insensitive |
| `status` | No | Raw generation status code filter, case-insensitive |

**Service name:** `monitoringSummaryList`

**Response:** same shape as `GET /v1/monitoring/summary` above.

---

#### `GET /v1/monitoring/summary/{product}/{time}`

Returns the current monitoring step-status summary for a given product and reference time, optionally narrowed
down with the query filters below.

**Path parameters:**

| Parameter | Description |
|---|---|
| `product` | Product name (e.g. `DisseminationProducts`) |
| `time` | Reference time string (e.g. `00`, `12`) |

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `step` | No | Step filter (integer, as string) |
| `type` | No | Step type filter, case-insensitive |
| `status` | No | Raw generation status code filter, case-insensitive |

**Service name:** `monitoringSummaryList`

**Response:**
```json
{
  "success": "yes",
  "stepStatusList": [
    { "step": 0, "type": "FC", "status": "done", ... },
    ...
  ]
}
```

---

#### `GET /v1/monitoring/summary/{product}/{time}/{step}/{type}`

Returns the historical status list for a specific product step.

**Path parameters:**

| Parameter | Description |
|---|---|
| `product` | Product name |
| `time` | Reference time string |
| `step` | Step number (integer, as string) |
| `type` | Step type (e.g. `FC`) |

**Service name:** `monitoringSummaryList`

**Response:**
```json
{
  "success": "yes",
  "stepStatusHistoryList": [ ... ]
}
```

---

### Data Files

#### `GET /v1/datafile/put`

Registers a new data file for dissemination to a destination. The file must already be accessible at the given `source` URL or path.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `destination` | Yes | Destination name to disseminate to |
| `source` | Yes | Source URL or path of the file |
| `uniquename` | No | Version string. A transfer is a duplicate when destination, target, version and standby flag are all the same |
| `target` | No | Target filename at the destination. Defaults to the last path element of `source` |
| `metadata` | No | Optional metadata string attached to the transfer |
| `priority` | No | Transfer priority, an integer. Defaults to `99` |
| `lifetime` | No | Time after which the transfer expires, for example `7d` or `24h`. Defaults to `2d`. A `scheduler.lifetime` option on the destination overrides it |
| `at` | No | Scheduled start time in the format `yyyyMMddHHmmss`, for example `20250213080000`. By default the transfer is scheduled immediately |
| `standby` | No | If `true`, the file is spooled but its dispatch is not started |
| `force` | No | If `true`, the transfer is queued again when a duplicate is found |

**Service name:** `datafilePut`

**Response:**
```json
{
  "success": "yes",
  "id": 123456
}
```

The returned `id` is the internal data file identifier, usable with `datafileSize` and `datafileDel`.

---

#### `GET /v1/datafile/size`

Returns the size (in bytes) of a data file by its internal ID.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Internal data file ID (long) |

**Service name:** `datafileSize`

**Response:**
```json
{
  "success": "yes",
  "size": 1048576
}
```

---

#### `DELETE /v1/datafile/del`

Deletes a data file from the system by its internal ID.

**Query parameters:**

| Parameter | Required | Description |
|---|---|---|
| `id` | Yes | Internal data file ID (long) |

**Service name:** `datafileDel`

**Response:**
```json
{ "success": "yes" }
```

---

## Host Password Rotation Grants

The endpoints `GET`, `POST` and `DELETE /v1/web/user/rotation-grants` are described under
[Web Users](#get-v1webuserrotation-grants).

## Other HTTP interfaces

The API above is the only one that uses API clients. OpenECPDS has other HTTP interfaces, each described on its own page:

| Interface | Base path | Served by | Credentials | Documentation |
|---|---|---|---|---|
| Management API (this page) | `/ecpds/v1/` | Monitor/Master | API client (Basic) | This page |
| Data Portal routes: list, search, download, upload, delete, inspect | `/ecpds/data/…`, `/ecpds/file/…`, `/ecpds/home/<user>/…`, `/ecpds/inspect/…`, `/ecpds/grib-pairs/…` | Data Mover | Data User (Basic or portal session) | [Data Portal REST Routes](use-cases/data-portal-rest-api.md) |
| Data Portal pages: sign in, sign out, self-service registration and email verification | `/ecpds/login`, `/ecpds/logout`, `/ecpds/register`, `/ecpds/verify` | Data Mover | none (browser forms) | [Data Users](use-cases/data-users.md#self-service) |
| Aviso notification service | `/ecpds/aviso/api/v1/…` | Data Mover | see page | [One-way replication with Aviso](notifications/aviso-acquisition.md) |
| Operations API for AI clients and the mobile application | `/api/operations/v1/…` and `/mcp/` | Monitor | personal access token | [Operate with an AI client](mcp.md) and the [OpenAPI description](operations-api.openapi.json) |
| Control channel between the Master and the Data Movers (`/ecpds/mover/…`, `/ecpds/master/…`) | `/ecpds/mover/…`, `/ecpds/master/…` | Data Mover | shared secret | [Mover control channel security](administration/mover-control-channel-security.md). It is internal: do not call it. |

## Error Reference

| HTTP Status | Meaning |
|---|---|
| `200 OK` | Check `success`: the application reports either success or an error in the JSON body |
| `400 Bad Request` | A parameter has an invalid value, for example `monitoredOnly` other than `true` or `false` |
| `401 Unauthorized` | Missing or malformed `Authorization` header, or `GET /v1/destination/{name}` called with credentials that are not a registered API client |
| `403 Forbidden` | Request made over plain HTTP (HTTPS required) |
| `412 Precondition Failed` | A required parameter is missing or null, or `step` is not a number |
| `500 Internal Server Error` | An HTTP-level server error; the response may not use the API JSON envelope |

---

## Choosing Permission Patterns

Create separate clients in the Monitor UI for administrative, metadata,
pipeline and provisioning operations. Grant each client only the service
patterns it needs.

!!! tip "Regex tips"
    - Use `.*` to allow all services (full admin).
    - Use `|` to separate multiple allowed service names.
    - Java regex is used — `.*` and `\b` are valid; test patterns carefully.
    - Service names are **case-sensitive** and must match exactly as documented above.

## Related

- [MCP and operational REST API](mcp.md): read-only monitoring with personal access tokens (a different API, under `/api/operations/v1/`)
- [OpenECPDS Entities](concepts/entities.md)
- [Product Descriptions](administration/product-descriptions.md)
- [Data Ownership & Catalogue](architecture/data-ownership-and-catalogue.md)
- [Monitoring](monitor-ui/monitoring.md)
