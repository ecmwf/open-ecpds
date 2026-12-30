import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Tells a server that does not answer from one that answered with a refusal.
public enum ServerOutage {
    /// True when the request did not get a proper answer: no network or no connection, a timeout, a certificate or
    /// address problem, or a server error. False for a refusal (access ended, bad request, not found) and for a
    /// request that was cancelled, because then the server did answer, or nobody asked.
    public static func isOutage(_ error: Error) -> Bool {
        if error is CancellationError { return false }
        if let url = error as? URLError { return url.code != .cancelled }
        if case let PairingError.server(status, _) = error { return status >= 500 }
        return false
    }
}
