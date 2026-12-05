#!/bin/bash
set -euo pipefail
export HOME=/opt/fdb-home
export FDB_HOME=/opt/fdb
export LD_LIBRARY_PATH=/opt/fdb/lib
export FDB5_CONFIG_FILE=/etc/ecpds/fdb/client.yaml
umask 077

listing=$(mktemp /run/ecpds/fdb/cycles.XXXXXX)
trap 'rm -f "$listing" "$listing.dates"' EXIT
trap 'exit 143' TERM
trap 'exit 130' INT

retain() {
    local cycle keep_from
    keep_from=$(date -u -d '2 days ago' +%Y%m%d) || return 1
    timeout 60 /opt/fdb/bin/fdb-list --raw --porcelain --depth 1 --threads 1 \
        'class=od,expver=0001,stream=oper,time=0000,domain=g' > "$listing" || return 1
    awk 'match($0, /date=[0-9]{8}/) { print substr($0, RSTART + 5, 8) }' "$listing" |
        sort -u > "$listing.dates" || return 1
    while IFS= read -r cycle; do
        if [[ "$cycle" < "$keep_from" ]]; then
            timeout 120 /opt/fdb/bin/fdb-wipe --raw --ignore-no-data --doit \
                "class=od,expver=0001,stream=oper,date=$cycle,time=0000,domain=g" || return 1
        fi
    done < "$listing.dates"
    touch /run/ecpds/fdb/retention-success
}

while true; do
    if ! retain; then
        echo "[fdb] Demo-cycle retention failed; will retry. See the FDB service logs." >&2
        sleep 60
    else
        sleep 3600
    fi
done
