import OpenECPDSKit
import FoundationModels
import SwiftUI
import UIKit

@MainActor
@Observable
final class AssistantModel {
    private static let sourceKey = "assistant.source"
    private static let baseURLKey = "assistant.customBaseURL"
    private static let customHostKey = "assistant.consentHost.custom"

    /// The conversation, oldest first: each question with its answer and the tool calls made for it.
    var turns: [AssistantTurn] = []
    var config: AssistantConfig?
    var busy = false
    /// A question another screen asks the assistant to answer; the Assistant tab takes it as soon as it is shown.
    var pendingQuestion: String?
    /// The question being answered, so that it can be stopped; and which one is current, so that a stopped one that
    /// finishes late does not touch the next.
    private var running: Task<Void, Never>?
    private var runID = UUID()
    /// Whether each answer shows the evidence (the tools it used). Kept on the phone; on unless switched off.
    var showEvidence: Bool = (UserDefaults.standard.object(forKey: "assistant.showEvidence") as? Bool) ?? true {
        didSet { UserDefaults.standard.set(showEvidence, forKey: "assistant.showEvidence") }
    }
    let log = ToolLog()

    var source: AssistantSource {
        didSet { UserDefaults.standard.set(source.rawValue, forKey: Self.sourceKey); resetConversation() }
    }
    /// The address of the API of the "other" provider, up to its version (for example https://host/v1).
    var customBaseURL: String {
        didSet { UserDefaults.standard.set(customBaseURL, forKey: Self.baseURLKey) }
    }

    /// The host of the own server the person allowed; another host asks again.
    private var customConsentHost = ""

    // Consent, model name and whether a key is saved are kept for each provider apart.
    private var consents: [AssistantProvider: Bool] = [:]
    private var models: [AssistantProvider: String] = [:]
    private var keys: [AssistantProvider: Bool] = [:]

    private var session: LanguageModelSession?
    private var claude = AnthropicConversation()
    private var compatible = OpenAICompatibleConversation()
    private var instanceID: UUID?

    init() {
        let defaults = UserDefaults.standard
        var savedConsents: [AssistantProvider: Bool] = [:]
        var savedModels: [AssistantProvider: String] = [:]
        var savedKeys: [AssistantProvider: Bool] = [:]
        for provider in AssistantProvider.allCases {
            savedConsents[provider] = defaults.bool(forKey: Self.consentKey(provider))
            savedModels[provider] = defaults.string(forKey: Self.modelKey(provider)) ?? provider.defaultModel
            savedKeys[provider] = KeychainSecret(account: provider.keyAccount).load() != nil
        }
        consents = savedConsents
        models = savedModels
        keys = savedKeys
        customBaseURL = defaults.string(forKey: Self.baseURLKey) ?? ""
        customConsentHost = defaults.string(forKey: Self.customHostKey) ?? ""
        source = AssistantSource.initial(
            saved: defaults.string(forKey: Self.sourceKey),
            hasClaudeSetup: savedKeys[.claude] == true || savedConsents[.claude] == true,
            onDeviceAvailable: Self.deviceProblem() == nil)
    }

    // Claude keeps the setting names it always had, so what people saved still counts.
    private static func consentKey(_ provider: AssistantProvider) -> String {
        provider == .claude ? "assistant.apiConsent.v1" : "assistant.consent.v1.\(provider.rawValue)"
    }

    private static func modelKey(_ provider: AssistantProvider) -> String {
        provider == .claude ? "assistant.apiModel" : "assistant.model.\(provider.rawValue)"
    }

    /// nil when the on-device model can be used.
    private static func deviceProblem() -> String? {
        switch SystemLanguageModel.default.availability {
        case .available: nil
        case .unavailable(let reason): plain(reason)
        }
    }

    /// What Apple's reason means for the person, without the technical name.
    private static func plain(_ reason: SystemLanguageModel.Availability.UnavailableReason) -> String {
        switch reason {
        case .deviceNotEligible:
            "This iPhone cannot run the built-in Apple model: it needs a device that supports Apple Intelligence."
        case .appleIntelligenceNotEnabled:
            "Apple Intelligence is turned off. You can turn it on in the iPhone Settings, under Apple Intelligence & Siri."
        case .modelNotReady:
            "The built-in Apple model is still being downloaded or prepared. Try again in a few minutes."
        @unknown default:
            "The built-in Apple model is not available on this iPhone."
        }
    }

    var onDeviceProblem: String? { Self.deviceProblem() }

    // MARK: The provider chosen now

    var provider: AssistantProvider? { source.provider }

    /// Whether the person allowed sending questions to this provider. For the own server it holds for one host only.
    func isAllowed(_ provider: AssistantProvider) -> Bool {
        if provider == .custom {
            guard let host = ProviderEndpoint.host(of: customBaseURL) else { return false }
            return !customConsentHost.isEmpty && customConsentHost == host
        }
        return consents[provider] ?? false
    }

    func setAllowed(_ provider: AssistantProvider, _ allowed: Bool) {
        let defaults = UserDefaults.standard
        if provider == .custom {
            customConsentHost = allowed ? (ProviderEndpoint.host(of: customBaseURL) ?? "") : ""
            defaults.set(customConsentHost, forKey: Self.customHostKey)
        } else {
            consents[provider] = allowed
            defaults.set(allowed, forKey: Self.consentKey(provider))
        }
        if !allowed && provider == self.provider { resetConversation() }
    }

    /// The providers the person allowed, for the list in the settings.
    var allowedProviders: [AssistantProvider] { AssistantProvider.allCases.filter(isAllowed) }

    /// Allowed for the chosen provider (used by the settings section and the checks before a question).
    var consent: Bool {
        get { provider.map(isAllowed) ?? false }
        set { if let provider { setAllowed(provider, newValue) } }
    }

    var apiModel: String {
        get { provider.flatMap { models[$0] } ?? "" }
        set {
            guard let provider else { return }
            models[provider] = newValue
            UserDefaults.standard.set(newValue, forKey: Self.modelKey(provider))
        }
    }

    var hasKey: Bool { provider.flatMap { keys[$0] } ?? false }

    /// The address of the chat completions call of the chosen provider, or why it cannot be used.
    var endpointProblem: String? {
        guard let provider, provider.isOpenAICompatible else { return nil }
        do { _ = try endpoint(provider); return nil } catch { return error.localizedDescription }
    }

    /// The models the server of the chosen provider offers, for the picker. The key is read from the Keychain and sent
    /// to that server only.
    func availableModels() async throws -> [String] {
        guard let provider, provider.isOpenAICompatible else { throw AssistantError.noModelList }
        let key = KeychainSecret(account: provider.keyAccount).load() ?? ""
        if key.isEmpty && provider.keyRequired { throw AssistantError.noKey }
        return try await ModelCatalogue.load(base: provider == .custom ? customBaseURL : (provider.defaultBaseURL ?? ""),
                                             apiKey: key)
    }

    private func endpoint(_ provider: AssistantProvider) throws -> URL {
        try ProviderEndpoint.chatCompletions(base: provider == .custom ? customBaseURL : (provider.defaultBaseURL ?? ""))
    }

    /// Where the questions go, for the consent text: the company, or the address of the server entered.
    var recipient: String {
        guard let provider else { return "" }
        if provider == .custom, let host = URL(string: customBaseURL.trimmingCharacters(in: .whitespaces))?.host { return host }
        return provider.company
    }

    private var modelName: String {
        let name = apiModel.trimmingCharacters(in: .whitespacesAndNewlines)
        return name.isEmpty ? (provider?.defaultModel ?? "") : name
    }

    var canAsk: Bool { setupProblem == nil }

    func saveKey(_ text: String) {
        let key = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let provider, !key.isEmpty else { return }
        KeychainSecret(account: provider.keyAccount).save(key)
        keys[provider] = true
    }

    func removeKey() {
        guard let provider else { return }
        KeychainSecret(account: provider.keyAccount).delete()
        keys[provider] = false
        resetConversation()
    }

    /// The answers are often Markdown: bold, lists and code instead of the symbols.
    static func markdown(_ text: String) -> AttributedString {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return (try? AttributedString(markdown: text, options: options)) ?? AttributedString(text)
    }

    /// Starts again. A question being answered is stopped, unless it is that very question which starts the
    /// conversation (`stopping: false`): it must not cancel itself.
    func resetConversation(stopping: Bool = true) {
        if stopping {
            running?.cancel()
            running = nil
        }
        runID = UUID()
        busy = false
        log.names.reset()
        turns = []
        session = nil
        claude = AnthropicConversation()
        compatible = OpenAICompatibleConversation()
        instanceID = nil
        log.entries = []
    }

    /// Why a question cannot be asked yet, in words for the person; nil when the assistant is ready.
    var setupProblem: String? {
        if source == .unchosen {
            return "Choose what answers your questions: the model on this iPhone, or a provider with your own key."
        }
        guard let provider else {
            guard let problem = onDeviceProblem else { return nil }
            return "\(problem) Choose another source in the settings of the assistant."
        }
        if provider == .custom, let problem = endpointProblem { return problem + " Enter it in the settings of the assistant." }
        if !consent {
            return "Your questions would be sent over the internet to \(recipient). Allow it in the settings of the assistant."
        }
        if provider.keyRequired && !hasKey { return "Add your API key in the settings of the assistant." }
        if modelName.isEmpty { return "Enter the name of the model in the settings of the assistant." }
        return nil
    }

    /// What answers the questions, in one short line.
    var statusLine: String {
        if source == .unchosen { return "No source chosen" }
        guard let provider else { return "On this iPhone" }
        let name: String = switch provider {
        case .claude: "Claude"
        case .openAI: "ChatGPT"
        case .mistral: "Mistral"
        case .custom: recipient.isEmpty ? "Other" : recipient
        }
        return modelName.isEmpty ? name : "\(name) · \(modelName)"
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

    /// Starts a question that can be stopped.
    func start(_ question: String, label: String? = nil, using model: AppModel) {
        guard !busy else { return }
        running = Task { await ask(question, label: label, using: model) }
    }

    /// Stops the question being answered; its turn then says so.
    func stop() { running?.cancel() }

    /// The whole conversation as text.
    var conversationText: String {
        ConversationText.make(turns.map { ($0.question, $0.answer) }, showEvidence: showEvidence)
    }

    func ask(_ question: String, label: String? = nil, using model: AppModel) async {
        guard canAsk, let (instance, tokens) = model.tokenContext() else { return }
        // One conversation belongs to one instance: a switch starts a new one.
        if instanceID != instance.id {
            resetConversation(stopping: false)
            instanceID = instance.id
        }
        let turn = AssistantTurn(question: label ?? question, toolStart: log.entries.count)
        turns.append(turn)
        busy = true
        let mine = UUID()
        runID = mine
        defer { if runID == mine { busy = false; running = nil } }
        var text: String
        switch source {
        case .onDevice: text = await askOnDevice(question, tokens: tokens)
        default: text = await askProvider(question, tokens: tokens)
        }
        if Task.isCancelled {
            // Stopped by the person: the conversation went back to where it was before this question.
            text = "Stopped before an answer arrived."
            session = nil
        }
        guard runID == mine else { return }
        if let index = turns.firstIndex(where: { $0.id == turn.id }) {
            turns[index].answer = text
            turns[index].linked = log.names.link(Self.markdown(AnswerEvidence.split(text).answer))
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
        guard let provider else { return "Error: no provider chosen." }
        let key = KeychainSecret(account: provider.keyAccount).load() ?? ""
        if key.isEmpty && provider.keyRequired { return AssistantError.noKey.localizedDescription }
        let logger = log
        do {
            if provider == .claude {
                return try await claude.ask(question, apiKey: key, model: modelName, tokens: tokens, config: config,
                                            names: log.names) { entry in
                    await logger.add(entry)
                }
            }
            return try await compatible.ask(question, url: try endpoint(provider), apiKey: key, model: modelName,
                                            tokens: tokens, config: config, names: log.names) { entry in await logger.add(entry) }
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
    /// The answer without its evidence section, with the names of destinations and hosts made links. Built once, when
    /// the answer arrives.
    var linked: AttributedString?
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
    @FocusState private var typing: Bool
    /// The suggested questions, opened from the question box during a conversation.
    @State private var showSuggestions = false
    /// The destination or host whose page a touched name opens.
    @State private var opened: AssistantLink?
    /// A suggestion that needs values: its form opens once the list has closed.
    @State private var pendingForm: AssistantConfig.Suggestion?

    var body: some View {
        Group {
            if let problem = assistant.setupProblem {
                ContentUnavailableView {
                    Label("Assistant not set up", systemImage: "sparkles")
                } description: {
                    // Nothing is named until the person has chosen a source.
                    Text(assistant.source == .unchosen
                         ? problem + "\n\nYou can use Claude, ChatGPT, Mistral or any OpenAI-compatible server."
                         : problem + "\n\nThe questions can be answered on this iPhone, or by a provider with your own key: Claude, ChatGPT, Mistral or any OpenAI-compatible server.")
                } actions: {
                    Button(assistant.source == .unchosen ? "Choose a source" : "Open settings", action: openSettings)
                        .buttonStyle(.borderedProminent)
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
                    if assistant.busy {
                        Button("Stop waiting", systemImage: "stop.circle") { assistant.stop() }
                    }
                    if !assistant.turns.isEmpty {
                        Button("Copy conversation", systemImage: "doc.on.doc") { UIPasteboard.general.string = assistant.conversationText }
                        Button("Clear conversation", systemImage: "trash", role: .destructive) { assistant.resetConversation() }
                    }
                    if !assistant.suggestions.isEmpty {
                        Button("Suggested questions", systemImage: "lightbulb") { typing = false; showSuggestions = true }
                    }
                    Toggle("Show evidence", systemImage: "checkmark.seal", isOn: Bindable(assistant).showEvidence)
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
        // The keyboard covers the tab bar: it goes away by pulling the conversation down, by touching it, or with the
        // keyboard button in the question box (not an accessory bar above the keyboard, which hid the box).
        .scrollDismissesKeyboard(.interactively)
        // A touched name in an answer opens its page here, in this tab; any other link goes to the system.
        .environment(\.openURL, OpenURLAction { url in
            guard let link = AssistantLink(url: url) else { return .systemAction }
            typing = false
            opened = link
            return .handled
        })
        .navigationDestination(item: $opened) { link in
            switch link {
            case let .destination(name): DestinationLookupScreen(model: model, name: name)
            case let .host(id, name): HostLookupScreen(model: model, hostId: id, name: name)
            }
        }
        .task(id: model.active?.id) { await assistant.loadConfig(using: model) }
        .onChange(of: model.active?.id) { assistant.resetConversation() }
        .onChange(of: assistant.pendingQuestion, initial: true) { takePendingQuestion() }
        .sheet(isPresented: $showSuggestions, onDismiss: {
            // A second sheet cannot open while the first is closing: the form waits for the list to be gone.
            if let next = pendingForm { pendingForm = nil; chosen = next }
        }) {
            NavigationStack {
                List {
                    Section("Suggested questions") {
                        ForEach(assistant.suggestions) { suggestion in
                            SuggestionButton(suggestion: suggestion, disabled: assistant.busy) { pick(suggestion) }
                        }
                    }
                }
                .navigationTitle("Suggestions")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { showSuggestions = false } } }
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(item: $chosen) { suggestion in
            SuggestionForm(model: model, suggestion: suggestion) { text in
                chosen = nil
                assistant.start(text, label: suggestion.title, using: model)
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
                        SuggestionButton(suggestion: suggestion, disabled: assistant.busy) { pick(suggestion) }
                    }
                }
            } else {
                Section { Text("Ask a question about this server below.").foregroundStyle(.secondary) }
            }
        }
    }

    /// A question handed over by another screen: asked at once when the assistant is ready, else placed in the box.
    private func takePendingQuestion() {
        guard let text = assistant.pendingQuestion else { return }
        assistant.pendingQuestion = nil
        if assistant.setupProblem == nil && !assistant.busy {
            typing = false
            assistant.start(text, using: model)
        } else {
            question = text
        }
    }

    /// Asks a suggested question, or opens its form when it needs values.
    private func pick(_ suggestion: AssistantConfig.Suggestion) {
        if suggestion.arguments.isEmpty, let text = suggestion.question([:]) {
            assistant.start(text, label: suggestion.title, using: model)
        } else if showSuggestions {
            pendingForm = suggestion
        } else {
            chosen = suggestion
        }
        showSuggestions = false
    }

    // MARK: Conversation

    private var thread: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 14) {
                    Text(assistant.statusLine).font(.caption).foregroundStyle(.secondary).frame(maxWidth: .infinity)
                    ForEach(assistant.turns) { turn in
                        TurnView(turn: turn, tools: assistant.tools(of: turn), showEvidence: assistant.showEvidence)
                    }
                    Color.clear.frame(height: 1).id("bottom")
                }
                .padding()
            }
            .onTapGesture { typing = false }
            .onChange(of: assistant.turns.count) { scrollDown(proxy) }
            .onChange(of: assistant.turns.last?.answer) { scrollDown(proxy) }
        }
    }

    private func scrollDown(_ proxy: ScrollViewProxy) {
        withAnimation { proxy.scrollTo("bottom", anchor: .bottom) }
    }

    // MARK: Question box

    /// The height of the text box with one line, and of each button beside it: the same, so they line up (they stay at
    /// the bottom when the box grows to several lines). It follows the text size of the phone.
    @ScaledMetric(relativeTo: .body) private var barHeight: CGFloat = 38

    private func barIcon(_ name: String, size: CGFloat = 26) -> some View {
        Image(systemName: name).font(.system(size: size)).frame(width: barHeight, height: barHeight)
    }

    private var inputBar: some View {
        HStack(alignment: .bottom, spacing: 8) {
            if !assistant.suggestions.isEmpty {
                Button { typing = false; showSuggestions = true } label: {
                    barIcon("lightbulb", size: 22)
                }
                .accessibilityLabel("Suggested questions")
            }
            TextField("Ask about this server", text: $question, axis: .vertical)
                .lineLimit(1...4)
                .padding(.horizontal, 12).padding(.vertical, 8)
                .frame(minHeight: barHeight)
                .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: barHeight / 2, style: .continuous))
                .focused($typing)
            Button {
                if assistant.busy { assistant.stop(); return }
                let text = question
                question = ""
                assistant.start(text, using: model)
            } label: {
                barIcon(assistant.busy ? "stop.circle.fill" : "arrow.up.circle.fill", size: 32)
            }
            .disabled(!assistant.busy && question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            .accessibilityLabel(assistant.busy ? "Stop waiting" : "Ask")
            if typing {
                Button { typing = false } label: {
                    barIcon("keyboard.chevron.compact.down", size: 22)
                }
                .accessibilityLabel("Hide the keyboard")
            }
        }
        .padding(.horizontal).padding(.vertical, 8)
        .background(.bar)
    }
}

/// The evidence of an answer: a pill saying how many reads of the server it rests on. Touching it shows which ones.
private struct EvidencePill: View {
    /// What the model wrote as its evidence, in plain words.
    let evidence: String?
    /// The reads of the server behind the answer, as the tool log records them.
    let tools: [String]
    @State private var open = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                withAnimation { open.toggle() }
            } label: {
                Label("Evidence", systemImage: open ? "chevron.down.circle.fill" : "checkmark.seal.fill")
                    .font(.caption.weight(.medium))
                    .padding(.horizontal, 10).padding(.vertical, 5)
                    .background(.tint.opacity(0.15), in: Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityHint(open ? "Hides the reads of your server behind this answer" : "Shows the reads of your server behind this answer")
            if open {
                VStack(alignment: .leading, spacing: 10) {
                    if let evidence {
                        Text(Self.formatted(evidence)).font(.footnote).textSelection(.enabled)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if !tools.isEmpty {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Technical details · \(tools.count) \(tools.count == 1 ? "read" : "reads") of your server")
                                .font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                            ForEach(Array(tools.enumerated()), id: \.offset) { _, entry in
                                Text(entry).font(.system(.caption, design: .monospaced)).foregroundStyle(.secondary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                    }
                }
                .padding(10)
                .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12))
            }
        }
    }
}

extension EvidencePill {
    fileprivate static func formatted(_ text: String) -> AttributedString {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return (try? AttributedString(markdown: text, options: options)) ?? AttributedString(text)
    }
}

/// One suggested question: its title and, under it, what it asks.
private struct SuggestionButton: View {
    let suggestion: AssistantConfig.Suggestion
    let disabled: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 2) {
                Text(suggestion.title).foregroundStyle(.primary)
                if let text = suggestion.description {
                    Text(text).font(.footnote).foregroundStyle(.secondary)
                }
            }
        }
        .disabled(disabled)
    }
}

/// A question, its answer (or a progress wheel) and, folded away, the tool calls used for it.
private struct TurnView: View {
    let turn: AssistantTurn
    let tools: [String]
    let showEvidence: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(turn.question)
                .padding(10)
                .background(Color.accentColor.opacity(0.15), in: RoundedRectangle(cornerRadius: 14))
                .frame(maxWidth: .infinity, alignment: .trailing)
            if let answer = turn.answer {
                // The evidence the model wrote after its answer goes into the pill, with the reads; the answer stays short.
                let parts = AnswerEvidence.split(answer)
                Text(turn.linked ?? Self.formatted(parts.answer))
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if showEvidence, parts.evidence != nil || !tools.isEmpty {
                    EvidencePill(evidence: parts.evidence, tools: tools)
                }
            } else {
                HStack(spacing: 8) { ProgressView(); if !tools.isEmpty { Text("Reading… \(tools.count)").font(.footnote).foregroundStyle(.secondary) } }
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
    let model: AppModel
    let suggestion: AssistantConfig.Suggestion
    let ask: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var values: [String: String] = [:]

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ForEach(suggestion.arguments) { argument in
                        if argument.name == "destination" {
                            // Chosen from the destinations this account can see: no typing, no wrong name.
                            NavigationLink {
                                DestinationPicker(model: model) { values[argument.name] = $0 }
                            } label: {
                                LabeledContent("Destination") {
                                    Text(values[argument.name].flatMap { $0.isEmpty ? nil : $0 } ?? "Choose…")
                                        .foregroundStyle(values[argument.name]?.isEmpty == false ? Color.primary : Color.secondary)
                                }
                            }
                        } else {
                            TextField(argument.name.capitalized, text: binding(argument.name))
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                        }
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
        .presentationDetents([.medium, .large])
    }

    private func binding(_ name: String) -> Binding<String> {
        Binding(get: { values[name] ?? "" }, set: { values[name] = $0 })
    }
}
