#!/bin/bash
set -euo pipefail

case "${ASSISTANT_ENABLED:-false}" in
    false) exit 0 ;;
    true) ;;
    *) echo "[assistant] ASSISTANT_ENABLED must be true or false." >&2; exit 1 ;;
esac
runtime=/etc/ecpds/assistant-runtime
test -x /opt/ecpds-assistant/bin/assistant
test -r "$runtime/assistant/assistant.properties"
export JDK_JAVA_OPTIONS="${JDK_JAVA_OPTIONS:-} -Djavax.net.ssl.trustStore=$runtime/assistant/trust.p12 -Djavax.net.ssl.trustStorePassword=changeit"
exec /opt/ecpds-assistant/bin/assistant "$runtime/assistant/assistant.properties"
