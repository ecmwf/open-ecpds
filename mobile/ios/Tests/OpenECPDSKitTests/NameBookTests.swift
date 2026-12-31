import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Names in answers") struct NameBookTests {
    static let destinations = #"{"destinations":[{"destination":"ecmwf_whole_to_fdb","active":true},{"destination":"hourly_aq"},{"destination":"ab"}]}"#
    static let hosts = #"{"hosts":[{"priority":1,"hostId":12,"name":"main-sftp","type":"sftp"},{"hostId":"13","name":"Backup host 2"},{"hostId":14,"name":"dup"},{"hostId":15,"name":"dup"}]}"#

    func book() -> NameBook {
        let b = NameBook()
        b.learn(from: Self.destinations)
        b.learn(from: Self.hosts)
        return b
    }

    func links(_ text: AttributedString) -> [(String, AssistantLink)] {
        text.runs.compactMap { run in
            guard let url = run.link, let link = AssistantLink(url: url) else { return nil }
            return (String(text[run.range].characters), link)
        }
    }

    @Test func namesAreLearnedFromToolResults() {
        let b = book()
        #expect(b.counts.destinations == 2, "the two-letter name is ignored")
        #expect(b.counts.hosts == 3)
    }

    @Test func aResultCutShortStillGivesItsNames() {
        let b = NameBook()
        b.learn(from: #"{"destinations":[{"destination":"alpha_one"},{"destination":"beta_tw"#)
        #expect(b.counts.destinations == 1)
    }

    @Test func destinationsAndHostsBecomeLinks() {
        let text = AttributedString("Check ecmwf_whole_to_fdb and the host main-sftp. Also Backup host 2, then hourly_aq.")
        let found = links(book().link(text))
        #expect(found.map(\.0) == ["ecmwf_whole_to_fdb", "main-sftp", "Backup host 2", "hourly_aq"], "in the order of the text")
        #expect(found.contains { $0.1 == .destination("ecmwf_whole_to_fdb") })
        #expect(found.contains { $0.1 == .host(id: "12", name: "main-sftp") }, "the full stop ending the sentence is left out")
        #expect(found.contains { $0.1 == .host(id: "13", name: "Backup host 2") })
    }

    @Test func onlyWholeWordsWithTheSameCapitalsMatch() {
        let b = book()
        for text in ["xecmwf_whole_to_fdb", "ecmwf_whole_to_fdb2", "ECMWF_WHOLE_TO_FDB", "hourly", "ab"] {
            #expect(links(b.link(AttributedString(text))).isEmpty, "\(text)")
        }
    }

    @Test func aNameTwoHostsShareIsNotLinked() {
        #expect(links(book().link(AttributedString("The host dup failed."))).isEmpty)
    }

    @Test func existingLinksAndFormattingAreKept() throws {
        var text = AttributedString("see hourly_aq here")
        let range = try #require(text.range(of: "hourly_aq"))
        text[range].link = URL(string: "https://example.org")
        let out = book().link(text)
        #expect(out.runs.contains { $0.link == URL(string: "https://example.org") })
        #expect(links(out).isEmpty, "a link already there is not replaced")
        #expect(String(out.characters) == "see hourly_aq here")
    }

    @Test func linksCarryTheirTargetAndRoundTrip() throws {
        for link in [AssistantLink.destination("a.b_c-d"), .host(id: "42", name: "Backup host (2)")] {
            let url = try #require(link.url)
            #expect(AssistantLink(url: url) == link, "\(url)")
        }
        #expect(AssistantLink(url: URL(string: "https://x/destination/a")!) == nil)
        #expect(AssistantLink(url: URL(string: "ecpds-link://host/abc")!) == nil)
        #expect(AssistantLink(url: URL(string: "ecpds-link://other/x")!) == nil)
    }

    @Test func manyNamesStayFast() {
        let b = NameBook()
        let items = (0..<NameBook.limit + 500).map { #"{"destination":"dest_\#($0)"},{"hostId":\#($0),"name":"host-\#($0)"}"# }.joined(separator: ",")
        b.learn(from: "[\(items)]")
        #expect(b.counts.destinations == NameBook.limit && b.counts.hosts == NameBook.limit)
        let answer = AttributedString((0..<400).map { "word\($0) dest_\($0 * 7) host-\($0 * 3)" }.joined(separator: ". "))
        let start = Date()
        let out = b.link(answer)
        #expect(Date().timeIntervalSince(start) < 2, "5000 names, a long answer")
        #expect(links(out).count > 500)
    }
}

@Suite("What the model is told and what is recorded") struct PromptTimeTests {
    @Test func theInstructionsCarryTheCurrentTime() {
        let text = AnthropicSettings.withTime("Base.", now: Date(timeIntervalSince1970: 1_798_704_361))
        #expect(text.hasPrefix("Base."))
        #expect(text.contains("2026-12-31T08:06:01Z"), "\(text)")
    }

    @Test func theArgumentsAreRecordedShortAndSorted() {
        #expect(AnthropicSettings.describe([:]) == "")
        #expect(AnthropicSettings.describe(["limit": 5, "destination": "abc"]) == #"{"destination":"abc","limit":5}"#)
        #expect(AnthropicSettings.describe(["x": String(repeating: "a", count: 900)]).count == 300)
    }

    @Test func failuresNeedOnlyTheDestination() throws {
        let path = try ToolCatalogue.path(forTool: "ecpds_get_recent_failures", input: ["destination": "abc"])
        #expect(path.hasPrefix("/api/operations/v1/destinations/abc/failures"), "\(path)")
    }
}
