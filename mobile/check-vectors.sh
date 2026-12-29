#!/bin/sh
# Fails when an app's copy of the pairing test vectors differs from the published original.
set -e
cd "$(dirname "$0")/.."
status=0
for copy in mobile/ios/Tests/OpenECPDSKitTests/mobile-test-vectors.json; do
  if ! cmp -s docs/mobile-test-vectors.json "$copy"; then
    echo "Out of date: $copy differs from docs/mobile-test-vectors.json" >&2
    status=1
  fi
done
exit $status
