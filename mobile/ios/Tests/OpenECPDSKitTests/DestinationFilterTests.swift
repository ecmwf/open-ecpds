import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("DestinationFilter")
struct DestinationFilterTests {
    func items(_ filter: DestinationFilter, cursor: String? = nil) -> [String: String] {
        let path = APIPaths.destinations(filter: filter, limit: 25, cursor: cursor)
        let query = URLComponents(string: path)?.queryItems ?? []
        #expect(path.hasPrefix("/api/operations/v1/destinations?"))
        return Dictionary(query.compactMap { item in item.value.map { (item.name, $0) } }, uniquingKeysWith: { first, _ in first })
    }

    @Test func noFilterAsksOnlyForAPage() {
        #expect(items(DestinationFilter()) == ["limit": "25"])
        #expect(!DestinationFilter().isActive)
    }

    @Test func eachChoiceBecomesTheServersParameter() {
        #expect(items(.init(show: .enabled))["active"] == "true")
        #expect(items(.init(show: .disabled))["active"] == "false")
        #expect(items(.init(show: .badTransfers))["badTransfers"] == "true")
        #expect(items(.init(show: .stuck))["stuckMinutes"] == "60")
        #expect(items(.init(show: .queued))["minQueued"] == "1", "the server refuses 0")
        for sort in DestinationFilter.Sort.allCases where sort != .name { #expect(items(.init(sort: sort))["sort"] == sort.rawValue) }
        #expect(items(.init(sort: .name))["sort"] == nil, "name is the default")
        #expect(items(.init(status: "exec"))["status"] == "EXEC")
        #expect(items(.init(country: "DE"))["country"] == "de")
        #expect(items(.init(), cursor: "abc_-1")["cursor"] == "abc_-1")
        #expect(DestinationFilter(sort: .bad).isActive && DestinationFilter(status: "STOP").isActive && DestinationFilter(country: "de").isActive)
        #expect(!DestinationFilter(text: "abc").isActive, "typed text is the search, not a filter")
    }

    @Test func combinedChoicesAreAllSent() {
        let q = items(.init(text: "ecmwf", show: .badTransfers, sort: .bad, status: "EXEC", country: "gb"))
        #expect(q["contains"] == "ecmwf" && q["badTransfers"] == "true" && q["sort"] == "bad" && q["status"] == "EXEC" && q["country"] == "gb")
    }

    @Test func theSearchTextIsMadeAcceptable() {
        #expect(items(.init(text: "  a b/c;d  "))["contains"] == "abcd", "characters the server would refuse are left out")
        #expect(items(.init(text: "é ü"))["contains"] == nil)
        #expect(items(.init(text: "a.b_c-1"))["contains"] == "a.b_c-1")
        #expect(items(.init(text: String(repeating: "x", count: 100)))["contains"]?.count == 64)
    }

    @Test func badValuesNeverReachTheServer() {
        let q = items(.init(status: "EX;EC", country: "d1"))
        #expect(q["status"] == nil && q["country"] == nil)
        #expect(items(.init(status: "", country: "deu"))["status"] == nil)
        let path = APIPaths.destinations(filter: .init(text: "a&b=c#d"), limit: 500)
        #expect(!path.contains("#") && !path.contains("&b=") && path.contains("limit=100"), Comment(rawValue: path))
    }
}
