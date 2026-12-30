import Foundation

/// The settings of a destination, as `/destinations/{destination}/properties` gives them (read only; hidden option
/// values come as `********`).
public struct DestinationSetup: Decodable, Sendable, Equatable {
    public struct Settings: Decodable, Sendable, Equatable {
        public let onHostFailure: Int?
        public let ifTargetExists: Int?
        public let maxConnections: Int?
        public let retryCount: Int?
        public let retryFrequency: Int?
        public let maxStart: Int?
        public let startFrequency: Int?
        public let keepInSpool: Int?
        public let resetFrequency: Int?
        public let maxRequeue: Int?
        public let maxPending: Int?
        public let transferRate: Int?
        public let maxInactivity: Int?
        public let maxFileSize: Int?
        public let stopIfDirty: Bool?
        public let forceProxy: Bool?
        public let monitored: Bool?
        public let backup: Bool?
        public let groupByDate: Bool?
        public let acquisition: Bool?
        public let dateFormat: String?
        public let filter: String?
        public let transferGroup: String?
    }

    public struct Notifications: Decodable, Sendable, Equatable {
        public let onUpdate: Bool?
        public let onStart: Bool?
        public let onEnd: Bool?
        public let onError: Bool?
    }

    public let destination: String
    public let dataUser: String?
    public let country: String?
    public let enabled: Bool?
    public let comment: String?
    public let settings: Settings?
    public let notifications: Notifications?
    public let lastUpdate: String?
    public let options: [String: String]?
    public let script: String?
}

/// The delivery hosts of a destination (in priority order) and its acquisition source host, with their settings, as
/// `/destinations/{destination}/host-properties` gives them. A host the user may not open has no settings.
public struct DestinationHostSetups: Decodable, Sendable, Equatable {
    public struct Host: Decodable, Sendable, Equatable, Identifiable {
        public struct Check: Decodable, Sendable, Equatable {
            public let enabled: Bool?
            public let frequency: Int?
            public let fileName: String?
        }

        public struct Notifications: Decodable, Sendable, Equatable {
            public let onceOnly: Bool?
            public let onError: Bool?
            public let onSuccess: Bool?
        }

        public let role: String?
        public let priority: Int?
        public let hostId: Int
        public let name: String
        public let type: String?
        public let enabled: Bool?
        public let propertiesReadable: Bool?
        public let address: String?
        public let login: String?
        public let directory: String?
        public let maxConnections: Int?
        public let retryCount: Int?
        public let retryFrequency: Int?
        public let connectionCheck: Check?
        public let notifications: Notifications?
        public let acquisitionFrequencySeconds: Int?
        public let filter: String?
        public let transferGroup: String?
        public let network: String?
        public let comment: String?
        public let options: [String: String]?
        public let script: String?

        /// The same host can be both a delivery and a source host.
        public var id: String { "\(role ?? "")-\(hostId)-\(priority ?? 0)" }
        public var readable: Bool { propertiesReadable ?? false }
    }

    public let hosts: [Host]
}

extension APIPaths {
    public static func setup(of destination: String) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/properties"
    }

    /// One host by its number, for hosts opened from the Hosts tab. Nil if the identifier is not a number.
    public static func hostSetting(of hostId: String) -> String? {
        guard !hostId.isEmpty, hostId.count <= 15, hostId.allSatisfy(\.isASCII), hostId.allSatisfy(\.isNumber),
              hostId.first != "0" else { return nil }
        return "/api/operations/v1/hosts/\(hostId)"
    }

    public static func hostSetups(of destination: String) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/host-properties"
    }
}

/// What one option means, as the Monitor's editors explain it (`/option-help/{option}`).
public struct OptionHelp: Decodable, Sendable, Equatable {
    public let option: String
    public let help: String?
    public let group: String?
    public let groupNote: String?
}

extension APIPaths {
    /// The route that explains one option. Nil if the name could not be an option name, so nothing odd is sent.
    public static func optionHelp(of name: String) -> String? {
        guard name.range(of: "^[A-Za-z][A-Za-z0-9._-]{0,99}$", options: .regularExpression) != nil else { return nil }
        return "/api/operations/v1/option-help/\(name)"
    }
}

/// One option of a destination or a host.
public struct SetupOption: Sendable, Equatable, Identifiable {
    public let name: String
    public let value: String
    public var id: String { name }
}

/// Words and units for the codes of the settings, as the Parameters page of the Monitor shows them.
public enum SetupLabels {
    public static func onHostFailure(_ code: Int?) -> String? {
        switch code { case 0?: "Next and stay"; case 1?: "Next and retry"; case let value?: "Code \(value)"; case nil: nil }
    }

    public static func ifTargetExists(_ code: Int?) -> String? {
        switch code { case 0?: "Overwrite"; case 1?: "Resume"; case let value?: "Code \(value)"; case nil: nil }
    }

    public static func deleteFromSpool(_ code: Int?) -> String? {
        switch code { case 0?: "On expiration"; case 1?: "On success"; case let value?: "Code \(value)"; case nil: nil }
    }

    /// A duration the Monitor stores in milliseconds: "45 s", "5 min", "2 h", "1 d". Negative means it is off.
    public static func milliseconds(_ value: Int?) -> String? {
        guard let value else { return nil }
        if value < 0 { return "Off" }
        if value == 0 { return "0" }
        return seconds(Double(value) / 1000)
    }

    /// A duration in seconds, as written in the settings of a host.
    public static func seconds(_ value: Int?) -> String? {
        guard let value else { return nil }
        return value < 0 ? "Off" : seconds(Double(value))
    }

    private static func seconds(_ value: Double) -> String {
        func plain(_ number: Double) -> String { number == number.rounded() ? "\(Int(number))" : String(format: "%.1f", number) }
        switch value {
        case ..<1: return "\(Int((value * 1000).rounded())) ms"
        case ..<60: return "\(plain(value)) s"
        case ..<3600: return "\(plain(value / 60)) min"
        case ..<86400: return "\(plain(value / 3600)) h"
        default: return "\(plain(value / 86400)) d"
        }
    }

    /// A count where -1 (or less) means "no limit" or "off".
    public static func limit(_ value: Int?) -> String? {
        guard let value else { return nil }
        return value < 0 ? "Off" : "\(value)"
    }

    public static func yesNo(_ value: Bool?) -> String? { value.map { $0 ? "Yes" : "No" } }

    /// The options sorted by name, as the Properties box shows them.
    public static func sortedOptions(_ options: [String: String]?) -> [SetupOption] {
        (options ?? [:]).sorted { $0.key.localizedStandardCompare($1.key) == .orderedAscending }
            .map { SetupOption(name: $0.key, value: $0.value) }
    }
}
