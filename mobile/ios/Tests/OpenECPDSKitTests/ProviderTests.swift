import Foundation
import Testing
@testable import OpenECPDSKit

/// The chat completions conversation (OpenAI, Mistral, compatible servers), against a scripted provider and Monitor.
@Suite struct OpenAICompatibleTests {
    private let url = URL(string: "https://api.example.com/v1/chat/completions")!

    private func monitor(_ replies: [(Int, String)] = [(200, #"{"transfers":42}"#)]) -> TokenSession {
        let now = Date()
        let store = MemoryStore(Credentials(token: "pat", issuedAt: now, expiresAt: now.addingTimeInterval(10_000)))
        return TokenSession(baseURL: testBase, store: store, transport: FakeNetwork(script: replies + [(599, "")]).sender)
    }

    private func answer(_ text: String, finish: String = "stop") -> String {
        #"{"choices":[{"finish_reason":"\#(finish)","message":{"role":"assistant","content":"\#(text)"}}]}"#
    }

    private func toolCalls(_ calls: [(String, String, String)]) -> String {
        let list = calls.map {
            #"{"id":"\#($0.0)","type":"function","function":{"name":"\#($0.1)","arguments":"\#($0.2)"}}"#
        }.joined(separator: ",")
        return #"{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,"tool_calls":[\#(list)]}}]}"#
    }

    private func ask(_ conversation: OpenAICompatibleConversation, key: String = "k", model: String = "m",
                     tokens: TokenSession) async -> Result<String, Error> {
        do { return .success(try await conversation.ask("How many?", url: url, apiKey: key, model: model, tokens: tokens, log: { _ in })) }
        catch { return .failure(error) }
    }

    @Test func plainAnswerSendsBearerKeySystemPromptAndTools() async throws {
        let provider = FakeNetwork(script: [(200, answer("Fine."))])
        let result = await ask(OpenAICompatibleConversation(send: provider.sender), tokens: monitor())
        #expect(try result.get() == "Fine.")
        let request = provider.requests[0]
        #expect(request.url == url)
        #expect(request.value(forHTTPHeaderField: "authorization") == "Bearer k")
        let body = FakeNetwork.body(request)
        #expect(body["model"] as? String == "m")
        let messages = try #require(body["messages"] as? [[String: Any]])
        #expect(messages.first?["role"] as? String == "system" && messages.last?["role"] as? String == "user")
        let tools = try #require(body["tools"] as? [[String: Any]])
        #expect(tools.count == ToolCatalogue.all.count && tools.allSatisfy { $0["type"] as? String == "function" })
        #expect(body["max_tokens"] == nil && body["max_completion_tokens"] == nil, "providers disagree on the name, so none is sent")
    }

    @Test func aLocalServerNeedsNoKey() async throws {
        let provider = FakeNetwork(script: [(200, answer("Fine."))])
        let result = await ask(OpenAICompatibleConversation(send: provider.sender), key: "", tokens: monitor())
        #expect(try result.get() == "Fine.")
        #expect(provider.requests[0].value(forHTTPHeaderField: "authorization") == nil)
    }

    @Test func toolRoundAnswersEachCallWithItsId() async throws {
        let provider = FakeNetwork(script: [
            (200, toolCalls([("c1", "ecpds_get_overview", "{}"), ("c2", "ecpds_get_overview", ""), ("c3", "nope", "{}")])),
            (200, answer("Done.")),
        ])
        let result = await ask(OpenAICompatibleConversation(send: provider.sender), tokens: monitor([(200, "{}"), (200, "{}")]))
        #expect(try result.get() == "Done.")
        let messages = try #require(FakeNetwork.body(provider.requests[1])["messages"] as? [[String: Any]])
        // system, user, assistant (with its calls, content null), three tool messages
        #expect(messages.count == 6)
        #expect(messages[2]["role"] as? String == "assistant" && (messages[2]["tool_calls"] as? [Any])?.count == 3)
        let tools = messages[3...]
        #expect(tools.allSatisfy { $0["role"] as? String == "tool" })
        #expect(tools.map { $0["tool_call_id"] as? String } == ["c1", "c2", "c3"])
        #expect((tools.last?["content"] as? String)?.hasPrefix("Error:") == true, "an unknown tool is reported, not run")
    }

    @Test func badArgumentsAreReportedToTheModel() async throws {
        let provider = FakeNetwork(script: [
            (200, toolCalls([("c1", "ecpds_list_destinations", "not json"), ("c2", "ecpds_list_destinations", #"{\"minQueued\":0}"#)])),
            (200, answer("Ok.")),
        ])
        let result = await ask(OpenAICompatibleConversation(send: provider.sender), tokens: monitor([]))
        #expect(try result.get() == "Ok.")
        let messages = try #require(FakeNetwork.body(provider.requests[1])["messages"] as? [[String: Any]])
        let replies = messages.filter { $0["role"] as? String == "tool" }.compactMap { $0["content"] as? String }
        #expect(replies.count == 2 && replies.allSatisfy { $0.hasPrefix("Error:") }, "\(replies)")
    }

    @Test func partsContentIsJoined() {
        let parts: [[String: Any]] = [["type": "text", "text": "a"], ["type": "image", "x": 1], ["type": "text", "text": "b"]]
        #expect(OpenAICompatibleConversation.text(of: parts) == "a\nb")
        #expect(OpenAICompatibleConversation.text(of: "plain") == "plain" && OpenAICompatibleConversation.text(of: nil) == "")
    }

    @Test func failuresRollTheConversationBack() async {
        let cases: [(Int, String, String)] = [
            (401, "{}", "keyRejected"), (403, "{}", "keyRejected"),
            (429, #"{"error":{"message":"slow down"}}"#, "api(429"),
            (200, #"{"choices":[{"finish_reason":"content_filter","message":{"content":null}}]}"#, "refused"),
            (200, #"{"choices":[{"finish_reason":"stop","message":{"content":null,"refusal":"No."}}]}"#, "refused"),
            (200, "nonsense", "malformed"), (200, #"{"choices":[]}"#, "malformed"),
        ]
        for (status, body, expected) in cases {
            let conversation = OpenAICompatibleConversation(send: FakeNetwork(script: [(status, body)]).sender)
            let result = await ask(conversation, tokens: monitor())
            guard case let .failure(error) = result else { Issue.record("\(status) should fail"); continue }
            #expect(String(describing: error).contains(expected), "\(status): \(error)")
            #expect(await conversation.messageCount == 0, "rolled back after \(status)")
        }
    }

    @Test func aModelNameIsRequiredAndNothingIsSentWithout() async {
        let provider = FakeNetwork(script: [])
        let result = await ask(OpenAICompatibleConversation(send: provider.sender), model: "  ", tokens: monitor())
        guard case let .failure(error) = result, case AssistantError.noModel = error else { Issue.record("expected noModel"); return }
        #expect(provider.requests.isEmpty)
    }

    @Test func aLongAnswerIsMarkedAndFollowUpsKeepTheHistory() async throws {
        let provider = FakeNetwork(script: [(200, answer("Part.", finish: "length")), (200, answer("Next."))])
        let conversation = OpenAICompatibleConversation(send: provider.sender)
        let first = try await ask(conversation, tokens: monitor()).get()
        #expect(first.hasPrefix("Part.") && first.contains("length limit"))
        _ = await ask(conversation, tokens: monitor())
        let messages = try #require(FakeNetwork.body(provider.requests[1])["messages"] as? [[String: Any]])
        #expect(messages.count == 4, "system, question, answer, second question")
    }
}

@Suite struct ProviderDefinitionTests {
    @Test func toolsAreGivenInTheFunctionFormat() throws {
        let definitions = ToolCatalogue.openAIDefinitions()
        #expect(definitions.count == ToolCatalogue.apiDefinitions().count)
        let first = try #require(definitions.first?["function"] as? [String: Any])
        #expect(first["name"] is String && first["description"] is String)
        let parameters = try #require(first["parameters"] as? [String: Any])
        #expect(parameters["type"] as? String == "object")
    }

    @Test func providersHaveDistinctKeysAndOnlyClaudeIsNotCompatible() {
        #expect(Set(AssistantProvider.allCases.map(\.keyAccount)).count == AssistantProvider.allCases.count)
        #expect(AssistantProvider.claude.keyAccount == "anthropic-api-key", "the saved Claude key stays valid")
        #expect(AssistantProvider.allCases.filter(\.isOpenAICompatible).count == 3)
        #expect(AssistantProvider.custom.keyRequired == false && AssistantProvider.openAI.keyRequired)
        #expect(AssistantProvider.custom.defaultBaseURL == nil && AssistantProvider.mistral.defaultModel == "mistral-large-latest")
    }

    @Test func presetAddressesAreAcceptedAndEndInChatCompletions() throws {
        for provider in AssistantProvider.allCases where provider.isOpenAICompatible {
            guard let base = provider.defaultBaseURL else { continue }
            #expect(try ProviderEndpoint.chatCompletions(base: base).absoluteString == base + "/chat/completions")
        }
    }

    @Test func addressesNeedHTTPSExceptOnOwnNetwork() throws {
        func url(_ s: String) throws -> String { try ProviderEndpoint.chatCompletions(base: s).absoluteString }
        #expect(try url(" https://api.example.com/v1/ ") == "https://api.example.com/v1/chat/completions")
        #expect(try url("https://api.example.com/v1/chat/completions") == "https://api.example.com/v1/chat/completions")
        for local in ["http://localhost:11434/v1", "http://192.168.1.20:8000/v1", "http://10.1.2.3/v1",
                      "http://172.20.0.5/v1", "http://127.0.0.1:1234/v1", "http://mac.local:8080/v1"] {
            #expect(throws: Never.self) { try ProviderEndpoint.chatCompletions(base: local) }
        }
        for remote in ["http://api.example.com/v1", "http://172.40.0.1/v1", "http://8.8.8.8/v1", "ftp://x.example.com/v1",
                       "http://192.168.1.1.example.com/v1"] {
            #expect(throws: ProviderEndpoint.Problem.notHTTPS, Comment(rawValue: remote)) { try ProviderEndpoint.chatCompletions(base: remote) }
        }
        #expect(throws: ProviderEndpoint.Problem.empty) { try ProviderEndpoint.chatCompletions(base: "  /") }
        for bad in ["https://", "not a url", "https://user:pw@x.example.com/v1", "https://x.example.com/v1?key=1", "https://x.example.com/v1#f"] {
            #expect(throws: ProviderEndpoint.Problem.malformed, Comment(rawValue: bad)) { try ProviderEndpoint.chatCompletions(base: bad) }
        }
    }
}

@Suite struct AssistantSourceTests {
    @Test func aSavedChoiceWins() {
        for source in AssistantSource.allCases {
            #expect(AssistantSource.initial(saved: source.rawValue, hasClaudeSetup: false, onDeviceAvailable: true) == source)
        }
        #expect(AssistantSource.initial(saved: "apiProvider", hasClaudeSetup: false, onDeviceAvailable: false) == .claude,
                "the name Claude had before there were other providers")
    }

    @Test func nothingIsChosenForThePersonWhenThePhoneCannotAnswer() {
        #expect(AssistantSource.initial(saved: nil, hasClaudeSetup: false, onDeviceAvailable: false) == .unchosen)
        #expect(AssistantSource.initial(saved: "garbage", hasClaudeSetup: false, onDeviceAvailable: false) == .unchosen)
        #expect(AssistantSource.initial(saved: nil, hasClaudeSetup: false, onDeviceAvailable: true) == .onDevice)
    }

    @Test func anEarlierClaudeSetupCountsAsAChoice() {
        #expect(AssistantSource.initial(saved: nil, hasClaudeSetup: true, onDeviceAvailable: false) == .claude)
        #expect(AssistantSource.initial(saved: nil, hasClaudeSetup: true, onDeviceAvailable: true) == .claude)
    }

    @Test func choicesLeaveOutNotChosenAndProvidersMatch() {
        #expect(!AssistantSource.choices.contains(.unchosen) && AssistantSource.choices.count == 5)
        #expect(AssistantSource.unchosen.provider == nil && AssistantSource.onDevice.provider == nil)
        #expect(AssistantSource.choices.compactMap(\.provider).count == AssistantProvider.allCases.count)
        #expect(AssistantSource.claude.title == AssistantProvider.claude.title)
    }
}

@Suite struct ConsentHostTests {
    @Test func theHostIsWhatConsentIsTiedTo() {
        #expect(ProviderEndpoint.host(of: " https://LLM.Example.com:8443/v1 ") == "llm.example.com")
        #expect(ProviderEndpoint.host(of: "http://192.168.1.20:8000/v1") == "192.168.1.20")
        #expect(ProviderEndpoint.host(of: "") == nil && ProviderEndpoint.host(of: "not a url") == nil)
        #expect(ProviderEndpoint.host(of: "https://a.example.com/v1") != ProviderEndpoint.host(of: "https://b.example.com/v1"))
    }
}
