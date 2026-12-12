#!/bin/bash
set -euo pipefail

[ "$#" -eq 2 ] || exit 1
data=$1
services=$2
configure() {
    local service=$1 content=$2 config=$services/$1/conf/ecmwf.properties temporary
    temporary=$(mktemp "${config}.rotation.XXXXXXXX")
    if ! awk -v content="$content" -v service="$service" '
        /^# BEGIN standalone password rotation$/ { skipping = 1; next }
        /^# END standalone password rotation$/ { if (!skipping) exit 1; skipping = 0; next }
        skipping { next }
        /^#include / && index($0, "${" service ".etc}") {
            if (found) exit 1
            print "# BEGIN standalone password rotation"
            print content
            print "# END standalone password rotation"
            found = 1
        }
        { print }
        END { if (!found || skipping) exit 1 }
    ' "$config" > "$temporary"; then
        rm -f "$temporary"
        echo "[standalone] Cannot configure password rotation for $service." >&2
        exit 1
    fi
    cat "$temporary" > "$config"
    rm -f "$temporary"
}

configure master "[HostPasswordRotation]
secretStore=database
monitorEnabled=true
selfServiceApprovalEnabled=true
deliveryEnabled=true
activationEnabled=true
retirementEnabled=true
[PasswordProbe]
dispatchEnabled=true"
configure mover "[PasswordProbe]
enabled=true
dynamicApprovals=true
[PasswordDelivery]
enabled=true"
configure monitor "[HostPasswordRotation]
monitorEnabled=true"
