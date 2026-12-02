#!/bin/bash
set -euo pipefail

config=${1:-/usr/local/ecpds/mover/conf/ecmwf.properties}
address=${FTP_PASSIVE_EXTERNAL_ADDRESS:-}
if [ -n "$address" ]; then
    if [[ ! "$address" =~ ^([0-9]{1,3}\.){3}[0-9]{1,3}$ ]]; then
        echo "[standalone] FTP_PASSIVE_EXTERNAL_ADDRESS must be an IPv4 address." >&2
        exit 1
    fi
    IFS=. read -r -a octets <<< "$address"
    for octet in "${octets[@]}"; do
        if [[ "$octet" != 0 && "$octet" == 0* ]] || (( 10#$octet > 255 )); then
            echo "[standalone] FTP_PASSIVE_EXTERNAL_ADDRESS must be an IPv4 address." >&2
            exit 1
        fi
    done
fi
if [ ! -f "$config" ] || [ -L "$config" ]; then
    echo "[standalone] Mover configuration is missing or invalid." >&2
    exit 1
fi

umask 077
temporary=$(mktemp "${config}.ftps.XXXXXX")
trap 'rm -f -- "$temporary"' EXIT
awk -v address="$address" '
    /^\[/ { section = $0 }
    section == "[PluginList]" && /^ftp=ecmwf\.common\.ftpd\.FtpPlugin(,|$)/ { enabled = 1 }
    /^\[FtpPlugin\]$/ {
        count++
        print
        print "port=7021"
        print "tlsEnabled=yes"
        print "requireTls=yes"
        print "requirePrivateData=yes"
        print "implicitTlsPort=0"
        print "passivePorts=50000-50049"
        print "passiveAddress=0.0.0.0"
        print "passiveExternalAddress=" address
        print "activeEnabled=no"
        next
    }
    section == "[FtpPlugin]" && /^(port|tlsEnabled|requireTls|requirePrivateData|implicitTlsPort|passivePorts|passiveAddress|passiveExternalAddress|activeEnabled)=/ { next }
    { print }
    END { if (count != 1 || !enabled) exit 1 }
' "$config" > "$temporary" || {
    echo "[standalone] Enabled native Mover FTP plugin and one FtpPlugin section are required." >&2
    exit 1
}
cat "$temporary" > "$config"
