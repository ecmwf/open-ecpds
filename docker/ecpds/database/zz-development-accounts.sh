#!/bin/bash
set +x
accounts=/run/ecpds-development-private/initial-accounts.sql
if [ ! -f "$accounts" ] || [ ! -s "$accounts" ]; then
    echo "Missing initial development account hashes; refusing to leave seed account passwords enabled." >&2
    exit 1
fi
docker_process_sql < "$accounts" || exit 1
rm -f "$accounts"
