# Responses of the tools

This section describes what every tool of the [Operations API](../mcp.md) returns: the name, type and meaning of each field. It applies to the MCP tools and to the matching REST routes, which return the same JSON. For what a tool is for, who may call it and its arguments, see [MCP and the Operations API](../mcp.md).

## Conventions

These rules apply to every result, so the entries of the tools do not repeat them.

| Topic | Rule |
|---|---|
| Format | The result is one JSON object. Field names are written in camel case (`observedAt`). |
| Dates and times | `date and time` fields are ISO 8601 text in UTC, for example `2026-12-31T10:15:30Z`. A time that is not set (stored as 0) is given as `null`. Days in the daily traffic lists are plain dates written `yyyy-mm-dd`. |
| Sizes and rates | Sizes are whole numbers of bytes. Rates are given in bits per second or in Mbit/s, as the name of the field and its entry say. |
| `observedAt` and `build` | Every result of the operations carries `observedAt` (when the answer was produced) and `build` (the version of the server that answered). The assistant configuration and the documentation and source tools do not; the diagnosis of a destination carries them in its `status` and `failures` parts. |
| `note` | A fixed sentence that explains how to read the answer, for example what an empty list means. It is meant for people and AI clients; do not parse it. |
| `null`, absent and `0` | `0` means counted and found none. `null` means not known, not counted in time, not set, or not allowed for this user. A field marked as present only under a condition is left out otherwise. |
| What a user sees | A result only contains what the owner of the token may open in the Monitor. A list is filtered and a section the user may not open is `null` (often with a `sectionsNotOpen` list). Passwords and secrets are never returned; option values that look like credentials are replaced by `********`. |
| Text | Text that comes from a remote system or an operator (file names, error messages, comments) is shortened to the maximum length given in the entry, printable and on one line, except for the delivery trace and scripts, which keep their lines. |
| Pages with `offset` | Most lists return `items`, `offset`, `limit` (1 to 100, 50 by default) and `hasMore`. To read the next page, repeat the request with `offset` raised by `limit`. |
| Pages with a cursor | The event lists, the transfers of a destination and the failures return `truncated` and, when `truncated` is `true`, `nextCursor`. Repeat the request with the same arguments and `cursor` set to `nextCursor`. |
| Errors | An error returns `{"error": {"code": "<CODE>"}}` with the HTTP status given on the [MCP page](../mcp.md#connect-a-client). |

The types used in the entries are: `text`, `whole number`, `number` (with decimals), `true or false`, `date and time`, `object`, `list of text`, `list of objects`, `list of numbers`, and `any` when the type depends on the data.

## Pages

### [Overview and destinations](overview-and-destinations.md)

| Tool | What it returns |
|---|---|
| [`ecpds_list_destinations`](overview-and-destinations.md#ecpds_list_destinations) | The destinations the token's owner may read, each with its enabled flag, scheduler status, country, queued and running transfers, age of the oldest due queued transfer, bad transfer count and whether its failures may be read, plus the total number. Filters by name, country, enabled state, scheduler status, bad transfers, queue size and stuck time; sorted by name or worst first. |
| [`ecpds_get_capabilities`](overview-and-destinations.md#ecpds_get_capabilities) | What the owner may use: for each family of tools whether a call can succeed now, the token expiry, the limit of simultaneous calls and the names of the tools that can be called. It grants nothing; every call is checked again. |
| [`ecpds_get_assistant_config`](overview-and-destinations.md#ecpds_get_assistant_config) | What an application needs to run the assistant itself on these tools: the system prompt, the suggested questions (the prompts below, each with its text, arguments and the tools it uses), the limits of one reply and a version that changes whenever any of it changes. It holds no data and no secret. |
| [`ecpds_get_overview`](overview-and-destinations.md#ecpds_get_overview) | One summary of all the destinations the owner may read: how many are enabled, have bad transfers, have a queue or are stuck, and the number per scheduler status. |
| [`ecpds_get_queue`](overview-and-destinations.md#ecpds_get_queue) | The backlog of one destination: transfers, bytes and oldest scheduled time per status that is not final, how long the oldest due queued transfer has waited, and the Done transfers of the last 24 hours. |
| [`ecpds_search_transfers`](overview-and-destinations.md#ecpds_search_transfers) | The transfers of one destination in a period, by part of the file name and by status, newest first, with sizes and times. |
| [`ecpds_get_transfer`](overview-and-destinations.md#ecpds_get_transfer) | One transfer with its history: each status change, bytes sent and whether it was an error. |
| [`ecpds_get_destination_properties`](overview-and-destinations.md#ecpds_get_destination_properties) | The settings of a destination as its Parameters page shows them: retry and start counts and frequencies, connection limits, host-failure and target-exists codes, filter, transfer group, source host, notification switches, options and script. |
| [`ecpds_get_host_properties`](overview-and-destinations.md#ecpds_get_host_properties) | The properties of a destination's hosts (delivery hosts in priority order and the acquisition source host): address, login, remote directory, limits, connection check, options and script. Never the password. |
| [`ecpds_get_destination_status`](overview-and-destinations.md#ecpds_get_destination_status) | Destination identifier, enabled flag, recorded scheduler status, observation time and software version. |
| [`ecpds_get_recent_failures`](overview-and-destinations.md#ecpds_get_recent_failures) | A bounded page of transfer identifiers, last recorded problem times and current statuses. Without `from` and `until` the window is the last 24 hours, and without `limit` a page has 20 entries. |
| [`ecpds_diagnose_destination`](overview-and-destinations.md#ecpds_diagnose_destination) | Deterministic status and recorded-problem observations, checks and limitations; no cause determination. |
| [`ecpds_get_hosts`](overview-and-destinations.md#ecpds_get_hosts) | The hosts of a destination in priority order: type, enabled state, last connection check, recent errors and the last error text. No addresses or credentials. |

### [Traffic and failures](traffic-and-failures.md)

| Tool | What it returns |
|---|---|
| [`ecpds_get_destination_traffic`](traffic-and-failures.md#ecpds_get_destination_traffic) | The daily traffic of a destination (bytes, files, average rate) as its Traffic page shows it, with a trend. |
| [`ecpds_get_change_log`](traffic-and-failures.md#ecpds_get_change_log) | What changed on a destination and its hosts: who, when, and the before and after of each field. |
| [`ecpds_get_acquisition`](traffic-and-failures.md#ecpds_get_acquisition) | The source host of a destination and the files recently acquired from it. |
| [`ecpds_get_portal_traffic`](traffic-and-failures.md#ecpds_get_portal_traffic) | The Data Portal traffic of one data user, as its Portal Traffic page shows it. |
| [`ecpds_get_global_traffic`](traffic-and-failures.md#ecpds_get_global_traffic) | The totals of the Data Rates and Portal Traffic pages, with a trend. |
| [`ecpds_get_delivery_trace`](traffic-and-failures.md#ecpds_get_delivery_trace) | What the transfer module reported about the recent failed delivery attempts of a destination or host: protocol versions, negotiated algorithms, authentication methods tried, steps with their timing, how it ended and the socket statistics (SFTP), or the FTP control commands and replies with their timing, the data connection and the socket statistics (FTP). |
| [`ecpds_analyze_failures`](traffic-and-failures.md#ecpds_analyze_failures) | The failures of a destination over a period: by host (errors, first and last error, last delivery), the most frequent error texts, the transfer servers, the errors hour by hour, and plain observations. Never a cause. |

### [Users and API clients](users-and-clients.md)

| Tool | What it returns |
|---|---|
| [`ecpds_get_data_user`](users-and-clients.md#ecpds_get_data_user) | A data user: state, last login, destinations, policies, permissions and recent Portal traffic. |
| [`ecpds_list_data_users`](users-and-clients.md#ecpds_list_data_users) | The data users, a page at a time: state, comment, country, portal service, last login and number of destinations; filters by text, country, destination and state. |
| [`ecpds_get_data_user_properties`](users-and-clients.md#ecpds_get_data_user_properties) | The options of a data user as the Monitor shows them, with hidden values masked, and the number of its authorized SSH keys. |
| [`ecpds_list_web_users`](users-and-clients.md#ecpds_list_web_users) | The web users (Monitor accounts), a page at a time: name, state, last login and categories; filters by text, category and state. |
| [`ecpds_get_web_user`](users-and-clients.md#ecpds_get_web_user) | A web user: categories, the Monitor pages they give access to, and its options such as the limits of its access tokens. |
| [`ecpds_list_api_clients`](users-and-clients.md#ecpds_list_api_clients) | The command-line and REST API clients, a page at a time: comment, state, country, creation and last use, number of permissions. |
| [`ecpds_get_api_client`](users-and-clients.md#ecpds_get_api_client) | An API client: state, creation and last use, and its permission patterns. |

### [Events and products](events-and-products.md)

| Tool | What it returns |
|---|---|
| [`ecpds_list_web_user_events`](events-and-products.md#ecpds_list_web_user_events) | What the web users did in the Monitor, newest first, a page at a time, in a window of at most 3 days; filters by user, text and failure. |
| [`ecpds_rank_web_user_events`](events-and-products.md#ecpds_rank_web_user_events) | The web users, or the actions, with the most events in a window of at most 7 days, with the failed ones. |
| [`ecpds_list_data_events`](events-and-products.md#ecpds_list_data_events) | The files data users uploaded or downloaded, newest first, a page at a time, in a window of at most 3 days; filters by user, destination, protocol, direction and file name. |
| [`ecpds_rank_data_events`](events-and-products.md#ecpds_rank_data_events) | The data users, destinations, protocols, transfer servers or directions with the most files or bytes in a window of at most 3 days. |
| [`ecpds_list_api_events`](events-and-products.md#ecpds_list_api_events) | The calls of the API clients, newest first, a page at a time, in a window of at most 3 days; filters by client, outcome, service and message. |
| [`ecpds_rank_api_events`](events-and-products.md#ecpds_rank_api_events) | The API clients, services or outcomes with the most calls in a window of at most 7 days, with the refused calls. |
| [`ecpds_get_product_summary`](events-and-products.md#ecpds_get_product_summary) | One row per run of a product (a product at a cycle time for a product time): steps, completed, started, expected, late and not received, the worst delay and the first and last arrival. |
| [`ecpds_get_product_steps`](events-and-products.md#ecpds_get_product_steps) | The steps of the products with their status, scheduled and arrival times, minutes ahead of the schedule and Monitor colour band, the latest scheduled first, a page at a time. |

### [System and hosts](system-and-hosts.md)

| Tool | What it returns |
|---|---|
| [`ecpds_get_system_topology`](system-and-hosts.md#ecpds_get_system_topology) | The system as the System Topology page shows it, read live: Master, connected Monitors, database nodes and Data Movers with host, network services, connection state and physical location. |
| [`ecpds_get_live_kpis`](system-and-hosts.md#ecpds_get_live_kpis) | The figures of the Live Earth page, read from the Master's memory: the bytes actually transferred in the last 24 hours (total and by host type), the Data Portal activity (open sessions, upload and download rates), the storage of the Data Movers (used, capacity, percent) and the transfers in progress, which the Data Movers report only while a Live Earth page is open (otherwise `null`, which does not mean that nothing is transferring) unless the Master option `liveTransferMonitoringForceEnabled` is on, see [Live Earth](../monitor-ui/monitoring.md#live-earth). |
| [`ecpds_list_hosts`](system-and-hosts.md#ecpds_list_hosts) | The hosts the user may open, a page at a time: name, type, enabled, address, network, transfer method, cloud provider, comment, number of destinations, place and coordinates (null if unknown) and the history entries and errors of the last 24 hours. Filter by name or address, type, network, enabled, `hasLocation`, or `withErrors` (only the hosts that had errors in the last 24 hours, the worst first). Pages of up to 500 hosts. |
| [`ecpds_get_host_destinations`](system-and-hosts.md#ecpds_get_host_destinations) | The destinations that use one host (`hostId` from `ecpds_list_hosts`), as delivery host with its priority or as acquisition source, with their enabled state and scheduler status. Only destinations the user may read are listed, and only for a host the user may open; destinations left out are not counted. At most 200 are returned, and `truncated` says if there were more. |
| [`ecpds_get_option_help`](system-and-hosts.md#ecpds_get_option_help) | What one option of a destination or a host means, as the Monitor's editors explain it, for example `acquisition.fileage`: the same text for every user, with no destination or host data. Take the name from the options of `ecpds_get_destination_properties` or `ecpds_get_host_settings`. |
| [`ecpds_get_host_settings`](system-and-hosts.md#ecpds_get_host_settings) | The settings of one host by its identifier (`hostId` from `ecpds_list_hosts`), for a host the user may open: address, login, remote directory, limits, connection check, notifications, filter, transfer group, comment, options (hidden values as `********`), script and the number of destinations that use it. Never the password. |
| [`ecpds_list_data_movers`](system-and-hosts.md#ecpds_list_data_movers) | The Data Movers, a page at a time: transfer group, host and port, enabled, replicate and check flags, the transfer limit, last update, whether it is available now and the share of the last 24 hours. |
| [`ecpds_list_transfer_groups`](system-and-hosts.md#ecpds_list_transfer_groups) | The transfer groups, a page at a time: comment, enabled, roles (replicate, filter, backup) and minimum counts, cluster, the Data Movers and the bytes used and total of each storage volume. |

### [Reference lists, files and documentation](reference-lists-and-documentation.md)

| Tool | What it returns |
|---|---|
| [`ecpds_get_data_file`](reference-lists-and-documentation.md#ecpds_get_data_file) | One data file as its Data File page shows it (source, size, checksum, arrival, product metadata, retrieval) and its transfers to the destinations the user may read, with the number of the others. |
| [`ecpds_get_destination_metadata`](reference-lists-and-documentation.md#ecpds_get_destination_metadata) | The metadata of a destination as its Metadata page shows it: contract, contacts, comments and notes by field. Password-type values are always hidden. |
| [`ecpds_list_transfer_methods`](reference-lists-and-documentation.md#ecpds_list_transfer_methods) | The transfer methods, a page at a time: module, enabled, restrict and resolve flags, comment and number of hosts. The options are not shown. |
| [`ecpds_list_transfer_modules`](reference-lists-and-documentation.md#ecpds_list_transfer_modules) | The transfer modules, a page at a time: class, enabled and number of methods that use it. |
| [`ecpds_list_policies`](reference-lists-and-documentation.md#ecpds_list_policies) | The policies of the data users, a page at a time: enabled, comment and number of destinations and users. The rules are not shown. |
| [`ecpds_list_categories`](reference-lists-and-documentation.md#ecpds_list_categories) | The categories of the web users, a page at a time: name, description, enabled and number of resources and web users. |
| [`ecpds_search_documentation`](reference-lists-and-documentation.md#ecpds_search_documentation) | Ranked search of the OpenECPDS documentation of the running version. |
| [`ecpds_read_documentation`](reference-lists-and-documentation.md#ecpds_read_documentation) | Lines of one documentation page (or selected source file) returned by a search. |
| [`ecpds_list_documentation`](reference-lists-and-documentation.md#ecpds_list_documentation) | The pages and source files that can be searched and read. |
| [`ecpds_search_source`](reference-lists-and-documentation.md#ecpds_search_source) | Ranked search of the packaged transfer, scheduling and protocol source files. |

