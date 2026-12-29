import Foundation
import Testing
@testable import OpenECPDSKit

/// The Claude conversation loop, against a scripted provider and a scripted Monitor.
@Suite struct AssistantTests {
    private func monitor(_ replies: [(Int, String)] = [(200, #"{"transfers":42}"#)]) -> TokenSession {
        let now = Date()
        let store = MemoryStore(Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(10_000)))
        return TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: replies + [(599, "")]).sender)
    }

    private func text(_ answer: String) -> String {
        #"{"stop_reason":"end_turn","content":[{"type":"text","text":"\#(answer)"}]}"#
    }

    private func toolUse(_ calls: [(String, String)]) -> String {
        let blocks = calls.map { #"{"type":"tool_use","id":"\#($0.0)","name":"\#($0.1)","input":{}}"# }.joined(separator: ",")
        return #"{"stop_reason":"tool_use","content":[{"type":"thinking","thinking":"hm","signature":"sig"},\#(blocks)]}"#
    }

    private func ask(_ conversation: AnthropicConversation, key: String = "k", tokens: TokenSession) async -> Result<String, Error> {
        do { return .success(try await conversation.ask("How many?", apiKey: key, model: "m", tokens: tokens, log: { _ in })) }
        catch { return .failure(error) }
    }

    @Test func plainAnswer() async throws {
        let provider = FakeNetwork(script: [(200, text("Fine."))])
        let conversation = AnthropicConversation(send: provider.sender)
        let result = await ask(conversation, tokens: monitor())
        #expect(try result.get() == "Fine.")
        let request = provider.requests[0]
        #expect(request.value(forHTTPHeaderField: "x-api-key") == "k")
        #expect(request.value(forHTTPHeaderField: "anthropic-version") == "2023-06-01")
        #expect(request.value(forHTTPHeaderField: "anthropic-beta") == AnthropicSettings.fallbackBeta)
        let body = FakeNetwork.body(request)
        #expect(body["model"] as? String == "m")
        #expect(body["fallbacks"] as? String == "default")
        #expect(body["temperature"] == nil && body["thinking"] == nil, "removed or default on current models")
    }

    @Test func toolRoundEchoesBlocksAndAnswersAllToolsInOneMessage() async throws {
        let provider = FakeNetwork(script: [(200, toolUse([("a", "get_overview"), ("b", "get_overview"), ("c", "nope")])), (200, text("Done."))])
        let conversation = AnthropicConversation(send: provider.sender)
        let result = await ask(conversation, tokens: monitor([(200, "{}"), (200, "{}")]))
        #expect(try result.get() == "Done.")
        let messages = try #require(FakeNetwork.body(provider.requests[1])["messages"] as? [[String: Any]])
        #expect(messages.count == 3)
        let echoed = try #require(messages[1]["content"] as? [[String: Any]])
        #expect(echoed.first?["type"] as? String == "thinking" && echoed.first?["signature"] as? String == "sig")
        let results = try #require(messages[2]["content"] as? [[String: Any]])
        #expect(messages[2]["role"] as? String == "user")
        #expect(results.count == 3 && results.allSatisfy { $0["type"] as? String == "tool_result" })
        #expect(results[2]["is_error"] as? Bool == true, "an unknown tool is reported to the model, not run")
    }

    @Test func failuresRollTheConversationBack() async {
        let cases: [(Int, String, String)] = [(401, "{}", "keyRejected"), (529, #"{"error":{"message":"busy"}}"#, "api(529"),
                                              (200, #"{"stop_reason":"refusal","content":[]}"#, "refused"), (200, "nonsense", "malformed")]
        for (status, body, expected) in cases {
            let conversation = AnthropicConversation(send: FakeNetwork(script: [(status, body)]).sender)
            let result = await ask(conversation, tokens: monitor())
            guard case let .failure(error) = result else { Issue.record("\(status) should fail"); continue }
            #expect(String(describing: error).contains(expected), "\(status): \(error)")
            #expect(await conversation.messageCount == 0, "rolled back after \(status)")
        }
    }

    @Test func emptyKeyIsRefusedBeforeAnyRequest() async {
        let provider = FakeNetwork(script: [])
        let result = await ask(AnthropicConversation(send: provider.sender), key: "  ", tokens: monitor())
        guard case let .failure(error) = result else { Issue.record("should fail"); return }
        #expect(String(describing: error) == "noKey")
        #expect(provider.requests.isEmpty)
    }

    @Test func endlessToolRequestsStop() async {
        let looping = (0..<20).map { _ in (200, toolUse([("a", "get_overview")])) }
        let provider = FakeNetwork(script: looping)
        let result = await ask(AnthropicConversation(send: provider.sender), tokens: monitor((0..<20).map { _ in (200, "{}") }))
        guard case let .failure(error) = result else { Issue.record("should fail"); return }
        #expect(String(describing: error) == "tooManyToolRounds")
        #expect(provider.requests.count == AnthropicSettings.maxToolRounds)
    }

    @Test func fallbackRejectedByThePlatformIsRetriedWithoutIt() async throws {
        let provider = FakeNetwork(script: [(400, #"{"error":{"message":"unknown field: fallbacks"}}"#), (200, text("ok"))])
        let result = await ask(AnthropicConversation(send: provider.sender), tokens: monitor())
        #expect(try result.get() == "ok")
        #expect(FakeNetwork.body(provider.requests[1])["fallbacks"] == nil)
        #expect(provider.requests[1].value(forHTTPHeaderField: "anthropic-beta") == nil)
    }
}
