import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Sends a request and returns the status code and the body.
public typealias HTTPSender = @Sendable (URLRequest) async throws -> (Int, Data)

/// The real network: the default URL session.
public let liveHTTPSender: HTTPSender = { request in
    let (data, response) = try await URLSession.shared.data(for: request)
    return ((response as? HTTPURLResponse)?.statusCode ?? 0, data)
}

public struct ServerInfo: Decodable {
    public struct Pairing: Decodable {
        public let available: Bool
        public let methods: [String]
    }
    public let product: String
    public let version: String
    public let pairing: Pairing
}

public struct PairingStart: Decodable {
    public let requestId: String
    public let userCode: String
    public let expiresIn: Int
    public let interval: Int
}

public struct SealedToken: Decodable {
    public let ephemeralKey: String
    public let nonce: String
    public let ciphertext: String
}

public struct Redeemed: Decodable {
    public let sealed: SealedToken
    public let name: String?
    public let expiresAt: String?
}

public struct Renewed: Decodable {
    public let token: String
    public let expiresAt: String
}

/// A small client for the OpenECPDS operational REST API. The Monitor's certificate must be trusted by the
/// phone (private test CA installed and enabled), so the default URL session is enough.
public struct ECPDSClient: Sendable {
    public let baseURL: URL
    public var token: String?
    private let transport: HTTPSender

    /// `transport` is the only place that touches the network; tests replace it.
    public init(baseURL: URL, token: String?, transport: @escaping HTTPSender = liveHTTPSender) {
        self.baseURL = baseURL
        self.token = token
        self.transport = transport
    }

    private func request(_ method: String, _ path: String, body: [String: String]? = nil) throws -> URLRequest {
        guard let url = URL(string: path, relativeTo: baseURL) else { throw URLError(.badURL) }
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        return request
    }

    private func send(_ request: URLRequest) async throws -> (Int, Data) {
        try await transport(request)
    }

    private func fail(_ status: Int, _ data: Data) -> PairingError {
        .server(status, String(decoding: data.prefix(400), as: UTF8.self))
    }

    public func server() async throws -> ServerInfo {
        let (status, data) = try await send(request("GET", "/api/operations/v1/server"))
        guard status == 200 else { throw fail(status, data) }
        return try JSONDecoder().decode(ServerInfo.self, from: data)
    }

    /// Any protected GET route; returns the answer as JSON text, indented for display or compact for a language model
    /// (indentation costs tokens).
    public func getPretty(_ path: String, pretty: Bool = true) async throws -> String {
        let (status, data) = try await send(request("GET", path))
        if status == 401 { throw PairingError.revoked }
        guard status == 200 else { throw fail(status, data) }
        let object = try JSONSerialization.jsonObject(with: data)
        let options: JSONSerialization.WritingOptions = pretty ? [.prettyPrinted, .sortedKeys] : [.sortedKeys]
        let text = try JSONSerialization.data(withJSONObject: object, options: options)
        return String(decoding: text, as: UTF8.self)
    }

    /// Asks for a new token in place of the current one. 400 = too early, 401/403 = the pairing is over.
    public func renew() async throws -> Renewed {
        let (status, data) = try await send(request("POST", "/api/operations/v1/token/renew"))
        switch status {
        case 200: return try JSONDecoder().decode(Renewed.self, from: data)
        case 400: throw PairingError.tooEarly
        case 401, 403: throw PairingError.revoked
        default: throw fail(status, data)
        }
    }

    public func startPairing(deviceName: String, keys: PairingKeys) async throws -> PairingStart {
        let body = ["deviceName": deviceName, "platform": "ios", "appVersion": "1.0.0",
                    "secretHash": keys.secretHash, "publicKey": keys.publicKey]
        let (status, data) = try await send(request("POST", "/api/operations/v1/pairing/requests", body: body))
        guard status == 201 else { throw fail(status, data) }
        return try JSONDecoder().decode(PairingStart.self, from: data)
    }

    /// Gives up a pairing request that nobody approved, so its code stops working. Failures do not matter: the code
    /// expires on its own.
    public func cancelPairing(requestId: String, keys: PairingKeys) async {
        let path = "/api/operations/v1/pairing/requests/\(requestId)/cancel"
        _ = try? await send(request("POST", path, body: ["secret": keys.secretText]))
    }

    /// nil while the request still waits for approval.
    public func redeem(requestId: String, keys: PairingKeys) async throws -> Redeemed? {
        let path = "/api/operations/v1/pairing/requests/\(requestId)/redeem"
        let (status, data) = try await send(request("POST", path, body: ["secret": keys.secretText]))
        switch status {
        case 200: return try JSONDecoder().decode(Redeemed.self, from: data)
        case 202: return nil
        case 410: throw PairingError.denied
        case 404: throw PairingError.notFound
        default: throw fail(status, data)
        }
    }
}
