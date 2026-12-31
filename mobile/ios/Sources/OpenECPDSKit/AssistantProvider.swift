import Foundation

/// The companies (or servers) whose models can answer the assistant's questions, besides the one on the phone.
/// Claude has its own API; the others speak the "chat completions" API that OpenAI introduced and that Mistral,
/// Google Gemini, Azure OpenAI and local servers (Ollama, vLLM…) also offer.
public enum AssistantProvider: String, CaseIterable, Sendable, Identifiable {
    case claude, openAI, mistral, custom

    public var id: String { rawValue }

    public var title: String {
        switch self {
        case .claude: "Claude (Anthropic)"
        case .openAI: "ChatGPT (OpenAI)"
        case .mistral: "Mistral"
        case .custom: "Other (OpenAI-compatible)"
        }
    }

    /// Who receives the questions, for the consent text. The custom server is named by its address instead.
    public var company: String {
        switch self {
        case .claude: "Anthropic"
        case .openAI: "OpenAI"
        case .mistral: "Mistral AI"
        case .custom: "the server you entered"
        }
    }

    /// True for the providers that use the chat completions API.
    public var isOpenAICompatible: Bool { self != .claude }

    /// The address of the API, up to and including its version, for the providers that have one.
    public var defaultBaseURL: String? {
        switch self {
        case .claude: "https://api.anthropic.com/v1"
        case .openAI: "https://api.openai.com/v1"
        case .mistral: "https://api.mistral.ai/v1"
        case .custom: nil
        }
    }

    /// A model to start with. Empty where the app does not know a name that stays valid: the person types one.
    public var defaultModel: String {
        switch self {
        case .claude: AnthropicSettings.defaultModel
        case .mistral: "mistral-large-latest"
        case .openAI, .custom: ""
        }
    }

    /// A local server often needs no key.
    public var keyRequired: Bool { self != .custom }

    /// Where the key is kept in the Keychain (Claude keeps the name it always had).
    public var keyAccount: String { self == .claude ? "anthropic-api-key" : "assistant-key-\(rawValue)" }
}

public enum ProviderEndpoint {
    public enum Problem: Error, LocalizedError, Equatable {
        case empty, notHTTPS, malformed

        public var errorDescription: String? {
            switch self {
            case .empty: "Enter the address of the server."
            case .notHTTPS: "The address must start with https:// (http:// is only accepted for a server on your own network)."
            case .malformed: "This is not a valid address."
            }
        }
    }

    /// The address of the chat completions call, from the API address the person typed (`https://host/v1`).
    /// https is required, so a key is never sent in clear over the internet; plain http is accepted only for this
    /// device, a `.local` name or a private network address, where people run their own servers.
    public static func chatCompletions(base: String) throws -> URL {
        try address(base: base, ending: "/chat/completions")
    }

    /// The address of the list of models the server offers, from the same API address.
    public static func models(base: String) throws -> URL {
        try address(base: base, ending: "/models")
    }

    private static func address(base: String, ending: String) throws -> URL {
        var text = base.trimmingCharacters(in: .whitespacesAndNewlines)
        while text.hasSuffix("/") { text.removeLast() }
        for known in ["/chat/completions", "/models"] where text.hasSuffix(known) { text.removeLast(known.count) }
        guard !text.isEmpty else { throw Problem.empty }
        guard let url = URL(string: text), let scheme = url.scheme?.lowercased(), let host = url.host, !host.isEmpty,
              url.user == nil, url.password == nil, url.query == nil, url.fragment == nil
        else { throw Problem.malformed }
        switch scheme {
        case "https": break
        case "http": guard isLocal(host: host) else { throw Problem.notHTTPS }
        default: throw Problem.notHTTPS
        }
        guard let full = URL(string: text + ending) else { throw Problem.malformed }
        return full
    }

    /// The host of an address as typed (lowercase), or nil when it has none. Consent for a server of the person's own is
    /// tied to this host: another host is another recipient.
    public static func host(of base: String) -> String? {
        let text = base.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let host = URL(string: text)?.host, !host.isEmpty else { return nil }
        return host.lowercased()
    }

    static func isLocal(host: String) -> Bool {
        let name = host.lowercased()
        if name == "localhost" || name == "::1" || name.hasSuffix(".local") { return true }
        let parts = name.split(separator: ".").compactMap { Int($0) }
        guard parts.count == 4, parts.allSatisfy({ (0...255).contains($0) }), name.split(separator: ".").count == 4 else { return false }
        switch (parts[0], parts[1]) {
        case (127, _), (10, _), (192, 168): return true
        case (172, 16...31): return true
        default: return false
        }
    }
}

/// What answers the assistant's questions: nothing chosen yet, the model on the phone, or a provider.
public enum AssistantSource: String, CaseIterable, Sendable, Identifiable {
    case unchosen, onDevice, claude, openAI, mistral, custom

    public var id: String { rawValue }

    /// The company or server behind this source; nil when nothing is chosen or for the model on the phone.
    public var provider: AssistantProvider? {
        switch self {
        case .unchosen, .onDevice: nil
        case .claude: .claude
        case .openAI: .openAI
        case .mistral: .mistral
        case .custom: .custom
        }
    }

    public var title: String {
        switch self {
        case .unchosen: "None"
        case .onDevice: "On this iPhone"
        default: provider?.title ?? ""
        }
    }

    /// The sources a person can pick (not "not chosen yet").
    public static var choices: [AssistantSource] { allCases.filter { $0 != .unchosen } }

    /// The source to start with. A saved choice wins ("apiProvider" was the name of Claude, the only provider, before
    /// there were others). Without one, an earlier Claude setup (a saved key or consent) counts as having chosen Claude;
    /// otherwise the model on the phone when it can run, and nothing when it cannot: the app never picks a company for
    /// the person.
    public static func initial(saved: String?, hasClaudeSetup: Bool, onDeviceAvailable: Bool) -> AssistantSource {
        if let saved {
            if saved == "apiProvider" { return .claude }
            if let known = AssistantSource(rawValue: saved) { return known }
        }
        if hasClaudeSetup { return .claude }
        return onDeviceAvailable ? .onDevice : .unchosen
    }
}
