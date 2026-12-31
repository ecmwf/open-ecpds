# Users and API clients

Data users, web users and the clients of the command-line tools. The conventions shared by every result (dates, sizes, paging, `null`) are on the [overview page](index.md#conventions).

## `ecpds_get_data_user`

<!-- source: OperationalService.dataUser; OperationalService.observed -->

REST route: `GET /api/operations/v1/users/{user}`. The description of one data user (an account that connects to the Data Portal and to the transfer servers). The caller needs the permission to open that data user's page. Passwords, keys and secrets are never included.

| Field | Type | Meaning |
|---|---|---|
| `user` | text | The identifier of the data user. |
| `enabled` | true or false | Whether the account is enabled. `null` if unknown. |
| `comment` | text | The comment of the account, at most 500 characters (cut with `…`). `null` if empty. |
| `country` | text | Two-letter country code. `null` if none. |
| `portalService` | text | The Data Portal service the user belongs to, at most 16 characters. `null` if none. |
| `lastLoginAt` | date and time | Time of the last login. `null` if the user never logged in. |
| `lastLoginFrom` | text | The address or host name of the last login, at most 128 characters. `null` if unknown. |
| `destinations` | list of objects | The destinations the user is linked to (at most 100), see below. |
| `destinationsTruncated` | true or false | `true` if the user has more than 100 destinations. |
| `policies` | list of objects | The policies of the user (at most 50), see below. |
| `permissions` | list of text | The names of the permissions of the user (at most 100, each at most 128 characters). |
| `portalLast7Days` | object | The Portal traffic of the last 7 days, see below. `null` if the caller may not open the Portal Traffic page of this data user. |
| `note` | text | A fixed explanation of what is never shown and where to get more days of traffic. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that produced the answer. |

Each entry of `destinations`:

| Field | Type | Meaning |
|---|---|---|
| `destination` | text | The destination name. |
| `enabled` | true or false | Whether the destination is enabled. |
| `schedulerStatus` | text | The status code of the destination in the scheduler (for example `WAIT`, `EXEC`, `STOP`), at most 8 characters. |

Each entry of `policies`:

| Field | Type | Meaning |
|---|---|---|
| `policy` | text | The identifier of the policy. |
| `enabled` | true or false | Whether the policy is enabled. |
| `comment` | text | The comment of the policy, at most 300 characters. `null` if empty. |

The object `portalLast7Days`:

| Field | Type | Meaning |
|---|---|---|
| `connections` | whole number | Number of Data Portal connections in the 7 days. |
| `denials` | whole number | Number of connections that were denied. |
| `bytesIn` | whole number | Bytes uploaded to the Data Portal. |
| `bytesOut` | whole number | Bytes downloaded from the Data Portal. |

Notes: the values are totals of the daily figures of the last 7 days. `null` for `portalLast7Days` means "not allowed to see", not "no traffic"; no traffic gives zeros. Texts are shown on one line and shortened with `…` when they exceed the bound.

## `ecpds_list_data_users`

<!-- source: OperationalService.dataUsers; OperationalService.page -->

REST route: `GET /api/operations/v1/users`. A page of the data users, sorted by identifier. The caller needs the permission to open the data users page.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The data users of this page, see below. |
| `offset` | whole number | The position of the first entry of this page (0 for the first page). |
| `limit` | whole number | The page size used (1 to 100, 50 by default). |
| `hasMore` | true or false | `true` if another page follows; ask for it with `offset` plus `limit`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `user` | text | The identifier of the data user, at most 128 characters. |
| `enabled` | true or false | Whether the account is enabled. `null` if unknown. |
| `comment` | text | The comment, at most 200 characters. `null` if empty. |
| `country` | text | Two-letter country code. `null` if none. |
| `portalService` | text | The Data Portal service, at most 16 characters. `null` if none. |
| `lastLoginAt` | date and time | Time of the last login. `null` if the user never logged in. |
| `destinations` | whole number | The number of destinations of the user. |

Notes: the offset is at most 100000.

## `ecpds_get_data_user_properties`

<!-- source: OperationalService.dataUserProperties; OperationalService.observed; OperationalMasking.protect; OperationalMasking.options -->

REST route: `GET /api/operations/v1/users/{user}/properties`. The settings of one data user, as the Monitor shows them. The caller needs the permission to open that data user's page. Passwords, secrets and the SSH keys themselves are never included.

| Field | Type | Meaning |
|---|---|---|
| `user` | text | The identifier of the data user. |
| `enabled` | true or false | Whether the account is enabled. `null` if unknown. |
| `portalService` | text | The Data Portal service, at most 16 characters. `null` if none. |
| `country` | text | Two-letter country code. `null` if none. |
| `synchronized` | true or false | Whether the account is synchronized (the flag stored for the account). `null` if unknown. |
| `authorizedKeyLines` | whole number | The number of lines of the authorized SSH keys of the user (0 if there are none). The keys are not shown. |
| `options` | object | The options (properties) of the user. |
| `note` | text | A fixed explanation of the masking. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that produced the answer. |

The object `options`: a free-form map. Each key is the name of an option (in name order, as the Monitor shows them) and each value is its text. Options that the Monitor hides, and any value that looks like a credential, are replaced by `********`. The map is empty if the user has no options.

Notes: `synchronized` is the stored flag of the account; its detailed meaning is not defined in the response code.

## `ecpds_list_web_users`

<!-- source: OperationalService.webUsers; OperationalService.page -->

REST route: `GET /api/operations/v1/web-users`. A page of the web users (the accounts that sign in to the Monitor), sorted by identifier. The caller needs the permission to open the web users page.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The web users of this page, see below. |
| `offset` | whole number | The position of the first entry of this page (0 for the first page). |
| `limit` | whole number | The page size used (1 to 100, 50 by default). |
| `hasMore` | true or false | `true` if another page follows; ask for it with `offset` plus `limit`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `user` | text | The identifier of the web user, at most 32 characters. |
| `name` | text | The full name, at most 255 characters. `null` if empty. |
| `enabled` | true or false | Whether the account is enabled. `null` if unknown. |
| `lastLoginAt` | date and time | Time of the last login. `null` if the user never logged in. |
| `categories` | list of text | The names of the categories (groups of permissions) of the user. Empty if none. |

Notes: the offset is at most 100000.

## `ecpds_get_web_user`

<!-- source: OperationalService.webUser; OperationalService.observed; OperationalMasking.protect; OperationalMasking.options -->

REST route: `GET /api/operations/v1/web-users/{user}`. The description of one web user. The caller needs the permission to open that web user's page. Passwords are never included.

| Field | Type | Meaning |
|---|---|---|
| `user` | text | The identifier of the web user. |
| `name` | text | The full name, at most 255 characters. `null` if empty. |
| `enabled` | true or false | Whether the account is enabled. `null` if unknown. |
| `lastLoginAt` | date and time | Time of the last login. `null` if the user never logged in. |
| `categories` | list of objects | The categories of the user (at most 100), see below. |
| `categoriesTruncated` | true or false | `true` if the user has more than 100 categories. |
| `resources` | list of text | The Monitor pages (paths, each at most 255 characters) that the enabled categories give access to, at most 300. A path ending with `/` covers everything below it. |
| `resourcesTruncated` | true or false | `true` if there are more than 300 paths. |
| `options` | object | The properties of the user, for example the limits of its access tokens. |
| `note` | text | A fixed explanation of `resources` and `options`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that produced the answer. |

Each entry of `categories`:

| Field | Type | Meaning |
|---|---|---|
| `name` | text | The name of the category. |
| `description` | text | The description, at most 300 characters. `null` if empty. |
| `enabled` | true or false | Whether the category is enabled. |
| `resources` | whole number | The number of Monitor pages the category gives access to. |

The object `options`: a free-form map. Each key is the name of an option (for example `monitor.apiMaxConcurrent`) and each value is its text. Hidden values and anything that looks like a credential are replaced by `********`. The map is empty if there are none.

## `ecpds_list_api_clients`

<!-- source: OperationalService.apiClients; OperationalService.page -->

REST route: `GET /api/operations/v1/api-clients`. A page of the clients of the command-line and REST API, sorted by identifier. The caller needs the permission to open the API clients page. Secrets are never included.

| Field | Type | Meaning |
|---|---|---|
| `items` | list of objects | The API clients of this page, see below. |
| `offset` | whole number | The position of the first entry of this page (0 for the first page). |
| `limit` | whole number | The page size used (1 to 100, 50 by default). |
| `hasMore` | true or false | `true` if another page follows; ask for it with `offset` plus `limit`. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The software version of the server that answered. |

Each entry of `items`:

| Field | Type | Meaning |
|---|---|---|
| `client` | text | The identifier of the client, at most 64 characters. |
| `enabled` | true or false | Whether the client is enabled. `null` if unknown. |
| `comment` | text | The comment, at most 200 characters. `null` if empty. |
| `country` | text | Two-letter country code. `null` if none. |
| `createdAt` | date and time | When the client was created. `null` if not recorded. |
| `lastUsedAt` | date and time | When the client was last used. `null` if it was never used. |
| `permissions` | whole number | The number of permission patterns of the client. |

Notes: the offset is at most 100000.

## `ecpds_get_api_client`

<!-- source: OperationalService.apiClient; OperationalService.observed -->

REST route: `GET /api/operations/v1/api-clients/{client}`. The description of one API client. The caller needs the permission to open that client's page. The secret of the client is never included.

| Field | Type | Meaning |
|---|---|---|
| `client` | text | The identifier of the client. |
| `enabled` | true or false | Whether the client is enabled. `null` if unknown. |
| `comment` | text | The comment, at most 500 characters. `null` if empty. |
| `country` | text | Two-letter country code. `null` if none. |
| `createdAt` | date and time | When the client was created. `null` if not recorded. |
| `lastUsedAt` | date and time | When the client was last used. `null` if it was never used. |
| `permissions` | list of text | The patterns of the operations the client may call (at most 200, each at most 256 characters). |
| `permissionsTruncated` | true or false | `true` if the client has more than 200 patterns. |
| `note` | text | A fixed reminder that the secret is never shown. |
| `observedAt` | date and time | When the answer was produced. |
| `build` | text | The version of the OpenECPDS server that produced the answer. |
