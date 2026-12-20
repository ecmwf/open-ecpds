---
title: Read-only MCP
---

# Read-only MCP

For the separately deployed model/chat service and its dedicated OAuth client,
see [Model and chat assistant](assistant.md).

The optional Model Context Protocol (MCP) integration exposes authorized
operational observations on the Monitor's existing HTTPS listener. It does not
start another server, run a language model, add a chat widget, or permit changes
to destinations and transfers. No model provider is required.

The tool set is deliberately small:

| Tool | Required scope | Result |
|---|---|---|
| `ecpds_get_destination_status` | `ecpds:destination:read` | Destination identifier, enabled flag, recorded scheduler status, observation time and software version. |
| `ecpds_get_recent_failures` | `ecpds:failure:read` | A bounded page of transfer identifiers, last recorded problem times and current statuses. |
| `ecpds_diagnose_destination` | Both `ecpds:destination:read` and `ecpds:failure:read` | Deterministic status and recorded-problem observations, checks and limitations; no cause determination. |
| `ecpds_search_documentation` (optional) | `ecpds:knowledge:read` | Bounded search of an independently provisioned, operator-attested public knowledge index. |
| `ecpds_search_source` (optional) | `ecpds:knowledge:read` | Bounded search of Java files explicitly included in that same verified index. |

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

The assistant supports the narrow request form `Diagnose destination ID from
<ISO-8601 timestamp> until <ISO-8601 timestamp>, limit N.` (or `between ...
and ...`). It requires an explicit single destination, window and maximum;
it will not infer a cursor or substitute arguments. For this request the
assistant calls the diagnostic tool directly and generates its answer from
validated evidence, without consulting the model. The answer reports each
observation time separately, the bounded page and its limitations; it does not
infer a cause. Denied, unavailable, interrupted or malformed observations
produce no diagnostic evidence. Other operational requests retain their
model-assisted behavior.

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
unauthorized changes. Add the following to the MCP properties only after
verification, replacing the example values:

```properties
knowledge.enabled=true
knowledge.attestation=operator-verified-deployed-build
knowledge.indexFile=/secure/knowledge-index.json
knowledge.trustedRevision=0123456789abcdef0123456789abcdef01234567
knowledge.trustedSha256=<lowercase-sha256-of-entire-index-file>
```

Grant `ecpds:knowledge:read` explicitly in the approved client's scopes; it
does not grant operational access, and operational scopes do not grant it.
Existing client and bearer checks still apply. A knowledge-only client needs
no destination allowlist; operational scopes still require one. External
issuers must issue this scope explicitly. A mixed-scope token also requires
its full scopes to be approved by the Master for operational calls.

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
in its properties and approve a client with exactly `ecpds:assistant:chat`
and `ecpds:knowledge:read` (plus its assistant resource and callback). It
needs no destination allowlist, operational scopes, model endpoint, API key
or provider-data approval. Its separate Chat and knowledge consents remain
bound to the same Monitor session. Ask `Search documentation for: <text>` or
`Search source for: <text>`.
The assistant returns typed, revision-cited untrusted evidence without
sending it to a model; this mode cannot use operational tools. It supports
only the first bounded page. Operational tools require the operational assistant mode;
switching modes requires a restart and new consent. See the repository's
`ecpds-ai-assistant/knowledge-only.md` for details.

## Optional build

Ordinary builds and Monitor launches do not include or load the optional
Spring AI and OAuth runtime. Include it explicitly when building:

```bash
make build MCP=true
# Or build the evaluation image:
make build-sa MCP=true
```

The Maven reactor equivalent is `-Pmcp-build`. Building the module does not
enable its endpoints. The Monitor launcher also requires `MCP_ENABLED=true`
and an operator-provided configuration file selected by `MCP_CONFIG`
(default `/etc/ecpds/mcp.properties`). An enabled launch without its optional
runtime fails rather than silently running without MCP.

## Identity and permissions

The integrated issuer reuses the existing Monitor login. Local accounts work
without an external identity provider, including in the standalone evaluation
container. Configured interactive login and MFA remain part of that existing
login boundary; MCP does not collect passwords itself.

An external issuer is a separate, explicit mode, with a pinned public key set
and explicit external-subject-to-local-account mappings. It never falls back
to the integrated issuer when verification fails.

Every request needs an access token for this MCP resource and an approved
client. OAuth access tokens are short-lived; administrators can also enable
[personal access tokens](#personal-access-tokens) for clients that accept a
manually configured bearer token. Scopes and the client's explicit destination
allowlist only reduce access: the Master independently verifies the token and checks the
current local account and Monitor resource/category permissions before reading
operational data. Failure observations additionally require access to the
destination's unsuccessful-transfer view. Manage those permissions through the
supported Monitor administration pages.

Basic-authenticated `/ecpds/v1/` clients are distinct from MCP OAuth clients;
their credentials must not be used as bearer tokens.

## Provisioning signing keys

The integrated issuer requires its own persistent signing key. Do not reuse
the HTTPS keystore, a deployment password, or `CLI_SHARED_SECRET`. No key is
generated automatically at service startup.

The Core includes an explicit offline provisioning command. With a standard
installation, run it with two **new** output paths in a protected directory:

```bash
java -cp '/usr/local/ecpds/lib/*' \
  ecmwf.ecpds.api.OperationalKeys \
  /secure/mcp-signing-private.json /secure/mcp-signing-public.json
```

It generates a dedicated RSA key with a key identifier, writes the private
file with owner-only permissions, writes a public-only key set, and refuses
to overwrite existing files. Provision it offline; do not generate or replace
keys on every container start. Keep the private file readable only by the
Monitor's service account, mount it read-only, and back it up separately.
Give the Master only the public key set. The external-issuer mode needs only
that issuer's pinned public keys, not a local signing key.

## Configure the integrated issuer

Use the Monitor's externally reachable HTTPS **origin**, without a path,
trailing slash, or explicit default `:443`. The MCP endpoint is that origin
plus `/mcp/`, including the final slash.

Create `/etc/ecpds/mcp.properties` on the Monitor. All settings below are
required; replace the origin, paths and key identifier with your deployment's
values:

```properties
publicUrl=https://monitor.example
issuerMode=builtin
issuer=https://monitor.example
jwkSetFile=/secure/mcp-signing-public.json
signingKeyFile=/secure/mcp-signing-private.json
signingKeyId=KEY_IDENTIFIER_PRINTED_BY_PROVISIONING
clientsFile=/secure/mcp-clients.properties
idleTimeoutSeconds=300
maxSessions=32
maxConcurrent=4
requestTimeoutSeconds=10
maxRequestBytes=65536
```

Create the approved-client file, with an exact callback URI supported by the
client. This example is for a desktop client listening on a fixed loopback
port; use the client's actual URI:

```properties
client.operator-tools.redirectUris=http://127.0.0.1:49157/callback
client.operator-tools.scopes=ecpds:destination:read,ecpds:failure:read
client.operator-tools.destinations=example-destination
client.monitor-personal-tokens.scopes=ecpds:destination:read,ecpds:failure:read
client.monitor-personal-tokens.destinations=example-destination
```

Lists are comma-separated. Redirects must be HTTPS or HTTP on a literal
loopback IP. Destination entries are exact identifiers; an explicit `*` allows
all destinations still permitted to the current local account. Do not use
`*` for convenience when a smaller allowlist suffices.

Configure the Master's customization file with the same issuer, resource,
public keys and approved clients. Paths refer to files on the Master, not the
Monitor's filesystem:

```ini
[OperationalApi]
enabled=yes
issuerMode=builtin
issuer=https://monitor.example
audience=https://monitor.example/mcp/
jwkSetFile=/secure/mcp-signing-public.json
clientsFile=/secure/mcp-clients.properties
```

Set these Monitor launcher settings in its runtime environment or
`monitor.cnf`, and restart the affected services with their supported service
management:

```bash
MCP_ENABLED=true
MCP_CONFIG=/etc/ecpds/mcp.properties
```

For standalone, use an image built with `MCP=true`, pass those environment
variables, and mount the configuration/key files read-only. Configure its
Master customization file as above. Merely setting `MCP_ENABLED` on an image
built without the optional runtime is not sufficient. No external identity or
model service is needed.

### Standalone activation example

The supported Master customization file is
`/etc/ecpds/master/ecmwf.properties`. Mount the small `[OperationalApi]`
override there, **not** over
`/usr/local/ecpds/master/conf/ecmwf.properties`: standalone prepares that
packaged file for its database and vault at startup.

Prepare a host directory named `mcp-runtime` containing:

| File | Contents |
|---|---|
| `mcp.properties` | Monitor settings above, using `/secure/` paths. |
| `master.properties` | The `[OperationalApi]` override above, using `/secure/` paths. |
| `mcp-clients.properties` | The approved client, callback, scopes and destination allowlist. |
| `mcp-signing-private.json` | The dedicated private signing JWKS. |
| `mcp-signing-public.json` | Its public-only JWKS. |

Use the **same reachable HTTPS origin** in the Monitor settings, Master issuer,
and Master audience; append `/mcp/` only to the audience. For the loopback
publication below, use `https://localhost:8443` and
`https://localhost:8443/mcp/`, respectively. Configure a matching Monitor
certificate and client trust using the
[standalone TLS guidance](getting-started/standalone-security.md);
do not bypass certificate verification.

On a Linux host using ordinary Docker UID mapping, the private key must be
readable by the standalone Monitor (UID/GID `12003`) but not the Master
(`12001`) or Mover (`12002`). For example:

```bash
chmod 0755 ./mcp-runtime
chmod 0644 ./mcp-runtime/mcp.properties ./mcp-runtime/master.properties \
  ./mcp-runtime/mcp-clients.properties ./mcp-runtime/mcp-signing-public.json
sudo chown 12003:12003 ./mcp-runtime/mcp-signing-private.json
sudo chmod 0600 ./mcp-runtime/mcp-signing-private.json
```

For rootless Docker, user namespaces, Docker Desktop or SELinux, apply the
equivalent permissions and mount labels for that runtime; do not make the
private key world-readable. Keep backups protected as well.

After `make build-sa MCP=true`, select the image tag printed by the build
(`open-ecpds/standalone:<tag>`) as `MCP_IMAGE`. Then, for a separate evaluation
instance:

```bash
: "${MCP_IMAGE:?Set MCP_IMAGE to the standalone image built with MCP=true}"
docker run -d --name standalone-mcp --stop-timeout 180 \
  -e MCP_ENABLED=true -e MCP_CONFIG=/secure/mcp.properties \
  --mount "type=bind,src=$(pwd)/mcp-runtime,dst=/secure,readonly" \
  --mount "type=bind,src=$(pwd)/mcp-runtime/master.properties,dst=/etc/ecpds/master/ecmwf.properties,readonly" \
  --mount type=volume,src=ecpds-mcp-evaluation,dst=/data \
  -p 127.0.0.1:8443:8443 \
  "$MCP_IMAGE"
```

Use a new evaluation volume, never one used by another running instance.
Choose an unused host port and update the advertised origin if `8443` is
already occupied. Wait for the container's existing health check to become
healthy as described in [standalone startup](getting-started/standalone.md#check-startup).
The MCP endpoint is then `https://localhost:8443/mcp/`; no additional MCP port
is opened.

Before attempting authorization, check both discovery endpoints with verified
TLS:

```bash
curl --fail --cacert /path/to/monitor-ca.pem \
  https://localhost:8443/.well-known/oauth-protected-resource/mcp/
curl --fail --cacert /path/to/monitor-ca.pem \
  https://localhost:8443/.well-known/oauth-authorization-server
```

A healthy ordinary Monitor does not by itself prove MCP is enabled. Both
discovery documents must describe the configured origin; a bearer-less MCP
request should require authorization, and an authorized client must complete
the login/consent flow and successfully call a permitted tool.

### External issuer

Set `issuerMode=external` on both components and set `issuer` to the exact
external HTTPS issuer. Keep `publicUrl` and the Master `audience` bound to this
Monitor's MCP endpoint. Point `jwkSetFile` to the issuer's pinned **public-only**
RSA JWKS; omit `signingKeyFile` and `signingKeyId`. Keep the remaining Monitor
settings and approved-client restrictions.

Add explicit mappings to the approved-client file on both components:

```properties
subject.EXTERNAL_STABLE_SUBJECT=local-monitor-account
```

Subjects, local account names and client identifiers must use letters,
digits, `_`, `.`, `@`, `:` or `-`, with a maximum length of 128. Tokens must be
RS256-signed, include a matching `kid`, issuer, audience, subject, issue and
expiry times, a space-separated `scope`, and the approved `azp` or `client_id`
(both must agree if both are present). Their issued lifetime must not exceed
300 seconds. Configure these claims at the issuer; unrelated ID tokens or
long-lived access tokens are not accepted.

Monitor configuration and key/client snapshots are loaded at startup.
The Master rereads its pinned public keys and approved-client file on
verification. Keep both copies consistent and restart the Monitor after
changes. Removing a client or destination from the Master's allowlist denies
subsequent reads even if a previously issued token has not expired.

## Connect a client

Configure a Streamable HTTP MCP client with
`https://monitor.example/mcp/`, the approved client identifier, and its exact
registered callback. The integrated issuer supports authorization code with
S256 PKCE and explicit user consent. It does not expose dynamic registration,
password, client-credentials or refresh-token grants.

The client discovers the protected resource at
`/.well-known/oauth-protected-resource/mcp/`. Built-in issuer metadata is at
`/.well-known/oauth-authorization-server`; authorization/consent use
`/oauth2/authorize`, token exchange uses `/oauth2/token`, and public keys are
published at `/oauth2/jwks`. The browser completes the ordinary Monitor login
and then approves requested scopes. The resulting bearer token is not the
browser's session cookie. Logging out of that Monitor session invalidates its
OAuth delegation. Personal tokens have a separate, explicitly enabled lifecycle.

The same bearer boundary exposes the narrow read-only REST adapter:

```text
GET /api/operations/v1/destinations/{destination}
GET /api/operations/v1/destinations/{destination}/failures?from=...&until=...&limit=...
```

Send `Authorization: Bearer <access-token>`; use the same MCP resource audience.
This adapter and the MCP tools invoke the same authorized Master operations.
It is separate from the Basic-authenticated `/ecpds/v1/` [REST API](rest-api.md).
The first route needs the scope `ecpds:destination:read`; the second needs
`ecpds:failure:read`. `from` and `until` are UTC ISO-8601 instants, at most 24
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

The status codes in the examples are illustrative. When `truncated` is `true`, the response also contains `nextCursor`; repeat the
request with the same parameters plus `cursor=<nextCursor>`. Errors return
`{"error": {"code": "<CODE>"}}` with HTTP status 400 (`INVALID_ARGUMENT`),
403 (`FORBIDDEN`), 404 (`NOT_FOUND`), 504 (`TIMEOUT`) or 503 (`UNAVAILABLE`).

## Personal access tokens

Personal tokens let a web user connect a client that supports a manually
configured `Authorization: Bearer` header. They are enabled by default when
the built-in MCP issuer has a dedicated approved personal-token client.
They authorize destination status, recent
failures and destination diagnosis, not chat, knowledge searches or write
operations. OAuth clients continue to use authorization code with S256 PKCE;
their access tokens retain the five-minute lifetime and login-session binding.

The default personal-token client identifier is `monitor-personal-tokens`.
The Monitor's MCP properties can override it or explicitly enable the feature:

```properties
personalTokens.enabled=true
personalTokens.clientId=monitor-personal-tokens
```

In the approved-client file used by both Monitor and Master, add a dedicated
client without redirect URIs:

```properties
client.monitor-personal-tokens.scopes=ecpds:destination:read,ecpds:failure:read
client.monitor-personal-tokens.destinations=example-destination
```

Use exact destination identifiers. An explicit `*` permits all destinations
that the current web account can read; it does not bypass that account's
permissions. The dedicated client cannot be used for OAuth authorization,
assistant access or knowledge lookup.

The Master's existing `[OperationalApi]` configuration uses these defaults:

```ini
[OperationalApi]
personalTokensEnabled=yes
personalTokenClientId=monitor-personal-tokens
personalTokenDefaultDays=7
personalTokenMaxDays=30
personalTokenMaxActive=10
```

The existing operational API, canonical HTTPS issuer/audience and approved
client configuration must also be enabled. Keep the client identifier and
policy consistent between components and apply startup configuration through
normal service management. Do not enable the option on a running shared
instance without its administrator's approval.

The standalone assistant preparation includes the dedicated personal-token
client automatically, with the same explicitly selected destination allowlist
as the assistant. Activating that prepared assistant enables MCP and exposes
**MCP access tokens** to signed-in, active web users. No model is needed to use
personal tokens.

Set `personalTokens.enabled=false` in the Monitor MCP properties and
`personalTokensEnabled=no` in the Master's `[OperationalApi]` configuration to
disable personal tokens. When MCP is disabled or no dedicated personal-token
client is configured, the Monitor hides the token menu. An MCP deployment
without that client continues to support its configured OAuth clients.

Administrators must keep the database schema aligned with the application.
The Master never creates or alters credential storage and does not need schema
creation privileges. On first enabled use it performs a read-only ownership
constraint check; missing or incompatible storage fails closed without repair.

On the Monitor, open the signed-in user menu beside **Sign Out** and select
**MCP access tokens**. Enter a recognizable name, such as *My laptop*, choose
an expiry in days within the displayed administrator limit, then generate
and copy the token. The full value is displayed only in that response.
The list shows names, creation and expiry times, last use and status, and
provides a **Revoke** action for each of the user's tokens.

Configure the client with the displayed HTTPS MCP endpoint and send:

```text
Authorization: Bearer <personal-access-token>
```

Use the client's secret-storage mechanism; do not put tokens in repository
configuration, URLs, screenshots or shared logs. Clipboard contents are
sensitive too. The server persists a one-way digest, not the full token.
If the value is lost, revoke it and generate another; it cannot be retrieved.

Personal tokens remain usable after browser logout and service restart, but
not after expiry or revocation. Each operational call checks the current
account, destination permissions and approved-client policy independently on
the Master. Disabling an account or revoking a token denies further calls,
including calls through an existing MCP session. The token grants no
additional web permissions, and a client can use it without receiving the
web user's password or browser-session cookie.
Last-use timestamps are updated at most once per minute. Expired and revoked
metadata can be removed when another token is issued.

## Optional Monitor assistant widget

The [separate assistant](assistant.md) and its dedicated client must first be
configured and approved. Embedding additionally requires the built-in issuer.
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

These are exact HTTPS origins without paths or trailing slashes.
`monitorOrigin` must match the MCP public URL and assistant `monitorUrl`;
`assistantOrigin` must match the assistant `publicUrl`. In the assistant
properties explicitly set `embed.enabled=true` and restart it. Otherwise
embedding remains disabled on both services. The Monitor exposes the widget
to users permitted to access Operations; the existing assistant-client scopes,
destination allowlists and Master authorization still determine evidence
access. Page context grants no permissions.

Open **Assistant** in Monitor, select **Sign in to the assistant**, complete
the two top-level consent steps, and reload the Monitor page. The assistant
frame accepts only the configured Monitor ancestor; the Monitor does not
relax its own frame or CSRF restrictions. Each embedded request is bound
server-to-server to the current Monitor browser session. A session switch,
logout or failed verification disables the widget and clears its displayed
conversation; a periodic check detects changes while idle or streaming.
The existing short token expiry, streaming deadlines and cancellation limits
still apply.

On a destination page, **Ask assistant** opens the assistant with that destination
selected when embedding and your access permissions allow it. You can also enter
an exact destination identifier on the Assistant page. The **Status**, **Recent
problems** and **Diagnose** buttons prepare a visible draft in the signed-in
assistant; they never send it automatically. Review the draft and select
**Send**. Existing draft text is not replaced. Recent problems and diagnosis
use an explicit UTC window covering the last hour, with a limit of 10 results.
Diagnosis summarizes deterministic observations and limitations, not a model's
claim about root cause.

Destination context is a convenience, not an authorization grant. The assistant
still checks the requested identifier and window, and MCP and the Master enforce
your delegated scopes and resource access. Draft preparation is disabled until
the embedded session is ready; session loss disables it again. The parent and
embedded page accept messages only from their configured counterpart and frame.
No access tokens or Monitor session identifiers are passed in those messages.

Treat all sibling hosts as part of the site's security boundary: they can
initiate same-site requests and may attempt parent-domain cookie shadowing.
Keep the Monitor's CSRF and cookie protections enabled. If cookies or the
assistant are unavailable, the
Monitor remains usable and the widget displays recovery guidance. Do not
change cookies to `SameSite=None` or weaken origin checks as a workaround.

## Operational limits

MCP remains opt-in on both the Monitor and the Master's operational API.
Use a trusted HTTPS certificate and the exact advertised public origin.
Do not disable client certificate or hostname verification to make a client
connect. Reverse proxies must preserve the configured public origin without
turning arbitrary forwarded headers into trusted identity.

The MCP service uses short-lived tokens and bounded sessions, request bodies,
concurrency and result pages. Idle sessions expire. Client-initiated session
DELETE returns `405`; clients can close their connection and allow idle expiry,
then initialize a new session when needed.

Integrated-issuer authorization-code and consent state are transient:
restarting the Monitor requires clients to authorize again. This is not a
high-availability issuer.
Request timeouts bound caller waiting, but do not guarantee immediate
cancellation of an underlying remote call. Saturation and backend outages
fail closed rather than returning an apparently successful empty observation.

The Master records allowlisted JSON observations in the protected
`operational-audit.log`, including operation, local subject, client,
destination, correlation identifier, outcome and elapsed time. Access tokens,
passwords, signing keys, filenames and transfer options are not audit fields.
Request counts and durations use bounded operation/outcome telemetry labels.

The standalone image is for evaluation, not a production deployment. Preserve
its supported persistent storage and mount signing/configuration files
separately so recreation does not replace the issuer's identity.
