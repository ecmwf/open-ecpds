import Foundation

/// One host of the whole system, as `/hosts` lists it: only the hosts the user may open.
public struct HostEntry: Codable, Sendable, Equatable, Hashable, Identifiable {
    public struct Recent: Codable, Sendable, Equatable, Hashable {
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
        "/api/operations/v1/hosts?limit=\(min(max(limit, 1), HostPaging.nextPage))&offset=\(min(max(offset, 0), 100_000))"
    }
}

/// How the host list is fetched. A server that is not up to date accepts pages of 100 only.
public enum HostPaging {
    /// The first page is small, so that the list appears at once.
    public static let firstPage = 100
    /// The next pages: the server allows 500, so a big site is a handful of calls.
    public static let nextPage = 500
    /// The most hosts loaded (the server lists at most 5000).
    public static let maxHosts = 5000
}

/// The hosts known after a page has arrived.
public struct HostProgress: Sendable, Equatable {
    public let hosts: [HostEntry]
    /// True for the last step.
    public let finished: Bool
    /// True when the limit was reached and the server had more.
    public let truncated: Bool
}

extension TokenSession {
    /// Every host the user may open, page by page: one value after each page, so a screen can show the first hosts at
    /// once and add the others as they arrive. The last value has `finished` set. Cancelling the consumer stops it.
    public func hostPages(maxHosts: Int = HostPaging.maxHosts) -> AsyncThrowingStream<HostProgress, Error> {
        AsyncThrowingStream { continuation in
            let work = Task {
                do {
                    var all: [HostEntry] = []
                    var known = Set<String>()
                    var offset = 0
                    var size = HostPaging.firstPage
                    var bigPages = true
                    while all.count < maxHosts {
                        try Task.checkCancellation()
                        let want = min(size, maxHosts - all.count)
                        let page: HostPage
                        do {
                            page = try await self.load(APIPaths.hostList(limit: want, offset: offset), as: HostPage.self)
                        } catch PairingError.server(let status, _) where status == 400 && want > HostPaging.firstPage {
                            // A server that does not know the bigger pages yet: carry on with pages of 100.
                            bigPages = false
                            size = HostPaging.firstPage
                            continue
                        }
                        for host in page.items where known.insert(host.id).inserted { all.append(host) }
                        // A server that says there is more but sends none cannot loop forever.
                        if !page.hasMore || page.items.isEmpty {
                            continuation.yield(HostProgress(hosts: all, finished: true, truncated: false))
                            continuation.finish()
                            return
                        }
                        continuation.yield(HostProgress(hosts: all, finished: false, truncated: false))
                        offset += page.items.count
                        size = bigPages ? HostPaging.nextPage : HostPaging.firstPage
                    }
                    continuation.yield(HostProgress(hosts: all, finished: true, truncated: true))
                    continuation.finish()
                } catch {
                    continuation.finish(throwing: error)
                }
            }
            continuation.onTermination = { _ in work.cancel() }
        }
    }

    /// Every host the user may open, up to `maxHosts`. `truncated` tells that there were more.
    public func loadHosts(maxHosts: Int = HostPaging.maxHosts) async throws -> (hosts: [HostEntry], truncated: Bool) {
        var last: HostProgress?
        for try await step in hostPages(maxHosts: maxHosts) { last = step }
        guard let last, last.finished else { throw CancellationError() }
        return (last.hosts, last.truncated)
    }
}

/// The last host list of each server, kept on the phone so that the screen has something to show at once. It is
/// only a copy: the screen always asks the server again. It lives in the system's cache folder (the system may empty
/// it) and is protected while the phone is locked.
public struct HostSnapshot: Codable, Sendable, Equatable {
    public static let currentVersion = 1
    public let version: Int
    public let hosts: [HostEntry]
    public let truncated: Bool
    public let savedAt: Date

    public init(hosts: [HostEntry], truncated: Bool, savedAt: Date = Date()) {
        self.version = Self.currentVersion
        self.hosts = hosts
        self.truncated = truncated
        self.savedAt = savedAt
    }
}

public struct HostCache: Sendable {
    private let directory: URL

    public init(directory: URL) { self.directory = directory }

    /// The cache folder of the app.
    public static var standard: HostCache {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return HostCache(directory: base.appendingPathComponent("hosts", isDirectory: true))
    }

    private func file(for server: UUID) -> URL { directory.appendingPathComponent("\(server.uuidString).json") }

    /// Nil when there is no copy, or one this version of the app cannot read.
    public func load(for server: UUID) -> HostSnapshot? {
        guard let data = try? Data(contentsOf: file(for: server)),
              let snapshot = try? JSONDecoder().decode(HostSnapshot.self, from: data),
              snapshot.version == HostSnapshot.currentVersion else { return nil }
        return snapshot
    }

    /// A copy that cannot be written is not an error: the screen just has nothing to show next time.
    public func save(_ snapshot: HostSnapshot, for server: UUID) {
        do {
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            let data = try JSONEncoder().encode(snapshot)
            #if os(iOS)
            try data.write(to: file(for: server), options: [.atomic, .completeFileProtection])
            #else
            try data.write(to: file(for: server), options: .atomic)
            #endif
        } catch {
            // Nothing to do.
        }
    }

    /// For a server that was removed or changed, and when the phone is disconnected from it.
    public func remove(for server: UUID) { try? FileManager.default.removeItem(at: file(for: server)) }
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
