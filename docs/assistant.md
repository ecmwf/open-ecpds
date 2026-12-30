---
title: Model and chat assistant
---

# Model and chat assistant

This page describes the assistant of the **Monitor** (web interface). The
[iPhone application](mobile-app.md#the-assistant) has its own assistant, which runs in the
application and needs nothing from this page.

The optional assistant is a **separate JVM service** that the Monitor shows as
an **Assistant** page and a widget. It is used only inside the Monitor, by a
signed-in web user. Spring AI connects to an explicitly approved
OpenAI-compatible, tool-calling model. All operational observations pass
through [read-only MCP](mcp.md), using a short-lived token that is linked to
the user's Monitor session. There is no direct database or Master connection,
no model execution inside the Monitor, and no separate assistant login. The
assistant is not part of the standard builds and images: you build it separately
(see [Setup](#setup)).

To use MCP from an external client such as Claude Code, use a
[personal access token](mcp.md#personal-access-tokens) instead. To follow the
system from a phone, see the [mobile application](mobile-app.md).

The assistant can consult the status of a destination, its recent transfer
failures (a bounded list) and a deterministic diagnosis. It can also search and read the OpenECPDS documentation packaged with
the running version (the [documentation tools](mcp.md#documentation-tools)), to
explain how a feature, option or message works. Documentation passages are
reference text, not evidence about how your installation is configured. Generated interpretation is displayed separately from the original
tool observations, timestamps and Monitor links. It abstains when no authorized
observation succeeds. An answer is not an authoritative incident diagnosis:
check its evidence, including failure coverage and truncation. Tool data can
contain untrusted text; model instructions are not an authorization boundary.
MCP and the Master independently restrict every observation to what the signed-in
user can access in the Monitor.

On a destination page, **Ask assistant** opens the assistant with that
destination selected. The **Status**, **Recent problems** and **Diagnose**
buttons fill a draft only; the user reviews it and selects **Send**. See the
[widget description](mcp.md#optional-monitor-assistant-widget).

The assistant supports a narrow request form for diagnosis: `Diagnose destination
ID from <ISO-8601 timestamp> until <ISO-8601 timestamp>, limit N.` (or `Diagnose destination
ID between <timestamp> and <timestamp>, limit N.`). It requires an explicit single destination, window and maximum;
it will not infer a cursor or substitute arguments. For this request the
assistant calls the diagnostic tool directly and generates its answer from
validated evidence, without consulting the model. The answer reports each
observation time separately, the bounded page and its limitations; it does not
infer a cause. Other operational requests are model-assisted.

## Session linkage

The assistant has no password, no login page and no consent step. It is bound
to the web session of the Monitor user who opens it:

1. The Monitor page `/do/assistant` embeds the assistant's `/embed` page in an
   iframe, and asks the Monitor for a single-use challenge (valid for 30
   seconds) that is tied to the user's current web session.
2. The assistant redeems the challenge with `POST /assistant/session` on the
   Monitor. The Monitor returns a short-lived, read-only assistant-session
   token owned by that user and bound to that web session. It is valid for
   `assistantSessionSeconds` (a setting of `mcp.properties`; default 900, from 60 to 3600) at most.
3. The assistant checks liveness with `GET /assistant/session` before every
   request, and calls MCP with that token. Browser tokens stay on the server;
   the page receives only a Secure, HttpOnly, SameSite cookie and a CSRF value.
4. When the user signs out of the Monitor, the web session ends, or the token
   expires, the next request fails and the widget asks the user to reload.
   The assistant also sends `DELETE /assistant/session` when its own session
   ends. A request that is already running can continue until cancellation or
   its short deadline.

The token authorizes only three destination tools (`ecpds_get_destination_status`,
`ecpds_get_recent_failures` and `ecpds_diagnose_destination`) for the destinations
the user can access, and the documentation search and read tools (`ecpds_search_documentation` and `ecpds_read_documentation`, see [documentation tools](mcp.md#documentation-tools); the list of pages is for personal tokens only).
The other tools of [read-only MCP](mcp.md) are for MCP clients with a personal
token. The token cannot be used for anything else, and a Monitor restart invalidates all
assistant sessions. Conversations exist only in bounded process memory, belong
to the user and Monitor session, and disappear on expiry, sign-out or restart.
**New conversation** starts a separate history.

## Setup

1. **MCP.** MCP is on by default (see the
   [MCP quick start](mcp.md#quick-start-personal-tokens-only)). Add `assistant.enabled=true` to `mcp.properties`. The Master must keep
   `personalTokensEnabled=yes` (the default), because assistant-session
   tokens use the same Master service.
2. **Build and run the assistant.** Use the project's Java 25 toolchain:

    ```bash
    make assistant
    # Equivalent:
    mvn -B -ntp -Passistant-build -pl ecpds-ai-assistant package
    ```

    The ZIP `ecpds-ai-assistant/target/ecpds-ai-assistant-*-distribution.zip`
    contains `bin/assistant`, the runtime JARs, configuration example and
    dependency licenses. Extract it into a dedicated service directory and run
    it as a separate, unprivileged identity:

    ```bash
    /opt/ecpds-assistant/bin/assistant /etc/ecpds/assistant.properties
    ```

3. **Configure it.** Copy `conf/assistant.properties.example` and replace its
   placeholders (see [Settings](#settings)).
4. **Enable the widget on the Monitor** with the `[AssistantEmbed]` section
   described in [Optional Monitor assistant widget](mcp.md#optional-monitor-assistant-widget),
   and restart the Monitor.
5. Sign in to the Monitor and select **Assistant**.

Choose distinct HTTPS sibling hostnames on the same browser site, such as
`monitor.example.org` and `assistant.example.org`.

## Settings

```properties
publicUrl=https://assistant.example.org:8444
monitorUrl=https://monitor.example.org:8443
bindAddress=127.0.0.1
port=8444
tls.keyStore=/secure/assistant.p12
tls.passwordFile=/secure/assistant-storepass
model.baseUrl=https://approved-model.example/v1
model.name=OPERATOR_SELECTED_TOOL_CALLING_MODEL
model.apiKeyFile=/secure/model-api-key
model.dataPolicy=approved
embed.enabled=true
```

| Setting | Meaning |
|---|---|
| `publicUrl` | Exact HTTPS origin of the assistant; must match the Monitor's `assistantOrigin`. |
| `monitorUrl` | Exact HTTPS origin of the Monitor; must match its `monitorOrigin` and the MCP `publicUrl`. |
| `bindAddress`, `port` | Listener address (default `127.0.0.1`) and port (default: the port of `publicUrl`, or 443). |
| `tls.keyStore`, `tls.passwordFile` | The assistant's own HTTPS key store and its password file. |
| `model.baseUrl`, `model.name`, `model.apiKeyFile` | The approved provider endpoint, model name and API key file. Not needed in documentation-only mode. |
| `model.dataPolicy` | Must be `approved`: an operator acknowledgement that prompts, bounded history, observations and documentation passages are sent to that provider. |
| `model.allowLocalHttp`, `model.tokenLimitParameter` | For local evaluation models; see [Reaching host Ollama](#reaching-host-ollama). |
| `embed.enabled` | Must be `true`; the assistant is only reachable through the Monitor widget. |
| `knowledge.only` | `true` for a documentation-only assistant that uses no model; see [Documentation tools](mcp.md#documentation-tools). |

Both public URLs must be exact HTTPS origins, without paths or trailing
slashes. They must differ and be on sibling hosts; the configured public port
must match the listener's external port. The service does not trust forwarded
headers or terminate TLS at an HTTP proxy. Use direct HTTPS or TLS passthrough.
For remote access, explicitly choose a bind address and firewall policy that
match your network.

The provider endpoint is `model.baseUrl` followed by `/chat/completions`.
Include `/v1` only if the approved provider requires it. No provider, model or
download is selected automatically. Approve the provider's retention, location
and operational-data handling before enabling it.

The TLS password and model API key files must be owner-only, nonempty files
(for example mode `0600`), readable by the assistant identity. Use normal JVM
TLS trust for Monitor and provider certificates. For private CAs, provision a
dedicated JVM truststore through the service's JVM options; do not disable
certificate or hostname verification. Redirects are not followed.

## Standalone with a local model

The standalone evaluation image can optionally run the assistant as a separate,
unprivileged JVM alongside the Monitor. **Ollama is a suitable local API, but
the selected model must support streaming tool calls and still needs quality
and latency evaluation.** OpenECPDS does not install, start, pull or select a
model. Use an already installed local model, not an Ollama cloud model, for
local-only processing.

From the checkout, build the optional image (this also includes MCP):

```bash
make build-sa ASSISTANT=true
export ASSISTANT_IMAGE=open-ecpds/standalone:YOUR_BUILT_TAG
```

Ordinary images omit the assistant. Including it does not enable it. Prepare
a **new empty directory** with the explicit offline command below. Replace
`YOUR_INSTALLED_MODEL` with the exact name from `ollama list` on your host.
Approval means that the selected model receives user prompts, authorized
operational observations and documentation passages.

```bash
mkdir assistant-runtime
export ASSISTANT_RUNTIME="$(pwd)/assistant-runtime"
docker run --rm --network none \
  --entrypoint /bin/bash \
  -e MODEL_DATA_POLICY=approved \
  -e MODEL_NAME=YOUR_INSTALLED_MODEL \
  --mount "type=bind,src=$ASSISTANT_RUNTIME,dst=/assistant-setup" \
  "$ASSISTANT_IMAGE" /usr/local/ecpds/standalone/prepare-assistant.sh
```

This generates separate HTTPS keys, a local evaluation CA, the Monitor MCP
settings (`mcp.properties`, with `assistant.enabled=true`), the Master
`[OperationalApi]` section, the Monitor `[AssistantEmbed]` section and the
assistant configuration. It never opens a database or contacts a model, and
refuses existing output rather than overwriting credentials. Keep and back up
the directory; private subdirectories belong to the container's Monitor UID
12003 and assistant UID 12004. On native Linux, administrative privileges are
needed to inspect or edit these files. The checkout's `assistant-runtime/` path
is Git-ignored; never commit or share its private contents, even if you choose a
different output path.

Trust `assistant-runtime/public/ca.crt` in your **evaluation browser**.
The certificate names are `monitor.localhost` and `assistant.localhost`; these
names must resolve to loopback in that browser. Add local hosts entries if
necessary. The services resolve them internally without host networking.
Certificates are valid for one year; replace expired material explicitly.
This helper is an evaluation convenience, not a production certificate service.

Start a separate evaluation stack with only the two HTTPS ports published,
both on loopback:

```bash
docker compose -p ecpds-assistant \
  -f docker/ecpds/standalone/compose.assistant.yml up -d
docker compose -p ecpds-assistant \
  -f docker/ecpds/standalone/compose.assistant.yml ps
```

Use unoccupied host ports 8443 and 8444. This creates a separate named data
volume; it does not attach an existing standalone database. Recreating it must
use the same image build and prepared runtime. The mounts provide the Master
and Monitor customization files, so do not mount additional files over those
paths. To retrieve initial login credentials:

```bash
docker compose -p ecpds-assistant \
  -f docker/ecpds/standalone/compose.assistant.yml \
  exec standalone cat /data/lib/standalone/initial-accounts
```

Open `https://monitor.localhost:8443`, sign in, and select **Assistant**. Your
Monitor permissions determine which destinations it can read. Health includes
the assistant HTTPS listener, **not model readiness**. An unavailable model does
not prevent Monitor startup; chat reports failure, and starting the model later
requires no container rebuild. Change the installed model name or endpoint in
`assistant/assistant.properties` as its administrator and recreate the
container to apply it. No service is restarted by setup.

### Reaching host Ollama

The default model endpoint is `http://host.docker.internal:11434/v1`.
Container `localhost` is the container itself, not your host. Docker Desktop
provides a host route. On native Linux, add the supplied gateway override:

```bash
docker compose -p ecpds-assistant \
  -f docker/ecpds/standalone/compose.assistant.yml \
  -f docker/ecpds/standalone/compose.assistant-linux.yml up -d
```

Use the same file combination for subsequent Compose operations. The override
maps `host.docker.internal` to Docker's `host-gateway`; omit it on Docker Desktop
to retain Desktop's built-in hostname routing.
A Docker gateway does **not** make a host service
bound only to `127.0.0.1` reachable on native Linux. Configure Ollama to listen
on the specific host interface reachable from the container and allow only
the container network through the host firewall. Docker Desktop behavior
depends on its networking settings; check reachability on your installation.
Do not expose an unauthenticated Ollama server on a public interface.

The helper accepts `MODEL_BASE_URL=http://host.docker.internal:PORT/v1` for
another local OpenAI-compatible server (pass it with `docker run -e` during
preparation). It does not configure Ollama or change your host firewall.
Ollama ignores the placeholder API key: it provides **no authentication**.
HTTP traffic crosses the container/host link unencrypted; this recipe is only
for an explicitly trusted local evaluation host/network.

For manual assistant configurations, `model.allowLocalHttp=true` permits HTTP
only on `localhost`, literal `127.0.0.1`/`[::1]`, `host.docker.internal` or
`host.containers.internal`. These host aliases must resolve to the trusted
local host. The default remains HTTPS-only. Monitor, MCP, login and browser
traffic always require HTTPS. Model traffic bypasses HTTP proxies and does
not follow redirects. Set `model.tokenLimitParameter=max_tokens` for Ollama
so the output bound is sent using its supported parameter; the default for
other providers remains `max_completion_tokens`.

For remote providers, use authenticated, certificate-verified HTTPS and the
general assistant configuration above, with an approved data policy. This
local setup does not send operational data or change the request deadline.

## Documentation-only mode

With `knowledge.only=true` in the assistant properties, the assistant answers only
from the packaged documentation and source, and calls no model. It needs the usual
HTTPS origins, listener and TLS settings, but no `model.baseUrl`, `model.name`,
`model.apiKeyFile` or `model.dataPolicy`, because no provider is contacted. One
assistant instance runs one mode: changing it needs a restart.

The documentation is the one packaged into the Monitor's MCP runtime at build time
(see [Documentation tools](mcp.md#documentation-tools)), so nothing has to be
provisioned. It needs `assistant.enabled=true` in `mcp.properties` and
`knowledge.enabled` not set to `false`.

In the chat, type `Search documentation for: <text>` or `Search source for: <text>`.
The assistant shows one page of at most five ranked passages. Each passage carries
the software version, the file path, the page title, the section and the line range.
There is no link to a destination and no continuation: when the answer says the
results are truncated, use an MCP client to read further pages. The text is displayed
as text, never passed to a model, and is reference material, not proof of how your
installation is configured.

## Limits and streaming API

Defaults, configurable within the hard startup bounds shown in the Range column:

| Setting | Default | Range | Meaning |
|---|---:|---|---|
| `maxConcurrent` | 4 | 1 to 32 | Model requests admitted without a work queue. |
| `maxSessions` | 32 | 1 to 1024 | Session capacity; conversation capacity is twice this value. |
| `maxRequestBytes` | 8192 | 1024 to 65536 | Chat request body limit; each message is also limited to 4,000 characters. |
| `historyTurns` | 6 | 1 to 16 | Completed turns retained per conversation. |
| `timeoutSeconds` | 45 | 5 to 120 | Overall model/tool request deadline, further shortened by token expiry. |
| `requestsPerMinute` | 10 | 1 to 60 | Per-user fixed-window request quota, shared across that user's sessions. |
| `maxToolCalls` | 4 | 1 to 8 | Maximum delegated tool calls per reply. |
| `maxOutputTokens` | 1024 | 64 to 4096 | Provider completion-token limit per model round. |

Tool arguments, observations and generated output also have independent size
limits. Only the approved read-only tools can execute. A model-requested tool
name, destination or parameter never bypasses MCP authorization.
The assistant also checks tool destinations against explicit user requests
before opening MCP. Ambiguous or unsupported wording can require clarification;
use an exact, case-sensitive identifier, for example `status of destination
DESTINATION_ONE`. Quote an identifier ending in a period so that it is not
mistaken for sentence punctuation. This additional check does not replace
authorization or make generated interpretations authoritative.
The listener admits at most 64 connections. Saturation, quotas and expired
credentials fail rather than queuing unlimited work.

The page uses `GET /api/embed/session` (identity, expiry and CSRF value) and
`POST /api/embed/chat`, which accepts JSON:

```json
{"message":"What is the current status of DESTINATION_ONE?"}
```

To continue a history, also send its returned `conversationId`. The response is
`text/event-stream`: `start`, `progress`, `tool`, `delta`, heartbeat `ping`, then
`done` or `error`. `done` contains `answer`, `evidence`, `conversationId` and
`correlationId`. Each evidence item contains the tool name and the original JSON
observation; operational evidence also has a canonical Monitor link, documentation
evidence has none (it carries the file path, section and line range instead). Rendered model and tool text is shown
as text, not executable markup. Browser mutations require the exact assistant
`Origin` and the `X-ECPDS-CSRF` header. There is no cross-origin API allowance
and no bearer-token access to this API; it is for the embedded page only.

The browser's **Cancel** aborts the stream. Heartbeat writes detect disconnects
and cancel pending model work; deadlines provide a second bound. Cancellation
does not guarantee that the provider stops billing work it has already accepted.
The tool calls made for the assistant count in the user's parallel-call limit on the Master
(`userMaxConcurrent`, or `monitor.apiMaxConcurrent` in the user's properties, see
[Limits of a web user](mcp.md#limits-of-a-web-user)); a call over the limit fails with
`RATE_LIMITED` (HTTP `429`).
MCP sessions expire by idle timeout, so size the Monitor's `maxSessions` and
`idleTimeoutSeconds` for this workload.

`GET /health` checks listener readiness only, not model availability. Logs contain
correlation IDs, outcome and duration rather than prompts, observations or
credentials. Keep provider HTTP/debug logging disabled.

## Optional container

The image is separate from all existing service and standalone images. Choose
an explicit approved Java 25 runtime image, preferably by immutable digest:

```bash
docker build --build-arg JAVA_IMAGE=YOUR_APPROVED_JAVA25_IMAGE \
  -f docker/ecpds/assistant/Dockerfile -t YOUR_PRIVATE_ASSISTANT_IMAGE .
```

The distribution must already be built. The image runs as UID/GID `12004` and
requires a base image whose JRE and shell are readable by that identity. Mount
configuration, TLS material, truststore and API-key files
read-only, with permissions that make them readable only by that identity (for example mode `0400`); set `bindAddress`
explicitly for container networking. Do not bake credentials into an image.

Documentation-only assistant mode is separate from the model-based mode; see
[Documentation-only mode](#documentation-only-mode).

## Troubleshooting

| Symptom | Likely cause and fix |
|---|---|
| **Assistant** is not shown in the Monitor | MCP is not running (see the [MCP quick start](mcp.md#quick-start-personal-tokens-only)), `assistant.enabled=true` is missing in `mcp.properties`, the `[AssistantEmbed]` section is not enabled or its origins are not configured, or the user cannot access Operations. |
| The widget is blank or refused | The assistant `publicUrl`/`monitorUrl` do not exactly match `assistantOrigin`/`monitorOrigin`, `embed.enabled` is not `true`, or the hosts are not on the same browser site. |
| The widget asks to reload or sign in again | The Monitor session ended, or the assistant session expired (`assistantSessionSeconds`). Reload the page. |
| The widget reports a binding error | The Monitor rejects the challenge with `401` when it expired (30 seconds), was already used or its web session ended, with `403` when the assistant reaches the Monitor under another host or origin, and with `429` when the user has too many open assistant sessions. If `assistant.enabled=true` is missing in `mcp.properties`, the session endpoint does not exist. |
| Answers fail, Monitor works | The model endpoint is unreachable, the model does not support tool calls, or `model.dataPolicy` is not `approved`. Health does not check the model. |
| Tool results are refused | The user cannot access that destination in the Monitor, or the Master's `[OperationalApi]` is disabled or has a wrong `audience`. |
