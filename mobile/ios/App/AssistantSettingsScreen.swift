import OpenECPDSKit
import SwiftUI

/// Setting up the assistant: which model answers, and for the API provider the consent and the key.
/// Using the assistant is in the Assistant tab.
struct AssistantSettingsScreen: View {
    let model: AppModel
    @Bindable var assistant: AssistantModel
    @State private var keyField = ""

    var body: some View {
        Form {
            Section {
                Picker("Source", selection: $assistant.source) {
                    ForEach(AssistantSource.allCases) { Text($0.title).tag($0) }
                }
                if assistant.source == .onDevice, let problem = assistant.onDeviceProblem {
                    Text("\(problem) Choose “API provider” instead.").foregroundStyle(.red)
                }
            } header: {
                Text("Model")
            } footer: {
                Text(assistant.source == .onDevice
                     ? "The questions are answered on this iPhone; nothing leaves it except the requests to your server."
                     : "The questions are answered by Claude, through your own API key.")
            }
            if assistant.source == .apiProvider { providerSection }
        }
        .navigationTitle("Assistant")
        .navigationBarTitleDisplayMode(.inline)
    }

    @ViewBuilder private var providerSection: some View {
        Section("API provider") {
            if !assistant.consent {
                Text("""
                    With the API provider, your questions and what the tools read from \
                    “\(model.active?.name ?? "this server")” (destination names, counts, states) are sent over the \
                    internet to Anthropic. Do not use it for a server whose data must stay inside your \
                    organisation, and check that your administrator allows it. The API key stays on this phone, in \
                    the Keychain.
                    """)
                Button("I understand, allow it") { assistant.consent = true }
            } else {
                if assistant.hasKey {
                    Label("API key saved", systemImage: "checkmark.seal")
                    Button("Remove key", role: .destructive) { assistant.removeKey() }
                } else {
                    SecureField("API key", text: $keyField)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Save key") {
                        assistant.saveKey(keyField)
                        keyField = ""
                    }
                    .disabled(keyField.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
                TextField("Model", text: $assistant.apiModel)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                Button("Withdraw consent") { assistant.consent = false }
            }
        }
    }
}
