import Foundation

/// How serious a transfer status looks.
public enum TransferTone: Sendable, Equatable {
    case done, running, queued, retry, problem, quiet
}

/// The statuses of a data transfer, as the server names them (not the same as a destination's status).
public enum TransferStatus {
    /// Code, name: the same table as the server's.
    public static let table: [(code: String, name: String)] = [
        ("INIT", "Arriving"), ("SCHE", "Preset"), ("FETC", "Fetching"), ("HOLD", "Stand-by"), ("WAIT", "Queued"),
        ("EXEC", "Transferring"), ("DONE", "Done"), ("RETR", "Requeued"), ("STOP", "Stopped"), ("FAIL", "Failed"),
        ("INTR", "Interrupted"),
    ]

    public static func name(_ code: String) -> String {
        table.first { $0.code == code.uppercased() }?.name ?? code
    }

    public static func tone(_ code: String) -> TransferTone {
        switch code.uppercased() {
        case "DONE": .done
        case "EXEC", "FETC": .running
        case "WAIT": .queued
        case "RETR", "INTR", "SCHE", "INIT": .retry
        case "STOP", "FAIL": .problem
        default: .quiet
        }
    }
}

/// One transfer of a destination, in the list and in its own page.
public struct TransferRow: Decodable, Sendable, Equatable, Identifiable {
    public let transferId: Int
    public let target: String?
    public let status: String
    public let size: Int64?
    public let sent: Int64?
    public let productTime: String?
    public let scheduledAt: String?
    public let startedAt: String?
    public let finishedAt: String?
    public let starts: Int?
    public let requeues: Int?
    /// Only when the account may read the failures of the destination.
    public let comment: String?
    public let userStatus: String?
    /// Only in the page of one transfer.
    public let queuedAt: String?
    public let lastFailureAt: String?
    public let host: String?
    public var id: Int { transferId }

    /// A transfer known by its number only, until its page is loaded.
    public init(transferId: Int, status: String = "") {
        self.transferId = transferId
        self.status = status
        target = nil; size = nil; sent = nil; productTime = nil; scheduledAt = nil; startedAt = nil; finishedAt = nil
        starts = nil; requeues = nil; comment = nil; userStatus = nil; queuedAt = nil; lastFailureAt = nil; host = nil
    }

    public var statusName: String { TransferStatus.name(status) }

    /// The moment that best tells when this transfer happened: the end, else the start, else the schedule.
    public var happenedAt: String? { finishedAt ?? startedAt ?? scheduledAt ?? productTime }
}

/// One page of the transfers of a destination; `nextCursor` asks for the following page.
public struct TransferPage: Decodable, Sendable, Equatable {
    public let transfers: [TransferRow]
    public let returned: Int?
    public let nextCursor: String?
    public let truncated: Bool?
    public let commentsIncluded: Bool?
}

/// One step of the history of a transfer.
public struct TransferStep: Decodable, Sendable, Equatable, Identifiable {
    public let at: String?
    public let status: String
    public let sent: Int64?
    public let error: Bool?
    public let host: String?
    public let server: String?
    public let comment: String?
    public var id: String { "\(at ?? "")|\(status)|\(sent ?? 0)|\(host ?? "")" }
    public var statusName: String { TransferStatus.name(status) }
}

/// One transfer with its history (`/destinations/{name}/transfers/{id}`).
public struct TransferDetail: Decodable, Sendable, Equatable {
    public let transfer: TransferRow
    public let history: [TransferStep]
    public let historyTruncated: Bool?
    public let commentsIncluded: Bool?
}

/// How far back a search looks. The server applies it to the product time (the date the Monitor shows) and accepts
/// at most 7 days.
public enum TransferWindow: String, CaseIterable, Sendable, Identifiable {
    case day, threeDays, week
    public var id: String { rawValue }
    public var title: String {
        switch self {
        case .day: "Last 24 hours"
        case .threeDays: "Last 3 days"
        case .week: "Last 7 days"
        }
    }
    public var seconds: TimeInterval {
        switch self {
        case .day: 86_400
        case .threeDays: 3 * 86_400
        case .week: 7 * 86_400
        }
    }
}

/// What the person asks for in the list of transfers of a destination.
public struct TransferSearch: Sendable, Equatable {
    public static let pageSize = 50
    /// The most transfers loaded in one list; the footer says so when there are more.
    public static let maxTransfers = 1000

    public var text = ""
    /// A status code, or nil for all.
    public var status: String?
    public var window: TransferWindow = .day

    public init(text: String = "", status: String? = nil, window: TransferWindow = .day) {
        self.text = text
        self.status = status
        self.window = window
    }

    /// The server accepts letters, digits and . _ / @ = + , : ~ - and the space, up to 128 characters, in a file name.
    public static func isAcceptable(_ text: String) -> Bool {
        text.count <= 128 && text.unicodeScalars.allSatisfy { scalar in
            scalar.isASCII && (CharacterSet.alphanumerics.contains(scalar) || "._/@=+,:~- ".unicodeScalars.contains(scalar))
        }
    }

    public var trimmedText: String { text.trimmingCharacters(in: .whitespaces) }
    public var isValid: Bool { Self.isAcceptable(trimmedText) }

    private static func stamp(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter.string(from: date)
    }

    /// The route for one page; the window ends at `now`.
    public func path(of destination: String, cursor: String? = nil, now: Date = Date()) -> String {
        var items = [URLQueryItem(name: "from", value: Self.stamp(now.addingTimeInterval(-window.seconds))),
                     URLQueryItem(name: "until", value: Self.stamp(now)),
                     URLQueryItem(name: "limit", value: String(Self.pageSize))]
        if !trimmedText.isEmpty { items.append(URLQueryItem(name: "target", value: trimmedText)) }
        if let status { items.append(URLQueryItem(name: "status", value: status.uppercased())) }
        if let cursor { items.append(URLQueryItem(name: "cursor", value: cursor)) }
        var parts = URLComponents()
        parts.queryItems = items
        return "/api/operations/v1/destinations/\(APIPaths.segment(destination))/transfers?" + (parts.percentEncodedQuery ?? "")
    }
}

extension APIPaths {
    public static func transfer(of destination: String, id: Int) -> String {
        "/api/operations/v1/destinations/\(segment(destination))/transfers/\(id)"
    }
}

/// Transfers grouped under a heading per day, newest first.
public enum TransferGrouping {
    public struct Day: Equatable, Sendable {
        public let start: Date
        public let rows: [TransferRow]
    }

    public static func days(_ rows: [TransferRow], calendar: Calendar = .current) -> [Day] {
        var order: [Date] = []
        var byDay: [Date: [TransferRow]] = [:]
        for row in rows {
            let date = row.happenedAt.flatMap(ISODate.parse) ?? .distantPast
            let day = calendar.startOfDay(for: date)
            if byDay[day] == nil { order.append(day) }
            byDay[day, default: []].append(row)
        }
        return order.map { Day(start: $0, rows: byDay[$0] ?? []) }
    }

    /// "Today", "Yesterday", or the date.
    public static func heading(_ day: Date, now: Date = Date(), calendar: Calendar = .current) -> String {
        if day == .distantPast || day == calendar.startOfDay(for: .distantPast) { return "Unknown time" }
        if calendar.isDate(day, inSameDayAs: now) { return "Today" }
        if let yesterday = calendar.date(byAdding: .day, value: -1, to: now), calendar.isDate(day, inSameDayAs: yesterday) {
            return "Yesterday"
        }
        return day.formatted(date: .complete, time: .omitted)
    }
}
