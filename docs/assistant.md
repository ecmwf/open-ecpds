---
title: Model and chat assistant
---

# Model and chat assistant

The optional assistant is a **separate JVM service**, with its own HTTPS browser
page and authenticated streaming Chat API. Spring AI connects to an explicitly
approved OpenAI-compatible, tool-calling model. All operational observations pass
through [read-only MCP](mcp.md), using the signed-in user's delegated permissions.
There is no direct database or Master connection and no model execution inside
the Monitor. Ordinary builds and service launches do not include the assistant.

The assistant can consult destination status and bounded recent transfer
failures. Generated interpretation is displayed separately from the original
tool observations, timestamps and Monitor links. It abstains when no authorized
observation succeeds. An answer is not an authoritative incident diagnosis:
check its evidence, including failure coverage and truncation. Tool data can
contain untrusted text; model instructions are not an authorization boundary.
MCP and the Master independently restrict every observation.

The [optional Monitor integration](mcp.md#optional-monitor-assistant-widget)
lets an operator open the assistant from a destination and prepare status,
recent-problem or deterministic-diagnosis questions. These controls fill a draft
only; the operator reviews it and selects **Send**. They neither overwrite an
existing draft nor perform a model or tool request on navigation.

## Build and run

Use the project's Java 25 toolchain:

```bash
make assistant
# Equivalent:
mvn -B -ntp -Passistant-build -pl ecpds-ai-assistant package
```

The ZIP `ecpds-ai-assistant/target/ecpds-ai-assistant-*-distribution.zip`
contains `bin/assistant`, the runtime JARs, configuration example and dependency
licenses. Extract it into a dedicated service directory. Run it as a separate,
unprivileged identity:

```bash
/opt/ecpds-assistant/bin/assistant /etc/ecpds/assistant.properties
```

Copy `conf/assistant.properties.example` and replace its placeholders. Required
settings are:

```properties
publicUrl=https://assistant.example:8444
monitorUrl=https://monitor.example:8443
clientId=operational-assistant
jwkSetFile=/secure/mcp-signing-public.json
bindAddress=127.0.0.1
port=8444
tls.keyStore=/secure/assistant.p12
tls.passwordFile=/secure/assistant-storepass
model.baseUrl=https://approved-model.example/v1
model.name=OPERATOR_SELECTED_TOOL_CALLING_MODEL
model.apiKeyFile=/secure/model-api-key
model.dataPolicy=approved
```

Both public URLs must be exact HTTPS origins, without paths or trailing slashes.
They must differ; the configured public port must match the listener's external
port. The service does not trust forwarded headers or terminate TLS at an HTTP
proxy. Use direct HTTPS or TLS passthrough. For remote access, explicitly choose
the appropriate bind address and firewall policy.

The provider endpoint is `model.baseUrl` followed by `/chat/completions`.
Include `/v1` only if the approved provider requires it. No provider, model or
download is selected automatically. `model.dataPolicy=approved` is an explicit
operator acknowledgement: user prompts, bounded conversation history and
authorized observations are sent to that provider. Approve its retention,
location and operational-data handling before enabling it. Model suitability,
quality and cost require evaluation with that approved provider.

The TLS password and model API key files must be owner-only, nonempty files
(for example mode `0600`), readable by the assistant identity. Protect the
keystore and configuration similarly. The pinned JWKS contains **public
signing keys only**; never give the assistant the Monitor's private signing key.
Use normal JVM TLS trust for Monitor and provider certificates. For private
CAs, provision a dedicated JVM truststore through the service's JVM options;
do not disable certificate or hostname verification. Redirects are not followed.

## Standalone with a local model

The standalone evaluation image can optionally run the assistant as a separate,
unprivileged JVM alongside Monitor. **Ollama is a suitable local API, but the
selected model must support streaming tool calls and still needs quality and
latency evaluation.** OpenECPDS does not install, start, pull or select a model.
Use an already installed local model, not an Ollama cloud model, for local-only
processing.

From the checkout, build the optional image (this also includes MCP):

```bash
make build-sa ASSISTANT=true
export ASSISTANT_IMAGE=open-ecpds/standalone:YOUR_BUILT_TAG
```

Ordinary images omit the assistant. Including it does not enable it. Prepare
a **new empty directory** with the explicit offline command below. Replace
`YOUR_INSTALLED_MODEL` with the exact name from `ollama list` on your host and
choose the destinations this assistant client may read. Approval means that
the selected model receives user prompts and authorized operational observations.

```bash
mkdir assistant-runtime
export ASSISTANT_RUNTIME="$(pwd)/assistant-runtime"
docker run --rm --network none \
  --entrypoint /bin/bash \
  -e MODEL_DATA_POLICY=approved \
  -e MODEL_NAME=YOUR_INSTALLED_MODEL \
  -e ASSISTANT_DESTINATIONS=hourly_aq \
  --mount "type=bind,src=$ASSISTANT_RUNTIME,dst=/assistant-setup" \
  "$ASSISTANT_IMAGE" /usr/local/ecpds/standalone/prepare-assistant.sh
```

This provisions dedicated signing keys, separate HTTPS keys, a local evaluation
CA, exact client origins and an explicit destination allowlist. It never opens
a database or contacts a model and refuses existing output rather than rotating
credentials. Keep and back up the directory; private subdirectories belong to
the container's Monitor UID 12003 and assistant UID 12004. On native Linux,
administrative privileges are needed to inspect or edit these files.
The checkout's `assistant-runtime/` path is Git-ignored; never commit or share
its private contents, even if you choose a different output path.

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

Open `https://monitor.localhost:8443`, sign in, and select **Assistant**.
Follow **Sign in to the assistant**, consent, then reload the Monitor page.
The assistant is also available at `https://assistant.localhost:8444`.
Current Monitor permissions remain authoritative; the allowlist does not grant
access. Health includes the assistant HTTPS listener, **not model readiness**.
An unavailable model does not prevent Monitor startup; chat reports failure,
and starting the model later requires no container rebuild. Change the installed
model name or endpoint in `assistant/assistant.properties` as its administrator
and recreate the container to apply it. No service is restarted by setup.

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
local recipe does not certify any model, transfer operational data during
setup, or relax the request deadline.

## Approve the assistant client

First enable and configure the Monitor's built-in issuer and the Master's
independent operational authorization as described in [read-only MCP](mcp.md).
The assistant's initial login integration requires this built-in issuer.
External-issuer mode remains available to other MCP clients, but is not an
assistant login mode.

Add a dedicated client to the approved clients file used by Monitor and Master:

```properties
client.operational-assistant.redirectUris=https://assistant.example:8444/callback
client.operational-assistant.scopes=ecpds:assistant:chat,ecpds:destination:read,ecpds:failure:read
client.operational-assistant.destinations=DESTINATION_ONE,DESTINATION_TWO
client.operational-assistant.assistantResource=https://assistant.example:8444/api/
```

Use explicit destination identifiers, never broaden the allowlist to compensate
for an authorization failure. Existing Monitor account/category/resource
permissions still apply. The Chat scope does not grant operational access.

Open the assistant's HTTPS page and select **Sign in with Monitor**. The browser
completes two distinct authorization-code/S256 PKCE grants and consent steps:
one for the Chat API resource with `ecpds:assistant:chat`, and one for the Monitor
`/mcp/` resource with both read scopes. The assistant verifies signature, issuer,
single audience, client, subject, scopes, expiry and shared Monitor-session
binding. Chat and MCP tokens are not interchangeable.

Browser tokens remain server-side; the page receives only a Secure, HttpOnly,
SameSite session cookie and a CSRF value. Browser mutations require the exact
assistant Origin and CSRF header. Before each model request, the assistant checks
the current Monitor session through `/oauth2/assistant-session`. Monitor logout
revokes subsequent use; an already running request can continue until cancellation
or its short deadline. Assistant sign-out cancels its own active reply and clears
its conversations. It does not sign the user out of Monitor.

Tokens expire within five minutes and are not refreshed. Reauthorize when the
session expires. Conversations exist only in bounded process memory, belong to
the delegated user/client/Monitor session and disappear on expiry, sign-out or
restart. **New conversation** starts a separate history; old histories remain
subject to those same bounds and expiry.

## Limits and streaming API

Defaults, configurable within hard startup bounds:

| Setting | Default | Meaning |
|---|---:|---|
| `maxConcurrent` | 4 | Model requests admitted without a work queue. |
| `maxSessions` | 32 | Session and pending-login capacity; conversation capacity is twice this value. |
| `maxRequestBytes` | 8192 | Chat request body limit; each message is also limited to 4,000 characters. |
| `historyTurns` | 6 | Completed turns retained per conversation. |
| `timeoutSeconds` | 45 | Overall model/tool request deadline, further shortened by token expiry. |
| `requestsPerMinute` | 10 | Per-user fixed-window request quota, shared across that user's sessions. |
| `maxToolCalls` | 4 | Maximum delegated tool calls per reply. |
| `maxOutputTokens` | 1024 | Provider completion-token limit per model round. |

Tool arguments, observations and generated output also have independent size
limits. Only the two approved read-only tools can execute. A model-requested
tool name, destination or parameter never bypasses MCP authorization.
The assistant also checks tool destinations against explicit user requests
before opening MCP. Ambiguous or unsupported wording can require clarification;
use an exact, case-sensitive identifier, for example `status of destination
DESTINATION_ONE`. Quote an identifier ending in a period so that it is not
mistaken for sentence punctuation. This additional check does not replace
authorization or make generated interpretations authoritative.
The listener admits at most 64 connections. Saturation, quotas and expired
credentials fail rather than queuing unlimited work. These are safeguards,
not capacity certification.

`GET /api/session` returns identity, expiry and the browser CSRF value.
`POST /api/chat` accepts JSON:

```json
{"message":"What is the current status of DESTINATION_ONE?"}
```

To continue a history, also send its returned `conversationId`. The response is
`text/event-stream`: `start`, `progress`, `tool`, `delta`, heartbeat `ping`, then
`done` or `error`. `done` contains `answer`, `evidence`, `conversationId` and
`correlationId`. Each evidence item contains the tool name, original JSON
observation and a canonical Monitor link. Consumers must render model and tool
text as text, not executable markup. Early failures use JSON error codes and
HTTP status; failures after streaming begins use a generic `error` event.

A non-browser client must obtain the same two short-lived, session-bound grants
and send both headers:

```text
Authorization: Bearer <chat-audience-token>
X-ECPDS-MCP-Authorization: Bearer <mcp-audience-token>
Content-Type: application/json
```

An MCP bearer alone, Basic credentials or a Chat token from another user/session
does not authenticate this API. Do not put either token in a URL or model prompt.
Cookie-authenticated clients additionally send the exact `Origin` and
`X-ECPDS-CSRF` returned by `/api/session`. `POST /logout` uses the same
authentication and browser CSRF checks. There is no cross-origin API allowance.

The browser's **Cancel** aborts the stream. Heartbeat writes detect disconnects
and cancel pending model work; deadlines provide a second bound. Cancellation
does not guarantee that the provider stops billing work it has already accepted.
MCP clients are per reply; size the Monitor's MCP session capacity/idle expiry
for this workload because MCP sessions expire by idle timeout rather than DELETE.

`GET /health` checks listener readiness only, not model availability. Logs contain
correlation IDs, outcome and duration rather than prompts, observations or
credentials. Keep provider HTTP/debug logging disabled.

## Operational pilot acceptance

The synthetic checks are a prerequisite, not authorization to send operational
data to a model. Before enabling a pilot:

1. Select and approve the model, runtime, hosting location and data policy.
   Pin the model artifact and runtime. Use authenticated, certificate-verified
   HTTPS; the synthetic Mac bridge below is not production hosting.
2. Provision the Monitor issuer, Master trust and a dedicated assistant client
   as described above. Start with explicitly approved users and destinations,
   retaining their existing Monitor permissions. Provision private credentials
   and TLS material through the site's normal secret-management process.
3. On the intended infrastructure, test authentication, consent, both tools,
   denied destinations, logout, cancellation and service unavailability.
   Measure latency, memory, concurrency and impact on the Monitor under the
   expected pilot load. `/health` alone does not establish model readiness.
4. Evaluate representative incident questions, including ambiguous destination
   names, follow-ups, empty and truncated results, and untrusted tool text.
   Check that every response concerns the requested destination and compare
   the interpretation with the separate evidence. Define an escalation path
   for incorrect or unsupported answers.

Enable the pilot only after the deployment owner accepts these results and
approves the operational data flow. Monitor failures and latency without
logging prompts, observations or credentials. If answers or service behaviour
are unreliable, disable access to the assistant and investigate; the Monitor
and read-only MCP retain their independent operation.

## Synthetic model compatibility pilot

The optional synthetic diagnostics and launchers live in the separate local
test workspace, `../ecpds-test/open-ecpds/`, not in the application checkout
or release distribution. The commands below assume this sibling layout.

Before using operational data, evaluate an explicitly selected local model with
the synthetic probe in `../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/model_pilot.py`.
It sends only synthetic destinations and observations, exercises streamed
OpenAI-compatible tool calls and measures each round. It does **not** exercise
assistant login, MCP authorization or the actual Spring AI adapter; a successful
probe is not production certification. Review the answer text as well as the
automated checks, especially whether failure coverage and truncation are clear.
The synthetic cases include empty and truncated failure results. The checks
are conservative heuristics: they can miss overclaims or flag safe wording.
An empty result does not prove that no failures occurred or were recorded in
the whole window. The probe also checks that tool arguments preserve the
requested destination, including an unquoted identifier; a model can otherwise
substitute a different destination even when authorization is enforced.

For example, the official
[Bonsai 2.5 27B Q2_0 model](https://huggingface.co/prism-ml/Ternary-Bonsai-2.5-27B-GGUF)
requires upstream llama.cpp **b11556 or newer** for correct output. Its PTQ1_0 and PQ2_0
formats instead require the PrismML fork. The official Q2_0 file is approximately
7.67 GB; runtime and context require additional memory. Provision a verified runtime and model
on the intended host; they are not included or downloaded by OpenECPDS. Start
an isolated, loopback-only server using synthetic data, for example:

```bash
llama-server -m /path/to/verified-bonsai-Q2_0.gguf \
  --alias bonsai-pilot --host 127.0.0.1 --port 19381 \
  -np 1 -c 8192 --jinja --reasoning off
python3 ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/model_pilot.py --port 19381
```

For an Apple Silicon Mac, `bash ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/start_bonsai_mac.sh`
builds the pinned upstream runtime and downloads and verifies the Q2_0 model
into `~/.cache/open-ecpds-bonsai-pilot`. It requires Git, CMake, Xcode Command
Line Tools, internet access and sufficient free disk space. It runs in the
foreground with a synthetic API key on Mac loopback only; stop it with Ctrl-C.
Run the probe above in a second Mac terminal. Docker Desktop reachability of
Mac loopback is not guaranteed. Do not change the bind address to expose this
synthetic-only server; the assistant requires authenticated, verified HTTPS.

For a Linux x86-64 CPU-only synthetic test, the
`../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/start_bonsai_linux.sh` launcher accepts a
prebuilt `llama-server` and the official Q2_0 model file. Run it as an
unprivileged user after the host owner approves the test. It checks the pinned
model checksum and asks for confirmation, then uses four inference and batch
threads, one slot and lower scheduling priority. These settings are not hard
CPU or memory limits; coordinate with other workloads and monitor their impact.
It does not build, download or install anything.

For a single foreground preparation and test, run as an unprivileged user:

```bash
bash ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/run_bonsai_linux.sh --prepare
```

With explicit confirmation, this builds the pinned CPU runtime and downloads
the 7.67 GB model to a new private user-cache directory; it requires Git, curl,
CMake, C and C++ compilers and at least 12 GiB free disk space. It installs no
packages. After a second confirmation it starts the model, runs the synthetic
probe and stops its own model process. It leaves the build and model in the
cache. Each `--prepare` run creates a new cache directory: to reuse the
printed paths later, run `run_bonsai_linux.sh /path/to/llama-server
/path/to/model.gguf` instead. Neither mode is a production deployment.

If tool selection times out, isolate basic inference using the same cached
runtime and model:

```bash
bash ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/diagnose_bonsai_linux.sh /path/to/cache-directory
```

This requires GCC 11 or newer (or an installed GCC toolset) and the existing
`build/bin/llama-server` and model inside that cache. It retains confirmation,
authentication, checksum verification and the four-thread settings, sends one
tiny synthetic prompt without tools, and limits output to 16 tokens. It prints
numeric server timings and process CPU/memory counters while suppressing raw
server logs, then stops its own server. The request timeout is 300 seconds.
The result reports `first_s` for the first parsed response frame and `elapsed_s`
for the completed response. A pass establishes only basic text generation,
not tool-calling correctness or the assistant's 45-second acceptance.

Set a unique disposable `BONSAI_SYNTHETIC_API_KEY` beginning with `synthetic-`
and at least 32 characters long in both terminals. In one terminal run
`bash ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/start_bonsai_linux.sh /path/to/llama-server /path/to/model.gguf`;
in the other run `python3 ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/model_pilot.py --port 19381`.
Stop the server with Ctrl-C and unset the key afterwards. Local users may see
the server's key in process arguments, and loopback is not an isolation
boundary. Use this launcher only for synthetic observations; it is not a
production model endpoint.

Measure on the intended hardware, with enough memory for weights, context,
runtime overhead and concurrent sessions. These values are a starting point,
not capacity guarantees. Compare non-thinking mode and the model vendor's
recommended thinking settings; reasoning may exceed the assistant's default
1,024 completion tokens and 45-second **overall** request deadline. The probe's
timeout is per round and separately reports whether both rounds meet that overall
deadline.

This loopback HTTP example is for synthetic testing only. The assistant itself
requires an HTTPS model endpoint with a trusted certificate and an API key;
`--ca-file` lets the probe verify a local HTTPS server certificate for
`127.0.0.1`. After endpoint screening, run the real assistant with dedicated
test accounts and controlled MCP data before any production pilot. Never use
the example to expose an unauthenticated inference server to the network.

For a synthetic Docker-to-Mac TLS pilot, run
`python3 ../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/mac_model_tls_bridge.py` on the Mac
while the loopback model server is running. The bridge listens on Mac loopback
port 19382, creates a 30-day self-signed certificate and a random API key in
the owner-only `~/.cache/open-ecpds-bonsai-pilot/tls-bridge` directory, and
requires the key for requests. It forwards only the chat-completions route
to the synthetic HTTP model on Mac loopback. Its certificate covers
`host.docker.internal` and `127.0.0.1`; Docker Desktop reachability must still
be verified. Give the test client the certificate and API key through a private
channel, never the server private key. Other local containers may be able to
reach the listener, so retain authentication and use only synthetic data.
This bridge is a pilot aid, not production model hosting: traffic between the
bridge and model is HTTP on the Mac, and the certificate is not publicly trusted.

When the checkout is only in the dev container, the Mac launcher
`../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/open-ecpds-model-tls.command` starts the
bridge and copies its certificate and synthetic API key into the container.
Download the launcher to the Mac and run it with `bash` while the model server
remains open. It defaults to container `open-ecpds-dev-arm64`; set
`ECPDS_DEV_CONTAINER` when using a different container. The private handoff
directory is created only if absent and is not removed automatically.
From the dev container, the synthetic probe can connect to this bridge with
`--mac-host --port 19382 --ca-file /path/to/server.crt --api-key-file /path/to/api-key`.
This mode requires verified HTTPS and an owner-only API-key file; by default
the probe uses loopback only.

For a synthetic comparison on the same Mac, download and run
`../ecpds-test/open-ecpds/ecpds-ai-assistant/src/test/python/open-ecpds-qwen-pilot.command` with `bash`
while the Bonsai model and TLS bridge are running. It asks for explicit
confirmation before downloading a pinned, checksum-verified **third-party**
Qwen3-30B-A3B-Instruct-2507 GGUF conversion (18.56 GB). Running both models
requires substantial additional memory. The launcher uses separate loopback
ports 19383 and 19384, reuses the synthetic TLS credentials and stops only its
own processes on exit. Keep the launcher window open, and stop it with Ctrl-C.
From the dev container, run the same synthetic probe with `--model qwen-pilot
--mac-host --port 19384 --ca-file /path/to/server.crt --api-key-file
/path/to/api-key`. Manually review the answers and compare timings; neither
the probe nor this bridge establishes production readiness.

## Optional container

The image is separate from all existing service and standalone images. Choose
an explicit approved Java 25 runtime image, preferably by immutable digest:

```bash
docker build --build-arg JAVA_IMAGE=YOUR_APPROVED_JAVA25_IMAGE \
  -f docker/ecpds/assistant/Dockerfile -t YOUR_PRIVATE_ASSISTANT_IMAGE .
```

The distribution must already be built. The image runs as UID/GID `12004` and
requires a base image whose JRE and shell are readable by that identity. Mount
configuration, TLS material, pinned public keys, truststore and API-key files
read-only with permissions appropriate to that identity; set `bindAddress`
explicitly for container networking. Do not bake credentials into an image.

The separate browser page is included. An optional embedded Monitor widget
requires explicit configuration on both services; see the
[embedding prerequisites](mcp.md#optional-monitor-assistant-widget). Knowledge-only
assistant mode is separate from operational mode; see
the [knowledge index guide](mcp.md#optional-knowledge-index).
