import Foundation

/// One host of the whole system, as `/hosts` lists it: only the hosts the user may open.
public struct HostEntry: Decodable, Sendable, Equatable, Hashable, Identifiable {
    public struct Recent: Decodable, Sendable, Equatable, Hashable {
        public let historyEntries: Int?
        public let errors: Int?
        public let lastErrorAt: String?
    }

    public let hostId: String
    public let name: String
    public let type: String?
    public let enabled: Bool
    public let address: String?
    public let network: String?
    public let transferMethod: String?
    public let cloud: String?
    public let comment: String?
    public let destinations: Int?
    public let latitude: Double?
    public let longitude: Double?
    public let place: String?
    /// Nil when the server could not count the day in time: nothing is known, which is not the same as no errors.
    public let last24Hours: Recent?

    public var id: String { hostId }

    /// The place on a map, when the server knows one and it is a real position.
    public var coordinate: (latitude: Double, longitude: Double)? {
        guard let latitude, let longitude, (-90...90).contains(latitude), (-180...180).contains(longitude),
              latitude.isFinite, longitude.isFinite else { return nil }
        return (latitude, longitude)
    }

    public var errorsLast24Hours: Int { last24Hours?.errors ?? 0 }
    public var hasErrors: Bool { errorsLast24Hours > 0 }
}

public struct HostPage: Decodable, Sendable, Equatable {
    public let items: [HostEntry]
    public let offset: Int
    public let limit: Int
    public let hasMore: Bool
    public let observedAt: String?
}

/// What the Hosts screen shows, chosen on the phone from the hosts already loaded.
public struct HostFilter: Equatable, Sendable {
    public enum State: String, CaseIterable, Sendable, Identifiable {
        case all, enabled, disabled, withErrors
        public var id: String { rawValue }
        public var title: String {
            switch self {
            case .all: "All hosts"
            case .enabled: "Enabled"
            case .disabled: "Disabled"
            case .withErrors: "With errors (24 h)"
            }
        }
    }

    public var text = ""
    public var state = State.all
    public var type: String?

    public init(text: String = "", state: State = .all, type: String? = nil) {
        self.text = text
        self.state = state
        self.type = type
    }

    public func apply(to hosts: [HostEntry]) -> [HostEntry] {
        let needle = text.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return hosts.filter { host in
            switch state {
            case .all: break
            case .enabled: if !host.enabled { return false }
            case .disabled: if host.enabled { return false }
            case .withErrors: if !host.hasErrors { return false }
            }
            if let type, host.type?.lowercased() != type.lowercased() { return false }
            guard !needle.isEmpty else { return true }
            return [host.name, host.address, host.place, host.network, host.type, host.comment]
                .contains { $0?.lowercased().contains(needle) == true }
        }
    }

    /// The types present, in a stable order, for the type menu.
    public static func types(in hosts: [HostEntry]) -> [String] {
        Array(Set(hosts.compactMap(\.type))).sorted { $0.localizedCaseInsensitiveCompare($1) == .orderedAscending }
    }
}

extension APIPaths {
    /// One page of `/hosts`. The filters are applied on the phone, so the page only needs its size and place.
    public static func hostList(limit: Int = 100, offset: Int = 0) -> String {
        "/api/operations/v1/hosts?limit=\(min(max(limit, 1), 100))&offset=\(min(max(offset, 0), 100_000))"
    }
}

extension TokenSession {
    /// Every host the user may open, page by page, up to `maxHosts`. `truncated` tells that there were more.
    public func loadHosts(maxHosts: Int = 1000) async throws -> (hosts: [HostEntry], truncated: Bool) {
        var all: [HostEntry] = []
        var known = Set<String>()
        var offset = 0
        while all.count < maxHosts {
            let page = try await load(APIPaths.hostList(limit: 100, offset: offset), as: HostPage.self)
            for host in page.items where known.insert(host.id).inserted { all.append(host) }
            if !page.hasMore || page.items.isEmpty { return (all, false) }
            offset += page.items.count
        }
        return (all, true)
    }
}

extension HostEntry {
    /// The country of the place text, for a flag. The server writes places like "DE / Europe" or
    /// "San Jose / US / North America": the country is the part of two capital letters.
    public var countryCode: String? {
        place?.split(separator: "/").map { $0.trimmingCharacters(in: .whitespaces) }
            .first { $0.count == 2 && $0.allSatisfy { $0.isASCII && $0.isUppercase } }
    }
}

/// Where to point a map so that all the given positions are in view.
public struct MapFraming: Equatable, Sendable {
    public let latitude: Double
    public let longitude: Double
    /// Camera distance in metres that shows every position.
    public let distance: Double

    /// The centre is the middle of the positions on the globe (so hosts on both sides of the date line are close
    /// together, not half a world apart); the distance covers the farthest one with some margin.
    public static func around(_ hosts: [HostEntry]) -> MapFraming? {
        let points = hosts.compactMap(\.coordinate)
        guard !points.isEmpty else { return nil }
        var x = 0.0, y = 0.0, z = 0.0
        for p in points {
            let lat = p.latitude * .pi / 180, lon = p.longitude * .pi / 180
            x += cos(lat) * cos(lon); y += cos(lat) * sin(lon); z += sin(lat)
        }
        let n = Double(points.count)
        x /= n; y /= n; z /= n
        let centreLat = atan2(z, (x * x + y * y).squareRoot()) * 180 / .pi
        let centreLon = (x == 0 && y == 0) ? points[0].longitude : atan2(y, x) * 180 / .pi
        let farthest = points.map { greatCircleMetres(centreLat, centreLon, $0.latitude, $0.longitude) }.max() ?? 0
        return MapFraming(latitude: centreLat, longitude: centreLon, distance: min(max(farthest * 3.2, 150_000), 40_000_000))
    }

    static func greatCircleMetres(_ lat1: Double, _ lon1: Double, _ lat2: Double, _ lon2: Double) -> Double {
        let a1 = lat1 * .pi / 180, a2 = lat2 * .pi / 180
        let dLat = a2 - a1, dLon = (lon2 - lon1) * .pi / 180
        let h = sin(dLat / 2) * sin(dLat / 2) + cos(a1) * cos(a2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * 6_371_000 * asin(min(1, h.squareRoot()))
    }
}
