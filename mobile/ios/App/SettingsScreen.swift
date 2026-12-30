import OpenECPDSKit
import SwiftUI

/// The connection: which server, the assistant, whether this phone is connected, and a page of diagnostics.
struct SettingsScreen: View {
    let model: AppModel
    let assistant: AssistantModel
    let manage: () -> Void

    @State private var confirmDisconnect = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Server") {
                    if let server = model.active {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(server.name)
                            Text(server.address).font(.footnote).foregroundStyle(.secondary)
                        }
                        if let reading = model.readings[server.id], reading.isStale() { StaleHint() }
                    } else {
                        Text("No server yet.").foregroundStyle(.secondary)
                    }
                    Button("Add a server…", systemImage: "plus") { model.openConnect() }
                    if !model.book.instances.isEmpty { Button("Edit servers…", systemImage: "pencil", action: manage) }
                }
                Section {
                    NavigationLink {
                        AssistantSettingsScreen(model: model, assistant: assistant)
                    } label: {
                        LabeledContent("Assistant", value: assistant.setupProblem == nil ? assistant.statusLine : "Not set up")
                    }
                } footer: {
                    Text("Which model answers your questions, and the API key if you use your own.")
                }
                if let server = model.active {
                    Section {
                        if model.hasToken {
                            AccessStatus(state: model.serverState)
                            Button("Disconnect from this server", role: .destructive) { confirmDisconnect = true }
                        } else {
                            Label("Not connected", systemImage: "link.badge.plus").foregroundStyle(.secondary)
                            Button("Connect") { model.openConnect(address: server.address, autoStart: true) }
                        }
                    } header: {
                        Text("This phone")
                    } footer: {
                        if !model.output.isEmpty { Text(model.output) }
                    }
                    Section {
                        NavigationLink {
                            DiagnosticsScreen(model: model)
                        } label: {
                            Label("Diagnostics", systemImage: "stethoscope")
                        }
                    } footer: {
                        Text("Test the connection, renew the access, and read what the server answers.")
                    }
                }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { InstanceToolbar(model: model, manage: manage) }
            .confirmationDialog("Disconnect from “\(model.active?.name ?? "this server")”?",
                                isPresented: $confirmDisconnect, titleVisibility: .visible) {
                Button("Disconnect", role: .destructive) { model.forget() }
                Button("Cancel", role: .cancel) { }
            } message: {
                Text("This phone forgets its access and you will have to pair it again. The access itself stays valid on the server until it is revoked on the access tokens page.")
            }
        }
    }
}

/// Shown only when the server has not answered for over an hour; the details are in Diagnostics.
/// This phone holds access to the server. It is green only when the server answered the last time it was asked: the
/// access is kept on the phone, so it says nothing about the server itself.
struct AccessStatus: View {
    let state: ServerState?

    var body: some View {
        switch state {
        case .answering?:
            Label("Connected", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
        case let .notAnswering(since, _)?:
            VStack(alignment: .leading, spacing: 2) {
                Label("Paired, but the server is not answering", systemImage: "exclamationmark.triangle.fill")
                    .foregroundStyle(.orange)
                Text("Since \(since.formatted(.relative(presentation: .named))). See Diagnostics.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        case nil:
            Label("Paired", systemImage: "checkmark.seal").foregroundStyle(.secondary)
        }
    }
}

private struct StaleHint: View {
    var body: some View {
        Label("No answer from this server for over an hour. See Diagnostics.", systemImage: "exclamationmark.triangle.fill")
            .font(.footnote)
            .foregroundStyle(.orange)
    }
}
