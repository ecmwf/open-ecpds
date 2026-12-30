import OpenECPDSKit
import SwiftUI

/// "Add a server": address (typed, pasted or scanned), a check, then the code to approve on a computer.
struct ConnectView: View {
    let model: AppModel
    let request: ConnectRequest

    @Environment(\.dismiss) private var dismiss
    @State private var address = ""
    @State private var name = ""
    @State private var scanning = false
    @State private var scanNote: String?

    var body: some View {
        NavigationStack {
            Group {
                switch model.connectState {
                case .idle, .failed: form
                case .checking: working("Checking the server…")
                case let .waiting(code, page): approval(code: code, page: page)
                case let .done(server): finished(server)
                }
            }
            .navigationTitle("Add a server")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(isDone ? "Close" : "Cancel") { model.cancelConnect(); dismiss() }
                }
            }
            .sheet(isPresented: $scanning) { scanner }
        }
        .interactiveDismissDisabled(isBusy)
        .task {
            if let first = request.address { address = first }
            if request.autoStart, let first = request.address { model.startConnect(address: first, name: "") }
        }
        .onChange(of: isDone) { _, done in
            if done { Task { try? await Task.sleep(for: .seconds(1.2)); dismiss() } }
        }
    }

    private var isDone: Bool { if case .done = model.connectState { true } else { false } }
    private var isBusy: Bool {
        switch model.connectState {
        case .checking, .waiting: true
        default: false
        }
    }

    // MARK: Steps

    private var form: some View {
        Form {
            Section {
                TextField("https://monitor.example.org", text: $address)
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                    .autocorrectionDisabled()
                Button("Scan a QR code", systemImage: "qrcode.viewfinder") { startScan() }
                if let scanNote { Text(scanNote).font(.footnote).foregroundStyle(.secondary) }
            } header: {
                Text("Server address")
            } footer: {
                Text("Your administrator gives you the address. It is also shown as a QR code on the “Pair a mobile application” page of the web interface.")
            }
            Section {
                TextField(address.isEmpty ? "Optional" : InstanceRules.suggestedName(for: address), text: $name)
            } header: {
                Text("Name")
            } footer: {
                Text("How this server is called in the app. You can leave it empty.")
            }
            if case let .failed(message) = model.connectState {
                Section {
                    Label(message, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red)
                }
            }
            Section {
                Button("Continue") { model.startConnect(address: address, name: name) }
                    .frame(maxWidth: .infinity)
                    .buttonStyle(.borderedProminent)
                    .disabled(ConnectLink.address(from: address) == nil)
            }
            .listRowBackground(Color.clear)
        }
    }

    private func working(_ text: String) -> some View {
        VStack(spacing: 16) { ProgressView().controlSize(.large); Text(text).foregroundStyle(.secondary) }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func approval(code: String, page: String) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Text("Approve this phone").font(.title3.bold())
                step(1, "Open this page and sign in. You can do it on this phone, or on a computer:")
                // Only a secure web address is opened from here, in the browser of the phone.
                if let link = URL(string: page), link.scheme == "https" {
                    Link(destination: link) { Text(page).font(.footnote.monospaced()).multilineTextAlignment(.leading) }
                        .padding(.leading, 36)
                    Link(destination: link) { Label("Open it on this phone", systemImage: "safari") }
                        .buttonStyle(.borderedProminent).padding(.leading, 36)
                } else {
                    Text(page).font(.footnote.monospaced()).textSelection(.enabled).padding(.leading, 36)
                }
                HStack(spacing: 12) {
                    if let link = URL(string: page) {
                        ShareLink(item: link) { Label("Send the link", systemImage: "square.and.arrow.up") }
                    }
                    Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = page }
                }
                .buttonStyle(.bordered).padding(.leading, 36)
                step(2, "Type or paste this code on that page:")
                Text(code)
                    .font(.system(size: 44, weight: .bold, design: .monospaced))
                    .frame(maxWidth: .infinity).padding().background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
                    .accessibilityLabel("Code \(code.map(String.init).joined(separator: " "))")
                Button("Copy the code", systemImage: "doc.on.doc") { UIPasteboard.general.string = code }
                    .buttonStyle(.bordered).padding(.leading, 36)
                step(3, "Check the device name, then choose Approve. If you used this phone, come back to this app.")
                HStack { ProgressView(); Text("Waiting for approval…").foregroundStyle(.secondary) }
                Text("Never type a code that someone else sent you. It would give them access as you.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .padding()
        }
    }

    private func step(_ number: Int, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 10) {
            Text("\(number)").font(.headline).frame(width: 26, height: 26)
                .background(Color.accentColor, in: Circle()).foregroundStyle(.white)
            Text(text)
        }
    }

    private func finished(_ server: String) -> some View {
        ContentUnavailableView("Connected", systemImage: "checkmark.seal.fill",
                               description: Text("This phone can now read “\(server)”."))
            .symbolRenderingMode(.multicolor)
    }

    // MARK: Scanning

    private func startScan() {
        scanNote = nil
        if QRScanner.isAvailable {
            scanning = true
        } else if QRScanner.isSupported {
            scanNote = "The camera is not available. Allow camera access for this app in Settings, or type the address."
        } else {
            scanNote = "This device has no camera to scan with (the Simulator, for example). Type or paste the address."
        }
    }

    private var scanner: some View {
        NavigationStack {
            QRScanner(onFound: { text in
                if let found = ConnectLink.address(from: text) {
                    address = found
                    scanning = false
                } else {
                    scanNote = "That QR code is not an OpenECPDS server code."
                }
            }, onProblem: { message in
                scanNote = message
                scanning = false
            })
            .ignoresSafeArea()
            .navigationTitle("Scan the QR code")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { scanning = false } } }
        }
    }
}
