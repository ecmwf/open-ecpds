import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import Testing
@testable import OpenECPDSKit

@Suite("Errors of a host") struct HostErrorsTests {
    static let analysis = """
    {"destination":"d1","host":"main-sftp","historyEntries":16,"errors":4,"observations":[{"code":"ONE_ERROR_DOMINATES","text":"x"}],
     "errorTexts":[{"pattern":"Connection refused to host: #","example":"Connection refused to host: 10.0.0.5","errors":3,"share":"75%",
                    "hosts":["main-sftp"],"firstAt":"2026-12-31T08:07:35Z","lastAt":"2026-12-31T08:41:00Z"},
                   {"pattern":"Timeout","errors":1,"share":"25%"}],
     "errorTextsCoverage":"complete"}
    """
    static let traces = """
    {"destination":"d1","traces":[
      {"at":"2026-12-31T08:41:00Z","transfer":501,"host":"main-sftp","server":"s1","protocol":"sftp","failed":true,"trace":"step 1\\nrefused"},
      {"at":"2026-12-31T08:30:00Z","transfer":502,"host":"main-sftp","server":"s1","protocol":"sftp","failed":false,"trace":"ok"},
      {"at":"2026-12-31T08:07:35Z","transfer":503,"host":"main-sftp","server":"s2","protocol":"sftp","failed":true,"trace":"refused"}]}
    """

    func session(_ handler: @escaping @Sendable (URLRequest) throws -> (Int, String)) -> (TokenSession, FakeNetwork) {
        let now = Date()
        let creds = Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(9999))
        let net = FakeNetwork(handler)
        return (TokenSession(baseURL: testBase, store: MemoryStore(creds), transport: net.sender), net)
    }

    @Test func theAnalysisAndTheTracesAreDecoded() throws {
        let a = try JSONDecoder().decode(FailureAnalysis.self, from: Data(Self.analysis.utf8))
        #expect(a.errors == 4 && a.historyEntries == 16 && a.errorTexts.count == 2)
        #expect(a.errorTexts[0].text == "Connection refused to host: 10.0.0.5", "an example, when there is one")
        #expect(a.errorTexts[1].text == "Timeout", "else the pattern")
        let t = try JSONDecoder().decode(DeliveryTraces.self, from: Data(Self.traces.utf8))
        #expect(t.traces.count == 3 && t.traces[0].protocolName == "sftp" && t.traces[0].transfer == 501)
        #expect(Set(t.traces.map { $0.id }).count == 3)
    }

    @Test func theRoutesCarryTheDestinationAndTheHost() throws {
        let p = APIPaths.failureAnalysis(of: "dest/ination", host: "main sftp")
        let c = try #require(URLComponents(string: "https://x" + p))
        #expect(c.percentEncodedPath == "/api/operations/v1/destinations/dest%2Fination/failure-analysis")
        #expect(c.queryItems?.first?.value == "main sftp")
        let d = try #require(URLComponents(string: "https://x" + APIPaths.deliveryTrace(of: "d", host: "h", limit: 99)))
        #expect(d.path.hasSuffix("/delivery-trace") && d.queryItems?.contains { $0.name == "limit" && $0.value == "10" } == true)
    }

    @Test func onlyAHostNameTheServerAcceptsIsUsedAsAFilter() {
        for good in ["main-sftp", "Backup host 2", "a.b_c:1@x=y+z"] { #expect(HostErrors.canFilter(on: good), "\(good)") }
        for bad in ["", "   ", "a;b", "x/y", "a'b", String(repeating: "a", count: 65)] { #expect(!HostErrors.canFilter(on: bad), "\(bad)") }
    }

    @Test func errorsAreFoundWithTheirFailedAttemptsOnly() async throws {
        let (tokens, net) = session { request in
            let path = request.url?.path ?? ""
            return path.hasSuffix("failure-analysis") ? (200, Self.analysis) : (200, Self.traces)
        }
        let result = try await tokens.hostErrors(destination: "d1", host: "main-sftp")
        guard case let .found(analysis, traces) = result.outcome else { Issue.record("\(result)"); return }
        #expect(analysis.errors == 4)
        #expect(traces.map { $0.transfer } == [501, 503], "the attempt that did not fail is left out")
        #expect(net.requests.count == 2)
    }

    @Test func aHostWithoutErrorsCostsOneRequest() async throws {
        let (tokens, net) = session { _ in (200, #"{"destination":"d1","historyEntries":9,"errors":0,"errorTexts":[]}"#) }
        let result = try await tokens.hostErrors(destination: "d1", host: "h")
        guard case let .found(analysis, traces) = result.outcome else { Issue.record("\(result)"); return }
        #expect(analysis.errors == 0 && traces.isEmpty && net.requests.count == 1)
    }

    @Test func missingTracesDoNotHideTheGroupedTexts() async throws {
        let (tokens, _) = session { request in
            (request.url?.path ?? "").hasSuffix("failure-analysis") ? (200, Self.analysis) : (500, "")
        }
        let result = try await tokens.hostErrors(destination: "d1", host: "h")
        guard case let .found(analysis, traces) = result.outcome else { Issue.record("\(result)"); return }
        #expect(analysis.errorTexts.count == 2 && traces.isEmpty)
    }

    @Test func aRefusalIsSaidAndOtherFailuresStayWithTheirDestination() async throws {
        let (denied, _) = session { _ in (403, #"{"error":{"code":"FORBIDDEN"}}"#) }
        let refused = try await denied.hostErrors(destination: "d1", host: "h")
        #expect(refused.outcome == DestinationErrors.Outcome.denied)
        let (broken, _) = session { _ in (503, "busy") }
        guard case .failed = try await broken.hostErrors(destination: "d1", host: "h").outcome else { Issue.record("expected failed"); return }
    }

    @Test func aRevokedAccessStopsEverything() async {
        let (revoked, _) = session { _ in (401, "") }
        await #expect(throws: PairingError.self) { _ = try await revoked.hostErrors(destination: "d1", host: "h") }
    }
}
