import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Server outage") struct ServerOutageTests {
    @Test func aServerThatDoesNotAnswerIsAnOutage() {
        for code in [URLError.Code.notConnectedToInternet, .cannotConnectToHost, .timedOut, .cannotFindHost,
                     .networkConnectionLost, .secureConnectionFailed] {
            #expect(ServerOutage.isOutage(URLError(code)), Comment(rawValue: "\(code)"))
        }
        #expect(ServerOutage.isOutage(PairingError.server(503, "unavailable")))
        #expect(ServerOutage.isOutage(PairingError.server(502, "bad gateway")))
    }

    @Test func aRefusalOrACancellationIsNot() {
        #expect(!ServerOutage.isOutage(PairingError.server(400, "bad")))
        #expect(!ServerOutage.isOutage(PairingError.server(403, "forbidden")))
        #expect(!ServerOutage.isOutage(PairingError.server(404, "none")))
        #expect(!ServerOutage.isOutage(PairingError.revoked), "the server answered: the access ended")
        #expect(!ServerOutage.isOutage(PairingError.unreadable))
        #expect(!ServerOutage.isOutage(CancellationError()))
        #expect(!ServerOutage.isOutage(URLError(.cancelled)))
    }
}
