# OpenECPDS for iOS

- `Sources/OpenECPDSKit` – portable logic (client, pairing, token renewal, instances, assistant loop). No UI.
- `Tests/OpenECPDSKitTests` – `swift test` (Swift 6; on Linux it uses swift-crypto in place of CryptoKit).
- `App` – SwiftUI app. Needs Xcode 27 and iOS 27 or later. Open `OpenECPDS.xcodeproj` (it is generated from `project.yml` with XcodeGen and
committed, so no extra tool is needed; after changing `project.yml`, run `xcodegen generate` and commit the result).

Tabs: **Overview**, **Destinations** (search and a filter menu, done by the server), **Hosts** (a list, or a map with
the Map, Satellite and 3D styles), **Assistant** (suggested questions, then a conversation) and **Settings** (servers, the connection, and the assistant's model and API key). The assistant can run on the phone, or use Claude, ChatGPT (OpenAI), Mistral or any OpenAI-compatible server (Gemini's compatible endpoint, Azure OpenAI, Ollama, vLLM…), each with its own key, consent and model name; a custom address must be https, except on your own network. The Hosts view needs a server that has
`GET /api/operations/v1/hosts` (a release with `ecpds_list_hosts`); hosts without a known location are only in the list.
The map uses Apple Maps and needs no location permission, because it shows the hosts, not the phone.

The Monitor must be reachable over HTTPS with a certificate the device trusts (for a private CA, install and enable it on
the device). Pairing, the approval page and the token rules are described in `docs/`.
