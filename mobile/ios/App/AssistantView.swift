import OpenECPDSKit
import FoundationModels
import SwiftUI

enum AssistantSource: String, CaseIterable, Identifiable {
    case onDevice, apiProvider

    var id: String { rawValue }
    var title: String { self == .onDevice ? "On this iPhone" : "API provider (Claude)" }
}

@MainActor
@Observable
final class AssistantModel {
    private static let sourceKey = "assistant.source"
    private static let consentKey = "assistant.apiConsent.v1"
    private static let modelKey = "assistant.apiModel"
    private static let keyAccount = "anthropic-api-key"

    var answer = ""
    var asked = ""
    var config: AssistantConfig?
    var busy = false
    var hasKey: Bool
    let log = ToolLog()

    var source: AssistantSource {
        didSet { UserDefaults.standard.set(source.rawValue, forKey: Self.sourceKey); resetConversation() }
    }
    var consent: Bool {
        didSet { UserDefaults.standard.set(consent, forKey: Self.consentKey) }
    }
    var apiModel: String {
        didSet { UserDefaults.standard.set(apiModel, forKey: Self.modelKey) }
    }

    private var session: LanguageModelSession?
    private var apiConversation = AnthropicConversation()
    private var instanceID: UUID?

    init() {
        let defaults = UserDefaults.standard
        consent = defaults.bool(forKey: Self.consentKey)
        apiModel = defaults.string(forKey: Self.modelKey) ?? AnthropicSettings.defaultModel
        hasKey = KeychainSecret(account: Self.keyAccount).load() != nil
        // On a phone that cannot run the on-device model, start with the API provider.
        source = defaults.string(forKey: Self.sourceKey).flatMap(AssistantSource.init(rawValue:))
            ?? (Self.deviceProblem() == nil ? .onDevice : .apiProvider)
    }

    /// nil when the on-device model can be used.
    private static func deviceProblem() -> String? {
        switch SystemLanguageModel.default.availability {
        case .available: nil
        case .unavailable(let reason): "The on-device model is not available: \(String(describing: reason))."
        }
    }

    var onDeviceProblem: String? { Self.deviceProblem() }

    var canAsk: Bool {
        switch source {
        case .onDevice: onDeviceProblem == nil
        case .apiProvider: consent && hasKey
        }
    }

    func saveKey(_ text: String) {
        let key = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty else { return }
        KeychainSecret(account: Self.keyAccount).save(key)
        hasKey = true
    }

    func removeKey() {
        KeychainSecret(account: Self.keyAccount).delete()
        hasKey = false
        resetConversation()
    }

    func resetConversation() {
        asked = ""
        session = nil
        apiConversation = AnthropicConversation()
        instanceID = nil
        answer = ""
        log.entries = []
    }

    /// The server's prompt and suggested questions; the app falls back to its own prompt when they cannot be read.
    func loadConfig(using model: AppModel) async {
        config = nil
        guard let (_, tokens) = model.tokenContext(), model.hasToken else { return }
        config = try? await tokens.load(APIPaths.assistantConfig, as: AssistantConfig.self)
    }

    /// The suggested questions this source can answer with its tools.
    var suggestions: [AssistantConfig.Suggestion] {
        config?.suggestions(usingOnly: source == .onDevice ? ToolCatalogue.onDevice : ToolCatalogue.names) ?? []
    }

    func ask(_ question: String, label: String? = nil, using model: AppModel) async {
        guard let (instance, tokens) = model.tokenContext() else {
            answer = "Connect to a server first."
            return
        }
        // One conversation belongs to one instance: a switch starts a new one.
        if instanceID != instance.id {
            resetConversation()
            instanceID = instance.id
        }
        asked = label ?? question
        busy = true
        defer { busy = false }
        switch source {
        case .onDevice: await askOnDevice(question, tokens: tokens)
        case .apiProvider: await askProvider(question, tokens: tokens)
        }
    }

    private func askOnDevice(_ question: String, tokens: TokenSession) async {
        let current = session ?? LanguageModelSession(
            tools: [OverviewTool(tokens: tokens, log: log), DestinationsTool(tokens: tokens, log: log)],
            instructions: config?.systemPrompt ?? AnthropicSettings.instructions)
        session = current
        do {
            answer = try await current.respond(to: question).content
        } catch let error as LanguageModelError {
            answer = "The model could not answer: \(error.localizedDescription)"
            if case .contextSizeExceeded = error { session = nil }
        } catch {
            answer = "Error: \(error.localizedDescription)"
        }
    }

    private func askProvider(_ question: String, tokens: TokenSession) async {
        guard let key = KeychainSecret(account: Self.keyAccount).load() else {
            answer = AssistantError.noKey.localizedDescription
            return
        }
        let name = apiModel.trimmingCharacters(in: .whitespacesAndNewlines)
        let logger = log
        do {
            answer = try await apiConversation.ask(
                question, apiKey: key, model: name.isEmpty ? AnthropicSettings.defaultModel : name, tokens: tokens,
                config: config
            ) { entry in await logger.add(entry) }
        } catch {
            answer = "Error: \(error.localizedDescription)"
        }
    }
}

struct AssistantView: View {
    let model: AppModel
    @State private var assistant = AssistantModel()
    @State private var question = ""
    @State private var keyField = ""
    @State private var chosen: AssistantConfig.Suggestion?

    var body: some View {
        Form {
            Section("Model") {
                Picker("Source", selection: $assistant.source) {
                    ForEach(AssistantSource.allCases) { Text($0.title).tag($0) }
                }
                if assistant.source == .onDevice, let problem = assistant.onDeviceProblem {
                    Text("\(problem) Choose “API provider” instead.").foregroundStyle(.red)
                }
            }
            if assistant.source == .apiProvider { providerSection }
            Section("Server") {
                Text(model.active?.name ?? "None")
            }
            if !assistant.suggestions.isEmpty {
                Section("Suggested questions") {
                    ForEach(assistant.suggestions) { suggestion in
                        Button {
                            if suggestion.arguments.isEmpty, let text = suggestion.question([:]) {
                                Task { await assistant.ask(text, label: suggestion.title, using: model) }
                            } else {
                                chosen = suggestion
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(suggestion.title).foregroundStyle(.primary)
                                if let text = suggestion.description {
                                    Text(text).font(.footnote).foregroundStyle(.secondary)
                                }
                            }
                        }
                        .disabled(assistant.busy || !assistant.canAsk)
                    }
                }
            }
            Section("Question") {
                TextField("For example: what is the overall state?", text: $question, axis: .vertical)
                    .lineLimit(1...4)
                Button("Ask") {
                    let text = question
                    Task { await assistant.ask(text, using: model) }
                }
                .disabled(assistant.busy || !assistant.canAsk
                          || question.trimmingCharacters(in: .whitespaces).isEmpty)
                Button("New conversation", role: .destructive) { assistant.resetConversation() }
            }
            Section("Answer") {
                if !assistant.asked.isEmpty { Text(assistant.asked).font(.footnote).foregroundStyle(.secondary).lineLimit(3) }
                if assistant.busy { ProgressView() }
                Text(assistant.answer).textSelection(.enabled)
            }
            Section("Tool calls") {
                ForEach(Array(assistant.log.entries.enumerated()), id: \.offset) { _, entry in
                    Text(entry).font(.system(.footnote, design: .monospaced))
                }
            }
        }
        .navigationTitle("Assistant")
        .task(id: model.active?.id) { await assistant.loadConfig(using: model) }
        .onChange(of: model.active?.id) { assistant.resetConversation() }
        .sheet(item: $chosen) { suggestion in
            SuggestionForm(suggestion: suggestion) { text in
                chosen = nil
                Task { await assistant.ask(text, label: suggestion.title, using: model) }
            }
        }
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

/// Asks for the values a suggested question needs (a destination name, a file name) and fills them in.
struct SuggestionForm: View {
    let suggestion: AssistantConfig.Suggestion
    let ask: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var values: [String: String] = [:]

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ForEach(suggestion.arguments) { argument in
                        TextField(argument.name.capitalized, text: binding(argument.name))
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                } header: {
                    Text(suggestion.title)
                } footer: {
                    Text(suggestion.arguments.compactMap(\.description).joined(separator: "\n"))
                }
            }
            .navigationTitle("Question")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Ask") { if let text = suggestion.question(values) { ask(text) } }
                        .disabled(suggestion.question(values) == nil)
                }
            }
        }
        .presentationDetents([.medium])
    }

    private func binding(_ name: String) -> Binding<String> {
        Binding(get: { values[name] ?? "" }, set: { values[name] = $0 })
    }
}
