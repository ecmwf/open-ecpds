import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Links") struct LinksTests {
    func session(_ network: FakeNetwork) -> TokenSession {
        let now = Date()
        return TokenSession(baseURL: testBase, store: MemoryStore(Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(9999))),
                            transport: network.sender)
    }

    @Test func theDestinationsOfAHostDecode() throws {
        let json = #"""
        {"hostId":12,"destinations":[{"destination":"alpha","role":"delivery","priority":1,"enabled":true,"schedulerStatus":"WAIT","userStatus":null},
         {"destination":"alpha","role":"source","priority":null,"enabled":true,"schedulerStatus":"WAIT"}],
         "returned":2,"truncated":false,"note":"n","observedAt":"x"}
        """#
        let uses = try JSONDecoder().decode(HostDestinations.self, from: Data(json.utf8))
        #expect(uses.hostId == 12 && uses.destinations.count == 2 && uses.truncated == false)
        #expect(uses.destinations[0].id != uses.destinations[1].id, "the same destination can be delivery and source")
        #expect(uses.destinations[1].priority == nil)
    }

    @Test func theRoutes() {
        #expect(APIPaths.hostDestinations(of: "12") == "/api/operations/v1/hosts/12/destinations")
        #expect(APIPaths.hostDestinations(of: "1/2") == nil && APIPaths.hostDestinations(of: "x") == nil)
        #expect(APIPaths.hosts(matching: "a b&c") == "/api/operations/v1/hosts?search=a%20b%26c&limit=100")
        let tool = try? ToolCatalogue.path(forTool: "ecpds_get_host_destinations", input: ["host": 12])
        #expect(tool == "/api/operations/v1/hosts/12/destinations")
    }

    static func rows(_ names: [String], next: String?) -> String {
        let items = names.map { #"{"destination":"\#($0)","active":true,"schedulerStatus":"WAIT"}"# }.joined(separator: ",")
        let cursor = next.map { #""nextCursor":"\#($0)","# } ?? ""
        return #"{"destinations":[\#(items)],"returned":\#(names.count),"total":9,\#(cursor)"truncated":\#(next != nil)}"#
    }

    @Test func aDestinationIsFoundByItsExactName() async throws {
        let net = FakeNetwork(script: [(200, Self.rows(["abc1", "abc2"], next: "c1")), (200, Self.rows(["abc"], next: nil))])
        let row = try await session(net).destinationRow(named: "abc")
        #expect(row?.destination == "abc" && net.requests.count == 2, "names that only contain it are skipped, the next page is read")
        let none = try await session(FakeNetwork(script: [(200, Self.rows(["abcd"], next: nil))])).destinationRow(named: "abc")
        #expect(none == nil)
    }

    @Test func aHostIsFoundByItsNumberNotItsName() async throws {
        func host(_ id: Int) -> String { #"{"hostId":"\#(id)","name":"main","enabled":true}"# }
        let page = #"{"items":[\#(host(7)),\#(host(12))],"offset":0,"limit":100,"hasMore":false}"#
        let found = try await session(FakeNetwork(script: [(200, page)])).hostEntry(id: "12", name: "main")
        #expect(found?.hostId == "12")
        let missing = try await session(FakeNetwork(script: [(200, page)])).hostEntry(id: "99", name: "main")
        #expect(missing == nil, "a host the user may not open is not in the list")
    }
}
