import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// The address inside what a person scans or pastes: the QR code on the Monitor's pairing page
/// (`openecpds://connect?server=https%3A%2F%2Fmonitor.example.org`) or just a web address.
public enum ConnectLink {
    public static let scheme = "openecpds"

    /// The cleaned server address, or nil when the text holds none. It never carries a secret.
    public static func address(from text: String) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.count <= 300 else { return nil }
        if trimmed.lowercased().hasPrefix(scheme + ":") {
            guard let parts = URLComponents(string: trimmed), parts.host?.lowercased() == "connect",
                  let server = parts.queryItems?.first(where: { $0.name == "server" })?.value else { return nil }
            return try? InstanceRules.normalizedAddress(server)
        }
        return try? InstanceRules.normalizedAddress(trimmed)
    }
}

/// What went wrong when connecting to a server, in words for people who do not know what a certificate is.
public enum ConnectProblem {
    public static func explain(_ error: Error) -> String {
        if let known = error as? PairingError {
            switch known {
            case .server(404, _), .unreadable:
                return "This address answers, but it does not look like an OpenECPDS server that this app can use."
            case .server(429, _):
                return "Too many attempts. Wait a few minutes and try again."
            case .server(let status, _) where status == 403 || status == 503:
                return "This server does not allow phones to connect. Ask the administrator to switch it on."
            case .denied: return "The request was denied on the computer. Start again if it was a mistake."
            case .expired, .notFound: return "The code expired before it was approved. Start again."
            default: return known.localizedDescription
            }
        }
        if let url = error as? URLError {
            switch url.code {
            case .serverCertificateUntrusted, .serverCertificateHasBadDate, .serverCertificateNotYetValid,
                 .serverCertificateHasUnknownRoot, .secureConnectionFailed, .clientCertificateRejected:
                return "The security certificate of this server is not trusted by this phone. Ask the administrator how to install it."
            case .cannotFindHost, .dnsLookupFailed:
                return "This address was not found. Check the spelling, and that you are on the right network or VPN."
            case .timedOut, .cannotConnectToHost, .networkConnectionLost:
                return "The server does not answer. Check the address, and that you are on the right network or VPN."
            case .notConnectedToInternet, .dataNotAllowed:
                return "This phone is not connected to a network."
            case .cancelled:
                return "Cancelled."
            default: break
            }
        }
        return error.localizedDescription
    }
}
