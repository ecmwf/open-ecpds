import SwiftUI
import VisionKit

/// The camera view that reads a QR code, using Apple's scanner. It needs a real iPhone: the Simulator has no camera.
struct QRScanner: UIViewControllerRepresentable {
    let onFound: (String) -> Void
    var onProblem: (String) -> Void = { _ in }

    static var isSupported: Bool { DataScannerViewController.isSupported }
    static var isAvailable: Bool { DataScannerViewController.isSupported && DataScannerViewController.isAvailable }

    func makeCoordinator() -> Coordinator { Coordinator(onFound: onFound) }

    func makeUIViewController(context: Context) -> DataScannerViewController {
        let scanner = DataScannerViewController(
            recognizedDataTypes: [.barcode(symbologies: [.qr])],
            qualityLevel: .balanced,
            recognizesMultipleItems: false,
            isHighFrameRateTrackingEnabled: false,
            isPinchToZoomEnabled: true,
            isGuidanceEnabled: true,
            isHighlightingEnabled: true)
        scanner.delegate = context.coordinator
        let report = onProblem
        // Scanning can only start once the view is on screen: wait for that (at most about a second), then start.
        Task { @MainActor in
            for _ in 0..<10 where scanner.view.window == nil {
                try? await Task.sleep(for: .milliseconds(100))
            }
            do { try scanner.startScanning() } catch {
                report("The camera could not be started: \(error.localizedDescription)")
            }
        }
        return scanner
    }

    func updateUIViewController(_ scanner: DataScannerViewController, context: Context) {}

    static func dismantleUIViewController(_ scanner: DataScannerViewController, coordinator: Coordinator) {
        scanner.stopScanning()
    }

    final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let onFound: (String) -> Void
        init(onFound: @escaping (String) -> Void) { self.onFound = onFound }

        func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem],
                         allItems: [RecognizedItem]) {
            for case let .barcode(code) in addedItems {
                if let text = code.payloadStringValue { onFound(text); return }
            }
        }
    }
}
