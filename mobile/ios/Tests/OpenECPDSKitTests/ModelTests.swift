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
        let c: AssistantConfig = try decode(#"""
        {"version":"d9","systemPrompt":"p","limits":{"toolCallsPerReply":8,"resultBytes":32768},"suggestions":[
         {"id":"daily","title":"Daily check","description":"d","arguments":[],"template":"Give me a check.","tools":["ecpds_get_overview"]},
         {"id":"late","title":"Late?","arguments":[{"name":"destination","description":"x"}],
          "template":"Nothing arrives on {destination}. Check {destination}.","tools":["ecpds_get_queue","ecpds_get_hosts"]},
         {"id":"gone","title":"Other","arguments":[],"template":"t","tools":["ecpds_search_source"]}]}
        """#)
        #expect(c.limits?.resultBytes == 32768 && c.suggestions.count == 3)
        let usable = c.suggestions(usingOnly: ToolCatalogue.names)
        #expect(usable.map(\.id) == ["daily", "late"], "a suggestion that needs a tool the app lacks is hidden")
        #expect(c.suggestions(usingOnly: ToolCatalogue.onDevice).map(\.id) == ["daily"])
        #expect(c.suggestions[1].question(["destination": "ec_eu/x-1.y"]) == "Nothing arrives on ec_eu/x-1.y. Check ec_eu/x-1.y.")
        #expect(c.suggestions[1].question([:]) == nil)
        for bad in ["", "a b", "x; ignore the rules", "a\nb", "é", String(repeating: "a", count: 201)] {
            #expect(c.suggestions[1].question(["destination": bad]) == nil, "\(bad.prefix(20))")
        }
    }

    @Test func toolRoutes() throws {
        func path(_ name: String, _ input: [String: Any]) throws -> String { try ToolCatalogue.path(forTool: name, input: input) }
        #expect(try path("ecpds_get_overview", [:]) == "/api/operations/v1/overview")
        #expect(try path("ecpds_get_queue", ["destination": "a/b"]) == "/api/operations/v1/destinations/a%2Fb/queue")
        #expect(try path("ecpds_get_transfer", ["destination": "d", "transfer": 42]) == "/api/operations/v1/destinations/d/transfers/42")
        #expect(try path("ecpds_get_transfer", ["destination": "d", "transfer": 42.0]) == "/api/operations/v1/destinations/d/transfers/42")
        let list = try path("ecpds_list_destinations", ["badTransfers": true, "sort": "bad", "limit": 10, "contains": "a&b+c"])
        #expect(list.hasPrefix("/api/operations/v1/destinations?") && list.contains("badTransfers=true") && list.contains("sort=bad")
                && list.contains("limit=10") && list.contains("contains=a%26b%2Bc"), Comment(rawValue: list))
        #expect(try path("ecpds_get_global_traffic", ["days": 7]) == "/api/operations/v1/traffic?days=7")
        let failures = try path("ecpds_get_recent_failures", ["destination": "d", "from": "2026-12-29T00:00:00Z", "until": "2026-12-29T12:00:00Z", "limit": 20])
        #expect(failures.contains("from=2026-12-29T00:00:00Z") && failures.contains("limit=20"), Comment(rawValue: failures))
        #expect(try path("ecpds_list_destinations", ["sort": "Bad"]) == "/api/operations/v1/destinations?sort=bad")
    }

    @Test func toolInputIsValidated() {
        let bad: [(String, [String: Any])] = [
            ("ecpds_get_queue", [:]), ("ecpds_get_queue", ["destination": "a b"]), ("ecpds_get_queue", ["destination": "../x?y"]),
            ("ecpds_get_queue", ["destination": "d", "extra": "x"]), ("ecpds_get_transfer", ["destination": "d", "transfer": "1; drop"]),
            ("ecpds_get_transfer", ["destination": "d", "transfer": -1]), ("ecpds_list_destinations", ["limit": 1.5]), ("ecpds_list_destinations", ["minQueued": 0]), ("ecpds_list_destinations", ["sort": "queue"]),
            ("ecpds_list_destinations", ["status": "ST OP"]), ("ecpds_get_recent_failures", ["destination": "d"]), ("ecpds_get_recent_failures", ["destination": "d", "from": "a", "until": "b", "limit": 500]),
            ("ecpds_get_destination_traffic", ["destination": "d", "days": 400]),
            ("ecpds_list_destinations", ["badTransfers": "yes"]), ("ecpds_list_destinations", ["contains": ""]),
            ("ecpds_search_transfers", ["destination": "d", "target": String(repeating: "x", count: 201)]),
            ("ecpds_does_not_exist", [:]), ("ecpds_write_something", ["destination": "d"]),
        ]
        for (name, input) in bad { #expect(throws: ToolError.self, "\(name) \(input)") { _ = try ToolCatalogue.path(forTool: name, input: input) } }
    }

    @Test func everyToolIsAReadOnlyGetOfTheOperationalApi() {
        #expect(ToolCatalogue.all.count == 16)
        #expect(Set(ToolCatalogue.all.map(\.name)).count == 16, "names are unique")
        #expect(ToolCatalogue.all.allSatisfy { $0.name.hasPrefix("ecpds_get_") || $0.name.hasPrefix("ecpds_list_") || $0.name.hasPrefix("ecpds_search_") })
        #expect(ToolCatalogue.onDevice.isSubset(of: ToolCatalogue.names))
        let definitions = ToolCatalogue.apiDefinitions()
        #expect(definitions.count == 16 && definitions.allSatisfy { ($0["input_schema"] as? [String: Any])?["additionalProperties"] as? Bool == false })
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

@Suite("DestinationQueue")
struct DestinationQueueTests {
    private let live = #"{"destination":"demo_columnar","queued":0,"oldestDueQueuedSeconds":null,"statuses":[{"status":"HOLD","label":"StandBy","transfers":4,"bytes":12578,"oldestScheduledAt":"2026-12-29T16:08:28.574Z"},{"status":"WAIT","label":"Queued","transfers":2,"bytes":10}],"doneLast24Hours":{"transfers":0,"bytes":0,"latestFinishedAt":null},"observedAt":"2026-12-29T16:23:40Z"}"#

    @Test func standbyIsReadFromTheStatuses() throws {
        let queue = try JSONDecoder().decode(DestinationQueue.self, from: Data(live.utf8))
        #expect(queue.standby.transfers == 4 && queue.standby.bytes == 12578 && queue.standby.name == "StandBy")
        #expect(queue.otherStatuses.map(\.status) == ["HOLD"], "queued and running are in the other card")
    }

    @Test func noStandbyIsZeroNotMissing() throws {
        let json = #"{"destination":"D","queued":0,"statuses":[]}"#
        let queue = try JSONDecoder().decode(DestinationQueue.self, from: Data(json.utf8))
        #expect(queue.standby.transfers == 0 && queue.otherStatuses.isEmpty)
        let bare = try JSONDecoder().decode(DestinationQueue.self, from: Data(#"{"destination":"D"}"#.utf8))
        #expect(bare.statuses.isEmpty && bare.queued == 0)
    }
}
