# OpenECPDS mobile

Native mobile apps for the OpenECPDS operational API (`/api/operations/v1`). They are not part of the Maven build.

| Folder | Content | Status |
|---|---|---|
| `ios` | `OpenECPDSKit` Swift package (portable logic, tested on Linux and macOS) and a SwiftUI app | first working version |
| `android` | not started (postponed until the iOS version is final) | – |

The server contract is documented in `docs/` (`operations-api.openapi.json`, `mobile-test-vectors.json`); the apps
must follow it. `check-vectors.sh` fails when an app's copy of the test vectors differs from `docs/mobile-test-vectors.json`.
