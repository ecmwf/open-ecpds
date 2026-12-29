import Foundation

/// One OpenECPDS server (Monitor) the user can use. The app uses one at a time, chosen in the top menu.
public struct Instance: Codable, Identifiable, Equatable, Sendable {
    public var id: UUID
    public var name: String
    public var address: String

    public init(id: UUID, name: String, address: String) {
        self.id = id
        self.name = name
        self.address = address
    }

    public var url: URL? { URL(string: address) }
}

public enum InstanceError: Error, LocalizedError {
    case nameRequired, invalidAddress, duplicateAddress, tooMany

    public var errorDescription: String? {
        switch self {
        case .nameRequired: "Give the server a name (up to 40 characters)."
        case .invalidAddress: "Use an https address such as https://monitor.example.org (no path, no user name)."
        case .duplicateAddress: "This server is already in the list."
        case .tooMany: "The app keeps up to \(InstanceRules.maximum) servers. Remove one first."
        }
    }
}

public enum InstanceRules {
    public static let maximum = 10

    /// The cleaned address: https only, host and optional port, nothing else. A token must never be sent over plain
    /// http, and a path or user name in the address would be ignored or leaked.
    public static func normalizedAddress(_ text: String) throws -> String {
        var cleaned = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleaned.contains("://") { cleaned = "https://" + cleaned }
        guard let parts = URLComponents(string: cleaned), parts.scheme?.lowercased() == "https",
              let host = parts.host, !host.isEmpty, parts.user == nil, parts.password == nil,
              parts.path.isEmpty || parts.path == "/", parts.query == nil, parts.fragment == nil else {
            throw InstanceError.invalidAddress
        }
        // Some Foundation versions return an IPv6 host with its brackets, others without.
        let bare = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]")).lowercased()
        var result = "https://" + (bare.contains(":") ? "[\(bare)]" : bare)
        if let port = parts.port { result += ":\(port)" }
        return result
    }

    /// A name to propose for a new server: its host name without "www.".
    public static func suggestedName(for address: String) -> String {
        guard let host = (try? normalizedAddress(address)).flatMap({ URL(string: $0)?.host }) else { return "Server" }
        let bare = host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
        return String(bare.prefix(40))
    }

    public static func cleanedName(_ text: String) throws -> String {
        let name = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty, name.count <= 40, !name.unicodeScalars.contains(where: { $0.properties.generalCategory == .control })
        else { throw InstanceError.nameRequired }
        return name
    }
}

/// The instances and which one is active. A plain value, so it is easy to test.
public struct InstanceBook: Codable, Equatable, Sendable {
    private static let key = "instances.v1"

    public var instances: [Instance] = []
    public var activeID: UUID?

    public init(instances: [Instance] = [], activeID: UUID? = nil) {
        self.instances = instances
        self.activeID = activeID
    }

    /// The active instance; the first one if none was chosen.
    public var active: Instance? { instances.first { $0.id == activeID } ?? instances.first }

    @discardableResult
    public mutating func add(name: String, address: String) throws -> Instance {
        guard instances.count < InstanceRules.maximum else { throw InstanceError.tooMany }
        let instance = Instance(id: UUID(), name: try InstanceRules.cleanedName(name),
                                address: try uniqueAddress(address, excluding: nil))
        instances.append(instance)
        activeID = instance.id
        return instance
    }

    public mutating func update(_ id: UUID, name: String, address: String) throws {
        guard let index = instances.firstIndex(where: { $0.id == id }) else { return }
        instances[index].name = try InstanceRules.cleanedName(name)
        instances[index].address = try uniqueAddress(address, excluding: id)
    }

    /// Removes an instance and returns it. The active one becomes the first that is left.
    @discardableResult
    public mutating func remove(_ id: UUID) -> Instance? {
        guard let index = instances.firstIndex(where: { $0.id == id }) else { return nil }
        let removed = instances.remove(at: index)
        if activeID == id { activeID = instances.first?.id }
        return removed
    }

    public mutating func select(_ id: UUID) {
        if instances.contains(where: { $0.id == id }) { activeID = id }
    }

    private func uniqueAddress(_ text: String, excluding id: UUID?) throws -> String {
        let address = try InstanceRules.normalizedAddress(text)
        if instances.contains(where: { $0.id != id && $0.address == address }) { throw InstanceError.duplicateAddress }
        return address
    }

    public static func load(from defaults: UserDefaults = .standard) -> InstanceBook {
        defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(InstanceBook.self, from: $0) } ?? InstanceBook()
    }

    public func save(to defaults: UserDefaults = .standard) {
        if let data = try? JSONEncoder().encode(self) { defaults.set(data, forKey: Self.key) }
    }
}
