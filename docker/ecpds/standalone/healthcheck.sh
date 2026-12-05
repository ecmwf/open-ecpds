#!/bin/bash
set -euo pipefail

for service in database master mover monitor hawtio fdb-store fdb-catalogue fdb-retention; do
    supervisorctl status "$service" | grep -Eq "^${service}[[:space:]]+RUNNING([[:space:]]|$)"
done
test -f /run/ecpds/fdb/retention-success
retention_age=$(( $(date +%s) - $(stat -c %Y /run/ecpds/fdb/retention-success) ))
test "$retention_age" -ge 0
test "$retention_age" -lt 10800
if [ "${ECPDS_OPENBAO_ENABLED:-embedded}" = manual ] || [ "${ECPDS_OPENBAO_ENABLED:-embedded}" = embedded ] || [ "${ECPDS_OPENBAO_ENABLED:-embedded}" = auto ]; then
    supervisorctl status openbao | grep -Eq '^openbao[[:space:]]+RUNNING([[:space:]]|$)'
    test -f /run/ecpds/openbao/ready
fi
timeout 5s mysql --defaults-extra-file=/data/lib/standalone/mysql-client.cnf \
    -N -e 'SELECT 1' ecpds >/dev/null
for port in 9600 7600 7021 7022 7443 8600 8443 8080; do
    nc -z -w 1 127.0.0.1 "$port"
done
awk '$4 == "0A" && $2 == "0100007F:4A9C" { catalogue = 1 }
    $4 == "0A" && $2 == "0100007F:4A9D" { store = 1 }
    END { exit !(catalogue && store) }' /proc/net/tcp
curl --fail --silent --show-error --max-time 5 --noproxy '*' \
    -o /dev/null http://127.0.0.1:8081/hawtio/
if [ "${ASSISTANT_ENABLED:-false}" = true ]; then
    supervisorctl status assistant | grep -Eq '^assistant[[:space:]]+RUNNING([[:space:]]|$)'
    curl --fail --silent --show-error --max-time 5 --noproxy '*' \
        --cacert /etc/ecpds/assistant-runtime/public/ca.crt \
        --resolve assistant.localhost:8444:127.0.0.1 -o /dev/null https://assistant.localhost:8444/health
fi
