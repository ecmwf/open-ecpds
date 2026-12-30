import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Hosts")
struct HostTests {
    // The shapes are those of a real answer of /hosts.
    static func host(_ id: Int, _ name: String, type: String = "Acquisition", enabled: Bool = true, lat: Double? = nil,
                     lon: Double? = nil, errors: Int? = 0, place: String? = nil) -> String {
        let position = lat.map { "\"latitude\":\($0),\"longitude\":\(lon ?? 0),\"place\":\"\(place ?? "Somewhere")\"," }
            ?? "\"latitude\":null,\"longitude\":null,\"place\":null,"
        let recent = errors.map { "{\"historyEntries\":5,\"errors\":\($0),\"lastErrorAt\":null}" } ?? "null"
        return """
        {"hostId":"\(id)","name":"\(name)","type":"\(type)","enabled":\(enabled),"address":"\(name).example.org",
        "network":"Internet","transferMethod":"genericHttp","cloud":null,"comment":"c","destinations":1,\(position)
        "last24Hours":\(recent)}
        """
    }

    static func page(_ hosts: [String], offset: Int, hasMore: Bool) -> String {
        "{\"items\":[\(hosts.joined(separator: ","))],\"offset\":\(offset),\"limit\":100,\"hasMore\":\(hasMore),\"observedAt\":\"2026-12-29T15:00:00Z\"}"
    }

    @Test func decodesARealAnswer() throws {
        let body = Self.page([Self.host(1, "a", lat: 51.5, lon: -0.1, errors: 3, place: "GB / Europe"), Self.host(2, "b", errors: nil)],
                             offset: 0, hasMore: false)
        let page = try JSONDecoder().decode(HostPage.self, from: Data(body.utf8))
        #expect(page.items.count == 2 && !page.hasMore)
        let located = page.items[0]
        #expect(located.id == "1" && located.coordinate?.latitude == 51.5 && located.place == "GB / Europe")
        #expect(located.errorsLast24Hours == 3 && located.hasErrors)
        let unknown = page.items[1]
        #expect(unknown.coordinate == nil && unknown.last24Hours == nil)
        #expect(!unknown.hasErrors, "no count is not the same as errors, and is not shown as errors")
    }

    @Test func coordinatesMustBeRealPositions() throws {
        func host(_ lat: String, _ lon: String) throws -> HostEntry {
            let json = Self.host(1, "x").replacingOccurrences(of: "\"latitude\":null,\"longitude\":null", with: "\"latitude\":\(lat),\"longitude\":\(lon)")
            return try JSONDecoder().decode(HostEntry.self, from: Data(json.utf8))
        }
        #expect(try host("48.85", "2.35").coordinate != nil)
        #expect(try host("0", "0").coordinate != nil, "the server leaves out 0/0, a phone does not second-guess it")
        #expect(try host("91", "0").coordinate == nil)
        #expect(try host("0", "-181").coordinate == nil)
    }

    @Test func filtersByTextStateAndType() throws {
        let hosts = try JSONDecoder().decode(HostPage.self, from: Data(Self.page([
            Self.host(1, "dwd", type: "Acquisition", lat: 51, lon: 9, errors: 2, place: "DE / Europe"),
            Self.host(2, "cma", type: "Acquisition", enabled: false),
            Self.host(3, "partner", type: "Dissemination", errors: nil),
        ], offset: 0, hasMore: false).utf8)).items
        #expect(HostFilter().apply(to: hosts).count == 3)
        #expect(HostFilter(text: "  DWD ").apply(to: hosts).map(\.name) == ["dwd"], "case and spaces do not matter")
        #expect(HostFilter(text: "europe").apply(to: hosts).map(\.name) == ["dwd"], "the place is searched too")
        #expect(HostFilter(text: "partner.example").apply(to: hosts).map(\.name) == ["partner"], "and the address")
        #expect(HostFilter(state: .enabled).apply(to: hosts).count == 2)
        #expect(HostFilter(state: .disabled).apply(to: hosts).map(\.name) == ["cma"])
        #expect(HostFilter(state: .withErrors).apply(to: hosts).map(\.name) == ["dwd"], "an unknown count is not an error")
        #expect(HostFilter(type: "dissemination").apply(to: hosts).map(\.name) == ["partner"])
        #expect(HostFilter(text: "zzz").apply(to: hosts).isEmpty)
        #expect(HostFilter.types(in: hosts) == ["Acquisition", "Dissemination"])
    }

    func session(_ network: FakeNetwork) -> TokenSession {
        let now = Date()
        return TokenSession(baseURL: testBase, store: MemoryStore(Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(9999))),
                            transport: network.sender)
    }

    @Test func loadsEveryPage() async throws {
        let net = FakeNetwork(script: [
            (200, Self.page([Self.host(1, "a"), Self.host(2, "b")], offset: 0, hasMore: true)),
            (200, Self.page([Self.host(2, "b"), Self.host(3, "c")], offset: 2, hasMore: false)),
        ])
        let result = try await session(net).loadHosts()
        #expect(result.hosts.map(\.id) == ["1", "2", "3"] && !result.truncated, "a host seen twice is kept once")
        #expect(net.requests.map { $0.url?.query } == ["limit=100&offset=0", "limit=500&offset=2"], "a small first page, then the big ones")
        #expect(net.requests.allSatisfy { $0.url?.path == "/api/operations/v1/hosts" })
    }

    @Test func stopsAtTheLimitAndSaysSo() async throws {
        let net = FakeNetwork { request in
            let offset = Int(URLComponents(url: request.url!, resolvingAgainstBaseURL: false)!.queryItems!.first { $0.name == "offset" }!.value!)!
            let page = (offset..<offset + 100).map { Self.host($0, "h\($0)") }
            return (200, Self.page(page, offset: offset, hasMore: true))
        }
        let result = try await session(net).loadHosts(maxHosts: 250)
        #expect(result.hosts.count == 300 && result.truncated)
        #expect(net.requests.count == 3)
    }

    @Test func showsTheFirstHostsBeforeTheOthersHaveArrived() async throws {
        let net = FakeNetwork(script: [
            (200, Self.page([Self.host(1, "a"), Self.host(2, "b")], offset: 0, hasMore: true)),
            (200, Self.page([Self.host(3, "c")], offset: 2, hasMore: false)),
        ])
        var steps: [HostProgress] = []
        for try await step in await session(net).hostPages() { steps.append(step) }
        #expect(steps.map { $0.hosts.map(\.id) } == [["1", "2"], ["1", "2", "3"]], "the list grows page by page")
        #expect(steps.map(\.finished) == [false, true] && steps.allSatisfy { !$0.truncated })
    }

    @Test func aServerThatOnlyKnowsPagesOf100IsStillRead() async throws {
        let net = FakeNetwork { request in
            let items = URLComponents(url: request.url!, resolvingAgainstBaseURL: false)!.queryItems!
            let limit = Int(items.first { $0.name == "limit" }!.value!)!
            let offset = Int(items.first { $0.name == "offset" }!.value!)!
            if limit > 100 { return (400, "{\"error\":{\"code\":\"INVALID_ARGUMENT\"}}") }
            let page = (offset..<min(offset + 100, 230)).map { Self.host($0, "h\($0)") }
            return (200, Self.page(page, offset: offset, hasMore: offset + 100 < 230))
        }
        let result = try await session(net).loadHosts()
        #expect(result.hosts.count == 230 && !result.truncated)
        let limits = net.requests.map { $0.url?.query ?? "" }
        #expect(limits == ["limit=100&offset=0", "limit=500&offset=100", "limit=100&offset=100", "limit=100&offset=200"],
                "one refused big page, then 100 at a time without trying again")
    }

    @Test func aRefusalOfASmallPageIsAnError() async {
        let net = FakeNetwork { _ in (400, "{}") }
        await #expect(throws: PairingError.self) { _ = try await session(net).loadHosts() }
    }

    @Test func theLastListIsKeptOnThePhoneForEachServer() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent("hosts-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: directory) }
        let cache = HostCache(directory: directory)
        let a = UUID(), b = UUID()
        let page = try JSONDecoder().decode(HostPage.self, from: Data(Self.page([Self.host(1, "a", lat: 51.5, lon: -0.1, errors: 2), Self.host(2, "b", errors: nil)], offset: 0, hasMore: false).utf8))
        #expect(cache.load(for: a) == nil)
        cache.save(HostSnapshot(hosts: page.items, truncated: true), for: a)
        let back = try #require(cache.load(for: a))
        #expect(back.hosts == page.items && back.truncated, "what was saved is what comes back, with the unknown error count kept unknown")
        #expect(cache.load(for: b) == nil, "another server has its own copy")
        cache.remove(for: a)
        #expect(cache.load(for: a) == nil)
    }

    @Test func aCopyThatCannotBeReadIsIgnored() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent("hosts-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: directory) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let id = UUID()
        try Data("not json".utf8).write(to: directory.appendingPathComponent("\(id.uuidString).json"))
        #expect(HostCache(directory: directory).load(for: id) == nil)
        try Data("{\"version\":99,\"hosts\":[],\"truncated\":false,\"savedAt\":0}".utf8).write(to: directory.appendingPathComponent("\(id.uuidString).json"))
        #expect(HostCache(directory: directory).load(for: id) == nil, "a newer layout is not guessed at")
    }

    @Test func anEmptyPageEndsTheLoop() async throws {
        let net = FakeNetwork { _ in (200, Self.page([], offset: 0, hasMore: true)) }
        let result = try await session(net).loadHosts()
        #expect(result.hosts.isEmpty && !result.truncated && net.requests.count == 1, "a server that says more but sends none cannot loop forever")
    }

    @Test func aBadAnswerIsAnErrorNotEmpty() async {
        let net = FakeNetwork { _ in (200, "{\"unexpected\":true}") }
        await #expect(throws: PairingError.self) { _ = try await session(net).loadHosts() }
    }

    @Test func theAssistantToolBuildsTheRoute() throws {
        let path = try ToolCatalogue.path(forTool: "ecpds_list_hosts", input: ["type": "Acquisition", "hasLocation": true, "limit": 50, "enabled": false])
        #expect(path.hasPrefix("/api/operations/v1/hosts?") && path.contains("type=Acquisition") && path.contains("hasLocation=true")
                && path.contains("enabled=false") && path.contains("limit=50"), Comment(rawValue: path))
        #expect(throws: ToolError.self) { _ = try ToolCatalogue.path(forTool: "ecpds_list_hosts", input: ["type": "a;b"]) }
        #expect(throws: ToolError.self) { _ = try ToolCatalogue.path(forTool: "ecpds_list_hosts", input: ["limit": 101]) }
        #expect(APIPaths.hostList(limit: 900, offset: -4) == "/api/operations/v1/hosts?limit=500&offset=0")
        #expect(APIPaths.hostList(limit: 0) == "/api/operations/v1/hosts?limit=1&offset=0")
    }

    @Test func theCountryComesFromThePlaceText() throws {
        func host(_ place: String?) throws -> HostEntry {
            var json = Self.host(1, "x", lat: 1, lon: 1, place: place ?? "x")
            if place == nil { json = Self.host(1, "x") }
            return try JSONDecoder().decode(HostEntry.self, from: Data(json.utf8))
        }
        #expect(try host("DE / Europe").countryCode == "DE")
        #expect(try host("San Jose / US / North America").countryCode == "US")
        #expect(try host("Bologna / IT / Europe").countryCode == "IT")
        #expect(try host("Coordinates: 51.4000 / -0.9000").countryCode == nil)
        #expect(try host("Europe").countryCode == nil)
        #expect(try host(nil).countryCode == nil)
    }

    @Test func framingCentresOnTheHostsAndShowsThemAll() throws {
        func hosts(_ points: [(Double, Double)]) throws -> [HostEntry] {
            try points.enumerated().map {
                try JSONDecoder().decode(HostEntry.self, from: Data(Self.host($0.offset, "h", lat: $0.element.0, lon: $0.element.1).utf8))
            }
        }
        #expect(MapFraming.around([]) == nil)
        let one = try #require(MapFraming.around(try hosts([(51.5, -0.1)])))
        #expect(abs(one.latitude - 51.5) < 1e-6 && abs(one.longitude + 0.1) < 1e-6 && one.distance == 150_000, "one host: a close view")
        let spread = try #require(MapFraming.around(try hosts([(51.5, -0.1), (34.7, 113.7), (37.3, -121.9)])))
        #expect(spread.distance > 10_000_000 && spread.distance <= 40_000_000, "hosts on three continents: the whole earth")
        let dateLine = try #require(MapFraming.around(try hosts([(0, 179), (0, -179)])))
        #expect(abs(abs(dateLine.longitude) - 180) < 1e-6 && dateLine.distance < 2_000_000, "across the date line they are close")
    }
}
