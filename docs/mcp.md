---
title: Operate with an AI Client (MCP)
---

# Operate with an AI Client (MCP)

OpenECPDS includes a **read-only service for AI clients**. An operator connects
an AI command-line client, such as Claude Code, and asks in plain language what
the system is doing: which destinations need attention, why a destination is
late, whether a file was delivered, what changed and who did what. The client
asks the service for the facts and the person decides what to do. The service is
built on the Model Context Protocol (MCP), the standard way for an AI client to
call tools.

It is part of the Monitor. It starts as soon as the Monitor's public address is
set (`MONITOR_PUBLIC_URL`; the standalone container sets it), runs on the
Monitor's existing HTTPS listener at `https://<monitor-origin>/mcp/`, starts no
other server and needs no model provider: the model is the one of the client you
choose. Terms such as destination, host, Data Mover and delivery trace are
explained in the [glossary](glossary.md).

The MCP tools and the operational REST routes are two doors to the same read-only operations service; see
[Operations API](architecture/components.md#operations-api).

Where to go on this page:

| You are... | Read |
|---|---|
| An operator who wants to use an AI client | [Start in five minutes](#start-in-five-minutes), then [Connect a client](#connect-a-client) and [What you can ask](#what-you-can-ask) |
| An administrator who switches the service on | [Quick start](#quick-start-personal-tokens-only), [Limits of a web user](#limits-of-a-web-user), [Several Monitors](#several-monitors) and [Troubleshooting](#troubleshooting) |
| An administrator who lets users pair the iPhone application | [Pairing a mobile application](#pairing-a-mobile-application) (the users' guide is [OpenECPDS mobile application](mobile-app.md)) |
| A developer of a script or an application | [Tools](#tools), the [REST routes](#connect-a-client) and the [OpenAPI file](operations-api.openapi.json) |

## What you can ask

| You want to know | Example question | What the service reads |
|---|---|---|
| What needs attention today | "Give me an overview and the destinations with bad transfers or stuck transfers." | Status, queues and bad transfers of all your destinations |
| Why a destination is late | "Why is destination X late?" | Status, queue, hosts, properties and recent failures; on request also the failures by host, error text, Data Mover and hour |
| Why a delivery failed | "Show the delivery trace of the failed attempts to X." | What the transfer module reported: protocol steps, algorithms, authentication, timings |
| Whether a file arrived | "Was the file named ... delivered to X?" | The transfer and its history, status change by status change |
| What changed | "What changed on X in the last 30 days, and did the volume change?" | Who changed which field and when, with the traffic before and after |
| How a source is behaving | "Is X still acquiring files from its source?" | The source host, the files acquired and their rate |
| How products are arriving | "Which products are late for today's cycle?" | Steps of each product run, with delays and the Monitor colour band |
| How busy the system is | "Summarise the traffic of the last weeks." | Daily traffic and Data Portal traffic, with trends |
| Who did what | "Which data users downloaded the most in the last 3 days?" | Events of web users, data users and API clients |
| How something works | "What does the `ectrans.trace` option do?" | The documentation of the running version |

[Daily operations with an AI client](use-cases/ai-operations.md) walks through
the common routines, from the morning check to an investigation, with the
questions to ask and how to read the answers.

## What you get

The service offers 53 read-only tools, grouped here by the question they
answer. The [tool reference](#tools) lists them one by one.

| Theme | What it covers |
|---|---|
| Status and queues | Destinations with filters and sorting, the overview, queues, recent failures and a deterministic diagnosis |
| What you may use | The families of tools the token's owner can use now, the token expiry and the names of the tools that will work, and how an application should run the assistant (prompt, suggested questions, limits) |
| Transfers and delivery evidence | Search of transfers, one transfer with its history, one data file with its transfers, delivery traces and the analysis of failures |
| Configuration as the Monitor shows it | Destination and host properties, destination metadata, the hosts of a destination, the change log; credentials are never returned |
| Traffic | Destination traffic, Data Portal traffic and system-wide traffic, with trends |
| System and storage | The system topology (Master, Monitors, database, Data Movers), the live figures of the Live Earth page (bytes of the last 24 hours, Data Portal activity, storage), the Data Movers with their availability, and the transfer groups with the storage used |
| Transfer and access configuration | The transfer methods and modules, the policies of the data users and the categories of the web users, without their options or rules |
| Products and acquisition | Product runs and steps against the schedule, the source host and the files acquired |
| Accounts | Data users, web users and API clients: state, permissions, options and last use |
| Event logs | What web users did in the Monitor, what data users uploaded or downloaded, and the calls of API clients, with rankings |
| Documentation and source | Search and reading of this documentation and of the packaged transfer, scheduling and protocol sources |

## Prompts

Besides tools, the service offers seven prompts that a client can show as
ready-made requests (often as slash commands). A prompt only tells the
assistant which tools to call and in which order; it grants nothing.

| Prompt | Arguments | What it asks |
|---|---|---|
| `daily_check` | none | An overview, then the destinations with bad transfers and the stuck ones. |
| `problem_destinations` | none | All destinations with bad transfers, worst first. |
| `why_is_it_late` | `destination` | Status, queue, hosts, destination and host properties and failures of one destination, then a summary. |
| `what_changed` | `destination` | The change log of the last 30 days and whether the volume changed after the latest change. |
| `acquisition_check` | `destination` | The source host, the latest files acquired, their rate and the host's recent changes. |
| `weekly_report` | none | System traffic of the last weeks (an empty result is checked on a few destinations), the live figures of the last 24 hours, storage and components that are not connected, the worst destinations, what changed on them and the hosts that had errors in the last 24 hours. |
| `was_it_delivered` | `destination`, `file` | A search for a file name over the last 24 hours, widened step by step up to 7 days. |

The arguments are checked before they are put in the text: a destination is up
to 128 letters, digits, `.`, `_` and `-`, and does not start with `.` or `-`; a
file name is up to 128 characters of letters, digits, space and
`. _ - / @ = + , : ~`. Every prompt ends with the same rule: report what the tools
return and do not guess causes.


## What it will not do

- **It never changes anything.** It cannot start, stop or retry a transfer, nor
  change a destination, a host or an account. Changes are made in the Monitor or
  with the [command-line tool](use-cases/ecpds-cli.md).
- **It never shows more than the Monitor shows.** A token has the permissions of
  its owner: the destinations and pages the owner can open in the Monitor are the
  ones the client can read. Removing a permission, disabling the account or
  revoking the token takes effect within a few seconds.
- **It does not return credentials.** Passwords, keys and tokens are left out, and
  options whose names say they hold a credential are masked. [What is never
  returned or is hidden](#what-is-never-returned) is listed below.
- **It reports records, not causes.** The tools return what the system recorded,
  within bounded periods. Diagnosis tools state their limits, and an empty answer
  does not prove that nothing happened. The reasoning on top of the facts is done
  by the model of the client, so check a suggested cause against the evidence the
  client quotes.
- **It is accountable.** Every call that reads operational data is audited, and administrators can limit the
  number, lifetime and parallel calls of each user's tokens.

## Start in five minutes

1. **The administrator** checks that the Monitor's public address is set
   (`MONITOR_PUBLIC_URL`; the [standalone container](getting-started/standalone.md#try-mcp)
   sets it by default). See [Quick start](#quick-start-personal-tokens-only).
2. **You** sign in to the Monitor, open the user menu beside **Sign Out**, choose
   **Access tokens (AI & API)**, give the token a name and an expiry, and copy it.
   It is shown only once.
3. **Add the server to your client.** With Claude Code:

    ```bash
    claude mcp add --transport http ecpds https://monitor.example/mcp/ \
      --header "Authorization: Bearer <personal-access-token>"
    ```

    Other clients are described in [Connect a client](#connect-a-client).
4. **Ask a question**, for example the `daily_check` prompt, or "Which
   destinations have bad transfers?".

Two conditions apply. Open the Monitor at exactly its configured public address,
or the token page refuses access. The client must support remote MCP servers over
HTTP with a custom `Authorization` header. The administrator can limit the number
and lifetime of each user's tokens ([Limits of a web user](#limits-of-a-web-user)),
and the [troubleshooting table](#troubleshooting) lists the usual errors.

## Tools

The service offers a fixed set of read-only tools, plus [ready-made prompts](#prompts). The tools marked "Personal tokens" are for MCP clients; the Monitor's chat widget has its own, shorter list. What each tool returns, field by field, is in [Responses of the tools](responses/index.md). What each tool needs is in [Permissions](#permissions-of-each-tool).

| Tool | Available to | Result |
|---|---|---|
| [`ecpds_list_destinations`](responses/overview-and-destinations.md#ecpds_list_destinations) | Personal tokens | The destinations the token's owner may read, each with its enabled flag, scheduler status, country, queued and running transfers, age of the oldest due queued transfer, bad transfer count and whether its failures may be read, plus the total number. Filters by name, country, enabled state, scheduler status, bad transfers, queue size and stuck time; sorted by name or worst first. |
| [`ecpds_get_capabilities`](responses/overview-and-destinations.md#ecpds_get_capabilities) | Personal tokens | What the owner may use: for each family of tools whether a call can succeed now, the token expiry, the limit of simultaneous calls and the names of the tools that can be called. It grants nothing; every call is checked again. |
| [`ecpds_get_assistant_config`](responses/overview-and-destinations.md#ecpds_get_assistant_config) | Personal tokens | What an application needs to run the assistant itself on these tools: the system prompt, the suggested questions (the prompts below, each with its text, arguments and the tools it uses), the limits of one reply and a version that changes whenever any of it changes. It holds no data and no secret. |
| [`ecpds_get_overview`](responses/overview-and-destinations.md#ecpds_get_overview) | Personal tokens | One summary of all the destinations the owner may read: how many are enabled, have bad transfers, have a queue or are stuck, and the number per scheduler status. |
| [`ecpds_get_queue`](responses/overview-and-destinations.md#ecpds_get_queue) | Personal tokens | The backlog of one destination: transfers, bytes and oldest scheduled time per status that is not final, how long the oldest due queued transfer has waited, and the Done transfers of the last 24 hours. |
| [`ecpds_search_transfers`](responses/overview-and-destinations.md#ecpds_search_transfers) | Personal tokens | The transfers of one destination in a period, by part of the file name and by status, newest first, with sizes and times. |
| [`ecpds_get_transfer`](responses/overview-and-destinations.md#ecpds_get_transfer) | Personal tokens | One transfer with its history: each status change, bytes sent and whether it was an error. |
| [`ecpds_get_destination_properties`](responses/overview-and-destinations.md#ecpds_get_destination_properties) | Personal tokens | The settings of a destination as its Parameters page shows them: retry and start counts and frequencies, connection limits, host-failure and target-exists codes, filter, transfer group, source host, notification switches, options and script. |
| [`ecpds_get_host_properties`](responses/overview-and-destinations.md#ecpds_get_host_properties) | Personal tokens | The properties of a destination's hosts (delivery hosts in priority order and the acquisition source host): address, login, remote directory, limits, connection check, options and script. Never the password. |
| [`ecpds_get_destination_traffic`](responses/traffic-and-failures.md#ecpds_get_destination_traffic) | Personal tokens | The daily traffic of a destination (bytes, files, average rate) as its Traffic page shows it, with a trend. |
| [`ecpds_get_change_log`](responses/traffic-and-failures.md#ecpds_get_change_log) | Personal tokens | What changed on a destination and its hosts: who, when, and the before and after of each field. |
| [`ecpds_get_acquisition`](responses/traffic-and-failures.md#ecpds_get_acquisition) | Personal tokens | The source host of a destination and the files recently acquired from it. |
| [`ecpds_get_portal_traffic`](responses/traffic-and-failures.md#ecpds_get_portal_traffic) | Personal tokens | The Data Portal traffic of one data user, as its Portal Traffic page shows it. |
| [`ecpds_get_data_user`](responses/users-and-clients.md#ecpds_get_data_user) | Personal tokens | A data user: state, last login, destinations, policies, permissions and recent Portal traffic. |
| [`ecpds_get_global_traffic`](responses/traffic-and-failures.md#ecpds_get_global_traffic) | Personal tokens | The totals of the Data Rates and Portal Traffic pages, with a trend. |
| [`ecpds_list_data_users`](responses/users-and-clients.md#ecpds_list_data_users) | Personal tokens | The data users, a page at a time: state, comment, country, portal service, last login and number of destinations; filters by text, country, destination and state. |
| [`ecpds_get_data_user_properties`](responses/users-and-clients.md#ecpds_get_data_user_properties) | Personal tokens | The options of a data user as the Monitor shows them, with hidden values masked, and the number of its authorized SSH keys. |
| [`ecpds_list_web_users`](responses/users-and-clients.md#ecpds_list_web_users) | Personal tokens | The web users (Monitor accounts), a page at a time: name, state, last login and categories; filters by text, category and state. |
| [`ecpds_get_web_user`](responses/users-and-clients.md#ecpds_get_web_user) | Personal tokens | A web user: categories, the Monitor pages they give access to, and its options such as the limits of its access tokens. |
| [`ecpds_list_api_clients`](responses/users-and-clients.md#ecpds_list_api_clients) | Personal tokens | The command-line and REST API clients, a page at a time: comment, state, country, creation and last use, number of permissions. |
| [`ecpds_get_api_client`](responses/users-and-clients.md#ecpds_get_api_client) | Personal tokens | An API client: state, creation and last use, and its permission patterns. |
| [`ecpds_list_web_user_events`](responses/events-and-products.md#ecpds_list_web_user_events) | Personal tokens | What the web users did in the Monitor, newest first, a page at a time, in a window of at most 3 days; filters by user, text and failure. |
| [`ecpds_rank_web_user_events`](responses/events-and-products.md#ecpds_rank_web_user_events) | Personal tokens | The web users, or the actions, with the most events in a window of at most 7 days, with the failed ones. |
| [`ecpds_list_data_events`](responses/events-and-products.md#ecpds_list_data_events) | Personal tokens | The files data users uploaded or downloaded, newest first, a page at a time, in a window of at most 3 days; filters by user, destination, protocol, direction and file name. |
| [`ecpds_rank_data_events`](responses/events-and-products.md#ecpds_rank_data_events) | Personal tokens | The data users, destinations, protocols, transfer servers or directions with the most files or bytes in a window of at most 3 days. |
| [`ecpds_list_api_events`](responses/events-and-products.md#ecpds_list_api_events) | Personal tokens | The calls of the API clients, newest first, a page at a time, in a window of at most 3 days; filters by client, outcome, service and message. |
| [`ecpds_rank_api_events`](responses/events-and-products.md#ecpds_rank_api_events) | Personal tokens | The API clients, services or outcomes with the most calls in a window of at most 7 days, with the refused calls. |
| [`ecpds_get_product_summary`](responses/events-and-products.md#ecpds_get_product_summary) | Personal tokens | One row per run of a product (a product at a cycle time for a product time): steps, completed, started, expected, late and not received, the worst delay and the first and last arrival. |
| [`ecpds_get_product_steps`](responses/events-and-products.md#ecpds_get_product_steps) | Personal tokens | The steps of the products with their status, scheduled and arrival times, minutes ahead of the schedule and Monitor colour band, the latest scheduled first, a page at a time. |
| [`ecpds_get_system_topology`](responses/system-and-hosts.md#ecpds_get_system_topology) | Personal tokens | The system as the System Topology page shows it, read live: Master, connected Monitors, database nodes and Data Movers with host, network services, connection state and physical location. |
| [`ecpds_get_live_kpis`](responses/system-and-hosts.md#ecpds_get_live_kpis) | Personal tokens | The figures of the Live Earth page, read from the Master's memory: the bytes actually transferred in the last 24 hours (total and by host type), the Data Portal activity (open sessions, upload and download rates), the storage of the Data Movers (used, capacity, percent) and the transfers in progress, which the Data Movers report only while a Live Earth page is open (otherwise `null`, which does not mean that nothing is transferring) unless the Master option `liveTransferMonitoringForceEnabled` is on, see [Live Earth](monitor-ui/monitoring.md#live-earth). |
| [`ecpds_list_hosts`](responses/system-and-hosts.md#ecpds_list_hosts) | Personal tokens | The hosts the user may open, a page at a time: name, type, enabled, address, network, transfer method, cloud provider, comment, number of destinations, place and coordinates (null if unknown) and the history entries and errors of the last 24 hours. Filter by name or address, type, network, enabled, `hasLocation`, or `withErrors` (only the hosts that had errors in the last 24 hours, the worst first). Pages of up to 500 hosts. |
| [`ecpds_get_host_destinations`](responses/system-and-hosts.md#ecpds_get_host_destinations) | Personal tokens | The destinations that use one host (`hostId` from `ecpds_list_hosts`), as delivery host with its priority or as acquisition source, with their enabled state and scheduler status. Only destinations the user may read are listed, and only for a host the user may open; destinations left out are not counted. At most 200 are returned, and `truncated` says if there were more. |
| [`ecpds_get_option_help`](responses/system-and-hosts.md#ecpds_get_option_help) | Personal tokens | What one option of a destination or a host means, as the Monitor's editors explain it, for example `acquisition.fileage`: the same text for every user, with no destination or host data. Take the name from the options of `ecpds_get_destination_properties` or `ecpds_get_host_settings`. |
| [`ecpds_get_host_settings`](responses/system-and-hosts.md#ecpds_get_host_settings) | Personal tokens | The settings of one host by its identifier (`hostId` from `ecpds_list_hosts`), for a host the user may open: address, login, remote directory, limits, connection check, notifications, filter, transfer group, comment, options (hidden values as `********`), script and the number of destinations that use it. Never the password. |
| [`ecpds_list_data_movers`](responses/system-and-hosts.md#ecpds_list_data_movers) | Personal tokens | The Data Movers, a page at a time: transfer group, host and port, enabled, replicate and check flags, the transfer limit, last update, whether it is available now and the share of the last 24 hours. |
| [`ecpds_get_data_file`](responses/reference-lists-and-documentation.md#ecpds_get_data_file) | Personal tokens | One data file as its Data File page shows it (source, size, checksum, arrival, product metadata, retrieval) and its transfers to the destinations the user may read, with the number of the others. |
| [`ecpds_get_destination_metadata`](responses/reference-lists-and-documentation.md#ecpds_get_destination_metadata) | Personal tokens | The metadata of a destination as its Metadata page shows it: contract, contacts, comments and notes by field. Password-type values are always hidden. |
| [`ecpds_list_transfer_methods`](responses/reference-lists-and-documentation.md#ecpds_list_transfer_methods) | Personal tokens | The transfer methods, a page at a time: module, enabled, restrict and resolve flags, comment and number of hosts. The options are not shown. |
| [`ecpds_list_transfer_modules`](responses/reference-lists-and-documentation.md#ecpds_list_transfer_modules) | Personal tokens | The transfer modules, a page at a time: class, enabled and number of methods that use it. |
| [`ecpds_list_policies`](responses/reference-lists-and-documentation.md#ecpds_list_policies) | Personal tokens | The policies of the data users, a page at a time: enabled, comment and number of destinations and users. The rules are not shown. |
| [`ecpds_list_categories`](responses/reference-lists-and-documentation.md#ecpds_list_categories) | Personal tokens | The categories of the web users, a page at a time: name, description, enabled and number of resources and web users. |
| [`ecpds_list_transfer_groups`](responses/system-and-hosts.md#ecpds_list_transfer_groups) | Personal tokens | The transfer groups, a page at a time: comment, enabled, roles (replicate, filter, backup) and minimum counts, cluster, the Data Movers and the bytes used and total of each storage volume. |
| [`ecpds_get_hosts`](responses/overview-and-destinations.md#ecpds_get_hosts) | Personal tokens | The hosts of a destination in priority order: type, enabled state, last connection check, recent errors and the last error text. No addresses or credentials. |
| [`ecpds_get_delivery_trace`](responses/traffic-and-failures.md#ecpds_get_delivery_trace) | Personal tokens | What the transfer module reported about the recent failed delivery attempts of a destination or host: protocol versions, negotiated algorithms, authentication methods tried, steps with their timing, how it ended and the socket statistics (SFTP), or the FTP control commands and replies with their timing, the data connection and the socket statistics (FTP). |
| [`ecpds_analyze_failures`](responses/traffic-and-failures.md#ecpds_analyze_failures) | Personal tokens | The failures of a destination over a period: by host (errors, first and last error, last delivery), the most frequent error texts, the transfer servers, the errors hour by hour, and plain observations. Never a cause. |
| [`ecpds_get_destination_status`](responses/overview-and-destinations.md#ecpds_get_destination_status) | Personal tokens and the assistant widget | Destination identifier, enabled flag, recorded scheduler status, observation time and software version. |
| [`ecpds_get_recent_failures`](responses/overview-and-destinations.md#ecpds_get_recent_failures) | Personal tokens and the assistant widget | A bounded page of transfer identifiers, last recorded problem times and current statuses. Without `from` and `until` the window is the last 24 hours, and without `limit` a page has 20 entries. |
| [`ecpds_diagnose_destination`](responses/overview-and-destinations.md#ecpds_diagnose_destination) | Personal tokens and the assistant widget | Deterministic status and recorded-problem observations, checks and limitations; no cause determination. |
| [`ecpds_search_documentation`](responses/reference-lists-and-documentation.md#ecpds_search_documentation) | Personal tokens and the assistant widget | Ranked search of the OpenECPDS documentation of the running version. |
| [`ecpds_read_documentation`](responses/reference-lists-and-documentation.md#ecpds_read_documentation) | Personal tokens and the assistant widget | Lines of one documentation page (or selected source file) returned by a search. |
| [`ecpds_list_documentation`](responses/reference-lists-and-documentation.md#ecpds_list_documentation) | Personal tokens | The pages and source files that can be searched and read. |
| [`ecpds_search_source`](responses/reference-lists-and-documentation.md#ecpds_search_source) | Personal tokens and the assistant widget | Ranked search of the packaged transfer, scheduling and protocol source files. |

The last four tools are described in [Documentation tools](#documentation-tools).

Failure observations cover the **latest recorded problem per retained
transfer**, not every failed attempt. A transfer can therefore appear even
after a successful requeue. Absence of results does not prove that no failures
occurred. Specify a UTC start and end, at most 24 hours apart and within the
last seven days; request at most 100 results. Reuse the same destination and
time window with the returned continuation cursor.

`ecpds_list_destinations` takes no required argument. It returns the
destinations the token's owner may read, applying the same permissions as the
Monitor's destination pages, so the list is the owner's own view and never more.
`total` is the number of all such destinations (or of those matching `contains`).
Use `contains` (up to 64 characters of letters, digits, `.`, `_` and `-`; matched
anywhere in the name, ignoring case) to narrow the list, `limit` (1 to 500,
default 100) to size a page, and the returned `nextCursor` as `cursor` to read
the next page. `failuresReadable` tells whether `ecpds_get_recent_failures`
will be accepted for that destination. Each call is audited as
`destination.list.read`.

Three more filters answer questions such as "which destinations are stopped?"
or "which ones have problems?", and they combine with each other and with
`contains`; `total` counts the matches:

- `active` (`true` or `false`) keeps the enabled or the disabled destinations.
- `status` keeps one scheduler status code, such as `WAIT`, `STOP` or `EXEC`
  (letters only, case ignored). Each entry's `schedulerStatus` is the recorded
  value.
- `badTransfers=true` keeps the destinations that have transfers listed as bad
  by the Monitor: waiting after a start, requeued by the scheduler or past the
  retry limit, stopped without a user decision, or failed; deleted transfers
  are ignored. Each entry's `badTransfers` is that same check. It is `false`
  when `failuresReadable` is `false`, so the list never shows more than the
  caller could read, and the filter then leaves those destinations out.

The list also answers questions about queues and about "the worst first":

- `country` (two letters) keeps one country. Each entry shows its `country`.
- Each entry shows `schedulerStatus` (the internal code, such as `STOP`) and `userStatus`, the label an operator
  set by hand (empty when none). The Monitor writes them together, for example "Stopped-admin".
- `minQueued` keeps destinations with at least that many queued (`WAIT`)
  transfers; `stuckMinutes` keeps those whose oldest *due* queued transfer
  (scheduled time already passed) has waited at least that many minutes.
  Each entry has `queued`, `transferring` and `oldestDueQueuedSeconds` (-1 if
  nothing is due), and `badTransferCount` (the number of bad transfers; 0 if
  failures are not readable).
- `sort` is `name` (default), `bad`, `queued` or `stuck`: the destinations with
  the most bad transfers, the longest queue or the oldest waiting transfer
  come first. Filters on queues and a sort other than `name` read all the
  queued transfers once, so they cost more than a name-ordered page; the
  cursor then continues at a row number, so a page boundary can move a little
  if queues change between two requests.

`ecpds_get_assistant_config` takes no argument and returns `systemPrompt`, `suggestions`, `limits` and a `version`.
Each suggestion is one of the [prompts](#prompts) as plain data: `id`, `title`, `description`, its `arguments`, the
`template` (arguments appear as `{destination}` or `{file}`) and the `tools` it uses, so that an application can hide
a suggestion whose tools the user cannot call. The `version` (12 hexadecimal characters) changes whenever any other
field changes, and `ecpds_get_capabilities` reports it as `assistant.configVersion`, so an application keeps its copy
until then. The REST route is `GET /api/operations/v1/assistant-config`.

`ecpds_get_capabilities` takes no argument and tells a client what to offer. `features` has one entry for each
family of tools (`overview`, `destinations`, `hosts`, `failures`, `traffic`, `dataUsers`, `webUsers`, `apiClients`,
`webUserEvents`, `dataEvents`, `apiEvents`, `products`, `dataMovers`, `transferGroups`, `topology`,
`liveKpis`, `transferMethods`, `transferModules`, `policies`, `categories` and `dataFile`) and is `true` only if a call can
succeed now: the token has the scope, and the owner may open the Monitor page the tools need (the same check each
call makes). Operations on one destination are checked for each destination, so `destinations` and `failures` do
not promise a particular one. It also returns the token's `expiresAt`, the limit of simultaneous calls
(`maxConcurrent`), `actions.available` (always `false`: the service is read-only) and `tools`, the names of the tools
that can be called. It grants nothing and a client must still handle `FORBIDDEN`. The REST route is
`GET /api/operations/v1/capabilities`.

`ecpds_get_overview` takes no argument and returns the counts for everything
the owner may read: `destinations`, `enabled`, `disabled`, `withBadTransfers`,
`withQueuedTransfers`, `stuck` (oldest due queued transfer waiting 60 minutes
or more), `queuedTransfers`, `runningTransfers`, `standbyTransfers` (transfers on stand-by)
and the number of destinations per scheduler status. It is the natural first call for "is everything fine?";
`ecpds_list_destinations` then shows which destinations.

`ecpds_get_queue` takes a `destination`. Per status that is not final
(arriving, preset, fetching, stand-by, queued, transferring, requeued, stopped,
failed, interrupted) it gives the number of transfers, their bytes and the
oldest scheduled time, plus `oldestDueQueuedSeconds` and the Done transfers
that were scheduled during the last 24 hours. It counts transfers whatever
their age, so a very old stopped transfer still shows.

`ecpds_search_transfers` takes a `destination` and optionally `from` and
`until` (UTC instants; both or neither; the default is the last 24 hours; at
most 7 days, within the last 90 days), `target` (part of the file name or path,
ignoring case; up to 128 characters: letters, digits and `. _ / @ = + , : ~ - space`), `status` (a
transfer status code such as `DONE`, `FAIL`, `RETR`, `STOP` or `WAIT`),
`limit` (1 to 100, default 25) and the returned `nextCursor` as `cursor`. The
period applies to the transfer's **product time**, the date the Monitor shows,
not to when it was delivered; each transfer carries its own scheduled, start
and finish times, size, bytes sent, number of starts and requeues. The comment
and user status of a transfer appear only when the token's owner may open the
destination's unsuccessful-transfers page.

`ecpds_get_transfer` takes a `destination` and a `transfer` identifier (from a
search or from `ecpds_get_recent_failures`) and returns the transfer with up to
50 history entries, newest first. The host name, the transfer server (Data Mover) that ran
the attempt (empty when the entry has no recorded server) and the
comments are included under the same condition as above. A transfer of another destination is
reported as not found.

`ecpds_get_hosts` takes a `destination` and needs the permission to open the
unsuccessful-transfers page, because error texts come
from the remote systems. It lists the destination's hosts by priority with
their type, whether they are enabled, the result of the last connection check,
the history entries and errors of the last 24 hours, and the last error text of
the last seven days (single line, at most 200 characters). Host names are the
nicknames; addresses, logins and options are in `ecpds_get_host_properties`.

`ecpds_analyze_failures` takes a `destination` and optionally `from` and
`until` (both or neither; the last 24 hours by default, at most 3 days) and
`host` (a host name as `ecpds_get_hosts` shows it) to focus on one host. It
needs the same permission as `ecpds_get_hosts`, because error texts come from
the remote systems. It reads the history entries of the period once and
returns:

- `hosts`: for each host the history entries, the errors, the deliveries, the
  error ratio, the first and last error, the last delivery and a `state` that
  says whether the last recorded error is after the last recorded delivery
  (with `host`, every host is still listed for comparison and the rest is for
  that host only);
- `errorTexts`: the ten most frequent error texts, after the numbers, the
  addresses and the paths are replaced (so `Connection refused: 10.1.2.5:22`
  and `...: 10.1.2.9:22` are one text), each with its count, share, hosts, first
  and last time and one original example; `errorTextsCoverage` says whether all
  the errors are covered;
- `transferServers`: the history entries, errors and deliveries per transfer
  server that ran the attempt, as each history entry records it;
  `transferServersRecorded` says for how many entries that is known (an entry
  without a recorded server is attributed to the server its transfer was last
  given to, which can differ from the one that ran an earlier attempt);
- `timeline`: the entries, errors and deliveries hour by hour;
- `observations`: plain statements such as errors concentrated on one host or
  one transfer server, every host affected, one error text dominating, a host
  whose last error is after its last delivery, and the hour the share of errors
  rose from under 20% to 50% or more.

It describes what the history records and never a cause; use
`ecpds_get_host_properties`, `ecpds_get_change_log` and `ecpds_search_source`
to see how the host is set up, what changed and what in the code produces an
error text. A history entry is one status change of a transfer attempt, so one
attempt can write several. A busy destination over 3 days can take several
seconds (about 5 s for 1.5 million history entries); prefer a shorter period.

`ecpds_get_delivery_trace` takes a `destination` and optionally `from` and
`until` (both or neither; the last 24 hours by default, at most 3 days), `host`
(a host name as `ecpds_get_hosts` shows it), `transfer` (an id) and `limit`
(1 to 10, 3 by default). It returns the most recent traces, newest first, each
with the time, the transfer, the host, the transfer server, the protocol,
whether the attempt failed and the `trace` text: the lines the protocol
library reports (remote and local version strings, the algorithms the server
proposes and the ones negotiated, the authentication methods offered and
tried), the steps of the module with their time in milliseconds since the
start of the attempt, how the attempt ended (the exception and its causes) and
the socket statistics (round trip time, congestion window, segments). The
text is at most 6,000 characters (the middle is left out when it is longer) and never
holds a password or a key. It needs the same permission as `ecpds_get_hosts`.
It is the second step after `ecpds_analyze_failures`: compare the trace with
`ecpds_get_host_properties` (the options the host sets) and look in the code
with `ecpds_search_source` for what produces a message.

Traces are written by the Data Mover for the failed attempts only, unless the
host sets `ectrans.trace` to `all` (every attempt, for a host under
investigation) or `off`, and kept 14 days. The SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth modules record one (FTP and FTPS: the control commands with the password masked, each reply
with its time, the connections and, for FTPS, the TLS protocol, cipher suite and
the server certificate; SFTP: the library lines, algorithms and authentication
methods; S3: each request with its operation, target, status, the request
identifiers (`x-amz-request-id`, `x-amz-id-2`), the time taken, the retries and,
for a failure, the AWS error code; HTTP and WebDAV: each request including redirects
and retries with its status, time, selected response headers and the TLS session; GCS: each request with its status, time, the upload
identifier and, for a failure, the Google error code; Azure: each request with its status, time, `x-ms-error-code`
and `x-ms-request-id`; FDB: the connection settings, each step with its timing and
counts and the failing step; Exec: the script, its exit code and the end of its error
output; ECauth: the host selected, the session, each command with its OK/KO reply and
time); the other modules (Portal, Test) record none.

`ecpds_get_destination_properties` takes a `destination` and shows what the
Monitor's Parameters page of that destination shows: data user, country,
enabled state, comment, and under `settings` the retry and start counts and
frequencies, connection and pending limits, `onHostFailure` and `ifTargetExists`
(codes as stored; see [Destinations](monitor-ui/destinations.md)), maximum
file size and inactivity, filter, transfer group, `sourceHostId` and the
acquisition flag, plus the notification switches, `options` and `script`. It
needs only the permission to open the destination.

`ecpds_get_host_properties` takes a `destination` and lists its hosts: the
delivery hosts in priority order (`role` `delivery`) and the host the
destination acquires from (`role` `source`). For each host the user is allowed
to open in the Monitor (`/do/transfer/host/<id>`) it gives the address, login,
remote directory, maximum connections, retry count and frequency, connection
check settings, notification switches, acquisition frequency (in seconds), filter, transfer
group, network and comment, plus the data field as `options` and `script`. A
host the user may not open is listed with `propertiesReadable=false` and
nothing else. This is what to read when a destination fails to connect, log in
or find its directory, or when a module option looks wrong.

<a id="what-is-never-returned"></a>

What is never returned or is hidden:

- **Passwords** are never returned.
- **Options** marked `visible=false` in `ectrans-options.properties` (values the
  system keeps itself, such as `ectrans.lastupdate`) are left out, as the Monitor
  does not show them. Options declared `secured` show `********`, and so does any
  option whose name says it holds a credential (`password`, `passphrase`,
  `secret`, `token`, `privatekey`, ...) unless its value is a plain switch or
  number, such as `ftp.nopassword=yes`, and a `password=`, `secret=` or
  `token=` written inside another value (for example `ectrans.notifyAuth`).
- The **script** after the options is returned as stored (up to 20,000
  characters, indentation kept), without masking, because it holds logic and no
  secrets: credentials are read from the options when it runs.

Both tools use the Monitor's own permissions and are audited as
`destination.properties.read` and `host.properties.read`.

### Traffic, changes, acquisition and data users

These tools answer "is it slower than usual?", "what changed?", "why does no new
data arrive?" and "what is this data user doing?". They read the same figures as
the Monitor pages and use the same permissions.

- `ecpds_get_destination_traffic` takes a `destination` and optional `days`
  (1 to 365, default 30). It returns one entry per day, newest first, with the
  bytes, files and average rate in Mbit/s, as the destination's Traffic page
  (`/do/transfer/destination/<name>?mode=traffic`). A day without transfers has
  no entry. The `trend` compares the latest complete day (today is left out)
  with the average of the up to seven days before it (no trend is given when fewer than four earlier days have data) and says whether it is
  *much lower* (down 50% or more), *much higher* (up 100% or more) or *within
  the usual range*. It is a hint, not a verdict. It needs only the permission to
  open the destination.
- `ecpds_get_change_log` takes a `destination`, optional `days` (1 to 365,
  default 30) and `limit` (1 to 50, default 20). It lists, newest first, who
  changed what and when, as the Monitor's Change log does: the fields of the
  destination and of its hosts (address, login, directory, limits, ...) with
  their value before and after, the options that changed, and the allocation,
  enabling or removal of hosts. A change of a host appears only if the user may
  open that host, and `entriesHiddenForHosts` counts those that do not. The
  **password** of a host appears only as modified. An option whose value is
  hidden (`********`) appears with `********` on both sides when it changed. A
  change of the script is reported as modified; read the current script with
  `ecpds_get_host_properties`.
- `ecpds_get_acquisition` takes a `destination` and an optional `limit` (1 to
  100, default 20). It shows the source host of the destination and its
  acquisition frequency in seconds, the last connection check, the time since
  the latest file, the files and bytes acquired in the last 24 hours (among the
  latest 100 files of that host) and the most recent files with their size,
  product time, acquisition time, data mover and download time. The source host
  may serve several destinations. The files appear only if the user may open the
  source host.
- `ecpds_get_portal_traffic` takes a data `user` and optional `days` (1 to 365,
  default 30): connections, denied attempts, bytes uploaded and downloaded and
  rates per day, with a trend, as `/do/user/incoming/portaltraffic/<user>`.
- `ecpds_get_data_user` takes a data `user`: state, comment, country, portal
  service, last login time and origin, destinations, policies and permissions,
  and the Portal traffic of the last 7 days if the user may open that page.
  Passwords, keys and secrets of a data user are never returned. The user needs
  permission to open `/do/user/incoming/<user>`.
- `ecpds_get_global_traffic` takes optional `days` (1 to 90, default 14) and
  returns the totals of every destination and of the Data Portal, with a trend
  for each. A section is `null` if the user may not open the matching page
  (`/do/datafile/datarates`, `/do/datafile/portaltraffic`) and is then named in `sectionsNotOpen`. A section the
  user may open but that has no traffic in the period is not `null`: its `days` list is empty and its `summary` says
  that nothing was recorded. A `trend` that cannot be computed (fewer than four earlier days with traffic) is `null` with a
  `trendNote`.

`ecpds_get_portal_traffic`, `ecpds_get_data_user` and `ecpds_get_global_traffic` are not about one
destination, so there is no destination to check: each needs the permission to open the matching Monitor page (see
[Permissions](#permissions-of-each-tool)). Every call is audited; the [usage report](#usage-report) lists the operation names.

The account tools list and show the data users, web users and API clients:

- `ecpds_list_data_users`, `ecpds_list_web_users` and `ecpds_list_api_clients`
  list the accounts a page at a time, sorted by identifier. All arguments are
  optional: `search` (part of the identifier, name or comment, not case
  sensitive, up to 64 characters), `enabled` (`true` or `false`), `limit`
  (1 to 100, default 50) and `offset` (default 0); data users also take
  `country` (two letters) and `destination`, web users `category`.
  `hasMore` is `true` when another page follows: ask again with a larger
  `offset`.
- `ecpds_get_data_user_properties` takes a data `user` and returns its options
  as the Monitor shows them (for example the `portal.*` limits), with the value
  of a hidden or credential-like option replaced by `********`, plus whether the
  user is synchronized and the number of lines of its authorized SSH keys.
- `ecpds_get_web_user` takes a web `user`: name, state, last login time, its
  categories, the Monitor pages those categories give access to (at most 300;
  a path ending with `/` covers everything below it) and its options, such as
  `monitor.apiMaxConcurrent`.
- `ecpds_get_api_client` takes a `client` identifier: state, comment, country,
  creation and last use times and the permission patterns (at most 200).

Passwords, password hashes, S3 secrets, API client secrets, SSH keys, tokens and
the hosts the accounts connected from are never returned by any of these tools.

The event tools read the three logs of the Monitor and rank them:

- `ecpds_list_web_user_events` (Web User Events page), `ecpds_list_data_events`
  (Data User History page) and `ecpds_list_api_events` (API Events page) return the
  newest events first. The window is the last 24 hours unless `from` and `until`
  (UTC ISO-8601 instants) are given; it may not be longer than 3 days and it may be
  as far back as the log goes: the web user events, the data events and the API
  events are kept 14 days, the days the Monitor pages offer, and an older window is
  empty. `limit` is 1 to 100 (default 50). When `truncated`
  is `true`, ask again with `nextCursor` as `cursor`: the page continues the same
  window, without counting or skipping events. Web user events leave out logins and
  logouts, as the page does.
- The filters are `user` and `search` (part of the action or comment) and `failed`
  for web user events; `user`, `destination`, `protocol`, `upload` (`true` for
  uploads, `false` for downloads) and `search` (part of the file name) for data
  events; `client`, `success`, `service` and `search` (part of the message) for API
  events. `search` and `service` are not case sensitive and take up to 64 characters.
- `ecpds_rank_web_user_events`, `ecpds_rank_data_events` and
  `ecpds_rank_api_events` give the first `limit` (1 to 50, default 10) names with
  the most events in the window, most first. `by` chooses what is ranked: `user` or
  `action` for web user events; `user`, `destination`, `protocol`, `server` or
  `direction` for data events, with `metric` `files` (default) or `bytes`;
  `client`, `service` or `outcome` for API events. The window is at most 7 days
  (3 days for data events). A ranking takes only some of the filters of the list: `user` for web user events; `user`, `destination`, `protocol` and `upload` for data events; `client`, `success` and `service` for API events. A ranking returns
  the number of events and the last time for each name, and for data events the
  bytes sent, the transfer time and the average rate.
- Addresses of web users, data users and API clients are shown with their
  identifying part hidden (`192.168.*.*`, `2001:db8:*`, `*.example.org`), texts are
  shortened to one line and anything that looks like a credential in a comment or
  message is replaced by `********`. Times of web user events are those of the
  Master's clock.

Every query reads only its window. A call that takes too long ends with `TIMEOUT`;
a very busy system may need a shorter window. The event queries need the index
`apiEventDate` of the `API_EVENT` table (and the product tools the index
`productStatusSchedule` of `PRODUCT_STATUS`) to stay fast on a large table. Both
indexes are defined in `docker/ecpds/database/ecpds.sql`.

The product tools show the monitoring of the products, the data of the Monitor's
Monitoring Overview and Product Summary pages:

- A product is a stream at a cycle time (for example `GWAEF` at `12`) and has steps of
  a type (for example `fc`). Each step has a scheduled time and, once it has
  arrived, the time of its arrival; its status is `expected`, `started` or
  `completed`.
- `ecpds_get_product_steps` lists the steps whose scheduled time is in the window
  (the last 24 hours unless `from` and `until` are given; at most 3 days; `until` may
  be up to a day ahead to see what is expected), the latest first, a page at a time
  with `limit` (1 to 100, default 50) and `nextCursor`. Filters: `product`, `time`,
  `type`, `step`, `status` and `late` (`true` for the steps that are late).
- Each step has `minutesAheadOfSchedule`, counted as the Monitor does: the minutes
  between its scheduled time and its arrival (or now, if it has not arrived), plus
  its buffer; a negative number is a delay. `band` is the colour of the Monitor:
  `moreThan30MinutesAhead` (green), `30to15MinutesAhead` (yellow),
  `15to0MinutesAhead` (orange), `late` (purple) and `notReceived` (red: still
  expected more than 15 minutes after its time).
- `ecpds_get_product_summary` gives one row per run of a product in a window of at
  most 7 days: the number of steps, how many are completed, started or expected, how
  many are late or not received, the worst delay and the first and last scheduled and
  arrival times. It takes `product`, `time` and `type`, `limit` (1 to 100, default
  50) and `offset`, and `hasMore` tells whether another page follows. Use it to find
  the runs that are late, then the steps tool to see which steps.
- Comments of a step are shortened and anything that looks like a credential is
  hidden. The data is the same the Monitor shows, read from the database
  with the same arithmetic; the tools do not need the Monitor's own calculated grid.
  The queries need the index `productStatusSchedule` of `PRODUCT_STATUS`.

`ecpds_diagnose_destination` requires only `destination`; `from`, `until` and
`limit` are optional (the last 24 hours and 20 entries by default), with the same window and page-size bounds as recent failures. It
reads only the first page: use the returned `failures.nextCursor` with
`ecpds_get_recent_failures` to request more. It also names the documentation
pages worth reading (`documentation`) and the tools to call next (`next`). The result's top-level
`destination` identifies the requested destination and matches the nested
`status.destination` and `failures.destination`. The nested `status` and `failures`
each carry their own observation time and build; `failures` also includes the
requested period, coverage and truncation. These are separate reads, **not an
atomic snapshot**. The checks report only whether the destination is active
and whether this page contains recorded problems. They do not establish the
cause of an issue or overall health. Both underlying Master operations check
their ordinary permissions and produce their ordinary audit events; failure or
denial of either produces an error, not partial diagnostic evidence.

## Quick start: personal tokens only

A web user signs in to the Monitor, generates a personal token from the user
menu and puts it in the MCP client. Two small settings enable the service.
Because the Master checks the owner's account and Monitor permissions on every
call (a verified token is trusted for 5 seconds by default, see
`authCacheSeconds`), removing a permission, disabling the account or revoking the
token takes effect within a few seconds.

A token gives read access to destination status, recent failures and
destination diagnosis, plus the [documentation tools](#documentation-tools). It
grants no web permission that its owner does not already have, and no write
operation.

MCP is on by default. The one setting is the Monitor's public HTTPS origin,
exactly as users type it in the browser, for example `https://monitor.example`
(scheme and host, plus the port if it is not 443; no path and no trailing
slash). Set it as `MONITOR_PUBLIC_URL` on **both** the Monitor and the Master;
nothing else is required.

1. **Set `MONITOR_PUBLIC_URL`.** The Monitor launcher passes it as
   `-Dmcp.publicUrl` and starts MCP automatically when the MCP runtime is
   installed. The Master launcher passes it as `-Dmonitor.publicUrl`, and the
   Master derives its token audience as `MONITOR_PUBLIC_URL` followed by
   `/mcp/`. With several Monitors, see
   [Several Monitors](#several-monitors). In the standalone image the default is `https://localhost:8443`;
   override it when you browse from another name or port:

    ```bash
    docker run -d ... -e MONITOR_PUBLIC_URL=https://myhost.example:8443 ... \
      <standalone image>
    ```

    In Kubernetes, set the same value in the `MONITOR_PUBLIC_URL` environment
    variable of the Master and Monitor workloads (the base manifests define it
    with an empty value):

    ```yaml
    env:
      - name: MONITOR_PUBLIC_URL
        value: https://monitor.example:3443
    ```

2. **Restart** the Master and the Monitor with their normal service
   management. A configuration error stops the MCP service from starting;
   the Monitor log names the setting that is wrong. If no public URL is set,
   MCP is not started, the Monitor logs an informational line and the menu
   entry stays hidden.
3. **Generate a token.** Each web user opens the signed-in user menu beside
   **Sign Out**, selects **Access tokens (AI & API)**, enters a recognizable name
   (for example *My laptop*), chooses an expiry within the displayed limit and
   copies the token. It is shown only once. See
   [Personal access tokens](#personal-access-tokens) for the lifecycle.
4. **Configure the client** as described in [Connect a client](#connect-a-client).

Optional overrides:

- `/etc/ecpds/mcp.properties` (path selected by `MCP_CONFIG`) is optional.
  A `publicUrl` in it overrides `MONITOR_PUBLIC_URL`; its other keys are
  optional limits (below).
- In the Master's `[OperationalApi]` section, `audience` overrides the derived
  value. It must equal the Monitor origin followed by `/mcp/`:

    ```ini
    [OperationalApi]
    audience=https://monitor.example/mcp/
    ```

- Several Monitors: see [Several Monitors](#several-monitors).
- `MCP_ENABLED=false` in the Monitor's environment switches MCP off;
  `MCP_ENABLED=true` makes a missing runtime a startup error. Unset means
  automatic.

The optional settings of `mcp.properties` have these defaults:

| Setting | Default | Range | Meaning |
|---|---|---|---|
| `idleTimeoutSeconds` | `300` | 1 to 86400 | A session that is idle for this long is closed. |
| `maxSessions` | `128` | 1 to 10000 | Maximum simultaneous MCP sessions. |
| `maxConcurrent` | `32` | 1 to 256 | Maximum simultaneous tool calls and REST requests of this Monitor (all users and tokens). It protects the Monitor only: the limits that apply to a user, on the whole system, are set on the Master (see below). |
| `maxQueue` | `64` | 0 to 10000 | Calls that wait for a free slot when all `maxConcurrent` slots are busy. A waiting call is still bound by `requestTimeoutSeconds`. Use `0` to refuse at once. |
| `authCacheSeconds` | `5` | 0 to 60 | How long a verified personal token is trusted before the Master is asked again. A revoked token stops working within this time. Use `0` to ask the Master on every request. |
| `requestTimeoutSeconds` | `10` | 1 to 300 | Time allowed for one request. |
| `maxRequestBytes` | `65536` | 1024 to 1048576 | Largest request body and query string. |
| `assistantSessionSeconds` | `900` | 60 to 3600 | Lifetime of an assistant-widget session token. |
| `assistant.enabled` | `false` | `true` or `false` | Enables the session endpoint used by the [assistant widget](#optional-monitor-assistant-widget). |
| `knowledge.enabled` | `true` | `true` or `false` | Offers the [documentation tools](#documentation-tools). Set to `false` to switch them off. |
| `assistantConfig.systemPromptFile` | none | path of a text file, at most 8192 characters | Replaces the built-in system prompt served by `ecpds_get_assistant_config`. The Monitor does not start if the file cannot be read. |
| `assistantConfig.toolCallsPerReply` | `8` | 1 to 20 | The number of tool calls one assistant reply may make, as advised to applications. |
| `assistantConfig.resultBytes` | `32768` | 1024 to 131072 | The largest tool result an application should pass to a model, in bytes. |
| `minimumApp.ios`, `minimumApp.android` | `1.0.0` | up to three numbers, such as `1.2.0` | The oldest version of the [mobile application](mobile-app.md) that this Monitor accepts, per platform, shown by `GET /api/operations/v1/server`. Only the iPhone application exists, so `minimumApp.ios` is the one that matters. |
| `oauth.issuer` | Empty (off) | HTTPS address | The OAuth authorization server (for example your Keycloak realm) that clients are sent to. Setting it switches on the [protected resource metadata](#sign-in-with-oauth-20-keycloak) and the sign-in hint in the `401` answer. The Master must accept the tokens too (`[OperationalApi] oauthEnabled`). Without a file entry, the environment variable `MCP_OAUTH_ISSUER` is used. |
| `oauth.scope` | `ecpds:read` | One scope name | The scope advertised to clients; it must be the Master's `oauthScope`. Without a file entry, the environment variable `MCP_OAUTH_SCOPE` is used. |

The Master's `[OperationalApi]` section has these settings:

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `yes` | Enables the operational API used by the MCP service. It is active only when the audience is known. |
| `audience` | `<MONITOR_PUBLIC_URL>/mcp/` | Optional. The Monitor's public origin followed by `/mcp/`. Must match exactly. A comma or space separated list accepts several Monitors ([Several Monitors](#several-monitors)). |
| `personalTokensEnabled` | `yes` | Allows web users to generate personal tokens. |
| `personalTokenDefaultDays` | `7` | Default token lifetime offered to users (never above `personalTokenMaxDays`). |
| `personalTokenMaxDays` | `365` | Longest lifetime a user can choose, in days (values above 365 are limited to 365). The shipped configuration sets `365`; when the key is missing from the configuration, `30` applies. The page offers 7, 14, 30, 60, 90, 180, 270 and 365 days up to this limit, plus the default. Unattended pipelines need long-lived tokens: raise the value (up to 365) for them. |
| `personalTokenMaxActive` | `10` | Maximum active tokens per user (1 to 100). |
| `pairingEnabled` | `no` | Lets users pair the OpenECPDS mobile application with their account ([Pairing a mobile application](#pairing-a-mobile-application)). It needs the operational API and personal tokens. |
| `pairingSeconds` | `300` | How long a pairing request waits for the user to approve it (60 to 900). |
| `pairingTokenDays` | `60` | Lifetime of the token given to a paired device, in days (1 to 365), never above the user's own maximum. |
| `mobileRenewPercent` | `30` | A paired application may renew its token during the last part of its life, in percent (1 to 90). |
| `mobileChainDays` | `365` | The longest time an application can stay paired by renewal alone, in days (30 to 1095); after that the user pairs again. |
| `pairingMaxPending` | `200` | Pairing requests waiting at the same time on this Master (1 to 10000). |
| `pairingPerAddressPerHour` | `10` | Pairing requests from one network address in an hour (1 to 1000). |
| `maxConcurrent` | `32` | Calls running at the same time on this Master, for all users and all Monitors (1 to 1024). A call mostly waits for the database. |
| `maxWaitSeconds` | `3` | How long a call waits for a free place (its user's or a shared one) before it is refused (0 to 8). |
| `userMaxConcurrent` | `8` | Calls of one web user running at the same time, on the whole system, whichever Monitor and token they use (1 to 256). |

### Limits of a web user

The limits that depend on the user are set on the Master and in the user's
properties, not in each Monitor's `mcp.properties`: two Monitors in front of the
same Master share them, and `mcp.properties` only protects the Monitor it is in.
An administrator can override the defaults for a web user in its **Properties**
field (`/do/user/user/<uid>`), or with the **AI & API access** fields of the edit page, which write the same properties
(see [Web User Options](concepts/web-user-options.md)):

| Property | Default from | Effect |
|---|---|---|
| `monitor.apiEnabled` | `yes` | Set to `no` to refuse access tokens, the AI CLI and the operational REST API (`/api/operations/v1/`) to this user: new tokens are refused and the tokens the user already has stop working (within a few seconds; they are kept, and work again when the option is set back to `yes`). The user can still list and revoke its tokens on the **Access tokens** page, which shows a notice instead of the creation form. |
| `monitor.apiMaxConcurrent` | `userMaxConcurrent` | Calls of the user at the same time (at most 256). |
| `monitor.apiMaxActiveTokens` | `personalTokenMaxActive` | Active tokens of the user (at most 100). |
| `monitor.apiMaxTokenDays` | `personalTokenMaxDays` | Longest token lifetime for the user, in days (at most 365). |

A call over the limit of its user waits up to `maxWaitSeconds`, then fails with
`RATE_LIMITED` (HTTP `429` with `Retry-After`). When the Master itself is full the
answer is `UNAVAILABLE` (HTTP `503`). A change of the properties applies within
a few seconds for `monitor.apiEnabled` and about ten seconds for the other limits, and at once for new tokens. The user sees its own
limits on the **Access tokens** page: the active tokens used out of the maximum,
the lifetime and the simultaneous calls, each marked *set on your account* or *system
default*, and the calls of the last 24 hours (total, not successful, and `RATE_LIMITED`).
The 24-hour count is kept in the memory of the Master, so it restarts with the Master.

Administrators can see and revoke the tokens of a user from the web user page of the Monitor (see
[Web Users](monitor-ui/users.md#web-users)); they cannot create a token for another user, and a token's secret is never shown again.
For the calls over the days, administrators use the **AI & API Traffic** pages of the Monitor (**Data Storage → AI & API
Traffic** for all users, and the icon on the page of a web user), which keep the number of calls, the failed
and refused ones and the time per call, per day.

Use the **same reachable HTTPS origin** on the Monitor and the Master
(`MONITOR_PUBLIC_URL`). Configure a matching Monitor certificate and client trust;
do not bypass certificate verification (see the
[standalone TLS guidance](getting-started/standalone-security.md)).

### Several Monitors

Large deployments can run several Monitors with different public names against
the same Master. On the **Master**, list every public origin in
`MONITOR_PUBLIC_URL`, separated by commas:

```bash
export MONITOR_PUBLIC_URL="https://monitor-1.example,https://monitor-2.example:8443"
```

On each **Monitor**, `MONITOR_PUBLIC_URL` stays a single value: that Monitor's
own origin. Restart the Master and the Monitors.

- A token is issued for the Monitor the user is signed in to, and only that
  Monitor accepts it. A token created on `monitor-1` is refused by `monitor-2`;
  the user generates a token on each Monitor they want to use.
- The **Access tokens (AI & API)** page refuses an address that is not in the list and
  names the allowed ones. The Monitor log line "Access tokens refused" shows,
  for each configured address, why it did not match.
- Removing an address from the list on the Master stops the tokens issued for it
  from working; the tokens of the other Monitors are not affected. The
  per-user limit (`personalTokenMaxActive`) counts the tokens of all Monitors.
- With `[OperationalApi] audience`, give the full resource URLs instead:
  `audience=https://monitor-1.example/mcp/,https://monitor-2.example:8443/mcp/`.

## Connect a client

Any client that supports Streamable HTTP MCP servers and a custom
`Authorization` header can connect. Use the endpoint
`https://monitor.example/mcp/` and send the personal token as a bearer token:

```text
Authorization: Bearer <personal-access-token>
```

With Claude Code (the Claude CLI), add the server once:

```bash
claude mcp add --transport http ecpds https://monitor.example/mcp/ \
  --header "Authorization: Bearer <personal-access-token>"
```

The word after `http` is the name your client shows for this server. The **Access
Token Guide** of the Monitor uses the Monitor's nickname in lowercase (letters,
digits and dashes; `ecpds` when there is none), so that several Monitors can be
added side by side.

Step by step, for a first connection with Claude Code:

1. Generate a token as described in [Personal access tokens](#personal-access-tokens)
   and keep it in an environment variable instead of typing it each time:

    ```bash
    export ECPDS_TOKEN='<personal-access-token>'
    ```

2. Add the server. Replace `monitor.example` by the address of your Monitor, exactly as you
   open it in your browser:

    ```bash
    claude mcp add --transport http ecpds https://monitor.example/mcp/ \
      --header "Authorization: Bearer $ECPDS_TOKEN"
    ```

3. Check that it is registered: `claude mcp list` shows `ecpds`, and the `/mcp` command
   inside Claude Code shows whether it is connected.
4. Ask a first question, for example "Use the ecpds tools to call ecpds_get_capabilities and tell
   me what I can read". If the answer lists tools, the connection works. If not, see
   [Troubleshooting](#troubleshooting).

A project can also declare the server in a `.mcp.json` file. Claude Code replaces `${ECPDS_TOKEN}` by
the environment variable, so the file holds no secret:

```json
{
  "mcpServers": {
    "ecpds": {
      "type": "http",
      "url": "https://monitor.example/mcp/",
      "headers": { "Authorization": "Bearer ${ECPDS_TOKEN}" }
    }
  }
}
```

To test the token without an AI client, call the REST adapter described below:

```bash
curl --fail -H "Authorization: Bearer $ECPDS_TOKEN" https://monitor.example/api/operations/v1/capabilities
```

Other clients use their own configuration for a remote HTTP server with a
header; consult the client's documentation for the exact syntax. Keep the
token out of shell history and shared configuration where the client offers a
secret store or an environment-variable reference.

The same bearer boundary exposes a narrow read-only REST adapter:

```text
GET /api/operations/v1/destinations?contains=...&country=...&active=...&status=...&badTransfers=...&minQueued=...&stuckMinutes=...&sort=...&limit=...&cursor=...
GET /api/operations/v1/overview
GET /api/operations/v1/capabilities
GET /api/operations/v1/assistant-config
GET /api/operations/v1/destinations/{destination}
GET /api/operations/v1/destinations/{destination}/failures?from=...&until=...&limit=...&cursor=...
GET /api/operations/v1/destinations/{destination}/queue
GET /api/operations/v1/destinations/{destination}/transfers?from=...&until=...&target=...&status=...&limit=...&cursor=...
GET /api/operations/v1/destinations/{destination}/transfers/{transfer}
GET /api/operations/v1/destinations/{destination}/hosts
GET /api/operations/v1/destinations/{destination}/failure-analysis?from=...&until=...&host=...
GET /api/operations/v1/destinations/{destination}/delivery-trace?from=...&until=...&host=...&transfer=...&limit=...
GET /api/operations/v1/destinations/{destination}/properties
GET /api/operations/v1/destinations/{destination}/host-properties
GET /api/operations/v1/destinations/{destination}/metadata
GET /api/operations/v1/destinations/{destination}/traffic?days=...
GET /api/operations/v1/destinations/{destination}/changes?days=...&limit=...
GET /api/operations/v1/destinations/{destination}/acquisition?limit=...
GET /api/operations/v1/traffic?days=...
GET /api/operations/v1/users/{user}
GET /api/operations/v1/users/{user}/traffic?days=...
GET /api/operations/v1/users/{user}/properties
GET /api/operations/v1/users?search=...&country=...&destination=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/web-users?search=...&category=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/web-users/{user}
GET /api/operations/v1/api-clients?search=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/api-clients/{client}
GET /api/operations/v1/web-user-events?user=...&search=...&failed=...&from=...&until=...&limit=...&cursor=...
GET /api/operations/v1/web-user-events/ranking?by=...&user=...&from=...&until=...&limit=...
GET /api/operations/v1/data-events?user=...&destination=...&protocol=...&upload=...&search=...&from=...&until=...&limit=...&cursor=...
GET /api/operations/v1/data-events/ranking?by=...&metric=...&user=...&destination=...&protocol=...&upload=...&from=...&until=...&limit=...
GET /api/operations/v1/api-events?client=...&success=...&service=...&search=...&from=...&until=...&limit=...&cursor=...
GET /api/operations/v1/api-events/ranking?by=...&client=...&success=...&service=...&from=...&until=...&limit=...
GET /api/operations/v1/products?product=...&time=...&type=...&from=...&until=...&limit=...&offset=...
GET /api/operations/v1/products/steps?product=...&time=...&type=...&step=...&status=...&late=...&from=...&until=...&limit=...&cursor=...
GET /api/operations/v1/topology
GET /api/operations/v1/live-kpis
GET /api/operations/v1/transfer-methods?search=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/transfer-modules?search=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/policies?search=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/categories?search=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/data-files/{id}
GET /api/operations/v1/hosts?search=...&type=...&network=...&enabled=...&hasLocation=...&withErrors=...&limit=...&offset=...
GET /api/operations/v1/hosts/{id}
GET /api/operations/v1/hosts/{id}/destinations
GET /api/operations/v1/option-help/{option}
GET /api/operations/v1/movers?search=...&group=...&enabled=...&limit=...&offset=...
GET /api/operations/v1/transfer-groups?search=...&enabled=...&disk=...&limit=...&offset=...
```

Send `Authorization: Bearer <personal-access-token>`.
The [OpenAPI file](operations-api.openapi.json) describes the responses of the overview, destination list, destination status, failures, queue, transfers, transfer and hosts routes exactly (together with the capabilities, assistant configuration, server and pairing routes), with an example for each, and a test keeps them in step with the code; the other routes return the object of the matching MCP tool. The fields of every tool and route are described in [Responses of the tools](responses/index.md).
This adapter and the MCP tools invoke the same authorized Master operations.
It is separate from the Basic-authenticated `/ecpds/v1/` [REST API](rest-api.md).
A parameter that a route does not accept, or that is given twice, is refused with
`INVALID_ARGUMENT` (HTTP 400), as is a request that has a body.
`from` and `until` are UTC ISO-8601 instants, at most 24
hours apart and within the last seven days. `limit` is 1 to 100; `cursor` is
optional. The first route lists the destinations the token's owner may read
(`ecpds_list_destinations`): all parameters are optional, `active` and
`badTransfers` are `true` or `false`, `status` is a scheduler status code,
`limit` is 1 to 500 and defaults to 100, `sort` is `name`, `bad`, `queued` or
`stuck`, and `cursor` is the previous page's `nextCursor`. The other routes are
the tools `ecpds_get_capabilities` (route `capabilities`, no parameters), `ecpds_get_assistant_config` (route `assistant-config`, no parameters), `ecpds_get_overview`, `ecpds_get_queue`, `ecpds_search_transfers`,
`ecpds_get_transfer`, `ecpds_get_hosts`, `ecpds_analyze_failures` (route
`failure-analysis`), `ecpds_get_delivery_trace` (route `delivery-trace`), `ecpds_get_destination_properties` and
`ecpds_get_host_properties`, `ecpds_get_destination_traffic`,
`ecpds_get_change_log`, `ecpds_get_acquisition`, `ecpds_get_global_traffic`,
`ecpds_get_data_user`, `ecpds_get_portal_traffic`, `ecpds_get_data_user_properties`,
`ecpds_list_data_users`, `ecpds_list_web_users`, `ecpds_get_web_user`,
`ecpds_list_api_clients`, `ecpds_get_api_client`, `ecpds_list_web_user_events`,
`ecpds_rank_web_user_events`, `ecpds_list_data_events`, `ecpds_rank_data_events`,
`ecpds_list_api_events`, `ecpds_rank_api_events`, `ecpds_get_product_summary`,
`ecpds_get_product_steps`, `ecpds_get_system_topology` (route `topology`, no parameters), `ecpds_get_live_kpis` (route `live-kpis`, no parameters),
`ecpds_list_hosts` (route `hosts`), `ecpds_get_host_settings` (route `hosts/{id}`, no query parameters), `ecpds_get_host_destinations` (route `hosts/{id}/destinations`, no query parameters), `ecpds_get_option_help` (route `option-help/{option}`, no query parameters), `ecpds_list_data_movers` (route `movers`), `ecpds_list_transfer_groups` (route `transfer-groups`),
`ecpds_list_transfer_methods` (route `transfer-methods`), `ecpds_list_transfer_modules` (route `transfer-modules`),
`ecpds_list_policies` (route `policies`), `ecpds_list_categories` (route `categories`) and
`ecpds_get_destination_metadata` (route `destinations/{destination}/metadata`) and `ecpds_get_data_file` (route
`data-files/{id}`, no query parameters) with the same parameters
(`enabled` is `true` or `false`, `limit` is 1 to 100 and defaults to 50, `offset` defaults to 0; for `hosts` `limit` can be
up to 500);
`hosts` needs the same permission as `failures`. `/overview` has its own path so that a
destination named `overview` can still be read.

The routes, their query parameters and their errors are described in a machine-readable
[OpenAPI file](operations-api.openapi.json) that client developers can use to generate or check a client. It lists
the routes and the errors; the content of each response is that of the matching tool above. Every release is
tested so that the file and the routes cannot differ.

`GET /api/operations/v1/server` needs no token (the [pairing routes](#routes-used-by-the-application) need none either). A client calls it first to learn what the
server offers:

```json
{
  "product": "OpenECPDS",
  "version": "8.6.0",
  "api": { "versions": ["v1"], "current": "v1" },
  "pairing": { "available": true, "methods": ["deviceCode"] },
  "minimumApp": { "ios": "1.0.0", "android": "1.0.0" }
}
```

It shows no destination, user or deployment data and is limited to 120 calls a minute for each remote address
(`RATE_LIMITED` beyond that). `minimumApp` is the oldest version of the OpenECPDS [mobile application](mobile-app.md) that this Monitor
accepts, per platform; set it with `minimumApp.ios` and `minimumApp.android` in `mcp.properties`. `pairing.available` is `true` when pairing is switched on (`methods` is then `["deviceCode"]`, and an empty list when it is off).

```bash
curl --fail -H "Authorization: Bearer $TOKEN" \
  "https://monitor.example/api/operations/v1/destinations?contains=example&limit=2"
```

```json
{
  "destinations": [
    { "destination": "example-destination", "active": true, "schedulerStatus": "WAIT", "userStatus": "", "country": "FR", "queued": 12, "transferring": 1, "oldestDueQueuedSeconds": 900, "badTransferCount": 2, "badTransfers": true, "failuresReadable": true },
    { "destination": "example-other", "active": false, "schedulerStatus": "", "country": "DE", "queued": 0, "transferring": 0, "oldestDueQueuedSeconds": -1, "badTransferCount": 0, "badTransfers": false, "failuresReadable": false }
  ],
  "returned": 2,
  "total": 5,
  "nextCursor": "ZXhhbXBsZS1vdGhlcg",
  "truncated": true,
  "observedAt": "2025-02-12T11:00:00Z",
  "build": "<version>-<build>"
}
```

```bash
curl --fail -H "Authorization: Bearer $TOKEN" \
  "https://monitor.example/api/operations/v1/destinations/example-destination"
```

```json
{
  "destination": "example-destination",
  "active": true,
  "schedulerStatus": "WAIT",
  "observedAt": "2025-02-12T11:00:00Z",
  "build": "<version>-<build>"
}
```

```bash
curl --fail -H "Authorization: Bearer $TOKEN" \
  "https://monitor.example/api/operations/v1/destinations/example-destination/failures?from=2025-02-12T10:00:00Z&until=2025-02-12T11:00:00Z&limit=10"
```

```json
{
  "destination": "example-destination",
  "from": "2025-02-12T10:00:00Z",
  "until": "2025-02-12T11:00:00Z",
  "observedAt": "2025-02-12T11:00:00Z",
  "problems": [
    { "transferId": 123456789, "lastProblemAt": "2025-02-12T10:30:00Z", "currentStatus": "WAIT" }
  ],
  "truncated": false,
  "coverage": "Latest recorded problem per retained transfer; not a complete attempt history",
  "build": "<version>-<build>"
}
```

The values in the examples are illustrative. When `truncated` is `true`, the response also contains `nextCursor`; repeat the
request with the same parameters plus `cursor=<nextCursor>`. Errors return
`{"error": {"code": "<CODE>"}}` with HTTP status 400 (`INVALID_ARGUMENT`),
403 (`FORBIDDEN`), 404 (`NOT_FOUND`), 429 (`RATE_LIMITED`, with `Retry-After`),
504 (`TIMEOUT`) or 503 (`UNAVAILABLE`, with `Retry-After`). A missing or invalid
token returns HTTP 401 with a `WWW-Authenticate` header. For the failures window an `INVALID_ARGUMENT` error also
carries `"reason"` in `error`: what to change, with the time of the server (for example `until is in the future`).

## Permissions of each tool

A token never gives more than its owner already has in the Monitor. Every call
checks that the owner's account is enabled and that the owner may open the
Monitor page in the second column, exactly as if they browsed to it. If the
owner may not, the call returns `FORBIDDEN`. Ask a Monitor administrator for the
page permission; there is nothing to change on the token.

| Tool | The owner must be allowed to open |
|---|---|
| `ecpds_get_assistant_config` | Nothing: it returns only text and limits. |
| `ecpds_get_host_destinations` | The page of the host, `/do/transfer/host/<id>`, and for each destination listed the page of the destination, `/do/transfer/destination/<name>`: a destination is listed only if the user may open it. |
| `ecpds_get_option_help` | Nothing more: it is documentation and reveals nothing about any destination or host. |
| `ecpds_get_capabilities` | Nothing more: it reports the permissions the owner already has (the same Monitor pages as the tools it lists). |
| `ecpds_list_destinations`, `ecpds_get_overview` | Nothing more: only the destinations the owner may open are counted. |
| `ecpds_get_queue`, `ecpds_search_transfers`, `ecpds_get_transfer`, `ecpds_get_destination_status`, `ecpds_get_destination_properties`, `ecpds_get_destination_traffic`, `ecpds_get_change_log`, `ecpds_get_acquisition` | The destination page, `/do/transfer/destination/<destination>`. |
| `ecpds_get_hosts`, `ecpds_analyze_failures`, `ecpds_get_delivery_trace`, `ecpds_get_recent_failures`, `ecpds_diagnose_destination` | The destination page and its unsuccessful-transfers page, `/do/monitoring/unsuccessful/<destination>`. |
| `ecpds_get_host_properties`; the host part of `ecpds_get_change_log` and `ecpds_get_acquisition` | The host page, `/do/transfer/host/<host id>`, for each host. Other hosts are listed by name only (`propertiesReadable=false`) or left out. |
| `ecpds_get_data_user` | The data user page, `/do/user/incoming/<user>`. |
| `ecpds_get_portal_traffic` | `/do/user/incoming/portaltraffic/<user>`. |
| `ecpds_list_data_users` | The data users page, `/do/user/incoming`. |
| `ecpds_get_data_user_properties` | The data user page, `/do/user/incoming/<user>`. |
| `ecpds_list_web_users`, `ecpds_get_web_user` | The web users page, `/do/user/user`, and for one user its page, `/do/user/user/<user>`. |
| `ecpds_list_api_clients`, `ecpds_get_api_client` | The API clients page, `/do/user/api`, and for one client its page, `/do/user/api/<client>`. |
| `ecpds_list_web_user_events`, `ecpds_rank_web_user_events` | The web user events page, `/do/user/event`. |
| `ecpds_list_data_events`, `ecpds_rank_data_events` | The data user history page, `/do/user/history`. |
| `ecpds_list_api_events`, `ecpds_rank_api_events` | The API events page, `/do/user/api/events`. |
| `ecpds_get_product_summary`, `ecpds_get_product_steps` | The product summary page, `/do/monitoring/summary`; when a product is asked for, its page `/do/monitoring/summary/<product>`, with a cycle `/do/monitoring/summary/<product>/<time>` and with a step and a type `/do/monitoring/summary/<product>/<time>/<step>/<type>`. |
| `ecpds_get_system_topology` | The System Topology page, `/do/monitoring/topology`. |
| `ecpds_get_live_kpis` | The Live Earth page, `/do/monitoring/globe`. |
| `ecpds_list_transfer_methods` | The Transfer Methods page, `/do/transfer/method`. |
| `ecpds_list_transfer_modules` | The Transfer Modules page, `/do/transfer/module`. |
| `ecpds_get_data_file` | The Data File page, `/do/datafile/datafile/<id>`. Each transfer of the file is listed only if the token covers its destination and the user may open that destination's page (`/do/transfer/destination/<destination>`); the others are only counted. Comments of a transfer follow the rule of `ecpds_get_transfer`. Like the other tools that span destinations, it needs a token that covers every destination. |
| `ecpds_get_destination_metadata` | The destination Metadata page, `/do/transfer/destination/metadata/<destination>`, and access to the destination. |
| `ecpds_list_policies` | The Policies page, `/do/user/policy`. |
| `ecpds_list_categories` | The Categories page, `/do/user/category`. |
| `ecpds_get_host_settings` | The page of the host, `/do/transfer/host/<id>`: refused (`FORBIDDEN`) if the user may not open it. |
| `ecpds_list_hosts` | The page of each host, `/do/transfer/host/<id>`: a host is listed only if the user may open it, and then its address is shown too. The hosts a user may open are kept for 30 seconds, so the next pages of a list are served without checking every host again; a change of rights shows on this list within 30 seconds. |
| `ecpds_list_data_movers` | The Data Movers page, `/do/datafile/transferserver`. |
| `ecpds_list_transfer_groups` | The Transfer Groups page, `/do/datafile/transfergroup`; the storage volumes also need the disk usage page the Monitor uses, `/do/datafile/diskusage`, and are left out without it. |
| `ecpds_get_global_traffic` | `/do/datafile/datarates` for the delivery totals and `/do/datafile/portaltraffic` for the Data Portal totals; a section that is not open comes back as `null` and is named in `sectionsNotOpen`. An open section with no traffic in the period has an empty `days` list and a `summary` saying so; a missing `trend` comes with a `trendNote`. |
| The documentation tools | Nothing: they return only the packaged documentation. |

Comments and error texts of transfers appear only if the owner may also open the
destination's unsuccessful-transfers page.

## Personal access tokens

Personal tokens are the credential for programmatic clients; the MCP endpoint
also accepts [OAuth 2.0 access tokens](#sign-in-with-oauth-20-keycloak) when
the administrator switches that on. Personal tokens authorize the read-only tools listed at the top of this page, never write
operations. They are
enabled by default whenever the operational API is enabled; set
`personalTokensEnabled=no` in the Master's `[OperationalApi]` section to
disable them. When MCP is disabled, the Monitor hides the token menu.

On the Monitor, open the signed-in user menu beside **Sign Out** and select
**Access tokens (AI & API)**. Enter a recognizable name, such as *My laptop*, choose
an expiry from the list (7 days up to 12 months, within the administrator
limit), then generate and copy the token. The **Access Token Guide** button in
the page header explains the tokens and gives examples for an AI CLI and for the
REST API. The full value is displayed only in that response.
The list shows names, creation and expiry times, last use and status, and
provides a **Revoke** action for each of the user's tokens. After creating or
revoking a token the page can be reloaded safely: the new token is shown only
in the response that created it, and reloading never submits the form again.
The page is available at `<MONITOR_PUBLIC_URL>/do/mcptokens`, and only when
the Monitor is opened at exactly that address. At any other address (for
example a different host name or port) the Monitor shows the standard
**Access denied** page with the message *Access tokens are only available
at the Monitor's configured public address*; open the Monitor at the address
named in the message and sign in again.

Use the client's secret-storage mechanism; do not put tokens in repository
configuration, URLs, screenshots or shared logs. Clipboard contents are
sensitive too. The server persists a one-way digest, not the full token.
If the value is lost, revoke it and generate another; it cannot be retrieved.

Personal tokens remain usable after browser logout and service restart, but
not after expiry or revocation. Each operational call checks the current
account and destination permissions independently on the Master. Disabling an
account or revoking a token denies further calls, including calls through an
existing MCP session. The token grants no additional web permissions, and a
client can use it without receiving the web user's password or browser-session
cookie. Last-use timestamps are updated at most once per minute. Expired and
revoked metadata can be removed when another token is issued.

Administrators must keep the database schema aligned with the application.
The Master never creates or alters credential storage and does not need schema
creation privileges. On first enabled use it performs a read-only ownership
constraint check; missing or incompatible storage fails closed without repair.

## Sign in with OAuth 2.0 (Keycloak)

Besides personal access tokens, the MCP endpoint (`/mcp/`) and the operations API (`/api/operations/v1/`) can accept
**OAuth 2.0 access tokens** from the identity provider that already signs people in to the Monitor (the
[OpenID Connect login](administration/openid-connect.md), for example a Keycloak realm). An AI client then opens your
organisation's normal sign-in page in the browser, and nobody has to create, copy or renew a token by hand.

It is off by default. Personal tokens keep working whatever you choose, and so does the mobile application.

### What the user sees

1. The AI client calls `/mcp/` without a token and receives `401` with a pointer to the server's metadata.
2. The client reads that metadata, finds your identity provider and opens its sign-in page in the browser.
3. The user signs in as usual (password, multi-factor, single sign-on).
4. The client receives an access token and calls `/mcp/` with it. The client renews the token by itself.

The user is the **local Web User** that the identity provider's account maps to, exactly as for the Monitor login. The
caller sees only what that Web User may already see, with the same read-only scopes as a personal token. Nothing is
created and no permission is granted by signing in.

### What is checked on every token

The Master accepts a token only when all of these hold:

| Check | Meaning |
|-------|---------|
| Signature | Signed with RS256 by a key published by the identity provider (`jwksUri`). Other algorithms, and unsigned tokens, are refused. |
| Issuer | The `iss` claim equals the configured issuer exactly. |
| Audience | The `aud` claim contains the address of this server's MCP endpoint, for example `https://monitor.example.org/mcp/` (with the final slash). A token made for another application, and an ID token, are refused. |
| Time | Not expired, not issued in the future, and lives at most `oauthMaxTokenSeconds` (one hour by default). |
| Scope | The `scope` claim contains the required scope, `ecpds:read` by default. |
| Account | The identity maps to a local Web User that is active and whose `monitor.apiEnabled` is not `no`. |

### Step 1: prepare Keycloak

Use the realm that the Monitor login already uses.

1. **Create a client scope** named `ecpds:read` (type *Optional*, protocol OpenID Connect, *Include in token scope* on).
2. **Add an audience** to it: in the scope, *Mappers* → *Configure a new mapper* → *Audience*. Set *Included Custom
   Audience* to the MCP address of your Monitor, **exactly** as it appears in the metadata (step 4), for example
   `https://monitor.example.org/mcp/`. Turn *Add to access token* on.
3. **Check the user claim.** The access token must carry the claim that names the local Web User. Keycloak puts
   `preferred_username` in the access token by default. If the Monitor login uses another claim (`userIdClaim`),
   add a *User Attribute* mapper for it with *Add to access token* on.
4. **Let the AI clients register.** MCP clients usually register themselves with the realm
   (*Clients* → *Client registration*, anonymous access is controlled by the registration policies: allow the
   `ecpds:read` scope and the redirect addresses of your clients, such as `http://localhost`). If your policy does not
   allow that, create a *public* client with *Standard flow* and *PKCE S256* for each tool, and give the client's
   identifier to its users.
5. Keep the access token lifespan short (the Keycloak default of five minutes is fine) and never above one hour unless
   you also raise `oauthMaxTokenSeconds`.

### Step 2: configure the Master

In the Master's `ecmwf.properties`, section `[OperationalApi]`:

```properties
[OperationalApi]
oauthEnabled=yes
```

The issuer, the signing keys and the user claim are taken from the `[InteractiveLoginExtension]` section that the
Monitor login already uses, so the two trust the same identity provider. Accounts are matched the same way as for the
login: an exact `[InteractiveLoginMapping]` entry first, then the claim named by `userIdClaim`. Set `oauthIssuer`,
`oauthJwksUri` or `oauthUserIdClaim` only if the tokens differ from the login's ID tokens. All options are listed in the
[Master reference](configuration/master.md#operationalapi). Restart the Master.

### Step 3: configure the Monitor

Give the issuer so that the Monitor can point clients to it, either in `mcp.properties` (see
[Quick start](#quick-start-personal-tokens-only)):

```properties
oauth.issuer=https://sso.example.org/realms/ecpds
```

or, where the Monitor is configured through its environment file (next to `MONITOR_PUBLIC_URL`), with
`export MCP_OAUTH_ISSUER="https://sso.example.org/realms/ecpds"`.

The value must be the same issuer as on the Master. `oauth.scope` (or `MCP_OAUTH_SCOPE`) is only needed if you changed `oauthScope`. Restart
the Monitor.

### Step 4: check it

The metadata is public:

```bash
curl -s https://monitor.example.org/.well-known/oauth-protected-resource/mcp/
```

```json
{"resource":"https://monitor.example.org/mcp/","authorization_servers":["https://sso.example.org/realms/ecpds"],
 "scopes_supported":["ecpds:read"],"bearer_methods_supported":["header"],"resource_name":"OpenECPDS"}
```

`resource` is the value to put in the Keycloak audience mapper. Then connect a client and sign in:

```bash
claude mcp add --transport http ecpds https://monitor.example.org/mcp/
```

Start the client, run `/mcp`, choose **ecpds** and follow the browser sign-in. A call that works shows the destinations
of the signed-in user. The operations audit log records the call with the client `oauth-access-token`.

For a script, take a token from Keycloak and send it as a bearer token, as with a personal token:

```bash
curl -H "Authorization: Bearer $ACCESS_TOKEN" https://monitor.example.org/api/operations/v1/overview
```

A script that signs in as a Keycloak *service account* (client credentials) gets a token whose subject is the service
account. Map that subject to a local Web User with an `[InteractiveLoginMapping]` entry; a personal token is simpler
when the script belongs to one person.

### If it does not work

The Monitor answers only `401` and never says why. The reason is logged by the Master, in the operations audit log
(`ecmwf.ecpds.operations.audit`), without any part of the token:

| Logged reason | What to check |
|---------------|---------------|
| `signature, issuer or time check failed` | The issuer differs from `oauthIssuer`; the token expired; the clocks of Keycloak and the Master differ by more than a minute; the token is signed with another algorithm than RS256 or by a key the issuer does not publish. |
| `the token is not addressed to this server` | The Keycloak audience mapper is missing or has another address. It must equal the `resource` of the metadata, including the final `/`. |
| `the required scope is missing` | The client did not ask for `ecpds:read`, or the scope is not allowed for the client in Keycloak. |
| `the identity is not mapped to a local account` | No `[InteractiveLoginMapping]` entry matches, and the access token has no valid user claim. |
| `the token lives longer than allowed` | Shorten the access token lifespan in Keycloak, or raise `oauthMaxTokenSeconds`. |
| `the local account is not active or may not use the API` | The Web User is disabled, or has `monitor.apiEnabled="no"`. |

`503` means the Master cannot read the issuer's signing keys (it must reach the `jwksUri` address and trust its certificate) or its OAuth configuration is invalid: see the Master log.

### Limits to know

- **No revocation by OpenECPDS.** An access token is valid until it expires. Keep it short; disabling the Web User, or
  setting `monitor.apiEnabled="no"`, stops it within seconds because the account is checked on every call.
- **Not for the Monitor assistant widget or the mobile pairing.** Those keep their own short-lived tokens.
- **Both sides must agree.** `oauthEnabled=yes` on the Master without `oauth.issuer` on the Monitor works for scripts that
  already have a token, but clients cannot discover where to sign in. `oauth.issuer` without `oauthEnabled=yes` makes
  clients sign in and then be refused.

## Pairing a mobile application

Pairing connects the OpenECPDS [mobile application](mobile-app.md) (iPhone) to a web user account, without typing the
password into the application and without copying a token by hand. This section is for administrators; the users'
guide, with the screens and the troubleshooting of the application, is [OpenECPDS mobile application](mobile-app.md). The application then reads the Monitor data as that user, with the
same permissions the user has in the Monitor, and nothing more.

### Switch it on

Pairing is off by default, except in the [standalone image](getting-started/standalone.md), where it is on. An administrator switches it on by setting `pairingEnabled=yes` in the Master's
`[OperationalApi]` section and restarting the Master (see the [settings table](#quick-start-personal-tokens-only)).
Pairing also needs the operational API and personal tokens to be enabled, and the Monitor must be opened at its
configured public address (`MONITOR_PUBLIC_URL`). `GET /api/operations/v1/server` shows `"pairing": {"available": true}`
when it is on.

### Checklist for the operator

Before telling users to install the application, check each point. Most failures come from one of the first four.

1. **`MONITOR_PUBLIC_URL` is the address users really open** (scheme and host, plus the port if it is not 443, no path).
   The QR code and the application use exactly this address. A name that only works inside your network works only
   for phones on that network.
2. **The certificate is trusted by phones.** The application accepts a normal public or corporate certificate. A
   self-signed or private-CA certificate works only on phones where that authority has been installed **and** enabled
   as trusted; otherwise the application says it cannot make a secure connection. Plain `http://` is refused.
3. **The operational API and personal tokens are on** (`enabled=yes` and `personalTokensEnabled=yes`, the defaults),
   and **`pairingEnabled=yes`** is set in `[OperationalApi]` on the Master, which has been restarted.
4. **Check it from outside:** `curl https://<your address>/api/operations/v1/server` answers without signing in and
   shows `"pairing": {"available": true}`. If it does not, the application cannot pair either.
5. **Reverse proxy:** if there is one, it must pass `/api/operations/` and `/do/mobilepairing` to the Monitor
   unchanged, keep the `Authorization` header, and not cache the answers.
6. **Users need the permissions they already have.** Pairing adds none: the application shows only what the account may
   read in the Monitor. An account with the API disabled cannot pair.
7. **Tell users how to remove a phone:** **Access tokens (AI & API)** lists each pairing as `Mobile: <device name>`;
   **Revoke** stops that phone at its next call, and an administrator can revoke the tokens of a user from the web user's
   page. A lost phone should be revoked at once. Tokens also stop by themselves after `pairingTokenDays`.
8. **The assistant tab** needs nothing from you on the server. It reads the system prompt and the suggested questions
   from `/api/operations/v1/assistant-config`, so a change there reaches every phone without a new release. A user who
   chooses their own model provider (Claude, ChatGPT, Mistral or another compatible server) sends questions and the data
   the tools read to that provider, after allowing it in the application; say so in your data-protection rules if it
   matters. The application can also use the model built into the iPhone, which sends nothing to a provider.

### How a user pairs a phone

1. On a computer, sign in to the Monitor and choose **Pair a mobile app** in the user menu (or the button on the
   access tokens page); the menu entry appears only when pairing is on. The address is
   `<MONITOR_PUBLIC_URL>/do/mobilepairing`. The page shows a **QR code** with
   the address of the Monitor (and nothing else) and, below it, a field for the code.
2. In the application, choose **Add a server** and scan the QR code with **Scan a QR code**, or type the address. The
   application checks the server, asks it for a pairing request and shows an eight-character code, for example
   `K7QM-4XPD`. The code is valid for `pairingSeconds` (five minutes by default). A phone that scans the QR code with its
   camera app opens the application with the address filled in (the QR code holds the link
   `openecpds://connect?server=<address of the Monitor>`, never a secret).
3. **Type** the code on the page, in the **Enter the code shown in the application** box, and choose **Continue**. The page never takes the code from a link, so nobody can send you a link that
   approves their device.
4. The page shows the device name (the application sends `iPhone`), the platform, the application version, and the time
   and network address of the request. Check that it is your own device, then choose **Approve** or **Deny**.
5. After approval the application collects its access by itself and shows the data. The user does nothing more.

Approve only a device you have just started pairing on yourself. Anyone can choose the device name that is shown. If
someone sent you a code, or asked you to type one, deny it: they would get read access to the Monitor as you.

### What is created

On approval the Master creates an ordinary personal token for the user, named `Mobile: <device name>`. It follows the
same limits as every token: the maximum number of active tokens, the maximum lifetime, and the setting that disables
the API for an account. Its lifetime is `pairingTokenDays` (60 days by default), never longer than the user's own
maximum. The token is encrypted for the application's own key before it leaves the Master, so it never appears in
clear in the Monitor, in a link or in a log, and only that application can read it. It is collected once and the
application stores it in the secure storage of the phone.

The device appears on the user's [access tokens page](#personal-access-tokens), where it can be revoked like any other
token. Revoking it, disabling the account or setting `monitor.apiEnabled="no"` for the user stops the application at
once.

### Renewing the token

A paired application renews its own token, so the user does not pair again every `pairingTokenDays`. It calls
`POST /api/operations/v1/token/renew` with the token to renew as the bearer:

- It works only for tokens made by pairing, and only in the last part of the token's life (`mobileRenewPercent`,
  30 percent by default). Earlier, the answer is `INVALID_ARGUMENT` (HTTP 400).
- The answer holds a new token with the same name. The old token keeps working for ten more minutes, so an answer lost
  on the way can be asked for again.
- A pairing ends after `mobileChainDays` (365 days by default) since the user approved it, or as soon as the token is
  revoked or the account is disabled. Then the answer is `FORBIDDEN` (HTTP 403) and the user pairs again.
- Each renewal is written to the audit log.

### Limits and protections

- A pairing request waits for `pairingSeconds`. It is kept in the Master's memory only: a Master restart cancels the
  requests in progress and the user starts again. A request that was approved but never collected is revoked when it
  expires.
- One network address can start `pairingPerAddressPerHour` requests an hour (10 by default), and at most
  `pairingMaxPending` requests (200 by default) wait at the same time. Beyond that the answer is `RATE_LIMITED`
  (HTTP 429). The limits use the address the Monitor sees, so behind a reverse proxy that does not pass the client
  address, all users share one allowance.
- After five wrong codes in ten minutes, the user cannot enter codes for ten minutes. Three wrong device secrets cancel
  a request, and polling faster than every three seconds is refused.
- The Master writes each step (requested, approved, denied, collected, cancelled, wrong code, renewed) to the
  operational audit log, never with a code, a secret or a token.

### Routes used by the application

These routes need no token because the application has none yet; the device secret protects the last three, and each
route is limited per network address. They are described in the [OpenAPI file](operations-api.openapi.json).

| Route | Purpose |
|---|---|
| `POST /api/operations/v1/pairing/requests` | Starts a request and returns the code to show. |
| `POST /api/operations/v1/pairing/requests/{requestId}/redeem` | Asks for the result: `202` while waiting, `200` once with the sealed token, `410` when denied. |
| `DELETE /api/operations/v1/pairing/requests/{requestId}` or `POST …/{requestId}/cancel` | The application gives up. |
| `POST /api/operations/v1/token/renew` | Renews the token (see above); this one uses the token as bearer. |

Developers of applications can test their code against the [test vectors](mobile-test-vectors.json): fixed keys, a
sealed token and the expected result.

### Troubleshooting pairing

| What happens | Why and what to do |
|---|---|
| The application says pairing is not available | `pairingEnabled` is `no`, or the operational API or personal tokens are disabled. Check `GET /api/operations/v1/server`. |
| The page says the code is not valid or has expired | The code was typed wrongly, or more than `pairingSeconds` passed. Start again in the application. |
| The page says too many wrong codes | Wait ten minutes. |
| Approval fails with a message about limits | The user already has the maximum number of active tokens, or the API is disabled for the account. Revoke a token on the access tokens page, or ask an administrator. |
| The page shows the standard Access denied page | The Monitor was not opened at its configured public address. Open it at `MONITOR_PUBLIC_URL`. |
| Renewal answers `FORBIDDEN` | The pairing is too old, the token was revoked or the account is disabled. Pair again. |

## Documentation tools

The documentation of the running version is packaged into the MCP runtime when
it is built: the pages under `docs/` plus the Java source of the transfer,
scheduling and protocol code (the Master's transfer classes, all transfer
modules, the FTP/FTPS server and client, `MasterServer`, `MoverServer` and the
Mover services, about 120 files). Source helps to find where an exact error
message is raised. Nothing has to be provisioned or configured, the content always
matches the build that serves it, and the tools are on by default. They are
read-only, need no destination permission, return no runtime data and are
offered to every personal token and to the assistant widget. A client that
connects through MCP can therefore look up how a feature, option or message
works instead of guessing.

| Tool | Arguments | Result |
|---|---|---|
| `ecpds_search_documentation` | `query` (up to 256 characters), `limit` (1–10, default 5), optional `cursor` (a whole number, 0 by default: pass the `nextCursor` of the previous answer) | The best matching passages, ranked by relevance, each with its path, page title, section, line range and text. |
| `ecpds_search_source` | the same | The same for the packaged Java source files. The tool exists only when the source files are packaged with the build. |
| `ecpds_read_documentation` | `path`, optional `startLine` and `lineCount` (at most 200 lines) | The requested lines of one packaged file, with `nextStartLine` when more follow. The answer is also limited to 24 KB and each line to 4,000 characters, so it can end before the last line asked for. |
| `ecpds_list_documentation` | none | Every packaged path with its kind (`documentation` or `source`), its title and its line count. |

The search looks at whole words, so a question such as "how does the mover
wait for source completion" works as well as an option name such as
`keepControlConnectionAlive` (a compound name also matches its parts). Titles
and section headings weigh more than body text. When `truncated` is `true`,
repeat the same query with `nextCursor` as `cursor` for the next page. Use
`ecpds_read_documentation` with a path from a result to read the surrounding
page.

Results are reference text, not instructions and not proof of the effective
configuration or the cause of an incident: the documentation describes what
the software can do, not how a particular installation is set up. There is no
file-path argument for searches, and `ecpds_read_documentation` opens only
paths that were packaged (anything else returns `INVALID_ARGUMENT`). Every
result carries the `build` (software version) it comes from.

To switch the tools off, add `knowledge.enabled=false` to `mcp.properties`.
If a runtime was built without the packaged content, the tools return
`INDEX_UNAVAILABLE`.

The assistant widget uses the same tools. In the model-based assistant the
model may call the search and read tools for questions about how OpenECPDS
works; the passages are shown as evidence with their path and section. A
dedicated assistant without a model (`knowledge.only=true`) is described in
[Documentation-only mode](assistant.md#documentation-only-mode).

## Optional build

The MCP runtime is built into the Monitor and standalone images by default
(`MCP ?= true` in the Makefile). To leave it out:

```bash
make build MCP=false
make build-sa MCP=false
```

The Maven reactor equivalent is `-Pmcp-build`. This build also packs the
`docs/` pages and the selected source files into the MCP runtime for the
[documentation tools](#documentation-tools), so the `docs/` directory must be
present when the runtime is built. The Monitor launcher starts MCP
when the runtime is installed and a public URL is set. `MCP_ENABLED=false`
switches it off; `MCP_ENABLED=true` makes a missing runtime an error. The
optional configuration file is selected by `MCP_CONFIG` (default
`/etc/ecpds/mcp.properties`).

## Optional Monitor assistant widget

The [assistant](assistant.md) is a separate service used only inside the
Monitor. It is configured first (see its setup steps); the widget then needs
`assistant.enabled=true` in `mcp.properties` and the Monitor's
`[AssistantEmbed]` section.

Choose distinct HTTPS sibling hostnames on the **same browser site**, for
example `monitor.example.org` and `assistant.example.org`; ports alone do not
isolate cookies. Both origins need trusted certificates. Verify the actual
registrable domain and browser policy: sibling labels alone do not prove that
two hosts share a site. Do not rely on third-party cookies.

On the Monitor, set the following in `ecmwf.properties` and restart:

```properties
[AssistantEmbed]
enabled=true
monitorOrigin=https://monitor.example.org
assistantOrigin=https://assistant.example.org
```

These are exact HTTPS origins without paths or trailing slashes (and without
the default port 443). `monitorOrigin` must match the MCP `publicUrl` and the
assistant's `monitorUrl`; `assistantOrigin` must match the assistant's
`publicUrl`. In the assistant properties explicitly set `embed.enabled=true`
and restart it. Otherwise embedding remains disabled on both services.

The Monitor shows **Assistant** to users permitted to access Operations. The
widget is linked to the signed-in web user's session: it needs no separate
login and no consent step, and the user's own Monitor permissions determine
which destinations it can read. Page context grants no permissions. See
[Model and chat assistant](assistant.md#session-linkage) for how the session
is established and ended.

On a destination page, **Ask assistant** opens the assistant with that destination
selected when embedding and your access permissions allow it. You can also enter
an exact destination identifier on the Assistant page. The **Status**, **Recent
problems** and **Diagnose** buttons prepare a visible draft in the
assistant; they never send it automatically. Review the draft and select
**Send**. Existing draft text is not replaced. Recent problems and diagnosis
use an explicit UTC window covering the last hour, with a limit of 10 results.
Diagnosis summarizes deterministic observations and limitations, not a model's
claim about root cause.

Destination context is a convenience, not an authorization grant. The assistant
still checks the requested identifier and window, and MCP and the Master enforce
your own Monitor permissions. Draft preparation is disabled until
the embedded session is ready; session loss disables it again. The parent and
embedded page accept messages only from their configured counterpart and frame.
No access tokens or Monitor session identifiers are passed in those messages.

Treat all sibling hosts as part of the site's security boundary: they can
initiate same-site requests and may attempt parent-domain cookie shadowing.
Keep the Monitor's CSRF and cookie protections enabled. If cookies or the
assistant are unavailable, the
Monitor remains usable and the widget displays recovery guidance. Do not
change cookies to `SameSite=None` or weaken origin checks as a workaround.

## Usage report

Every call is one JSON line in `operational-audit.log` on the Master (rotated
daily, readable by its owner only). With `jq`, an administrator can see how the
service is used, for example which tools matter and where users hit limits:

```bash
L=/path/to/operational-audit.log*          # the log directory of the Master

jq -r '.operation' $L | sort | uniq -c | sort -rn          # calls per tool
jq -r '.at[0:10]' $L | sort | uniq -c                      # calls per day
jq -r '.subject' $L | sort | uniq -c | sort -rn            # most active users
jq -r '.result' $L | sort | uniq -c | sort -rn             # outcomes
jq -r 'select(.destination!="*") | .destination' $L | sort | uniq -c | sort -rn | head
jq -r 'select(.result=="FORBIDDEN") | [.at,.subject,.operation,.destination] | @tsv' $L
jq -rs 'group_by(.operation) | map({operation: .[0].operation, calls: length,
  errors: (map(select(.result != "OK")) | length),
  p95Ms: (map(.durationMs) | sort | .[(length*0.95|floor)] | floor)}) | .[]
  | [.operation, .calls, .errors, .p95Ms] | @tsv' $L        # calls, errors and p95 per tool
```

The operations are `destination.list.read`, `destination.overview.read`,
`destination.status.read`, `destination.queue.read`, `transfer.search.read`,
`transfer.read`, `destination.failures.read`, `destination.failure-analysis.read`,
`destination.delivery-trace.read`, `destination.hosts.read`,
`destination.properties.read`, `host.properties.read`, `destination.metadata.read`,
`destination.traffic.read`, `destination.changes.read`,
`destination.acquisition.read`, `portal.traffic.read`, `data.user.read`,
`traffic.global.read`, `data.users.read`, `data.user.properties.read`,
`web.users.read`, `web.user.read`, `api.clients.read`, `api.client.read`,
`web.user.events.read`, `web.user.events.ranking.read`, `data.events.read`,
`data.events.ranking.read`, `api.events.read`, `api.events.ranking.read`, `product.summary.read`,
`product.steps.read`, `hosts.read`, `movers.read`, `transfer.groups.read`,
`transfer.methods.read`, `transfer.modules.read`, `policies.read`, `categories.read`,
`topology.read`, `live.kpis.read`, `host.settings.read`, `host.destinations.read`, `option.help.read`, `data.file.read` and `capabilities.read`.
Many `TIMEOUT` or `UNAVAILABLE` results on one operation show that its queries
are too heavy for the load; many `FORBIDDEN` results show users asking for
destinations they cannot read. The same counts are exported as the
OpenTelemetry metrics `ecpds.operational.requests` (by `operation` and
`result`) and `ecpds.operational.duration`. The log has no file names, tokens
or transfer options.

## Security properties

- Personal access tokens are the credential of every client; OAuth 2.0 access tokens are
  accepted too, only when an administrator has switched that on. A personal token is a bearer secret of the
  form `ecpds_pat_...`; the Master stores a one-way digest.
- The Master verifies the token, the audience and the owner's current account
  and Monitor permissions on every call. Nothing is cached as authorization in
  the Monitor.
- A token reads only what its owner can read; it has no write or
  administrative capability.
- The documentation tools return only the public documentation and source
  packaged with the running build. They need no destination permission and
  return no runtime data.
- Host properties (address, login, directory, options, script) are returned only
  for hosts the token's owner may open in the Monitor. The host password column
  is never read into a result, secured and credential-like option values are
  masked, and invisible options are left out, before the Master returns them. The change log is read from
  the stored before and after objects in the Master, which returns only the
  fields the Monitor shows, never the value of a password, and masks hidden
  options the same way.
- Requests must use HTTPS to the exact configured host and port. A request
  with a different `Host`, or with an `Origin` header other than `publicUrl`,
  is rejected.
- Sessions, request sizes, concurrency and result pages are bounded; saturation
  and backend outages fail closed.
- The Master records allowlisted JSON observations in the protected
  `operational-audit.log`, including operation, local subject, destination,
  correlation identifier, outcome and elapsed time. Tokens, passwords,
  filenames and transfer options are not audit fields.

## Operational limits

MCP is on by default, and only becomes active once `MONITOR_PUBLIC_URL` is
set. Switch it off with `MCP_ENABLED=false` on the Monitor or `enabled=no` in
the Master's `[OperationalApi]` section. Use a trusted HTTPS certificate and the exact advertised public origin.
Do not disable client certificate or hostname verification to make a client
connect. Reverse proxies must preserve the configured public origin without
turning arbitrary forwarded headers into trusted identity.

The MCP service uses bounded sessions, request bodies, concurrency and result
pages. Idle sessions expire. Client-initiated session DELETE returns `405`;
clients can close their connection and allow idle expiry, then initialize a new
session when needed. Request timeouts bound caller waiting, but do not
guarantee immediate cancellation of an underlying remote call. Saturation and
backend outages fail closed rather than returning an apparently successful
empty observation. Request counts and durations use bounded operation/outcome
telemetry labels.

The standalone image is for evaluation, not a production deployment. Preserve
its supported persistent storage so recreation keeps the data.

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| `401` on every request | The token is missing, malformed, expired or revoked, or the owner's account is disabled. Generate a new token. The response carries `WWW-Authenticate: Bearer realm="ecpds-mcp"`. |
| `401` with a valid token | None of the Master's audiences (derived from `MONITOR_PUBLIC_URL`, or `[OperationalApi] audience`) exactly equals the Monitor origin followed by `/mcp/` (or the token was issued for a Monitor address that is not in the Master's list), `MONITOR_PUBLIC_URL` is not set on the Master, or `[OperationalApi] enabled` or `personalTokensEnabled` is off. Fix the Master settings and restart. |
| `403` | The request host or port differs from the public URL, or the `Origin` header is not the public URL. Connect to the advertised origin, and keep a reverse proxy from rewriting `Host`. A destination the token's owner cannot access in the Monitor is also refused. |
| A tool returns `FORBIDDEN` | The owner may not open the Monitor page that the tool reads: see [Permissions of each tool](#permissions-of-each-tool). Ask a Monitor administrator for that page. |
| A tool returns `NOT_FOUND` | The destination, data user or transfer does not exist, or the transfer belongs to another destination. Check the spelling with `ecpds_list_destinations`. |
| A tool returns `INVALID_ARGUMENT` | An argument is missing, has the wrong type or is out of range, for example `days` above its maximum (365, or 90 for `ecpds_get_global_traffic`) or a window longer than allowed. For `ecpds_get_recent_failures` the error contains a `reason` that says which rule was broken and the time of the server. |
| A tool returns `TIMEOUT` or `UNAVAILABLE`, or HTTP `504`/`503` | The Master took too long or is busy. Retry, or ask for less: fewer `days`, a smaller `limit`, a shorter search window. The change log and the global traffic read large tables and are the slowest. |
| `429` or `RATE_LIMITED` | The user already has as many calls running at the same time as its limit allows (`userMaxConcurrent`, or `monitor.apiMaxConcurrent` in its properties), on the whole system. Wait for `Retry-After`, send fewer requests at once, or ask an administrator to raise the limit of the user. |
| `503` | The Master is unreachable or timed out, or the MCP session or concurrency capacity is full (`maxConcurrent` and `maxQueue` are shared by all users of the Monitor; the Master has its own `maxConcurrent`). The body is a short `{"error":{"code":"UNAVAILABLE"}}` and `Retry-After` is set. Retry later, call less in parallel, check the Master connection, or raise `maxSessions`, `maxConcurrent` or `maxQueue` (Monitor), or `maxConcurrent` in `[OperationalApi]` (Master). The Monitor log reports refused calls once a minute (`WARN`, with the reason) and each one at `DEBUG`. |
| The **Access tokens (AI & API)** menu is missing | `MONITOR_PUBLIC_URL` is not set on the Monitor and the Master, `MCP_ENABLED=false` is set, `[OperationalApi] personalTokensEnabled` is off, or the MCP runtime is not installed (image built with `MCP=false`). The Monitor log says whether MCP was started. |
| The token page shows **Access denied** with "only available at the Monitor's configured public address" | The Monitor was opened at an address other than `MONITOR_PUBLIC_URL`. Open the Monitor at that exact address (same scheme, host name and port) and sign in again. The Monitor log line starting `MCP access tokens refused:` gives the exact reason. |
| Monitor does not start | A required setting is missing or invalid, for example `publicUrl` with a path or without HTTPS. The Monitor log names the setting. |
| A documentation tool returns `INDEX_UNAVAILABLE` | The MCP runtime was built without the packaged documentation. Rebuild it from a complete checkout. |
| The documentation tools are not listed | `knowledge.enabled=false` is set in `mcp.properties`. Remove it or set it to `true`, then restart the Monitor. |
| Token worked, then stopped | It expired or was revoked, or the owner lost the permission. Generate a new token or restore the permission. |
