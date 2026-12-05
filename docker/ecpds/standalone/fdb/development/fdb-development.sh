#!/bin/bash
set -euo pipefail
umask 077

case "${1:-}" in
    store)
        export FDB5_CONFIG_FILE=/etc/ecpds/fdb/store.yaml
        exec /opt/fdb/bin/fdb-server
        ;;
    catalogue)
        export FDB5_CONFIG_FILE=/etc/ecpds/fdb/catalogue.yaml
        for ((attempt = 0; attempt < 60; attempt++)); do
            if awk '$2 ~ /:4A9D$/ && $4 == "0A" { found = 1 }
                END { exit !found }' /proc/net/tcp; then
                exec /opt/fdb/bin/fdb-server
            fi
            sleep 1
        done
        echo "[fdb] Store did not become ready." >&2
        exit 1
        ;;
    "")
        for directory in /data/catalogue /data/store; do
            if [ ! -d "$directory" ] || [ ! -w "$directory" ]; then
                echo "[fdb] Persistent directory is not writable: $directory" >&2
                exit 1
            fi
        done
        mkdir -p /run/fdb
        exec /usr/bin/supervisord -n -c /etc/ecpds/fdb/supervisord.conf
        ;;
    *) echo "Usage: fdb-development.sh [store|catalogue]" >&2; exit 2 ;;
esac
