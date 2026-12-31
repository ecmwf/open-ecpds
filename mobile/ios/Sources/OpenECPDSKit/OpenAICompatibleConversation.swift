import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// A conversation with a "chat completions" API (OpenAI, Mistral, Gemini's compatible endpoint, local servers) using
/// the same read-only tools as the Claude conversation. It holds the messages in this API's format, so each turn only
/// appends; a failure puts the conversation back where it was before the question.
public actor OpenAICompatibleConversation {
    private var messages: [[String: Any]] = []
    private let send: HTTPSender

    public init(send: @escaping HTTPSender = liveHTTPSender) {
        self.send = send
    }

    public func reset() { messages = [] }

    public var messageCount: Int { messages.count }

    /// `url` is the chat completions address (see `ProviderEndpoint`); `apiKey` may be empty for a local server.
    public func ask(_ question: String, url: URL, apiKey: String, model: String, tokens: TokenSession,
                    config: AssistantConfig? = nil, names: NameBook? = nil,
                    log: @Sendable (String) async -> Void) async throws -> String {
        let key = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        let model = model.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !model.isEmpty else { throw AssistantError.noModel }
        let checkpoint = messages.count
        messages.append(["role": "user", "content": question])
        let system = AnthropicSettings.withTime(config?.systemPrompt ?? AnthropicSettings.instructions)
        let rounds = max(1, min(config?.limits?.toolCallsPerReply ?? AnthropicSettings.maxToolRounds, 20))
        let resultLimit = max(1000, min(config?.limits?.resultBytes ?? 32_768, 100_000))
        do {
            for _ in 0..<rounds {
                let reply = try await roundTrip(url: url, apiKey: key, model: model, system: system)
                guard let choice = (reply["choices"] as? [[String: Any]])?.first,
                      let message = choice["message"] as? [String: Any] else { throw AssistantError.malformed }
                let finish = choice["finish_reason"] as? String
                if finish == "content_filter" || (message["refusal"] as? String)?.isEmpty == false { throw AssistantError.refused }
                messages.append(Self.assistantMessage(message))
                let calls = message["tool_calls"] as? [[String: Any]] ?? []
                if !calls.isEmpty {
                    for call in calls {
                        let id = call["id"] as? String ?? ""
                        let function = call["function"] as? [String: Any] ?? [:]
                        let name = function["name"] as? String ?? ""
                        let result = await run(name: name, arguments: function["arguments"], tokens: tokens,
                                               limit: resultLimit, names: names, log: log)
                        messages.append(["role": "tool", "tool_call_id": id, "content": result])
                    }
                    continue
                }
                let text = Self.text(of: message["content"])
                if finish == "length" { return text + "\n[The answer reached the length limit.]" }
                return text.isEmpty ? "(The model gave no text answer.)" : text
            }
            throw AssistantError.tooManyToolRounds
        } catch {
            messages.removeSubrange(checkpoint...)
            throw error
        }
    }

    /// Runs one tool the model asked for. A bad call is reported back to the model, not run; only a revoked token stops.
    private func run(name: String, arguments: Any?, tokens: TokenSession, limit: Int, names: NameBook?,
                     log: @Sendable (String) async -> Void) async -> String {
        var shown = ""
        do {
            let input = try Self.arguments(arguments)
            shown = AnthropicSettings.describe(input)
            let path = try ToolCatalogue.path(forTool: name, input: input)
            let text = try await ToolCatalogue.fetch(path, tokens: tokens, limit: limit)
            names?.learn(from: text)
            await log("\(name)\(shown): \(text.count) characters")
            return text
        } catch {
            await log("\(name)\(shown): failed (\(error.localizedDescription))")
            return "Error: \(error.localizedDescription)"
        }
    }

    /// The arguments come as a JSON text; an empty text means none.
    static func arguments(_ raw: Any?) throws -> [String: Any] {
        if let object = raw as? [String: Any] { return object }
        guard let text = raw as? String, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return [:] }
        guard let object = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [String: Any] else {
            throw ToolError.invalid("the arguments are not a JSON object")
        }
        return object
    }

    /// The message as the API wants it back: content may be null when there are tool calls.
    private static func assistantMessage(_ message: [String: Any]) -> [String: Any] {
        var kept: [String: Any] = ["role": "assistant"]
        kept["content"] = message["content"] ?? NSNull()
        if let calls = message["tool_calls"] as? [[String: Any]], !calls.isEmpty { kept["tool_calls"] = calls }
        return kept
    }

    /// Content is a text, or (Mistral, some servers) a list of parts.
    static func text(of content: Any?) -> String {
        if let text = content as? String { return text }
        if let parts = content as? [[String: Any]] {
            return parts.compactMap { ($0["type"] as? String) == "text" ? $0["text"] as? String : nil }.joined(separator: "\n")
        }
        return ""
    }

    private func roundTrip(url: URL, apiKey: String, model: String, system: String) async throws -> [String: Any] {
        let body: [String: Any] = [
            "model": model,
            "messages": [["role": "system", "content": system]] + messages,
            "tools": ToolCatalogue.openAIDefinitions(),
        ]
        var request = URLRequest(url: url, timeoutInterval: 180)
        request.httpMethod = "POST"
        if !apiKey.isEmpty { request.setValue("Bearer \(apiKey)", forHTTPHeaderField: "authorization") }
        request.setValue("application/json", forHTTPHeaderField: "content-type")
        request.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (status, data) = try await send(request)
        if status == 200 {
            guard let reply = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { throw AssistantError.malformed }
            return reply
        }
        if status == 401 || status == 403 { throw AssistantError.keyRejected }
        throw AssistantError.api(status, Self.errorMessage(data))
    }

    private static func errorMessage(_ data: Data) -> String {
        if let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            if let error = json["error"] as? [String: Any], let message = error["message"] as? String { return String(message.prefix(300)) }
            if let message = json["message"] as? String { return String(message.prefix(300)) }
        }
        return String(decoding: data.prefix(200), as: UTF8.self)
    }
}
