#!/bin/bash
set -euo pipefail
awk '$4 == "0A" {
    if ($2 ~ /:4A9C$/) catalogue = 1
    if ($2 ~ /:4A9D$/) store = 1
} END { exit !(catalogue && store) }' /proc/net/tcp
timeout 5 /opt/fdb/bin/fdb-list --raw --full --ignore-no-data --porcelain \
    --threads 1 'class=od,expver=0001,stream=oper,date=20000101,time=0000,domain=g' >/dev/null
