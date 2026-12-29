import OpenECPDSKit
import SwiftUI

/// The list of servers: switch, rename, change the address, remove. Adding goes through the connect flow.
struct ManageInstancesView: View {
    let model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var editing: Instance?

    var body: some View {
        NavigationStack {
            List {
                ForEach(model.book.instances) { server in
                    Button { editing = server } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(server.name).foregroundStyle(.primary)
                                Text(server.address).font(.footnote).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if server.id == model.active?.id { Image(systemName: "checkmark").foregroundStyle(.tint) }
                        }
                    }
                }
                .onDelete { offsets in
                    let ids = offsets.map { model.book.instances[$0].id }
                    for id in ids { model.remove(id) }
                }
                if model.book.instances.isEmpty { Text("No server yet.").foregroundStyle(.secondary) }
            }
            .navigationTitle("Servers")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Add a server", systemImage: "plus") {
                        dismiss()
                        Task { try? await Task.sleep(for: .milliseconds(500)); model.openConnect() }
                    }
                    .disabled(model.book.instances.count >= InstanceRules.maximum)
                }
            }
            .sheet(item: $editing) { EditServerView(model: model, server: $0) }
        }
    }
}

struct EditServerView: View {
    let model: AppModel
    let server: Instance
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var address = ""
    @State private var problem: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Name", text: $name)
                    TextField("https://monitor.example.org", text: $address)
                        .textInputAutocapitalization(.never)
                        .keyboardType(.URL)
                        .autocorrectionDisabled()
                } footer: {
                    Text("Changing the address disconnects this phone from the server: its access is removed from this phone, and you connect again.")
                }
                if let problem { Text(problem).foregroundStyle(.red) }
                Section {
                    if server.id != model.active?.id {
                        Button("Use this server") { model.select(server.id); dismiss() }
                    }
                    Button("Remove from this phone", role: .destructive) { model.remove(server.id); dismiss() }
                } footer: {
                    Text("Removing a server only affects this phone. To end its access on the server itself, revoke it on the access tokens page of the web interface.")
                }
            }
            .navigationTitle("Edit server")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { save() } }
            }
            .onAppear { name = server.name; address = server.address }
        }
    }

    private func save() {
        do {
            try model.update(server.id, name: name, address: address)
            dismiss()
        } catch {
            problem = error.localizedDescription
        }
    }
}
