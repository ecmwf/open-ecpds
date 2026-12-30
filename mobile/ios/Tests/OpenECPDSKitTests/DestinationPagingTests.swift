import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("DestinationPaging") struct DestinationPagingTests {
    static func row(_ name: String) -> String {
        #"{"destination":"\#(name)","active":true,"schedulerStatus":"WAIT","queued":0,"transferring":0,"oldestDueQueuedSeconds":-1}"#
    }

    static func page(_ names: [String], total: Int, next: String?) -> String {
        let cursor = next.map { #""nextCursor":"\#($0)","# } ?? ""
        return #"{"destinations":[\#(names.map(row).joined(separator: ","))],"returned":\#(names.count),"total":\#(total),\#(cursor)"truncated":\#(next != nil)}"#
    }

    func session(_ network: FakeNetwork) -> TokenSession {
        let now = Date()
        return TokenSession(baseURL: testBase, store: MemoryStore(Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(9999))),
                            transport: network.sender)
    }

    @Test func loadsEveryPageWithoutScrolling() async throws {
        let net = FakeNetwork(script: [
            (200, Self.page(["a", "b"], total: 5, next: "c1")),
            (200, Self.page(["b", "c"], total: 5, next: "c2")),
            (200, Self.page(["d", "e"], total: 5, next: nil)),
        ])
        var steps: [DestinationProgress] = []
        for try await step in await session(net).destinationPages(filter: DestinationFilter()) { steps.append(step) }
        #expect(steps.map { $0.rows.map(\.id) } == [["a", "b"], ["a", "b", "c"], ["a", "b", "c", "d", "e"]], "grows page by page, a repeat is kept once")
        #expect(steps.map(\.finished) == [false, false, true] && steps.allSatisfy { !$0.truncated && $0.total == 5 })
        let queries = net.requests.map { $0.url?.query ?? "" }
        #expect(queries.count == 3 && queries.allSatisfy { $0.contains("limit=100") })
        #expect(!queries[0].contains("cursor") && queries[1].contains("cursor=c1") && queries[2].contains("cursor=c2"))
    }

    @Test func stopsAtTheLimitAndSaysSo() async throws {
        let net = FakeNetwork { request in
            let cursor = URLComponents(url: request.url!, resolvingAgainstBaseURL: false)!.queryItems!
                .first { $0.name == "cursor" }?.value ?? "p0"
            let number = Int(cursor.dropFirst())! + 1
            return (200, Self.page((0..<100).map { "d\(number)-\($0)" }, total: 9999, next: "p\(number)"))
        }
        var last: DestinationProgress?
        for try await step in await session(net).destinationPages(filter: DestinationFilter(), maxDestinations: 250) { last = step }
        #expect(last?.rows.count == 300 && last?.truncated == true && last?.finished == true)
        #expect(net.requests.count == 3)
    }

    @Test func aServerThatRepeatsTheCursorCannotLoopForever() async throws {
        let net = FakeNetwork { _ in (200, Self.page(["a"], total: 9, next: "same")) }
        var last: DestinationProgress?
        for try await step in await session(net).destinationPages(filter: DestinationFilter()) { last = step }
        #expect(last?.finished == true && last?.truncated == false && net.requests.count == 2)
    }

    @Test func anEmptyPageEndsTheList() async throws {
        let net = FakeNetwork(script: [(200, Self.page([], total: 0, next: "x"))])
        var last: DestinationProgress?
        for try await step in await session(net).destinationPages(filter: DestinationFilter()) { last = step }
        #expect(last?.rows.isEmpty == true && last?.finished == true)
    }

    @Test func aFailureIsReported() async throws {
        let net = FakeNetwork(script: [(503, "{}")])
        await #expect(throws: PairingError.self) {
            for try await _ in await session(net).destinationPages(filter: DestinationFilter()) {}
        }
    }
}
