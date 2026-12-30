import Foundation

/// The destinations that use one host (`/hosts/{id}/destinations`): only the ones the user may read.
public struct HostDestinations: Decodable, Sendable, Equatable {
    public struct Item: Decodable, Sendable, Equatable, Identifiable {
        public let destination: String
        /// `delivery` (a host the destination sends to) or `source` (the host it acquires from).
        public let role: String?
        public let priority: Int?
        public let enabled: Bool?
        public let schedulerStatus: String?
        public let userStatus: String?

        public var id: String { "\(destination)-\(role ?? "")-\(priority ?? 0)" }
    }

    public let hostId: Int
    public let destinations: [Item]
    public let truncated: Bool?
}

extension APIPaths {
    /// The destinations of a host, for hosts opened from the Hosts tab. Nil if the identifier is not a number.
    public static func hostDestinations(of hostId: String) -> String? {
        hostSetting(of: hostId).map { $0 + "/destinations" }
    }

    /// The hosts whose name or address contains a word: how a host named by a destination is found in the host list.
    public static func hosts(matching word: String, limit: Int = 100) -> String {
        var parts = URLComponents()
        parts.queryItems = [URLQueryItem(name: "search", value: String(word.prefix(64))),
                            URLQueryItem(name: "limit", value: String(min(max(limit, 1), 100)))]
        return "/api/operations/v1/hosts?" + (parts.percentEncodedQuery ?? "")
    }
}

extension TokenSession {
    /// The row of the destination list for one destination, found by its exact name. Nil if the user may not see it.
    /// The list is searched for the name and read page by page (at most three pages), because other names can contain it.
    public func destinationRow(named name: String) async throws -> DestinationRow? {
        var cursor: String?
        for _ in 0..<3 {
            let page = try await load(
                APIPaths.destinations(filter: DestinationFilter(text: name), limit: DestinationPaging.pageSize, cursor: cursor),
                as: DestinationPage.self)
            if let found = page.destinations.first(where: { $0.destination == name }) { return found }
            guard page.truncated, let next = page.nextCursor, !next.isEmpty, next != cursor else { return nil }
            cursor = next
        }
        return nil
    }

    /// The entry of the host list for one host, found by its number. Nil if the user may not open it.
    public func hostEntry(id: String, name: String) async throws -> HostEntry? {
        try await load(APIPaths.hosts(matching: name), as: HostPage.self).items.first { $0.hostId == id }
    }
}
