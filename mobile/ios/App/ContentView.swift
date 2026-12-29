import OpenECPDSKit
import SwiftUI

@MainActor
@Observable
final class AppModel {
    var book = InstanceBook.load()
    var output = "Pick or add an instance, then tap “Check server”."
    var code: String?
    var busy = false
    var hasToken = false

    private var sessions: [UUID: TokenSession] = [:]

    init() {
        if book.instances.isEmpty {
            _ = try? book.add(name: "Test server", address: "https://192.168.0.253:8443")
            book.save()
        }
        refreshToken()
    }

    var active: Instance? { book.active }

    // MARK: Per-instance access

    private func store(for instance: Instance) -> KeychainCredentialStore {
        KeychainCredentialStore(account: instance.id.uuidString)
    }

    private func refreshToken() {
        hasToken = active.map { store(for: $0).load() != nil } ?? false
    }

    private func session(for instance: Instance) throws -> TokenSession {
        if let existing = sessions[instance.id] { return existing }
        guard let url = instance.url else { throw InstanceError.invalidAddress }
        let created = TokenSession(baseURL: url, store: store(for: instance))
        sessions[instance.id] = created
        return created
    }

    private func run(_ work: (Instance) async throws -> String) async {
        guard let instance = active else { output = "No instance yet: open the menu at the top and add one."; return }
        busy = true
        defer { busy = false; refreshToken() }
        do { output = try await work(instance) } catch { output = "Error: \(error.localizedDescription)" }
    }

    // MARK: Instances

    func select(_ id: UUID) {
        guard !busy, id != active?.id else { return }
        book.select(id)
        book.save()
        code = nil
        output = "Using “\(active?.name ?? "")”."
        refreshToken()
    }

    func add(name: String, address: String) throws {
        try book.add(name: name, address: address)
        book.save()
        code = nil
        output = "Added “\(active?.name ?? "")”. Tap “Check server”, then pair."
        refreshToken()
    }

    func update(_ id: UUID, name: String, address: String) throws {
        guard let old = book.instances.first(where: { $0.id == id }) else { return }
        try book.update(id, name: name, address: address)
        if book.instances.first(where: { $0.id == id })?.address != old.address {
            // A different server must never receive the token that was meant for the old one.
            store(for: old).delete()
            sessions[id] = nil
        }
        book.save()
        refreshToken()
    }

    func remove(_ id: UUID) {
        guard let removed = book.remove(id) else { return }
        store(for: removed).delete()
        sessions[id] = nil
        book.save()
        code = nil
        output = "“\(removed.name)” was removed from this phone. Its token stays valid on the server until you revoke it there."
        refreshToken()
    }

    // MARK: Actions on the active instance

    func checkServer() async {
        await run { instance in
            guard let url = instance.url else { throw InstanceError.invalidAddress }
            let info = try await ECPDSClient(baseURL: url, token: nil).server()
            return "\(info.product) \(info.version)\nPairing available: \(info.pairing.available) \(info.pairing.methods)"
        }
    }

    /// The active instance and its token session, for the assistant's tools.
    func tokenContext() -> (Instance, TokenSession)? {
        guard let instance = active, let tokens = try? session(for: instance) else { return nil }
        return (instance, tokens)
    }

    func get(_ path: String) async {
        await run { instance in try await session(for: instance).get(path) }
    }

    func renewNow() async {
        await run { instance in try await session(for: instance).renewNow() }
    }

    func forget() {
        guard let instance = active else { return }
        store(for: instance).delete()
        sessions[instance.id] = nil
        output = "Token removed from this phone for “\(instance.name)”. (Revoke it on the Monitor's tokens page as well.)"
        refreshToken()
    }

    func pair() async {
        await run { instance in
            guard let url = instance.url else { throw InstanceError.invalidAddress }
            let client = ECPDSClient(baseURL: url, token: nil)
            let keys = PairingKeys()
            let started = try await client.startPairing(deviceName: "iPhone", keys: keys)
            code = started.userCode
            defer { code = nil }
            output = "Open \(instance.address)/do/mobilepairing, sign in and type the code. Waiting…"
            let deadline = Date().addingTimeInterval(TimeInterval(started.expiresIn))
            while Date() < deadline {
                try await Task.sleep(for: .seconds(max(started.interval, 2)))
                if let redeemed = try await client.redeem(requestId: started.requestId, keys: keys) {
                    let token = try keys.open(redeemed.sealed, requestId: started.requestId)
                    try await session(for: instance).begin(token: token, expiresAt: redeemed.expiresAt)
                    return "Paired with “\(instance.name)” as “\(redeemed.name ?? "?")”. The token is in the Keychain."
                }
            }
            throw PairingError.expired
        }
    }
}

struct ContentView: View {
    @State private var model = AppModel()
    @State private var showInstances = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Instance") {
                    if let instance = model.active {
                        LabeledContent(instance.name) { Text(instance.address).font(.footnote) }
                        Button("Check server") { Task { await model.checkServer() } }
                    } else {
                        Text("No instance yet. Use the menu at the top to add one.")
                    }
                }
                Section("Account") {
                    Button("Pair this iPhone") { Task { await model.pair() } }
                    if let code = model.code {
                        Text(code).font(.system(size: 40, weight: .bold, design: .monospaced))
                    }
                    Button("Forget token", role: .destructive) { model.forget() }
                        .disabled(!model.hasToken)
                }
                .disabled(model.active == nil)
                Section("With the token") {
                    Button("Capabilities") { Task { await model.get("/api/operations/v1/capabilities") } }
                    Button("Overview") { Task { await model.get("/api/operations/v1/overview") } }
                    Button("Renew token now") { Task { await model.renewNow() } }
                }
                .disabled(!model.hasToken)
                Section("Assistant") {
                    NavigationLink("Ask the assistant") { AssistantView(model: model) }
                }
                .disabled(!model.hasToken)
                Section("Result") {
                    if model.busy { ProgressView() }
                    Text(model.output).font(.system(.footnote, design: .monospaced)).textSelection(.enabled)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Menu {
                        ForEach(model.book.instances) { instance in
                            Button {
                                model.select(instance.id)
                            } label: {
                                if instance.id == model.active?.id {
                                    Label(instance.name, systemImage: "checkmark")
                                } else {
                                    Text(instance.name)
                                }
                            }
                        }
                        Divider()
                        Button("Manage instances…", systemImage: "gearshape") { showInstances = true }
                    } label: {
                        HStack(spacing: 4) {
                            Text(model.active?.name ?? "No instance").font(.headline)
                            Image(systemName: "chevron.down").font(.caption)
                        }
                    }
                    .disabled(model.busy)
                }
            }
            .sheet(isPresented: $showInstances) { ManageInstancesView(model: model) }
        }
    }
}

struct ManageInstancesView: View {
    struct EditTarget: Identifiable {
        let id = UUID()
        let instance: Instance?
    }

    let model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var editing: EditTarget?

    var body: some View {
        NavigationStack {
            List {
                ForEach(model.book.instances) { instance in
                    Button {
                        editing = EditTarget(instance: instance)
                    } label: {
                        VStack(alignment: .leading) {
                            Text(instance.name)
                            Text(instance.address).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                }
                .onDelete { offsets in
                    let ids = offsets.map { model.book.instances[$0].id }
                    for id in ids { model.remove(id) }
                }
            }
            .navigationTitle("Instances")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { Button("Done") { dismiss() } }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Add", systemImage: "plus") { editing = EditTarget(instance: nil) }
                        .disabled(model.book.instances.count >= InstanceRules.maximum)
                }
            }
            .sheet(item: $editing) { target in InstanceFormView(model: model, instance: target.instance) }
        }
    }
}

struct InstanceFormView: View {
    let model: AppModel
    let instance: Instance?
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
                    Text(instance == nil
                         ? "Only https addresses are accepted."
                         : "Changing the address signs this phone out of the instance: its token is deleted here.")
                }
                if let problem { Text(problem).foregroundStyle(.red) }
            }
            .navigationTitle(instance == nil ? "Add instance" : "Edit instance")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { save() } }
            }
            .onAppear {
                name = instance?.name ?? ""
                address = instance?.address ?? "https://"
            }
        }
    }

    private func save() {
        do {
            if let instance {
                try model.update(instance.id, name: name, address: address)
            } else {
                try model.add(name: name, address: address)
            }
            dismiss()
        } catch {
            problem = error.localizedDescription
        }
    }
}
