import OpenECPDSKit
import SwiftUI

/// The connection: which server, whether this phone is connected, and a few technical tools.
struct SettingsScreen: View {
    let model: AppModel
    let manage: () -> Void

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
                if let server = model.active {
                    Section {
                        if model.hasToken {
                            Label("Connected", systemImage: "checkmark.seal.fill").foregroundStyle(.green)
                            Button("Disconnect from this server", role: .destructive) { model.forget() }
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
        }
    }
}
