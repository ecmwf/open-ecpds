#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif
import Foundation

// Base64url helpers (no padding), as used by the server contract.
extension Data {
    init?(base64URL string: String) {
        var text = string.replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while text.count % 4 != 0 { text.append("=") }
        self.init(base64Encoded: text)
    }

    var base64URL: String {
        base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }
}

public enum PairingError: Error, LocalizedError {
    case malformedSealedToken, notFound, denied, expired, notPaired, tooEarly, revoked, unreadable, server(Int, String)

    public var errorDescription: String? {
        switch self {
        case .malformedSealedToken: "The sealed token could not be opened."
        case .notFound: "The pairing request is unknown or has expired."
        case .denied: "The pairing request was denied."
        case .expired: "The code expired before it was approved."
        case .notPaired: "This phone is not paired yet."
        case .tooEarly: "Too early to renew."
        case .unreadable: "The server answered in a form this app cannot read. It may need a newer version of the app."
        case .revoked: "Access was revoked or has ended. Pair this iPhone again."
        case let .server(status, text): "Server answered \(status): \(text)"
        }
    }
}

/// Keys of one pairing attempt. They live in memory only: if the app is closed, start again.
// Immutable values only (the key is a value type); swift-crypto on Linux does not mark its key Sendable, CryptoKit does.
public struct PairingKeys: @unchecked Sendable {
    public static let info = "ecpds-pairing-v1"

    let privateKey: P256.KeyAgreement.PrivateKey
    let secret: Data

    public init() {
        privateKey = P256.KeyAgreement.PrivateKey()
        // The system random number generator is the operating system's secure source.
        secret = Data((0..<32).map { _ in UInt8.random(in: .min ... .max) })
    }

    /// For tests with the published vector (docs/mobile-test-vectors.json), which fixes both keys.
    init(privateKey: P256.KeyAgreement.PrivateKey, secret: Data) {
        self.privateKey = privateKey
        self.secret = secret
    }

    /// Uncompressed P-256 point (65 bytes), base64url.
    public var publicKey: String { privateKey.publicKey.x963Representation.base64URL }
    /// SHA-256 of the secret, base64url. The secret itself is only sent when redeeming.
    public var secretHash: String { Data(SHA256.hash(data: secret)).base64URL }
    public var secretText: String { secret.base64URL }

    /// Opens the sealed token: ECDH P-256, HKDF-SHA256 (salt = request id, info = ecpds-pairing-v1),
    /// AES-256-GCM with additional data "ecpds-pairing-v1|<requestId>". The ciphertext ends with the 16-byte tag.
    public func open(_ sealed: SealedToken, requestId: String) throws -> String {
        guard let ephemeral = Data(base64URL: sealed.ephemeralKey),
              let nonce = Data(base64URL: sealed.nonce),
              let blob = Data(base64URL: sealed.ciphertext), blob.count > 16 else {
            throw PairingError.malformedSealedToken
        }
        let peer = try P256.KeyAgreement.PublicKey(x963Representation: ephemeral)
        let shared = try privateKey.sharedSecretFromKeyAgreement(with: peer)
        let key = shared.hkdfDerivedSymmetricKey(
            using: SHA256.self,
            salt: Data(requestId.utf8),
            sharedInfo: Data(Self.info.utf8),
            outputByteCount: 32)
        let box = try AES.GCM.SealedBox(
            nonce: AES.GCM.Nonce(data: nonce),
            ciphertext: blob.dropLast(16),
            tag: blob.suffix(16))
        let plain = try AES.GCM.open(box, using: key, authenticating: Data("\(Self.info)|\(requestId)".utf8))
        guard let token = String(data: plain, encoding: .utf8) else { throw PairingError.malformedSealedToken }
        return token
    }
}
