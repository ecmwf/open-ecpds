import OpenECPDSKit
import SwiftUI

/// The connection: which server, whether this phone is connected, and a few technical tools.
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
                        LabeledContent(server.name) { Text(server.address).font(.footnote) }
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
                            Label("Connected", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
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
                        Button("Test the connection") { Task { await model.checkServer() } }
                        if model.hasToken {
                            Button("Renew access now") { Task { await model.renewNow() } }
                            Button("Show capabilities (JSON)") { Task { await model.get(APIPaths.capabilities) } }
                            Button("Show overview (JSON)") { Task { await model.get(APIPaths.overview) } }
                        }
                    } header: {
                        Text("Technical")
                    } footer: {
                        if model.busy { ProgressView() }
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
