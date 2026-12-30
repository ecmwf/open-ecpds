import Foundation

/// Counts over the destinations the token owner may read (`/overview`).
public struct Overview: Decodable, Sendable, Equatable {
    public struct StatusCount: Decodable, Sendable, Equatable, Identifiable {
        public let status: String
        public let destinations: Int
        public var id: String { status }
    }

    public let destinations: Int
    public let enabled: Int
    public let disabled: Int
    public let withBadTransfers: Int
    public let withQueuedTransfers: Int
    public let stuck: Int
    public let stuckMeans: String?
    public let queuedTransfers: Int
    public let runningTransfers: Int
    /// Transfers on stand-by; nil from a server that does not count them yet.
    public let standbyTransfers: Int?
    public let bySchedulerStatus: [StatusCount]
    public let observedAt: String?
    public let build: String?
}

/// One line of the destination list (`/destinations`).
public struct DestinationRow: Decodable, Sendable, Hashable, Identifiable {
    public let destination: String
    public let active: Bool
    public let schedulerStatus: String
    /// Who set the status by hand (shown after the name, as in the Monitor), if anyone.
    public let userStatus: String?
    public let country: String?
    public let queued: Int
    public let transferring: Int
    public let oldestDueQueuedSeconds: Int?
    public let badTransferCount: Int
    public let failuresReadable: Bool
    public var id: String { destination }

    public var hasBadTransfers: Bool { badTransferCount > 0 }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: Keys.self)
        destination = try c.decode(String.self, forKey: .destination)
        active = try c.decodeIfPresent(Bool.self, forKey: .active) ?? false
        schedulerStatus = try c.decodeIfPresent(String.self, forKey: .schedulerStatus) ?? "?"
        userStatus = try c.decodeIfPresent(String.self, forKey: .userStatus)
        country = try c.decodeIfPresent(String.self, forKey: .country)
        queued = try c.decodeIfPresent(Int.self, forKey: .queued) ?? 0
        transferring = try c.decodeIfPresent(Int.self, forKey: .transferring) ?? 0
        // The server uses -1 for "nothing is waiting".
        let waiting = try c.decodeIfPresent(Int.self, forKey: .oldestDueQueuedSeconds)
        oldestDueQueuedSeconds = (waiting ?? -1) >= 0 ? waiting : nil
        badTransferCount = try c.decodeIfPresent(Int.self, forKey: .badTransferCount) ?? 0
        failuresReadable = try c.decodeIfPresent(Bool.self, forKey: .failuresReadable) ?? false
    }

    private enum Keys: String, CodingKey {
        case destination, active, schedulerStatus, userStatus, country, queued, transferring
        case oldestDueQueuedSeconds, badTransferCount, failuresReadable
    }
}

/// One page of destinations; `nextCursor` asks for the following page.
public struct DestinationPage: Decodable, Sendable, Equatable {
    public let destinations: [DestinationRow]
    public let returned: Int
    public let total: Int
    public let nextCursor: String?
    public let truncated: Bool
    public let observedAt: String?
}

/// Queue of one destination (`/destinations/{name}/queue`).
public struct DestinationQueue: Decodable, Sendable, Equatable {
    public struct Done: Decodable, Sendable, Equatable {
        public let transfers: Int?
        public let bytes: Int64?
        public let latestFinishedAt: String?
    }

    /// Transfers that are not final, per status (StandBy, Queued, Transferring...), as the Monitor names them.
    public struct Status: Decodable, Sendable, Equatable, Identifiable {
        public let status: String
        public let label: String?
        public let transfers: Int
        public let bytes: Int64?
        public var id: String { status }
        public var name: String { label ?? status }

        public init(status: String, label: String?, transfers: Int, bytes: Int64?) {
            self.status = status; self.label = label; self.transfers = transfers; self.bytes = bytes
        }
    }

    public let destination: String
    public let queued: Int
    public let oldestDueQueuedSeconds: Int?
    public let statuses: [Status]
    public let doneLast24Hours: Done?

    /// The statuses the "Transfers now" card does not show already (queued and running): StandBy and the others.
    public var otherStatuses: [Status] { statuses.filter { $0.status != "WAIT" && $0.status != "EXEC" } }

    /// Transfers in StandBy (HOLD): 0 when there are none.
    public var standby: Status { statuses.first { $0.status == "HOLD" } ?? Status(status: "HOLD", label: "StandBy", transfers: 0, bytes: nil) }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: Keys.self)
        destination = try c.decode(String.self, forKey: .destination)
        queued = try c.decodeIfPresent(Int.self, forKey: .queued) ?? 0
        oldestDueQueuedSeconds = try c.decodeIfPresent(Int.self, forKey: .oldestDueQueuedSeconds)
        statuses = try c.decodeIfPresent([Status].self, forKey: .statuses) ?? []
        doneLast24Hours = try c.decodeIfPresent(Done.self, forKey: .doneLast24Hours)
        note = try c.decodeIfPresent(String.self, forKey: .note)
        observedAt = try c.decodeIfPresent(String.self, forKey: .observedAt)
    }

    private enum Keys: String, CodingKey {
        case destination, queued, oldestDueQueuedSeconds, statuses, doneLast24Hours, note, observedAt
    }

    public let note: String?
    public let observedAt: String?
}

/// What the app should say to the model (`/assistant-config`); the server decides, so all apps agree.
public struct AssistantConfig: Decodable, Sendable, Equatable {
    public struct Argument: Decodable, Sendable, Equatable, Identifiable {
        public let name: String
        public let description: String?
        public var id: String { name }
    }

    public struct Suggestion: Decodable, Sendable, Equatable, Identifiable {
        public let id: String
        public let title: String
        public let description: String?
        public let arguments: [Argument]
        public let template: String
        public let tools: [String]

        /// The question to ask: the template with every `{name}` replaced. Values may only hold letters, digits and
        /// `. _ - /` (as the server states), so a typed value can never carry instructions. nil when one is missing
        /// or not allowed.
        public func question(_ values: [String: String]) -> String? {
            var text = template
            for argument in arguments {
                guard let raw = values[argument.name]?.trimmingCharacters(in: .whitespaces), AssistantConfig.isPlain(raw)
                else { return nil }
                text = text.replacingOccurrences(of: "{\(argument.name)}", with: raw)
            }
            return text
        }
    }

    public struct Limits: Decodable, Sendable, Equatable {
        public let toolCallsPerReply: Int?
        public let resultBytes: Int?
    }

    public let version: String
    public let systemPrompt: String
    public let suggestions: [Suggestion]
    public let limits: Limits?

    static func isPlain(_ text: String) -> Bool {
        !text.isEmpty && text.count <= 200
            && text.unicodeScalars.allSatisfy { $0.isASCII && ($0.properties.isAlphabetic || ("0"..."9").contains(Character($0)) || "._-/".unicodeScalars.contains($0)) }
    }

    /// The suggestions this app can answer: every tool they name must be one the app offers.
    public func suggestions(usingOnly tools: Set<String>) -> [Suggestion] {
        suggestions.filter { Set($0.tools).isSubset(of: tools) }
    }
}

/// Paths of the read-only screens.
public enum APIPaths {
    public static let overview = "/api/operations/v1/overview"
    public static let capabilities = "/api/operations/v1/capabilities"
    public static let assistantConfig = "/api/operations/v1/assistant-config"

    /// A page of the destination list. Text is encoded, so a name can never change the path.
    public static func destinations(contains: String? = nil, badTransfers: Bool = false, limit: Int = 25,
                                    cursor: String? = nil) -> String {
        var items = [URLQueryItem(name: "limit", value: String(min(max(limit, 1), 100)))]
        if let contains, !contains.trimmingCharacters(in: .whitespaces).isEmpty {
            items.append(URLQueryItem(name: "contains", value: contains.trimmingCharacters(in: .whitespaces)))
        }
        if badTransfers { items.append(URLQueryItem(name: "badTransfers", value: "true")) }
        if let cursor { items.append(URLQueryItem(name: "cursor", value: cursor)) }
        var parts = URLComponents()
        parts.queryItems = items
        return "/api/operations/v1/destinations?" + (parts.percentEncodedQuery ?? "")
    }

    public static func queue(of destination: String) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/queue"
    }

    public static func hosts(of destination: String) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/hosts"
    }

    public static func segment(_ text: String) -> String {
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove(charactersIn: "/?#%")
        return text.addingPercentEncoding(withAllowedCharacters: allowed) ?? ""
    }
}

extension TokenSession {
    /// A protected GET decoded into a model.
    public func load<T: Decodable & Sendable>(_ path: String, as type: T.Type = T.self) async throws -> T {
        let text = try await get(path, pretty: false)
        do { return try JSONDecoder().decode(T.self, from: Data(text.utf8)) } catch { throw PairingError.unreadable }
    }
}

/// The hosts of one destination (`/destinations/{name}/hosts`).
public struct HostList: Decodable, Sendable, Equatable {
    public struct Host: Decodable, Sendable, Equatable, Identifiable {
        public struct Check: Decodable, Sendable, Equatable {
            public let lastCheckAt: String?
            public let reachable: Bool?
        }

        public struct Recent: Decodable, Sendable, Equatable {
            public let historyEntries: Int?
            public let errors: Int?
        }

        public let hostId: Int
        public let priority: Int?
        public let name: String?
        public let type: String?
        public let enabled: Bool
        public let connectionCheck: Check?
        public let last24Hours: Recent?
        public let lastError: String?
        public var id: Int { hostId }
    }

    public let destination: String
    public let hosts: [Host]
    public let observedAt: String?
}

/// Country codes of destinations, as flags.
public enum CountryFlag {
    /// The flag emoji of an ISO 3166 two-letter code, or nil when the code is not a country (for example "ex").
    public static func emoji(for code: String?) -> String? {
        guard let code, code.count == 2, code.allSatisfy({ $0.isASCII && $0.isLetter }) else { return nil }
        let upper = code.uppercased()
        guard Locale.Region.isoRegions.contains(Locale.Region(upper)) else { return nil }
        return String(String.UnicodeScalarView(upper.unicodeScalars.compactMap { Unicode.Scalar(0x1F1E6 + $0.value - 65) }))
    }
}
