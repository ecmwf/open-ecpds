import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
@testable import OpenECPDSKit

/// A credential store in memory.
final class MemoryStore: CredentialStore, @unchecked Sendable {
    private let lock = NSLock()
    private var value: Credentials?
    init(_ value: Credentials? = nil) { self.value = value }
    func load() -> Credentials? { lock.withLock { value } }
    func save(_ credentials: Credentials) { lock.withLock { value = credentials } }
    func delete() { lock.withLock { value = nil } }
}

final class ScriptQueue: @unchecked Sendable {
    private let lock = NSLock()
    private var replies: [(Int, String)]
    init(_ replies: [(Int, String)]) { self.replies = replies }
    func next() -> (Int, String) { lock.withLock { replies.isEmpty ? (599, "script exhausted") : replies.removeFirst() } }
}

/// A fake network: answers each request with the handler, and remembers the requests.
final class FakeNetwork: @unchecked Sendable {
    private let lock = NSLock()
    private var seen: [URLRequest] = []
    private let handler: @Sendable (URLRequest) throws -> (Int, String)

    init(_ handler: @escaping @Sendable (URLRequest) throws -> (Int, String)) { self.handler = handler }

    /// Answers with the replies in order.
    convenience init(script: [(Int, String)]) {
        let queue = ScriptQueue(script)
        self.init { _ in queue.next() }
    }

    var requests: [URLRequest] { lock.withLock { seen } }

    var sender: HTTPSender {
        { [self] request in
            lock.withLock { seen.append(request) }
            let (status, text) = try handler(request)
            return (status, Data(text.utf8))
        }
    }

    static func body(_ request: URLRequest) -> [String: Any] {
        (try? JSONSerialization.jsonObject(with: request.httpBody ?? Data()) as? [String: Any]) ?? [:]
    }
}

let testBase = URL(string: "https://monitor.example.org")!

/// The name of the error a piece of work throws, or nil when it does not throw.
func failureName(_ work: () async throws -> Void) async -> String? {
    do { try await work(); return nil } catch { return String(describing: error) }
}
