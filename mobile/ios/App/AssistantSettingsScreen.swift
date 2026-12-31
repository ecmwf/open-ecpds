import OpenECPDSKit
import SwiftUI

/// Setting up the assistant: which model answers, and for a provider (Claude, ChatGPT, Mistral, other) the consent, the key and the model name.
/// Using the assistant is in the Assistant tab.
struct AssistantSettingsScreen: View {
    let model: AppModel
    @Bindable var assistant: AssistantModel
    @State private var keyField = ""
    /// A provider the person picked and has not allowed yet: asked about before it is used.
    @State private var pending: AssistantSource?
    /// The list of models of the server, opened from the Model name field.
    @State private var choosingModel = false

    var body: some View {
        Form {
            Section {
                Picker("Source", selection: choice) {
                    // "None" first: a person can go back to having no source, so nothing is sent anywhere.
                    ForEach(AssistantSource.allCases) { Text($0.title).tag($0) }
                }
                if assistant.source == .onDevice, let problem = assistant.onDeviceProblem {
                    Text("\(problem) Choose another source.").foregroundStyle(.red)
                }
            } header: {
                Text("Model")
            } footer: {
                switch assistant.source {
                case .unchosen: Text("No source is chosen: the assistant is off and nothing is sent anywhere until you choose one.")
                case .onDevice: Text("The questions are answered on this iPhone; nothing leaves it except the requests to your server.")
                default: Text("The questions are answered by \(assistant.source.title), through your own account.")
                }
            }
            if let provider = assistant.provider { providerSection(provider) }
            Section {
                Toggle("Show evidence", isOn: $assistant.showEvidence)
            } header: {
                Text("Answers")
            } footer: {
                Text("The evidence is a pill under each answer; touch it to see which reads of your server the answer rests on.")
            }
            allowedSection
        }
        .sheet(isPresented: $choosingModel) {
            ModelPicker(assistant: assistant)
        }
        .confirmationDialog("Send your questions to \(pending?.provider?.company ?? "this provider")?",
                            isPresented: asking, titleVisibility: .visible, presenting: pending) { source in
            Button("Allow") {
                if let provider = source.provider { assistant.setAllowed(provider, true) }
                assistant.source = source
                pending = nil
            }
            Button("Cancel", role: .cancel) { pending = nil }
        } message: { source in
            Text(consentText(source.provider ?? .claude))
        }
        .navigationTitle("Assistant")
        .navigationBarTitleDisplayMode(.inline)
    }

    /// Picking a provider that is not allowed yet asks first; the source changes only after Allow.
    private var choice: Binding<AssistantSource> {
        Binding(
            get: { assistant.source },
            set: { picked in
                if let provider = picked.provider, provider != .custom, !assistant.isAllowed(provider) {
                    pending = picked
                } else {
                    assistant.source = picked
                }
            })
    }

    private var asking: Binding<Bool> {
        Binding(get: { pending != nil }, set: { if !$0 { pending = nil } })
    }

    private func consentText(_ provider: AssistantProvider) -> String {
        let recipient = provider == .custom ? assistant.recipient : provider.company
        return """
            Your questions and what the tools read from “\(model.active?.name ?? "this server")” (destination names, \
            counts, states) are sent over the internet to \(recipient). Do not use it for a server whose data must \
            stay inside your organisation, and check that your administrator allows it. The API key stays on this \
            phone, in the Keychain.
            """
    }

    @ViewBuilder private func providerSection(_ provider: AssistantProvider) -> some View {
        if provider == .custom {
            Section {
                TextField("https://host/v1", text: $assistant.customBaseURL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.URL)
                if let problem = assistant.endpointProblem, !assistant.customBaseURL.isEmpty {
                    Text(problem).foregroundStyle(.red).font(.footnote)
                }
            } header: {
                Text("Server address")
            } footer: {
                Text("The address of an OpenAI-compatible API, up to its version. It must start with https://; http:// is accepted only for a server on your own network. Allowing it holds for this address only.")
            }
        }
        if !assistant.isAllowed(provider) {
            // Normally asked when the provider is picked; here for your own server, once its address is valid, and
            // after a withdrawal.
            if provider != .custom || assistant.endpointProblem == nil {
                Section(provider.title) {
                    Text(consentText(provider))
                    Button("I understand, allow it") { assistant.setAllowed(provider, true) }
                }
            }
        } else {
            Section(provider.title) {
                if assistant.hasKey {
                    Label("API key saved", systemImage: "checkmark.seal")
                    Button("Remove key", role: .destructive) { assistant.removeKey() }
                } else {
                    SecureField(provider.keyRequired ? "API key" : "API key (if the server needs one)", text: $keyField)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Save key") {
                        assistant.saveKey(keyField)
                        keyField = ""
                    }
                    .disabled(keyField.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                TextField("Model name", text: $assistant.apiModel)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                if provider.isOpenAICompatible {
                    Button("Choose from the server", systemImage: "list.bullet") { choosingModel = true }
                        .disabled(provider == .custom && assistant.endpointProblem != nil)
                }
            }
        }
    }

    /// Every provider the person allowed, each with a way to withdraw.
    @ViewBuilder private var allowedSection: some View {
        let allowed = assistant.allowedProviders
        if !allowed.isEmpty {
            Section {
                ForEach(allowed) { provider in
                    HStack {
                        Text(provider == .custom ? assistant.recipient : provider.title)
                        Spacer()
                        Button("Withdraw", role: .destructive) { assistant.setAllowed(provider, false) }
                            .buttonStyle(.borderless)
                    }
                }
            } header: {
                Text("Allowed")
            } footer: {
                Text("These providers may receive your questions. Withdrawing one also stops its use right away; the key stays saved.")
            }
        }
    }
}
