#!/bin/bash
set -euo pipefail
export HOME=/opt/fdb-home
export FDB_HOME=/opt/fdb
export LD_LIBRARY_PATH=/opt/fdb/lib
FDB_WIPE_SECRET=$(cat /data/lib/fdb/wipe-secret)
if [[ ! "$FDB_WIPE_SECRET" =~ ^[0-9a-f]{64}$ ]]; then
    echo "[fdb] Invalid wipe authorization." >&2
    exit 1
fi
export FDB_WIPE_SECRET

case "${1:-}" in
    store) export FDB5_CONFIG_FILE=/etc/ecpds/fdb/store.yaml ;;
    catalogue)
        export FDB5_CONFIG_FILE=/etc/ecpds/fdb/catalogue.yaml
        ready=false
        for ((attempt = 0; attempt < 60; attempt++)); do
            if awk '$2 == "0100007F:4A9D" && $4 == "0A" { found = 1 }
                END { exit !found }' /proc/net/tcp; then
                ready=true
                break
            fi
            sleep 1
        done
        if [ "$ready" != true ]; then
            echo "[fdb] Local store did not become ready." >&2
            exit 1
        fi
        ;;
    *) echo "Usage: start-fdb.sh store|catalogue" >&2; exit 2 ;;
esac
umask 077
exec /opt/fdb/bin/fdb-server
