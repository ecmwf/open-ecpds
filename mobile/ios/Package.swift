// swift-tools-version:6.0
import PackageDescription

// The portable logic of the OpenECPDS mobile app: client, pairing, token session, instances and the assistant loop.
// It builds and tests on Linux (with swift-crypto standing in for CryptoKit) and in Xcode; the SwiftUI app is a thin
// layer on top of it (see project.yml).
#if os(Linux)
let cryptoPackages: [Package.Dependency] = [.package(url: "https://github.com/apple/swift-crypto.git", from: "3.0.0")]
let cryptoTargets: [Target.Dependency] = [.product(name: "Crypto", package: "swift-crypto")]
#else
let cryptoPackages: [Package.Dependency] = []
let cryptoTargets: [Target.Dependency] = []
#endif

let package = Package(
    name: "OpenECPDSKit",
    platforms: [.iOS("27.0"), .macOS("27.0")],
    products: [.library(name: "OpenECPDSKit", targets: ["OpenECPDSKit"])],
    dependencies: cryptoPackages,
    targets: [
        .target(name: "OpenECPDSKit", dependencies: cryptoTargets),
        .testTarget(
            name: "OpenECPDSKitTests",
            dependencies: ["OpenECPDSKit"] + cryptoTargets,
            resources: [.copy("mobile-test-vectors.json")]),
    ])
