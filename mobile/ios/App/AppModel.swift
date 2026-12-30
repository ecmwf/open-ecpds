import OpenECPDSKit
import SwiftUI

enum ConnectState: Equatable {
    case idle, checking, waiting(code: String, page: String), failed(String), done(server: String)
}

/// Asks the app to show the "Add a server" sheet, optionally with the address filled in and the connection started.
struct ConnectRequest: Identifiable {
    let id = UUID()
    var address: String?
    var autoStart = false
}

@MainActor
@Observable
final class AppModel {
    var book = InstanceBook.load()
    /// A short notice about the last thing done to the servers (disconnected, removed…), shown in Settings.
    var output = ""
    /// The result of the last diagnostic action, shown on the Diagnostics page.
    var report: DiagnosticReport?
    /// The version of each server and when this app last got an answer from it, shown in Settings.
    private(set) var readings: [UUID: ServerReading] = [:]
    /// Whether each server answered the last time it was asked (this run of the app).
    private(set) var serverStates: [UUID: ServerState] = [:]

    var serverState: ServerState? { active.flatMap { serverStates[$0.id] } }

    /// Notes that the active server just answered (its version, when it says it).
    func noteReading(build: String?) {
        guard let id = active?.id else { return }
        readings[id] = ServerReading(build: build ?? readings[id]?.build, at: Date())
        serverStates[id] = .answering(Date())
    }

    /// A request to the active server failed: note it when the server did not answer (not for a refusal), and see
    /// whether the access is still held.
    func requestFailed(_ error: Error) {
        refreshToken()
        guard let id = active?.id, ServerOutage.isOutage(error) else { return }
        var since = Date()
        if case let .notAnswering(first, _)? = serverStates[id] { since = first }
        serverStates[id] = .notAnswering(since: since, reason: error.localizedDescription)
    }
    var connectState = ConnectState.idle
    var connectRequest: ConnectRequest?
    var busy = false
    var hasToken = false

    private var sessions: [UUID: TokenSession] = [:]

    init() {
        refreshToken()
    }

    var active: Instance? { book.active }

    // MARK: Per-instance access

    private func store(for instance: Instance) -> KeychainCredentialStore {
        KeychainCredentialStore(account: instance.id.uuidString)
    }

    /// Re-reads whether this phone holds a token for the active instance (after pairing, revocation or removal).
    func refreshToken() {
        hasToken = active.map { store(for: $0).load() != nil } ?? false
    }

    private func session(for instance: Instance) throws -> TokenSession {
        if let existing = sessions[instance.id] { return existing }
        guard let url = instance.url else { throw InstanceError.invalidAddress }
        let created = TokenSession(baseURL: url, store: store(for: instance))
        sessions[instance.id] = created
        return created
    }

    private func run(_ title: String, _ work: (Instance) async throws -> String) async {
        guard let instance = active else {
            report = DiagnosticReport(title: title, text: "No server yet. Use the menu at the top to add one.", failed: true)
            return
        }
        busy = true
        defer { busy = false; refreshToken() }
        do {
            report = DiagnosticReport(title: title, text: try await work(instance), failed: false)
            noteReading(build: nil)
        } catch {
            report = DiagnosticReport(title: title, text: "Error: \(error.localizedDescription)", failed: true)
            requestFailed(error)
        }
    }

    // MARK: Instances

    func select(_ id: UUID) {
        guard !busy, id != active?.id else { return }
        book.select(id)
        book.save()
        output = ""
        report = nil
        refreshToken()
    }

    func update(_ id: UUID, name: String, address: String) throws {
        guard let old = book.instances.first(where: { $0.id == id }) else { return }
        try book.update(id, name: name, address: address)
        if book.instances.first(where: { $0.id == id })?.address != old.address {
            // A different server must never receive the token that was meant for the old one.
            store(for: old).delete()
            HostCache.standard.remove(for: id)
            sessions[id] = nil
        }
        book.save()
        refreshToken()
    }

    func remove(_ id: UUID) {
        guard let removed = book.remove(id) else { return }
        store(for: removed).delete()
        HostCache.standard.remove(for: id)
        sessions[id] = nil
        book.save()
        output = "“\(removed.name)” was removed from this phone. Its access stays valid on the server until it is revoked there."
        refreshToken()
    }

    // MARK: Actions on the active instance

    func checkServer() async {
        await run("Connection test") { instance in
            guard let url = instance.url else { throw InstanceError.invalidAddress }
            let info = try await ECPDSClient(baseURL: url, token: nil).server()
            return "\(info.product) \(info.version)\nPairing available: \(info.pairing.available) \(info.pairing.methods)"
        }
    }

    /// The active instance and its token session, for the assistant's tools.
    func tokenContext() -> (Instance, TokenSession)? {
        guard let instance = active, let tokens = try? session(for: instance) else { return nil }
        return (instance, tokens)
    }

    func get(_ path: String, title: String) async {
        await run(title) { instance in try await session(for: instance).get(path) }
    }

    func renewNow() async {
        await run("Renew access") { instance in try await session(for: instance).renewNow() }
    }

    func forget() {
        guard let instance = active else { return }
        store(for: instance).delete()
        HostCache.standard.remove(for: instance.id)
        sessions[instance.id] = nil
        output = "Disconnected from “\(instance.name)”."
        refreshToken()
    }

    // MARK: Connecting

    func openConnect(address: String? = nil, autoStart: Bool = false) {
        connectState = .idle
        connectRequest = ConnectRequest(address: address, autoStart: autoStart)
    }

    private var connectTask: Task<Void, Never>?

    /// Checks the server, adds it to the list when it is new, and pairs this phone with it. The person only has to
    /// type the code shown here on the server's pairing page.
    func startConnect(address: String, name: String) {
        connectTask?.cancel()
        connectState = .checking
        connectTask = Task { await connect(address: address, name: name) }
    }

    func cancelConnect() {
        connectTask?.cancel()
        connectTask = nil
        connectState = .idle
    }

    private func connect(address text: String, name: String) async {
        var abandoned: (ECPDSClient, String, PairingKeys)?
        do {
            let address = try InstanceRules.normalizedAddress(text)
            guard let url = URL(string: address) else { throw InstanceError.invalidAddress }
            let client = ECPDSClient(baseURL: url, token: nil)
            let info = try await client.server()
            guard info.pairing.available else { throw PairingError.server(403, "pairing is off") }
            let instance: Instance
            if let known = book.instances.first(where: { $0.address == address }) {
                instance = known
                book.select(known.id)
            } else {
                let chosen = name.trimmingCharacters(in: .whitespaces)
                instance = try book.add(name: chosen.isEmpty ? InstanceRules.suggestedName(for: address) : chosen, address: address)
            }
            book.save()
            refreshToken()
            let keys = PairingKeys()
            let started = try await client.startPairing(deviceName: "iPhone", keys: keys)
            abandoned = (client, started.requestId, keys)
            connectState = .waiting(code: started.userCode, page: address + "/do/mobilepairing")
            let deadline = Date().addingTimeInterval(TimeInterval(started.expiresIn))
            var missed = 0
            while Date() < deadline {
                try await Task.sleep(for: .seconds(max(started.interval, 2)))
                let answer: Redeemed?
                do {
                    answer = try await client.redeem(requestId: started.requestId, keys: keys)
                    missed = 0
                } catch where ServerOutage.isOutage(error) && missed < 10 {
                    // The person may be approving in the browser of this phone, which puts this app in the
                    // background: a request that was cut then is not the end of the pairing. Ask again.
                    missed += 1
                    continue
                }
                if let redeemed = answer {
                    abandoned = nil
                    let token = try keys.open(redeemed.sealed, requestId: started.requestId)
                    try await session(for: instance).begin(token: token, expiresAt: redeemed.expiresAt)
                    refreshToken()
                    connectState = .done(server: instance.name)
                    return
                }
            }
            throw PairingError.expired
        } catch {
            if let (client, requestId, keys) = abandoned {
                // Free the code on the server; this must not depend on the cancelled task.
                Task { await client.cancelPairing(requestId: requestId, keys: keys) }
            }
            if Task.isCancelled || error is CancellationError { connectState = .idle; return }
            connectState = .failed(ConnectProblem.explain(error))
        }
    }

    /// Opens a link such as the QR code on the server's pairing page (openecpds://connect?server=…).
    func handle(url: URL) {
        if let address = ConnectLink.address(from: url.absoluteString) { openConnect(address: address) }
    }
}

/// What a diagnostic action answered, with a title and the time, for the Diagnostics page.
struct DiagnosticReport: Equatable {
    let title: String
    let text: String
    let failed: Bool
    let at = Date()
}

/// Whether a server answered the last time the app asked it.
enum ServerState: Equatable {
    case answering(Date)
    case notAnswering(since: Date, reason: String)
}

/// What the app knows of a server from its last answer.
struct ServerReading: Equatable {
    let build: String?
    let at: Date

    /// Over an hour without an answer.
    func isStale(at now: Date = Date()) -> Bool { now.timeIntervalSince(at) > 3600 }
}
