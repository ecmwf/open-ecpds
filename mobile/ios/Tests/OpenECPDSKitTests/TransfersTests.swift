import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Transfers of a destination") struct TransfersTests {
    static let page = """
    {"destination":"d1","from":"2026-12-30T08:00:00Z","until":"2026-12-31T08:00:00Z","windowIs":"product time",
     "transfers":[
      {"transferId":501,"target":"/data/fc/20261231/a.grib","status":"DONE","statusLabel":"Done","size":98381257,"sent":98381257,
       "productTime":"2026-12-31T00:00:00Z","scheduledAt":"2026-12-31T08:06:01Z","startedAt":"2026-12-31T08:06:05Z",
       "finishedAt":"2026-12-31T08:17:58Z","starts":2,"requeues":1,"comment":"ok","userStatus":null},
      {"transferId":500,"target":"b.grib","status":"WAIT","statusLabel":"Queued","size":null,"sent":0,
       "scheduledAt":"2026-12-31T07:00:00Z","startedAt":null,"finishedAt":null,"starts":0,"requeues":0}],
     "returned":2,"nextCursor":"abc_-","truncated":true,"commentsIncluded":true}
    """

    @Test func aPageIsDecoded() throws {
        let page = try JSONDecoder().decode(TransferPage.self, from: Data(Self.page.utf8))
        #expect(page.transfers.map(\.transferId) == [501, 500])
        #expect(page.transfers[0].size == 98_381_257 && page.transfers[1].size == nil)
        #expect(page.transfers[0].statusName == "Done" && page.transfers[1].statusName == "Queued")
        #expect(page.nextCursor == "abc_-" && page.truncated == true)
        #expect(page.transfers[0].happenedAt == "2026-12-31T08:17:58Z", "the end, when there is one")
        #expect(page.transfers[1].happenedAt == "2026-12-31T07:00:00Z", "else the schedule")
    }

    @Test func aTransferWithItsHistoryIsDecoded() throws {
        let text = """
        {"destination":"d1","transfer":{"transferId":501,"target":"a","status":"FAIL","queuedAt":"2026-12-31T08:00:00Z",
         "lastFailureAt":"2026-12-31T08:07:35Z","host":"main-sftp","comment":"Connection refused"},
         "history":[{"at":"2026-12-31T08:07:35Z","status":"FAIL","sent":10,"error":true,"host":"main-sftp","server":"s1","comment":"refused"},
                    {"at":"2026-12-31T08:06:05Z","status":"EXEC","sent":0,"error":false}],
         "historyTruncated":false,"commentsIncluded":true}
        """
        let detail = try JSONDecoder().decode(TransferDetail.self, from: Data(text.utf8))
        #expect(detail.transfer.host == "main-sftp" && detail.transfer.comment == "Connection refused")
        #expect(detail.history.count == 2 && detail.history[0].error == true)
        #expect(detail.history[1].comment == nil, "no comments without the right to read failures")
        #expect(Set(detail.history.map(\.id)).count == 2)
    }

    @Test func theStatusesAreTheServers() {
        #expect(TransferStatus.table.map(\.code) == ["INIT", "SCHE", "FETC", "HOLD", "WAIT", "EXEC", "DONE", "RETR", "STOP", "FAIL", "INTR"])
        #expect(TransferStatus.name("done") == "Done" && TransferStatus.name("ZZZZ") == "ZZZZ")
        #expect(TransferStatus.tone("FAIL") == .problem && TransferStatus.tone("DONE") == .done && TransferStatus.tone("ZZZZ") == .quiet)
    }

    @Test func theSearchPathCarriesTheWindowTheLimitAndTheFilters() throws {
        let now = Date(timeIntervalSince1970: 1_798_704_000) // 2026-12-31T08:00:00Z
        var search = TransferSearch(text: " a b/c ", status: "fail", window: .threeDays)
        let path = search.path(of: "dest/ination", cursor: "c1", now: now)
        let url = try #require(URLComponents(string: "https://x" + path))
        #expect(url.percentEncodedPath == "/api/operations/v1/destinations/dest%2Fination/transfers")
        let items = Dictionary(uniqueKeysWithValues: (url.queryItems ?? []).map { ($0.name, $0.value ?? "") })
        #expect(items["from"] == "2026-12-28T08:00:00Z" && items["until"] == "2026-12-31T08:00:00Z")
        #expect(items["limit"] == "50" && items["target"] == "a b/c" && items["status"] == "FAIL" && items["cursor"] == "c1")
        search = TransferSearch()
        let plain = try #require(URLComponents(string: "https://x" + search.path(of: "d", now: now)))
        #expect(Set((plain.queryItems ?? []).map(\.name)) == ["from", "until", "limit"])
    }

    @Test func everyPageOfASearchAsksForTheSamePeriod() throws {
        // The server accepts a cursor only with the very same from and until as the first page.
        let end = Date(timeIntervalSince1970: 1_798_704_000)
        let search = TransferSearch(text: "a", status: "DONE", window: .day)
        func period(_ path: String) throws -> [String] {
            let items = try #require(URLComponents(string: "https://x" + path)?.queryItems)
            return ["from", "until"].map { name in items.first { $0.name == name }?.value ?? "" }
        }
        let first = try period(search.path(of: "d", now: end))
        #expect(try period(search.path(of: "d", cursor: "c1", now: end)) == first)
        #expect(try period(search.path(of: "d", cursor: "c2", now: end)) == first)
        #expect(try period(search.path(of: "d", cursor: "c2", now: end.addingTimeInterval(5))) != first,
                "a later 'now' is what the server refused")
    }

    @Test func theLongestWindowIsWithinWhatTheServerAccepts() {
        let longest: TimeInterval = TransferWindow.allCases.map { $0.seconds }.max() ?? 0
        #expect(longest == 604_800, "\(longest)")
    }

    @Test func onlyWhatTheServerAcceptsIsSentAsAFileName() {
        for good in ["", "a.grib", "/data/fc_2026-12-31/x@y=z+1,2:3~4", "two words"] { #expect(TransferSearch.isAcceptable(good), "\(good)") }
        for bad in ["a*b", "é", "a;b", "x\ny", "a?b", String(repeating: "a", count: 129)] { #expect(!TransferSearch.isAcceptable(bad), "\(bad)") }
        #expect(TransferSearch(text: "   ").isValid)
    }

    @Test func aPageIsLoadedFromTheServer() async throws {
        let now = Date()
        let creds = Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(9999))
        let net = FakeNetwork(script: [(200, Self.page)])
        let tokens = TokenSession(baseURL: testBase, store: MemoryStore(creds), transport: net.sender)
        let page = try await tokens.load(TransferSearch().path(of: "d1"), as: TransferPage.self)
        #expect(page.transfers.count == 2)
        #expect(net.requests.first?.url?.path == "/api/operations/v1/destinations/d1/transfers")
    }

    @Test func transfersAreGroupedByDayNewestFirst() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try #require(TimeZone(identifier: "UTC"))
        let rows = try JSONDecoder().decode(TransferPage.self, from: Data(Self.page.utf8)).transfers
            + [try JSONDecoder().decode(TransferRow.self, from: Data(#"{"transferId":1,"status":"DONE","finishedAt":"2026-12-30T23:59:00Z"}"#.utf8))]
        let days = TransferGrouping.days(rows, calendar: calendar)
        #expect(days.map { $0.rows.map(\.transferId) } == [[501, 500], [1]])
        let now = try #require(ISODate.parse("2026-12-31T12:00:00Z"))
        #expect(TransferGrouping.heading(days[0].start, now: now, calendar: calendar) == "Today")
        #expect(TransferGrouping.heading(days[1].start, now: now, calendar: calendar) == "Yesterday")
        #expect(TransferGrouping.heading(.distantPast, now: now, calendar: calendar) == "Unknown time")
    }
}
