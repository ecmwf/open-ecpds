import Foundation

/// What the app keeps about its pairing: the token and when it was issued and expires.
public struct Credentials: Codable, Equatable, Sendable {
    public var token: String
    public var issuedAt: Date
    public var expiresAt: Date

    public init(token: String, issuedAt: Date, expiresAt: Date) {
        self.token = token
        self.issuedAt = issuedAt
        self.expiresAt = expiresAt
    }
}

/// Where the credentials live: the Keychain on the phone, a file or memory in tests.
public protocol CredentialStore: Sendable {
    func load() -> Credentials?
    func save(_ credentials: Credentials)
    func delete()
}

public enum ISODate {
    /// The server writes instants as ISO 8601 text, with or without fractions of a second.
    public static func parse(_ text: String) -> Date? {
        let fractional = ISO8601DateFormatter()
        fractional.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let date = fractional.date(from: text) { return date }
        let plain = ISO8601DateFormatter()
        plain.formatOptions = [.withInternetDateTime]
        return plain.date(from: text)
    }
}

public enum RenewalPolicy {
    /// Renew in the last quarter of the token's life. The server only accepts a renewal late enough in the token's
    /// life (30 % by default, set by the administrator), so asking earlier gets "too early".
    public static let remainingFraction = 0.25
    /// After a refused or failed attempt, do not ask again for this long.
    public static let retryAfter: TimeInterval = 3600

    public static func shouldRenew(_ credentials: Credentials, now: Date) -> Bool {
        let remaining = credentials.expiresAt.timeIntervalSince(now)
        let lifetime = credentials.expiresAt.timeIntervalSince(credentials.issuedAt)
        return remaining > 0 && lifetime > 0 && remaining <= lifetime * remainingFraction
    }
}
