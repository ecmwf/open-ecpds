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

    /// The conversation, oldest first: each question with its answer and the tool calls made for it.
    var turns: [AssistantTurn] = []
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
        turns = []
        session = nil
        apiConversation = AnthropicConversation()
        instanceID = nil
        log.entries = []
    }

    /// Why a question cannot be asked yet, in words for the person; nil when the assistant is ready.
    var setupProblem: String? {
        switch source {
        case .onDevice:
            guard let problem = onDeviceProblem else { return nil }
            return "\(problem) Choose the API provider in the settings of the assistant."
        case .apiProvider:
            if !consent {
                return "The API provider sends your questions over the internet. Allow it in the settings of the assistant."
            }
            if !hasKey { return "Add your API key in the settings of the assistant." }
            return nil
        }
    }

    /// What answers the questions, in one short line.
    var statusLine: String {
        switch source {
        case .onDevice:
            return "On this iPhone"
        case .apiProvider:
            let name = apiModel.trimmingCharacters(in: .whitespacesAndNewlines)
            return "Claude · \(name.isEmpty ? AnthropicSettings.defaultModel : name)"
        }
    }

    /// The tool calls made for one turn (all calls so far, for the turn being answered).
    func tools(of turn: AssistantTurn) -> [String] {
        let all = log.entries
        let start = min(turn.toolStart, all.count)
        let end = min(turn.toolEnd ?? all.count, all.count)
        return Array(all[start..<max(start, end)])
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
        guard let (instance, tokens) = model.tokenContext() else { return }
        // One conversation belongs to one instance: a switch starts a new one.
        if instanceID != instance.id {
            resetConversation()
            instanceID = instance.id
        }
        let turn = AssistantTurn(question: label ?? question, toolStart: log.entries.count)
        turns.append(turn)
        busy = true
        defer { busy = false }
        let text: String
        switch source {
        case .onDevice: text = await askOnDevice(question, tokens: tokens)
        case .apiProvider: text = await askProvider(question, tokens: tokens)
        }
        if let index = turns.firstIndex(where: { $0.id == turn.id }) {
            turns[index].answer = text
            turns[index].toolEnd = log.entries.count
        }
    }

    private func askOnDevice(_ question: String, tokens: TokenSession) async -> String {
        let current = session ?? LanguageModelSession(
            tools: [OverviewTool(tokens: tokens, log: log), DestinationsTool(tokens: tokens, log: log)],
            instructions: config?.systemPrompt ?? AnthropicSettings.instructions)
        session = current
        do {
            return try await current.respond(to: question).content
        } catch let error as LanguageModelError {
            if case .contextSizeExceeded = error { session = nil }
            return "The model could not answer: \(error.localizedDescription)"
        } catch {
            return "Error: \(error.localizedDescription)"
        }
    }

    private func askProvider(_ question: String, tokens: TokenSession) async -> String {
        guard let key = KeychainSecret(account: Self.keyAccount).load() else {
            return AssistantError.noKey.localizedDescription
        }
        let name = apiModel.trimmingCharacters(in: .whitespacesAndNewlines)
        let logger = log
        do {
            return try await apiConversation.ask(
                question, apiKey: key, model: name.isEmpty ? AnthropicSettings.defaultModel : name, tokens: tokens,
                config: config
            ) { entry in await logger.add(entry) }
        } catch {
            return "Error: \(error.localizedDescription)"
        }
    }
}

/// One question of the conversation and its answer (nil while it is being answered).
struct AssistantTurn: Identifiable {
    let id = UUID()
    let question: String
    var answer: String?
    /// The part of the tool log that belongs to this turn.
    let toolStart: Int
    var toolEnd: Int?
}

/// Using the assistant: suggestions, then a conversation with the question box at the bottom. Setting it up (model,
/// key, consent) is in the Settings tab.
struct AssistantView: View {
    let model: AppModel
    let assistant: AssistantModel
    let openSettings: () -> Void

    @State private var question = ""
    @State private var chosen: AssistantConfig.Suggestion?

    var body: some View {
        Group {
            if let problem = assistant.setupProblem {
                ContentUnavailableView {
                    Label("Assistant not set up", systemImage: "sparkles")
                } description: {
                    Text(problem)
                } actions: {
                    Button("Open settings", action: openSettings).buttonStyle(.borderedProminent)
                }
            } else if assistant.turns.isEmpty {
                suggestionList
            } else {
                thread
            }
        }
        .navigationTitle("Assistant")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    if !assistant.turns.isEmpty {
                        Button("New conversation", systemImage: "square.and.pencil") { assistant.resetConversation() }
                    }
                    Button("Assistant settings", systemImage: "gearshape", action: openSettings)
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("Assistant options")
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if assistant.setupProblem == nil { inputBar }
        }
        .task(id: model.active?.id) { await assistant.loadConfig(using: model) }
        .onChange(of: model.active?.id) { assistant.resetConversation() }
        .sheet(item: $chosen) { suggestion in
            SuggestionForm(suggestion: suggestion) { text in
                chosen = nil
                Task { await assistant.ask(text, label: suggestion.title, using: model) }
            }
        }
    }

    // MARK: Suggestions (empty conversation)

    private var suggestionList: some View {
        List {
            Section {
            } footer: {
                Text(assistant.statusLine)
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
                        .disabled(assistant.busy)
                    }
                }
            } else {
                Section { Text("Ask a question about this server below.").foregroundStyle(.secondary) }
            }
        }
    }

    // MARK: Conversation

    private var thread: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    Text(assistant.statusLine).font(.caption).foregroundStyle(.secondary).frame(maxWidth: .infinity)
                    ForEach(assistant.turns) { turn in
                        TurnView(turn: turn, tools: assistant.tools(of: turn))
                    }
                    Color.clear.frame(height: 1).id("bottom")
                }
                .padding()
            }
            .onChange(of: assistant.turns.count) { scrollDown(proxy) }
            .onChange(of: assistant.turns.last?.answer) { scrollDown(proxy) }
        }
    }

    private func scrollDown(_ proxy: ScrollViewProxy) {
        withAnimation { proxy.scrollTo("bottom", anchor: .bottom) }
    }

    // MARK: Question box

    private var inputBar: some View {
        HStack(alignment: .bottom, spacing: 8) {
            TextField("Ask about this server", text: $question, axis: .vertical)
                .lineLimit(1...4)
                .textFieldStyle(.roundedBorder)
            Button {
                let text = question
                question = ""
                Task { await assistant.ask(text, using: model) }
            } label: {
                Image(systemName: "arrow.up.circle.fill").font(.system(size: 32))
            }
            .disabled(assistant.busy || question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            .accessibilityLabel("Ask")
        }
        .padding(.horizontal).padding(.vertical, 8)
        .background(.bar)
    }
}

/// A question, its answer (or a progress wheel) and, folded away, the tool calls used for it.
private struct TurnView: View {
    let turn: AssistantTurn
    let tools: [String]

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(turn.question)
                .padding(10)
                .background(Color.accentColor.opacity(0.15), in: RoundedRectangle(cornerRadius: 14))
                .frame(maxWidth: .infinity, alignment: .trailing)
            if let answer = turn.answer {
                Text(Self.formatted(answer))
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                HStack(spacing: 8) { ProgressView(); if !tools.isEmpty { Text("Reading… \(tools.count)").font(.footnote).foregroundStyle(.secondary) } }
            }
            if turn.answer != nil, !tools.isEmpty {
                DisclosureGroup("Used \(tools.count) \(tools.count == 1 ? "tool" : "tools")") {
                    ForEach(Array(tools.enumerated()), id: \.offset) { _, entry in
                        Text(entry).font(.system(.footnote, design: .monospaced)).frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
            }
        }
    }

    /// The answers are often Markdown: show bold, lists and code instead of the symbols.
    private static func formatted(_ text: String) -> AttributedString {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return (try? AttributedString(markdown: text, options: options)) ?? AttributedString(text)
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
