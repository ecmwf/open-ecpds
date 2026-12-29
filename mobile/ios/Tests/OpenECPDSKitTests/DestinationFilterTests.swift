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

@Suite("SchedulerStatus")
struct SchedulerStatusTests {
    @Test func namesAreTheMonitorsNames() {
        #expect(SchedulerStatus.name("EXEC") == "Running" && SchedulerStatus.name("STOP") == "Stopped")
        #expect(SchedulerStatus.name("stop") == "Stopped", "case does not matter")
        #expect(SchedulerStatus.name("HOLD") == "Failed" && SchedulerStatus.name("FAIL") == "NoHosts")
        #expect(SchedulerStatus.name("WAIT") == "Idle" && SchedulerStatus.name("IDLE") == "Sleeping")
        #expect(SchedulerStatus.table.count == 12 && Set(SchedulerStatus.codes).count == 12)
        #expect(Set(SchedulerStatus.table.map(\.name)).count == 12, "no two codes share a name")
    }

    @Test func aCodeWeDoNotKnowIsShownAsSent() {
        #expect(SchedulerStatus.name("ZZZZ") == "ZZZZ")
        #expect(SchedulerStatus.tone("ZZZZ") == .quiet)
        #expect(SchedulerStatus.name("") == "")
    }

    @Test func coloursFollowTheMonitorsGroups() {
        #expect(SchedulerStatus.tone("EXEC") == .running)
        for code in ["RSTR", "DONE"] { #expect(SchedulerStatus.tone(code) == .working, Comment(rawValue: code)) }
        for code in ["SCHE", "RETR", "INTR"] { #expect(SchedulerStatus.tone(code) == .waiting, Comment(rawValue: code)) }
        for code in ["INIT", "STOP", "FAIL", "HOLD", "IDLE"] { #expect(SchedulerStatus.tone(code) == .problem, Comment(rawValue: code)) }
        #expect(SchedulerStatus.tone("WAIT") == .quiet, "Idle is grey; Sleeping, the pause between retries, is red")
    }

    @Test func theUserStatusFollowsTheNameLikeInTheMonitor() {
        #expect(SchedulerStatus.label("STOP", user: "admin", active: true) == "Stopped-admin")
        #expect(SchedulerStatus.label("STOP", user: "admin", active: false) == "Stopped-admin")
        #expect(SchedulerStatus.label("STOP", user: nil, active: true) == "Stopped")
        #expect(SchedulerStatus.label("STOP", user: "", active: true) == "Stopped")
        #expect(SchedulerStatus.label("STOP", user: "  ", active: true) == "Stopped")
        // The Monitor hides it for a disabled destination that is only waiting or idle.
        #expect(SchedulerStatus.label("WAIT", user: "admin", active: false) == "Idle")
        #expect(SchedulerStatus.label("SCHE", user: "admin", active: false) == "Waiting")
        #expect(SchedulerStatus.label("WAIT", user: "admin", active: true) == "Idle-admin")
    }

    @Test func aRowDecodesTheUserStatusAndToleratesItsAbsence() throws {
        let with = #"{"destination":"D","active":true,"schedulerStatus":"STOP","userStatus":"admin"}"#
        let without = #"{"destination":"D","active":true,"schedulerStatus":"STOP"}"#
        #expect(try JSONDecoder().decode(DestinationRow.self, from: Data(with.utf8)).userStatus == "admin")
        #expect(try JSONDecoder().decode(DestinationRow.self, from: Data(without.utf8)).userStatus == nil)
    }
}
