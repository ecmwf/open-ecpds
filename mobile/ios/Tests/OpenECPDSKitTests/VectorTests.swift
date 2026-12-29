import Foundation
import Testing
#if canImport(CryptoKit)
import CryptoKit
#else
import Crypto
#endif
@testable import OpenECPDSKit

/// The fixed test vector published by the server (docs/mobile-test-vectors.json; refresh this copy when it changes).
@Suite struct VectorTests {
    let vector: [String: Any]

    init() throws {
        let url = try #require(Bundle.module.url(forResource: "mobile-test-vectors", withExtension: "json"))
        let root = try #require(try JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
        vector = try #require(root["pairing"] as? [String: Any])
    }

    private func hex(_ text: String) -> Data {
        var data = Data()
        var index = text.startIndex
        while index < text.endIndex {
            let next = text.index(index, offsetBy: 2)
            data.append(UInt8(text[index..<next], radix: 16)!)
            index = next
        }
        return data
    }

    private func makeKeys() throws -> PairingKeys {
        let app = vector["application"] as! [String: Any]
        let secret = try #require(Data(base64URL: app["deviceSecret"] as! String))
        let priv = try P256.KeyAgreement.PrivateKey(rawRepresentation: hex(app["privateKeyHex"] as! String))
        return PairingKeys(privateKey: priv, secret: secret)
    }

    private var sealed: SealedToken {
        let s = vector["sealed"] as! [String: Any]
        return SealedToken(ephemeralKey: s["ephemeralKey"] as! String, nonce: s["nonce"] as! String,
                           ciphertext: s["ciphertext"] as! String)
    }

    private var requestId: String { vector["requestId"] as! String }

    @Test func publicKeyAndSecretHashMatch() throws {
        let app = vector["application"] as! [String: Any]
        let keys = try makeKeys()
        #expect(keys.publicKey == app["publicKey"] as? String)
        #expect(keys.secretHash == app["secretHash"] as? String)
    }

    @Test func intermediateValuesMatch() throws {
        let intermediate = vector["intermediate"] as! [String: Any]
        let app = vector["application"] as! [String: Any]
        let priv = try P256.KeyAgreement.PrivateKey(rawRepresentation: hex(app["privateKeyHex"] as! String))
        let peer = try P256.KeyAgreement.PublicKey(x963Representation: try #require(Data(base64URL: sealed.ephemeralKey)))
        let shared = try priv.sharedSecretFromKeyAgreement(with: peer)
        #expect(shared.withUnsafeBytes { Data($0) } == hex(intermediate["sharedSecretHex"] as! String))
        let derived = shared.hkdfDerivedSymmetricKey(using: SHA256.self, salt: Data(requestId.utf8),
                                                     sharedInfo: Data("ecpds-pairing-v1".utf8), outputByteCount: 32)
        #expect(derived.withUnsafeBytes { Data($0) } == hex(intermediate["derivedKeyHex"] as! String))
    }

    @Test func sealedTokenOpens() throws {
        #expect(try makeKeys().open(sealed, requestId: requestId) == vector["token"] as? String)
    }

    @Test func wrongRequestIdFails() throws {
        let keys = try makeKeys()
        #expect(throws: (any Error).self) { try keys.open(sealed, requestId: "VECTORREQUESTID0123457") }
    }

    @Test func tamperedCiphertextFails() throws {
        let keys = try makeKeys()
        let s = sealed
        let bad = SealedToken(ephemeralKey: s.ephemeralKey, nonce: s.nonce, ciphertext: String(s.ciphertext.dropLast(2)) + "AA")
        #expect(throws: (any Error).self) { try keys.open(bad, requestId: requestId) }
    }

    @Test func malformedInputFails() throws {
        let keys = try makeKeys()
        let bad = SealedToken(ephemeralKey: "!!", nonce: "!!", ciphertext: "!!")
        #expect(throws: PairingError.self) { try keys.open(bad, requestId: requestId) }
    }

    @Test func freshKeysAreDifferentAndWellFormed() {
        let a = PairingKeys(), b = PairingKeys()
        #expect(a.publicKey != b.publicKey)
        #expect(a.secretText != b.secretText)
        #expect(Data(base64URL: a.publicKey)?.count == 65)
        #expect(Data(base64URL: a.secretHash)?.count == 32)
    }
}
