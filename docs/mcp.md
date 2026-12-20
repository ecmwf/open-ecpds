---
title: Read-only MCP
---

# Read-only MCP

The Model Context Protocol (MCP) service gives web users read-only
access to operational observations from an MCP client such as Claude Code. It
runs inside the Monitor on its existing HTTPS listener, at
`https://<monitor-origin>/mcp/`. It does not start another server, run a
language model, or permit changes to destinations and transfers. No model
provider is required.

A client authenticates with a **personal access token** that a web user
generates in the Monitor. The token can read exactly the destinations that its
owner can already access in the Monitor; no list of destinations is configured.
For the optional chat widget in the Monitor, see
[Model and chat assistant](assistant.md).

The tool set is deliberately small:

| Tool | Available to | Result |
|---|---|---|
| `ecpds_get_destination_status` | Personal tokens and the assistant widget | Destination identifier, enabled flag, recorded scheduler status, observation time and software version. |
| `ecpds_get_recent_failures` | Personal tokens and the assistant widget | A bounded page of transfer identifiers, last recorded problem times and current statuses. |
| `ecpds_diagnose_destination` | Personal tokens and the assistant widget | Deterministic status and recorded-problem observations, checks and limitations; no cause determination. |
| `ecpds_search_documentation` (optional) | Assistant widget only | Bounded search of an independently provisioned, operator-attested public knowledge index. |
| `ecpds_search_source` (optional) | Assistant widget only | Bounded search of Java files explicitly included in that same verified index. |

Failure observations cover the **latest recorded problem per retained
transfer**, not every failed attempt. A transfer can therefore appear even
after a successful requeue. Absence of results does not prove that no failures
occurred. Specify a UTC start and end, at most 24 hours apart and within the
last seven days; request at most 100 results. Reuse the same destination and
time window with the returned continuation cursor.

`ecpds_diagnose_destination` requires `destination`, `from`, `until` and
`limit`, with the same window and page-size bounds as recent failures. It
reads only the first page: use the returned `failures.nextCursor` with
`ecpds_get_recent_failures` to request more. The result's top-level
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
call, removing a permission, disabling the account or revoking the token takes
effect immediately.

A token gives read access to destination status, recent failures and
destination diagnosis. It grants no web permission that its owner does not
already have, and no write operation.

MCP is on by default. The one setting is the Monitor's public HTTPS origin,
exactly as users type it in the browser, for example `https://monitor.example`
(scheme and host, plus the port if it is not 443; no path and no trailing
slash). Set it as `MONITOR_PUBLIC_URL` on **both** the Monitor and the Master;
nothing else is required.

1. **Set `MONITOR_PUBLIC_URL`.** The Monitor launcher passes it as
   `-Dmcp.publicUrl` and starts MCP automatically when the MCP runtime is
   installed. The Master launcher passes it as `-Dmonitor.publicUrl`, and the
   Master derives its token audience as `MONITOR_PUBLIC_URL` followed by
   `/mcp/`. In the standalone image the default is `https://localhost:8443`;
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
   **Sign Out**, selects **MCP access tokens**, enters a recognizable name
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

- `MCP_ENABLED=false` in the Monitor's environment switches MCP off;
  `MCP_ENABLED=true` makes a missing runtime a startup error. Unset means
  automatic.

The optional settings of `mcp.properties` have these defaults:

| Setting | Default | Range | Meaning |
|---|---|---|---|
| `idleTimeoutSeconds` | `300` | 1 to 86400 | A session that is idle for this long is closed. |
| `maxSessions` | `32` | 1 to 10000 | Maximum simultaneous MCP sessions. |
| `maxConcurrent` | `4` | 1 to 256 | Maximum simultaneous tool calls. |
| `requestTimeoutSeconds` | `10` | 1 to 300 | Time allowed for one request. |
| `maxRequestBytes` | `65536` | 1024 to 1048576 | Largest request body and query string. |
| `assistantSessionSeconds` | `900` | 60 to 3600 | Lifetime of an assistant-widget session token. |
| `assistant.enabled` | `false` | `true` or `false` | Enables the session endpoint used by the [assistant widget](#optional-monitor-assistant-widget). |
| `knowledge.*` | disabled | | See [Optional knowledge index](#optional-knowledge-index). |

The Master's `[OperationalApi]` section has these settings:

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | `yes` | Enables the operational API used by the MCP service. It is active only when the audience is known. |
| `audience` | `<MONITOR_PUBLIC_URL>/mcp/` | Optional. The Monitor's public origin followed by `/mcp/`. Must match exactly. |
| `personalTokensEnabled` | `yes` | Allows web users to generate personal tokens. |
| `personalTokenDefaultDays` | `7` | Default token lifetime offered to users. |
| `personalTokenMaxDays` | `30` | Longest lifetime a user can choose. |
| `personalTokenMaxActive` | `10` | Maximum active tokens per user. |

Use the **same reachable HTTPS origin** on the Monitor and the Master
(`MONITOR_PUBLIC_URL`). Configure a matching Monitor certificate and client trust;
do not bypass certificate verification (see the
[standalone TLS guidance](getting-started/standalone-security.md)).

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

Other clients use their own configuration for a remote HTTP server with a
header; consult the client's documentation for the exact syntax. Keep the
token out of shell history and shared configuration where the client offers a
secret store or an environment-variable reference.

The same bearer boundary exposes a narrow read-only REST adapter:

```text
GET /api/operations/v1/destinations/{destination}
GET /api/operations/v1/destinations/{destination}/failures?from=...&until=...&limit=...
```

Send `Authorization: Bearer <personal-access-token>`.
This adapter and the MCP tools invoke the same authorized Master operations.
It is separate from the Basic-authenticated `/ecpds/v1/` [REST API](rest-api.md).
`from` and `until` are UTC ISO-8601 instants, at most 24
hours apart and within the last seven days. `limit` is 1 to 100; `cursor` is
optional.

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
403 (`FORBIDDEN`), 404 (`NOT_FOUND`), 504 (`TIMEOUT`) or 503 (`UNAVAILABLE`).

## Personal access tokens

Personal tokens are the only credential the MCP endpoint accepts for
programmatic clients. They authorize destination status, recent failures and
destination diagnosis, not knowledge searches or write operations. They are
enabled by default whenever the operational API is enabled; set
`personalTokensEnabled=no` in the Master's `[OperationalApi]` section to
disable them. When MCP is disabled, the Monitor hides the token menu.

On the Monitor, open the signed-in user menu beside **Sign Out** and select
**MCP access tokens**. Enter a recognizable name, such as *My laptop*, choose
an expiry in days within the displayed administrator limit, then generate
and copy the token. The full value is displayed only in that response.
The list shows names, creation and expiry times, last use and status, and
provides a **Revoke** action for each of the user's tokens. After creating or
revoking a token the page can be reloaded safely: the new token is shown only
in the response that created it, and reloading never submits the form again.
The page is available at `<MONITOR_PUBLIC_URL>/do/mcptokens`, and only when
the Monitor is opened at exactly that address. At any other address (for
example a different host name or port) the Monitor shows the standard
**Access denied** page with the message *MCP access tokens are only available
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

## Optional knowledge index

Knowledge lookup is disabled by default and is separate from operational
permissions. An operator must independently verify that the index revision
matches the deployed build and any relevant components, including local
patches. The version/date reported by OpenECPDS does not establish a source
commit. If provenance is unknown or components differ, do not enable lookup.
The operator attestation below is an assertion, not automated binary or Master
verification.

The offline generator `ecpds-mcp/tools/build_knowledge_index.py` accepts a
clean trusted Git worktree, exact commit and explicit selections from its
small public documentation/source allowlist. It writes a bounded,
commit-addressed artifact without querying a running service. See its adjacent
README for generation and verification details. Provision the output and its
independently trusted whole-file SHA-256 separately, protecting both from
unauthorized changes. Add the following to `mcp.properties` only after
verification, replacing the example values:

```properties
knowledge.enabled=true
knowledge.attestation=operator-verified-deployed-build
knowledge.indexFile=/secure/knowledge-index.json
knowledge.trustedRevision=0123456789abcdef0123456789abcdef01234567
knowledge.trustedSha256=<lowercase-sha256-of-entire-index-file>
```

Only the [Monitor assistant widget](#optional-monitor-assistant-widget) can
use the index: the two search tools are offered to assistant sessions, never to
personal tokens, and they grant no operational access. The assistant must be
enabled (`assistant.enabled=true`).

The search accepts `query` (up to 128 characters), `limit` (1–5) and an
optional numeric `cursor`. Reuse the same query when following `nextCursor`.
Results contain bounded untrusted text with repository path, line range and
operator-attested source revision; they are not observations of effective
runtime configuration. Links inside indexed documentation can point to a
moving branch and are not themselves pinned citations. There is no client
file-path argument. Missing, unreadable or malformed indexes return
`INDEX_UNAVAILABLE`; digest or revision mismatches return `INDEX_MISMATCH`,
without fallback. The index is loaded at startup; restart after reprovisioning.
`ecpds_search_source` has the same arguments, bounds and provenance checks,
but searches only indexed Java files; if none is present it returns
`INDEX_UNAVAILABLE`. It never opens a requested path. The current offline
allowlist includes `TransferScheduler.java`, `StatusFactory.java` and
`DestinationOption.java` as a small transfer-failure source slice.

For a dedicated assistant that uses only this index, set `knowledge.only=true`
in the assistant's properties. It needs no model endpoint, API key or
provider-data approval, and it cannot use operational tools. Ask `Search
documentation for: <text>` or `Search source for: <text>`. The assistant returns
typed, revision-cited untrusted evidence without sending it to a model, and
supports only the first bounded page. Switching between knowledge-only and
operational mode requires restarting the assistant. See the repository's
`ecpds-ai-assistant/knowledge-only.md` for details.

## Optional build

The MCP runtime is built into the Monitor and standalone images by default
(`MCP ?= true` in the Makefile). To leave it out:

```bash
make build MCP=false
make build-sa MCP=false
```

The Maven reactor equivalent is `-Pmcp-build`. The Monitor launcher starts MCP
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

## Security properties

- Only personal access tokens are accepted. The token is a bearer secret of the
  form `ecpds_pat_...`; the Master stores a one-way digest.
- The Master verifies the token, the audience and the owner's current account
  and Monitor permissions on every call. Nothing is cached as authorization in
  the Monitor.
- A token reads only what its owner can read; it has no write or
  administrative capability.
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
| `401` with a valid token | The Master's audience (derived from `MONITOR_PUBLIC_URL`, or `[OperationalApi] audience`) does not exactly equal the Monitor origin followed by `/mcp/`, `MONITOR_PUBLIC_URL` is not set on the Master, or `[OperationalApi] enabled` or `personalTokensEnabled` is off. Fix the Master settings and restart. |
| `403` | The request host or port differs from the public URL, or the `Origin` header is not the public URL. Connect to the advertised origin, and keep a reverse proxy from rewriting `Host`. A destination the token's owner cannot access in the Monitor is also refused. |
| `503` | The Master is unreachable or timed out, or the MCP session or concurrency capacity is full. Retry later, check the Master connection, or raise `maxSessions` and `maxConcurrent`. |
| The **MCP access tokens** menu is missing | `MONITOR_PUBLIC_URL` is not set on the Monitor and the Master, `MCP_ENABLED=false` is set, `[OperationalApi] personalTokensEnabled` is off, or the MCP runtime is not installed (image built with `MCP=false`). The Monitor log says whether MCP was started. |
| The token page shows **Access denied** with "only available at the Monitor's configured public address" | The Monitor was opened at an address other than `MONITOR_PUBLIC_URL`. Open the Monitor at that exact address (same scheme, host name and port) and sign in again. The Monitor log line starting `MCP access tokens refused:` gives the exact reason. |
| Monitor does not start | A required setting is missing or invalid, for example `publicUrl` with a path or without HTTPS. The Monitor log names the setting. |
| Token worked, then stopped | It expired or was revoked, or the owner lost the permission. Generate a new token or restore the permission. |
