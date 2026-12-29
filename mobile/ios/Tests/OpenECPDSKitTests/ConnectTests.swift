import Foundation
import Testing
@testable import OpenECPDSKit

@Suite struct ConnectTests {
    @Test func linksAndAddresses() {
        #expect(ConnectLink.address(from: "openecpds://connect?server=https%3A%2F%2F192.168.0.253%3A8443") == "https://192.168.0.253:8443")
        #expect(ConnectLink.address(from: "OPENECPDS://connect?server=https://Monitor.Example.org/") == "https://monitor.example.org")
        #expect(ConnectLink.address(from: " monitor.example.org ") == "https://monitor.example.org")
        #expect(ConnectLink.address(from: "https://monitor.example.org:8443") == "https://monitor.example.org:8443")
    }

    @Test func badLinksAreRefused() {
        for bad in ["", "   ", "openecpds://connect", "openecpds://connect?server=http://x.example.org",
                    "openecpds://other?server=https://x.example.org", "openecpds://connect?server=https://u:p@x.example.org",
                    "http://x.example.org", "https://x.example.org/path", String(repeating: "a", count: 400)] {
            #expect(ConnectLink.address(from: bad) == nil, "\(bad.prefix(40))")
        }
    }

    @Test func suggestedNames() {
        #expect(InstanceRules.suggestedName(for: "https://www.ecpds.example.org:8443") == "ecpds.example.org")
        #expect(InstanceRules.suggestedName(for: "https://192.168.0.253:8443") == "192.168.0.253")
        #expect(InstanceRules.suggestedName(for: "nonsense://") == "Server")
    }

    @Test func problemsAreExplainedInPlainWords() {
        #expect(ConnectProblem.explain(URLError(.serverCertificateUntrusted)).contains("certificate"))
        #expect(ConnectProblem.explain(URLError(.cannotFindHost)).contains("not found"))
        #expect(ConnectProblem.explain(URLError(.timedOut)).contains("does not answer"))
        #expect(ConnectProblem.explain(URLError(.notConnectedToInternet)).contains("network"))
        #expect(ConnectProblem.explain(PairingError.server(403, "")).contains("administrator"))
        #expect(ConnectProblem.explain(PairingError.server(429, "")).contains("Too many"))
        #expect(ConnectProblem.explain(PairingError.unreadable).contains("OpenECPDS server"))
        #expect(ConnectProblem.explain(PairingError.expired).contains("expired"))
    }

    @Test func cancelSendsTheSecretAndIgnoresFailures() async {
        let net = FakeNetwork(script: [(500, "boom")])
        let keys = PairingKeys()
        await ECPDSClient(baseURL: testBase, token: nil, transport: net.sender).cancelPairing(requestId: "R", keys: keys)
        #expect(net.requests[0].url?.path == "/api/operations/v1/pairing/requests/R/cancel")
        #expect(FakeNetwork.body(net.requests[0])["secret"] as? String == keys.secretText)
    }
}
