import Foundation
import Testing
@testable import OpenECPDSKit

@Suite struct ClientTests {
    private func client(_ network: FakeNetwork, token: String? = nil) -> ECPDSClient {
        ECPDSClient(baseURL: testBase, token: token, transport: network.sender)
    }

    @Test func serverIsPublicAndUsesTheRightPath() async throws {
        let net = FakeNetwork(script: [(200, #"{"product":"OpenECPDS","version":"8.6.0","pairing":{"available":true,"methods":["code"]}}"#)])
        let info = try await client(net).server()
        #expect(info.product == "OpenECPDS" && info.pairing.available)
        let request = try #require(net.requests.first)
        #expect(request.url?.absoluteString == "https://monitor.example.org/api/operations/v1/server")
        #expect(request.value(forHTTPHeaderField: "Authorization") == nil)
    }

    @Test func protectedCallSendsTheBearerToken() async throws {
        let net = FakeNetwork(script: [(200, #"{"b":1,"a":2}"#)])
        let text = try await client(net, token: "ecpds_pat_x.y").getPretty("/api/operations/v1/overview", pretty: false)
        #expect(text == #"{"a":2,"b":1}"#, "keys are sorted, compact for the model")
        #expect(net.requests[0].value(forHTTPHeaderField: "Authorization") == "Bearer ecpds_pat_x.y")
    }

    @Test func statusCodesBecomeErrors() async {
        let cases: [(Int, String)] = [(401, "revoked"), (500, "server(500")]
        for (status, expected) in cases {
            let net = FakeNetwork(script: [(status, "boom")])
            let name = await failureName { _ = try await client(net, token: "t").getPretty("/x") }
            #expect(name?.contains(expected) == true, "\(status) -> \(name ?? "no error")")
        }
    }

    @Test func renewMapsEachAnswer() async throws {
        let ok = FakeNetwork(script: [(200, #"{"tokenId":"1","token":"new","expiresAt":"2027-01-01T00:00:00Z","name":"n"}"#)])
        #expect(try await client(ok, token: "old").renew().token == "new")
        #expect(ok.requests[0].httpMethod == "POST")
        for (status, expected) in [(400, "tooEarly"), (401, "revoked"), (403, "revoked"), (500, "server")] {
            let net = FakeNetwork(script: [(status, "")])
            let name = await failureName { _ = try await client(net, token: "old").renew() }
            #expect(name?.contains(expected) == true, "\(status)")
        }
    }

    @Test func pairingStartSendsTheContract() async throws {
        let net = FakeNetwork(script: [(201, #"{"requestId":"R","userCode":"ABCD-EFGH","expiresIn":600,"interval":3}"#)])
        let keys = PairingKeys()
        let start = try await client(net).startPairing(deviceName: "iPhone", keys: keys)
        #expect(start.userCode == "ABCD-EFGH" && start.interval == 3)
        let body = FakeNetwork.body(net.requests[0])
        #expect(body["platform"] as? String == "ios")
        #expect(body["publicKey"] as? String == keys.publicKey)
        #expect(body["secretHash"] as? String == keys.secretHash)
        #expect(body["secret"] == nil, "the secret is only sent when redeeming")
    }

    @Test func redeemMapsEachAnswer() async throws {
        let keys = PairingKeys()
        let pending = FakeNetwork(script: [(202, "")])
        #expect(try await client(pending).redeem(requestId: "R", keys: keys) == nil)
        #expect(FakeNetwork.body(pending.requests[0])["secret"] as? String == keys.secretText)
        #expect(pending.requests[0].url?.path == "/api/operations/v1/pairing/requests/R/redeem")
        for (status, expected) in [(410, "denied"), (404, "notFound"), (429, "server(429")] {
            let net = FakeNetwork(script: [(status, "")])
            let name = await failureName { _ = try await client(net).redeem(requestId: "R", keys: keys) }
            #expect(name?.contains(expected) == true, "\(status)")
        }
    }
}

@Suite struct TokenSessionTests {
    private let renewedJSON = #"{"tokenId":"2","token":"newtoken","expiresAt":"2030-01-01T00:00:00Z","name":"n"}"#

    private func credentials(issued: Double, ends: Double, now: Date, token: String = "oldtoken") -> Credentials {
        Credentials(token: token, issuedAt: now.addingTimeInterval(issued), expiresAt: now.addingTimeInterval(ends))
    }

    @Test func notPairedFails() async {
        let session = TokenSession(baseURL: testBase, store: MemoryStore(), transport: FakeNetwork(script: []).sender)
        let name = await failureName { _ = try await session.get("/x") }
        #expect(name == "notPaired")
        #expect(await !session.isPaired)
    }

    @Test func freshTokenIsUsedWithoutRenewing() async throws {
        let now = Date()
        let net = FakeNetwork(script: [(200, "{}")])
        let session = TokenSession(baseURL: testBase, store: MemoryStore(credentials(issued: 0, ends: 1000, now: now)), transport: net.sender)
        _ = try await session.get("/x", now: now)
        #expect(net.requests.count == 1)
        #expect(net.requests[0].value(forHTTPHeaderField: "Authorization") == "Bearer oldtoken")
    }

    @Test func agedTokenRenewsThenIsUsed() async throws {
        let now = Date()
        let store = MemoryStore(credentials(issued: -900, ends: 100, now: now))
        let net = FakeNetwork(script: [(200, renewedJSON), (200, "{}")])
        let session = TokenSession(baseURL: testBase, store: store, transport: net.sender)
        _ = try await session.get("/x", now: now)
        #expect(net.requests.count == 2)
        #expect(net.requests[0].url?.path.hasSuffix("/token/renew") == true)
        #expect(net.requests[1].value(forHTTPHeaderField: "Authorization") == "Bearer newtoken")
        #expect(store.load()?.token == "newtoken")
    }

    @Test func refusedRenewalCarriesOnAndRetriesOnlyHourly() async throws {
        let now = Date()
        let store = MemoryStore(credentials(issued: -90_000, ends: 10_000, now: now))
        let net = FakeNetwork(script: [(400, ""), (200, "{}"), (200, "{}"), (400, ""), (200, "{}")])
        let session = TokenSession(baseURL: testBase, store: store, transport: net.sender)
        _ = try await session.get("/x", now: now)
        _ = try await session.get("/x", now: now.addingTimeInterval(60))
        #expect(net.requests.map { $0.url?.path.hasSuffix("/token/renew") == true } == [true, false, false])
        _ = try await session.get("/x", now: now.addingTimeInterval(3601))
        #expect(net.requests.count == 5, "after an hour it tries again")
        #expect(store.load()?.token == "oldtoken")
    }

    @Test func revocationClearsTheStore() async {
        let now = Date()
        let store = MemoryStore(credentials(issued: 0, ends: 1000, now: now))
        let session = TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: [(401, "")]).sender)
        let name = await failureName { _ = try await session.get("/x", now: now) }
        #expect(name == "revoked")
        #expect(store.load() == nil)
    }

    @Test func revokedDuringRenewalClearsTheStore() async {
        let now = Date()
        let store = MemoryStore(credentials(issued: -900, ends: 100, now: now))
        let session = TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: [(403, "")]).sender)
        let name = await failureName { _ = try await session.get("/x", now: now) }
        #expect(name == "revoked")
        #expect(store.load() == nil)
    }

    @Test func plain403OnACallIsNotARevocation() async {
        let now = Date()
        let store = MemoryStore(credentials(issued: 0, ends: 1000, now: now))
        let session = TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: [(403, "no")]).sender)
        let name = await failureName { _ = try await session.get("/x", now: now) }
        #expect(name?.contains("server(403") == true)
        #expect(store.load() != nil)
    }

    @Test func beginStoresTheToken() async {
        let store = MemoryStore()
        let session = TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: []).sender)
        await session.begin(token: "t", expiresAt: "2030-01-01T00:00:00Z")
        #expect(store.load()?.token == "t")
        #expect(await session.isPaired)
        await session.forget()
        #expect(store.load() == nil)
    }
}
