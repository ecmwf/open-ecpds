import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// The models an OpenAI-compatible server offers (`GET <address>/models`), so a person picks one instead of typing its name.
public enum ModelCatalogue {
    /// The most names kept: a hosted provider can list hundreds.
    public static let maxNames = 500

    /// Asks the server. The key is sent only to that server, and only when there is one (a local server often has none).
    public static func load(base: String, apiKey: String, send: HTTPSender = liveHTTPSender) async throws -> [String] {
        var request = URLRequest(url: try ProviderEndpoint.models(base: base), timeoutInterval: 20)
        request.httpMethod = "GET"
        let key = apiKey.trimmingCharacters(in: .whitespacesAndNewlines)
        if !key.isEmpty { request.setValue("Bearer \(key)", forHTTPHeaderField: "authorization") }
        request.setValue("application/json", forHTTPHeaderField: "accept")
        let (status, data) = try await send(request)
        switch status {
        case 200: return try names(in: data)
        case 401, 403: throw AssistantError.keyRejected
        case 404, 405, 501: throw AssistantError.noModelList
        default: throw AssistantError.api(status, String(decoding: data.prefix(200), as: UTF8.self))
        }
    }

    /// The names in the server's answer, without the models that cannot answer questions, sorted, each once.
    /// Servers answer `{"data":[{"id":…}]}` (OpenAI, Mistral, LM Studio, llama.cpp, Ollama); a few use `models`.
    static func names(in data: Data) throws -> [String] {
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { throw AssistantError.malformed }
        let items = (root["data"] as? [Any]) ?? (root["models"] as? [Any])
        guard let items else { throw AssistantError.malformed }
        var found = Set<String>()
        for item in items {
            let name: String?
            if let text = item as? String { name = text }
            else if let object = item as? [String: Any] { name = (object["id"] as? String) ?? (object["name"] as? String) }
            else { name = nil }
            if let name = name?.trimmingCharacters(in: .whitespacesAndNewlines), !name.isEmpty, name.count <= 200, chats(name) {
                found.insert(name)
            }
        }
        return Array(found.sorted { $0.localizedCaseInsensitiveCompare($1) == .orderedAscending }.prefix(maxNames))
    }

    /// False for names that are plainly not chat models: embeddings, rerankers, speech, images and moderation.
    static func chats(_ name: String) -> Bool {
        let lower = name.lowercased()
        return !["embed", "rerank", "whisper", "tts", "moderation", "dall-e", "text-to-speech"].contains { lower.contains($0) }
    }
}
