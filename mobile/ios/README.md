# OpenECPDS for iOS

- `Sources/OpenECPDSKit` – portable logic (client, pairing, token renewal, instances, assistant loop). No UI.
- `Tests/OpenECPDSKitTests` – `swift test` (Swift 6; on Linux it uses swift-crypto in place of CryptoKit).
- `App` – SwiftUI app. Needs Xcode 27 and iOS 27 or later. Open `OpenECPDS.xcodeproj` (it is generated from `project.yml` with XcodeGen and
committed, so no extra tool is needed; after changing `project.yml`, run `xcodegen generate` and commit the result).

The Monitor must be reachable over HTTPS with a certificate the device trusts (for a private CA, install and enable it on
the device). Pairing, the approval page and the token rules are described in `docs/`.
