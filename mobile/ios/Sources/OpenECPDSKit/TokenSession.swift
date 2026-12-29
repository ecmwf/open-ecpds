import Foundation

/// Calls the API with the stored token. It renews the token when it is close to its end, and forgets the token
/// as soon as the server says the pairing is over (revoked, expired or ended).
public actor TokenSession {
    private let baseURL: URL
    private let store: CredentialStore
    private let transport: HTTPSender
    private var lastRenewalAttempt: Date?

    public init(baseURL: URL, store: CredentialStore, transport: @escaping HTTPSender = liveHTTPSender) {
        self.baseURL = baseURL
        self.store = store
        self.transport = transport
    }

    public var isPaired: Bool { store.load() != nil }

    /// Keeps the token received by pairing.
    public func begin(token: String, expiresAt: String?, now: Date = Date()) {
        let end = expiresAt.flatMap(ISODate.parse) ?? now.addingTimeInterval(24 * 3600)
        store.save(Credentials(token: token, issuedAt: now, expiresAt: end))
        lastRenewalAttempt = nil
    }

    public func forget() { store.delete() }

    /// A protected GET, renewing the token first when it is time.
    public func get(_ path: String, pretty: Bool = true, now: Date = Date()) async throws -> String {
        guard var credentials = store.load() else { throw PairingError.notPaired }
        if RenewalPolicy.shouldRenew(credentials, now: now),
           lastRenewalAttempt.map({ now.timeIntervalSince($0) >= RenewalPolicy.retryAfter }) ?? true {
            lastRenewalAttempt = now
            do {
                credentials = try await renew(credentials, now: now)
            } catch PairingError.revoked {
                store.delete()
                throw PairingError.revoked
            } catch {
                // Too early, or the network or server is busy: carry on with the current token.
            }
        }
        do {
            return try await ECPDSClient(baseURL: baseURL, token: credentials.token, transport: transport).getPretty(path, pretty: pretty)
        } catch PairingError.revoked {
            store.delete()
            throw PairingError.revoked
        }
    }

    /// Renews now whatever the policy says (for testing); returns a short description.
    public func renewNow(now: Date = Date()) async throws -> String {
        guard let credentials = store.load() else { throw PairingError.notPaired }
        do {
            let renewed = try await renew(credentials, now: now)
            return "Renewed. The new token ends \(renewed.expiresAt.formatted())."
        } catch PairingError.revoked {
            store.delete()
            throw PairingError.revoked
        } catch PairingError.tooEarly {
            return "Too early: the server renews a token only late in its life."
        }
    }

    private func renew(_ credentials: Credentials, now: Date) async throws -> Credentials {
        let answer = try await ECPDSClient(baseURL: baseURL, token: credentials.token, transport: transport).renew()
        let renewed = Credentials(token: answer.token, issuedAt: now,
                                  expiresAt: ISODate.parse(answer.expiresAt) ?? credentials.expiresAt)
        store.save(renewed)
        return renewed
    }
}
