#!/bin/bash
set -euo pipefail

fail() { echo "[assistant-setup] $*" >&2; exit 1; }

output=${ASSISTANT_SETUP_DIR:-/assistant-setup}
runtime=/etc/ecpds/assistant-runtime
if [ "${MODEL_DATA_POLICY:-}" != approved ]; then
    fail "Set MODEL_DATA_POLICY=approved only after approving prompts and observations for this model."
fi
[[ "${MODEL_NAME:-}" =~ ^[A-Za-z0-9_][A-Za-z0-9._:/-]{0,199}$ ]] || fail "Set MODEL_NAME to an installed tool-calling model."
[[ "${ASSISTANT_DESTINATIONS:-}" =~ ^[A-Za-z0-9_][A-Za-z0-9._-]{0,127}(,[A-Za-z0-9_][A-Za-z0-9._-]{0,127})*$ ]] ||
    fail "Set ASSISTANT_DESTINATIONS to an explicit comma-separated destination allowlist."
model_url=${MODEL_BASE_URL:-http://host.docker.internal:11434/v1}
# The offline helper deliberately supports only this local evaluation recipe.
# General HTTPS providers use the separate assistant's configuration file.
[[ "$model_url" =~ ^http://(host\.docker\.internal|host\.containers\.internal|localhost|127\.0\.0\.1):([0-9]{1,5})/v1$ ]] ||
    fail "MODEL_BASE_URL must be a local HTTP OpenAI-compatible /v1 endpoint."
model_port=${BASH_REMATCH[2]}
(( 10#$model_port > 0 && 10#$model_port <= 65535 )) || fail "Invalid model port."
if [ ! -d "$output" ] || [ -L "$output" ]; then
    fail "Mount a new empty directory at $output."
fi
[ -z "$(find "$output" -mindepth 1 -maxdepth 1 -print -quit)" ] || fail "Refusing to overwrite an existing setup."
umask 077
mkdir "$output/public" "$output/monitor" "$output/assistant" "$output/work"
work=$output/work
cleanup() {
    rm -f "$work/ca.key" "$work/monitor.key" "$work/monitor.csr" "$work/monitor.crt" \
        "$work/assistant.key" "$work/assistant.csr" "$work/assistant.crt" "$work/extensions"
    rmdir "$work"
}
trap cleanup EXIT

java -cp '/usr/local/ecpds/lib/*' ecmwf.ecpds.api.OperationalKeys \
    "$output/monitor/signing-private.json" "$output/public/signing-public.json"
kid=$(jq -er '.keys[0].kid' "$output/public/signing-public.json")
openssl rand -hex 24 > "$output/assistant/storepass"
# Ollama ignores this compatibility token. It is not authentication for Ollama.
printf 'ollama-local-evaluation\n' > "$output/assistant/model-api-key"
openssl req -x509 -newkey rsa:3072 -nodes -days 365 \
    -keyout "$work/ca.key" -out "$output/public/ca.crt" -subj '/CN=OpenECPDS local assistant evaluation CA' \
    -addext 'basicConstraints=critical,CA:TRUE' -addext 'keyUsage=critical,keyCertSign,cRLSign' >/dev/null 2>&1
for service in monitor assistant; do
    openssl req -new -newkey rsa:3072 -nodes -keyout "$work/$service.key" \
        -out "$work/$service.csr" -subj "/CN=$service.localhost" >/dev/null 2>&1
    printf 'subjectAltName=DNS:%s.localhost\nbasicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage=serverAuth\n' "$service" \
        > "$work/extensions"
    openssl x509 -req -in "$work/$service.csr" -CA "$output/public/ca.crt" -CAkey "$work/ca.key" \
        -set_serial "0x$(openssl rand -hex 16)" -days 365 -extfile "$work/extensions" \
        -out "$work/$service.crt" >/dev/null 2>&1
    openssl pkcs12 -export -in "$work/$service.crt" -inkey "$work/$service.key" \
        -certfile "$output/public/ca.crt" -out "$output/$service/server.p12" \
        -passout "file:$output/assistant/storepass" >/dev/null 2>&1
done
keytool -importcert -noprompt -alias local-monitor-ca -file "$output/public/ca.crt" \
    -keystore "$output/assistant/trust.p12" -storetype PKCS12 -storepass changeit >/dev/null 2>&1

cat > "$output/public/mcp.properties" <<EOF
publicUrl=https://monitor.localhost:8443
issuerMode=builtin
issuer=https://monitor.localhost:8443
jwkSetFile=$runtime/public/signing-public.json
signingKeyFile=$runtime/monitor/signing-private.json
signingKeyId=$kid
clientsFile=$runtime/public/clients.properties
idleTimeoutSeconds=300
maxSessions=32
maxConcurrent=4
requestTimeoutSeconds=10
maxRequestBytes=65536
EOF
cat > "$output/public/clients.properties" <<EOF
client.operational-assistant.redirectUris=https://assistant.localhost:8444/callback
client.operational-assistant.scopes=ecpds:assistant:chat,ecpds:destination:read,ecpds:failure:read
client.operational-assistant.destinations=$ASSISTANT_DESTINATIONS
client.operational-assistant.assistantResource=https://assistant.localhost:8444/api/
client.monitor-personal-tokens.scopes=ecpds:destination:read,ecpds:failure:read
client.monitor-personal-tokens.destinations=$ASSISTANT_DESTINATIONS
EOF
cat > "$output/public/master.properties" <<EOF
[OperationalApi]
enabled=yes
personalTokensEnabled=yes
issuerMode=builtin
issuer=https://monitor.localhost:8443
audience=https://monitor.localhost:8443/mcp/
jwkSetFile=$runtime/public/signing-public.json
clientsFile=$runtime/public/clients.properties
EOF
cat > "$output/monitor/monitor.properties" <<EOF
[Security]
SSLKeyStore=$runtime/monitor/server.p12
SSLKeyStorePassword=$(< "$output/assistant/storepass")

[AssistantEmbed]
enabled=true
monitorOrigin=https://monitor.localhost:8443
assistantOrigin=https://assistant.localhost:8444
EOF
cat > "$output/assistant/assistant.properties" <<EOF
publicUrl=https://assistant.localhost:8444
monitorUrl=https://monitor.localhost:8443
clientId=operational-assistant
jwkSetFile=$runtime/public/signing-public.json
bindAddress=0.0.0.0
port=8444
tls.keyStore=$runtime/assistant/server.p12
tls.passwordFile=$runtime/assistant/storepass
model.baseUrl=$model_url
model.name=$MODEL_NAME
model.apiKeyFile=$runtime/assistant/model-api-key
model.dataPolicy=approved
model.allowLocalHttp=true
model.tokenLimitParameter=max_tokens
embed.enabled=true
maxConcurrent=1
EOF
chmod 0755 "$output" "$output/public"
chmod 0644 "$output/public/"*
chmod 0700 "$output/monitor" "$output/assistant"
chmod 0600 "$output/monitor/"* "$output/assistant/"*
chown -R 12003:12003 "$output/monitor"
chown -R 12004:12004 "$output/assistant"
echo "[assistant-setup] Prepared local evaluation configuration. No model was contacted or downloaded."
echo "[assistant-setup] Trust public/ca.crt in your evaluation browser; keep this directory private and backed up."
echo "[assistant-setup] Local model HTTP is unencrypted; Ollama's compatibility token provides no authentication."
