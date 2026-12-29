import Foundation
import Testing
@testable import OpenECPDSKit

@Suite struct ModelTests {
    private func decode<T: Decodable>(_ json: String, as type: T.Type = T.self) throws -> T {
        try JSONDecoder().decode(T.self, from: Data(json.utf8))
    }

    @Test func overviewFromARealAnswer() throws {
        let o: Overview = try decode(#"""
        {"destinations":15,"enabled":15,"disabled":0,"withBadTransfers":0,"withQueuedTransfers":0,"stuck":0,
         "stuckMeans":"oldest due queued transfer waiting for at least 60 minutes","queuedTransfers":0,"runningTransfers":0,
         "bySchedulerStatus":[{"destinations":15,"status":"STOP"}],"observedAt":"2026-12-29T13:31:33Z","build":"8.6.0"}
        """#)
        #expect(o.destinations == 15 && o.bySchedulerStatus.first?.status == "STOP")
    }

    @Test func destinationPageAndRows() throws {
        let page: DestinationPage = try decode(#"""
        {"destinations":[{"destination":"aviso_demo","active":true,"schedulerStatus":"STOP","country":"ex","queued":0,
          "transferring":0,"oldestDueQueuedSeconds":-1,"badTransferCount":0,"badTransfers":false,"failuresReadable":true},
         {"destination":"late","active":false,"schedulerStatus":"EXEC","queued":3,"transferring":1,
          "oldestDueQueuedSeconds":125,"badTransferCount":2,"failuresReadable":false}],
         "returned":2,"total":15,"nextCursor":"abc","truncated":true,"observedAt":"x","build":"y"}
        """#)
        #expect(page.destinations.count == 2 && page.nextCursor == "abc" && page.truncated)
        #expect(page.destinations[0].oldestDueQueuedSeconds == nil, "-1 means nothing waits")
        #expect(page.destinations[0].country == "ex" && !page.destinations[0].hasBadTransfers)
        #expect(page.destinations[1].oldestDueQueuedSeconds == 125 && page.destinations[1].hasBadTransfers)
        #expect(page.destinations[1].country == nil, "missing fields do not break decoding")
    }

    @Test func queueWithNulls() throws {
        let q: DestinationQueue = try decode(#"""
        {"destination":"aviso_demo","queued":0,"oldestDueQueuedSeconds":null,"statuses":[],
         "doneLast24Hours":{"meaning":"m","transfers":0,"bytes":0,"latestFinishedAt":null},"note":"n","observedAt":"x","build":"y"}
        """#)
        #expect(q.oldestDueQueuedSeconds == nil && q.doneLast24Hours?.transfers == 0)
    }

    @Test func assistantConfig() throws {
        let c: AssistantConfig = try decode(#"{"version":"8a8438c2fab7","systemPrompt":"p","suggestions":[{"id":"a","text":"How many?"},{"id":"b","label":"Stuck"}],"limits":{}}"#)
        #expect(c.suggestions.map(\.title) == ["How many?", "Stuck"])
    }

    @Test func pathsAreEncoded() {
        #expect(APIPaths.destinations() == "/api/operations/v1/destinations?limit=25")
        #expect(APIPaths.destinations(contains: " a b&c ", badTransfers: true, limit: 500, cursor: "x=").contains("limit=100"))
        let p = APIPaths.destinations(contains: "a b&c=d#", cursor: "Zm9v")
        #expect(p.contains("contains=a%20b%26c%3Dd%23") && p.hasSuffix("cursor=Zm9v"), Comment(rawValue: p))
        #expect(APIPaths.destinations(contains: "   ") == "/api/operations/v1/destinations?limit=25")
        #expect(APIPaths.queue(of: "a/b ?#%") == "/api/operations/v1/destinations/a%2Fb%20%3F%23%25/queue")
    }

    @Test func loadDecodesAndReportsUnreadableAnswers() async throws {
        let now = Date()
        let store = MemoryStore(Credentials(token: "t", issuedAt: now, expiresAt: now.addingTimeInterval(9999)))
        let ok = TokenSession(baseURL: testBase, store: store,
                              transport: FakeNetwork(script: [(200, #"{"version":"v","systemPrompt":"p","suggestions":[]}"#)]).sender)
        #expect(try await ok.load(APIPaths.assistantConfig, as: AssistantConfig.self).version == "v")
        let bad = TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: [(200, #"{"unexpected":1}"#)]).sender)
        let name = await failureName { _ = try await bad.load(APIPaths.assistantConfig, as: AssistantConfig.self) }
        #expect(name == "unreadable")
    }
}

@Suite struct FlagAndHostTests {
    @Test func flags() {
        #expect(CountryFlag.emoji(for: "de") == "🇩🇪")
        #expect(CountryFlag.emoji(for: "US") == "🇺🇸")
        #expect(CountryFlag.emoji(for: "gb") == "🇬🇧")
        #expect(CountryFlag.emoji(for: "ex") == nil, "not a country")
        for bad in [nil, "", "d", "deu", "1a", "é1"] { #expect(CountryFlag.emoji(for: bad) == nil, "\(bad ?? "nil")") }
    }

    @Test func hosts() throws {
        let list = try JSONDecoder().decode(HostList.self, from: Data(#"""
        {"destination":"d","hosts":[{"priority":0,"hostId":9,"name":"h","type":"Dissemination","enabled":false,
         "connectionCheck":{"lastCheckAt":null,"reachable":false},"last24Hours":{"historyEntries":0,"errors":2,"lastErrorAt":null},
         "lastError":null},{"hostId":10,"enabled":true}],"note":"n","observedAt":"x","build":"y"}
        """#.utf8))
        #expect(list.hosts.count == 2 && list.hosts[0].type == "Dissemination" && list.hosts[0].last24Hours?.errors == 2)
        #expect(list.hosts[1].name == nil && list.hosts[1].connectionCheck == nil, "sparse hosts still decode")
        #expect(APIPaths.hosts(of: "a b") == "/api/operations/v1/destinations/a%20b/hosts")
    }
}
