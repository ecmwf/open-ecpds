import Foundation

/// What the Destinations list shows. The server does the filtering and the sorting, so paging stays correct.
public struct DestinationFilter: Equatable, Sendable {
    public enum Show: String, CaseIterable, Sendable, Identifiable {
        case all, enabled, disabled, badTransfers, stuck, queued
        public var id: String { rawValue }
        public var title: String {
            switch self {
            case .all: "All destinations"
            case .enabled: "Enabled"
            case .disabled: "Disabled"
            case .badTransfers: "With bad transfers"
            case .stuck: "Stuck (waiting 1 h or more)"
            case .queued: "With queued transfers"
            }
        }
    }

    public enum Sort: String, CaseIterable, Sendable, Identifiable {
        case name, bad, queued, stuck
        public var id: String { rawValue }
        public var title: String {
            switch self {
            case .name: "Name"
            case .bad: "Most bad transfers"
            case .queued: "Most queued"
            case .stuck: "Longest waiting"
            }
        }
    }

    /// A destination is "stuck" when its oldest due queued transfer has waited this long (the server's own definition).
    public static let stuckMinutes = 60

    public var text = ""
    public var show = Show.all
    public var sort = Sort.name
    /// A scheduler status code such as EXEC or STOP; nil for any.
    public var status: String?
    /// A two-letter country code; nil for any.
    public var country: String?

    public init(text: String = "", show: Show = .all, sort: Sort = .name, status: String? = nil, country: String? = nil) {
        self.text = text
        self.show = show
        self.sort = sort
        self.status = status
        self.country = country
    }

    /// True when something other than the search text narrows or orders the list: the menu shows it.
    public var isActive: Bool { show != .all || sort != .name || status != nil || country != nil }

    /// The name part the server accepts: letters, digits, dot, underscore and hyphen, at most 64. Anything else the
    /// person typed is left out, so a space or a slash cannot make the whole request fail.
    static func searchable(_ text: String) -> String {
        String(text.unicodeScalars.filter { $0.isASCII && ($0.properties.isAlphabetic || ("0"..."9").contains(Character($0)) || "._-".unicodeScalars.contains($0)) }
            .prefix(64).map(Character.init))
    }

    func queryItems(limit: Int, cursor: String?) -> [URLQueryItem] {
        var items = [URLQueryItem(name: "limit", value: String(min(max(limit, 1), 100)))]
        let name = Self.searchable(text)
        if !name.isEmpty { items.append(URLQueryItem(name: "contains", value: name)) }
        switch show {
        case .all: break
        case .enabled: items.append(URLQueryItem(name: "active", value: "true"))
        case .disabled: items.append(URLQueryItem(name: "active", value: "false"))
        case .badTransfers: items.append(URLQueryItem(name: "badTransfers", value: "true"))
        case .stuck: items.append(URLQueryItem(name: "stuckMinutes", value: String(Self.stuckMinutes)))
        case .queued: items.append(URLQueryItem(name: "minQueued", value: "1"))
        }
        if sort != .name { items.append(URLQueryItem(name: "sort", value: sort.rawValue)) }
        if let status, status.count <= 16, !status.isEmpty, status.allSatisfy({ $0.isASCII && $0.isLetter }) {
            items.append(URLQueryItem(name: "status", value: status.uppercased()))
        }
        if let country, country.count == 2, country.allSatisfy({ $0.isASCII && $0.isLetter }) {
            items.append(URLQueryItem(name: "country", value: country.lowercased()))
        }
        if let cursor { items.append(URLQueryItem(name: "cursor", value: cursor)) }
        return items
    }
}

extension APIPaths {
    /// A page of the destination list for a filter. Every value is encoded, so it can never change the path.
    public static func destinations(filter: DestinationFilter, limit: Int = 25, cursor: String? = nil) -> String {
        var parts = URLComponents()
        parts.queryItems = filter.queryItems(limit: limit, cursor: cursor)
        return "/api/operations/v1/destinations?" + (parts.percentEncodedQuery ?? "")
    }
}
