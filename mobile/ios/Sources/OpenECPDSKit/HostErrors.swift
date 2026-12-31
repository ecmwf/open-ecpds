import Foundation

/// The errors of one host in one destination, from the failure analysis (`/destinations/{name}/failure-analysis`):
/// the error texts grouped, with how many times, how much of the total and when.
public struct FailureAnalysis: Decodable, Sendable, Equatable {
    public struct ErrorText: Decodable, Sendable, Equatable, Identifiable {
        public let pattern: String?
        public let example: String?
        public let errors: Int?
        public let share: String?
        public let hosts: [String]?
        public let firstAt: String?
        public let lastAt: String?
        public var id: String { pattern ?? example ?? "" }
        /// The text to show: a real example of it, else the pattern.
        public var text: String { example ?? pattern ?? "" }
    }

    public struct Observation: Decodable, Sendable, Equatable {
        public let code: String?
        public let text: String?
    }

    public let destination: String?
    public let host: String?
    public let historyEntries: Int?
    public let errors: Int?
    public let errorTexts: [ErrorText]
    public let errorTextsCoverage: String?
    public let observations: [Observation]?
}

/// What the transfer module reported about recent attempts of a host (`/destinations/{name}/delivery-trace`).
public struct DeliveryTraces: Decodable, Sendable, Equatable {
    public struct Trace: Decodable, Sendable, Equatable, Identifiable {
        public let at: String?
        public let transfer: Int?
        public let host: String?
        public let server: String?
        public let protocolName: String?
        public let failed: Bool?
        public let trace: String?
        public var id: String { "\(at ?? "")|\(transfer ?? 0)|\(server ?? "")" }

        enum CodingKeys: String, CodingKey {
            case at, transfer, host, server, failed, trace
            case protocolName = "protocol"
        }
    }

    public let traces: [Trace]
}

/// The errors of a host in one destination, as the Errors page shows them.
public struct DestinationErrors: Sendable, Equatable {
    public enum Outcome: Sendable, Equatable {
        case found(FailureAnalysis, [DeliveryTraces.Trace])
        /// The account may not read the failures of this destination.
        case denied
        case failed(String)
    }

    public let destination: String
    public let outcome: Outcome
}

public enum HostErrors {
    /// The most destinations looked at for one host.
    public static let maxDestinations = 10
    /// The most failed attempts shown for one destination.
    public static let maxTraces = 5

    /// The server filters on a host name of letters, digits and `_ . : @ = + - ` and the space, up to 64 characters.
    public static func canFilter(on hostName: String) -> Bool {
        let name = hostName.trimmingCharacters(in: .whitespaces)
        return !name.isEmpty && name.count <= 64 && name.unicodeScalars.allSatisfy { scalar in
            CharacterSet.letters.union(.decimalDigits).contains(scalar) || "_.:@=+- ".unicodeScalars.contains(scalar)
        }
    }
}

extension APIPaths {
    private static func hostQuery(_ items: [URLQueryItem]) -> String {
        var parts = URLComponents()
        parts.queryItems = items
        return parts.percentEncodedQuery ?? ""
    }

    /// The failure analysis of a destination for one host, over the last 24 hours.
    public static func failureAnalysis(of destination: String, host: String) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/failure-analysis?"
            + hostQuery([URLQueryItem(name: "host", value: host)])
    }

    /// The recent attempts of a host in a destination (the server keeps traces of the failed ones).
    public static func deliveryTrace(of destination: String, host: String, limit: Int) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/delivery-trace?"
            + hostQuery([URLQueryItem(name: "host", value: host),
                         URLQueryItem(name: "limit", value: String(min(max(limit, 1), 10)))])
    }
}

extension TokenSession {
    /// What went wrong for one host in one destination during the last 24 hours: the grouped error texts and, when
    /// there are errors, the recent failed attempts. A destination whose failures this account may not read says so;
    /// any other failure is reported for that destination alone (a revoked access still stops everything).
    public func hostErrors(destination: String, host: String) async throws -> DestinationErrors {
        do {
            let analysis = try await load(APIPaths.failureAnalysis(of: destination, host: host), as: FailureAnalysis.self)
            guard (analysis.errors ?? 0) > 0 else {
                return DestinationErrors(destination: destination, outcome: .found(analysis, []))
            }
            // The traces are a bonus: without them the grouped texts still answer the question.
            let traces = (try? await load(APIPaths.deliveryTrace(of: destination, host: host, limit: 10),
                                           as: DeliveryTraces.self))?.traces.filter { $0.failed == true } ?? []
            return DestinationErrors(destination: destination,
                                     outcome: .found(analysis, Array(traces.prefix(HostErrors.maxTraces))))
        } catch PairingError.revoked {
            throw PairingError.revoked
        } catch let PairingError.server(status, _) where status == 403 {
            return DestinationErrors(destination: destination, outcome: .denied)
        } catch {
            return DestinationErrors(destination: destination, outcome: .failed(error.localizedDescription))
        }
    }
}
