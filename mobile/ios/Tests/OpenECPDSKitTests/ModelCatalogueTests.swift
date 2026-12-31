import Foundation
import Testing
@testable import OpenECPDSKit

@Suite("Model catalogue") struct ModelCatalogueTests {
    static let lmStudio = #"""
    {"data":[{"id":"google/gemma-4-12b-qat","object":"model"},{"id":"google/gemma-4-e4b","object":"model"},
             {"id":"text-embedding-nomic-embed-text-v1.5","object":"model"}],"object":"list"}
    """#

    @Test func theAddressIsBuiltFromTheApiAddress() throws {
        #expect(try ProviderEndpoint.models(base: "https://api.openai.com/v1").absoluteString == "https://api.openai.com/v1/models")
        #expect(try ProviderEndpoint.models(base: "http://192.168.0.253:1234/v1/").absoluteString == "http://192.168.0.253:1234/v1/models")
        #expect(try ProviderEndpoint.models(base: "http://mac.local:19381/v1/chat/completions").absoluteString == "http://mac.local:19381/v1/models")
        #expect(throws: ProviderEndpoint.Problem.self) { try ProviderEndpoint.models(base: "http://example.com/v1") }
        #expect(throws: ProviderEndpoint.Problem.self) { try ProviderEndpoint.models(base: "") }
        #expect(try ProviderEndpoint.chatCompletions(base: "https://h/v1/models").absoluteString == "https://h/v1/chat/completions")
    }

    @Test func chatModelsAreListedSortedAndEmbeddingsLeftOut() async throws {
        let net = FakeNetwork(script: [(200, Self.lmStudio)])
        let names = try await ModelCatalogue.load(base: "http://192.168.0.253:1234/v1", apiKey: "", send: net.sender)
        #expect(names == ["google/gemma-4-12b-qat", "google/gemma-4-e4b"])
        let request = try #require(net.requests.first)
        #expect(request.httpMethod == "GET" && request.value(forHTTPHeaderField: "authorization") == nil, "no key, no header")
    }

    @Test func theKeyIsSentWhenThereIsOne() async throws {
        let net = FakeNetwork(script: [(200, Self.lmStudio)])
        _ = try await ModelCatalogue.load(base: "https://api.mistral.ai/v1", apiKey: " secret ", send: net.sender)
        #expect(net.requests.first?.value(forHTTPHeaderField: "authorization") == "Bearer secret")
    }

    @Test func otherShapesAreRead() throws {
        let names = try ModelCatalogue.names(in: Data(#"{"models":[{"name":"b"},"a",{"id":"a"},{"id":""},{"object":"x"}]}"#.utf8))
        #expect(names == ["a", "b"], "each once, sorted")
        #expect(throws: AssistantError.self) { try ModelCatalogue.names(in: Data("[]".utf8)) }
        #expect(throws: AssistantError.self) { try ModelCatalogue.names(in: Data("nope".utf8)) }
    }

    @Test func failuresAreExplained() async {
        for (status, text) in [(401, "key"), (403, "key"), (404, "list"), (500, "answered 500")] {
            let net = FakeNetwork(script: [(status, "{}")])
            do {
                _ = try await ModelCatalogue.load(base: "https://h/v1", apiKey: "k", send: net.sender)
                Issue.record("\(status) should fail")
            } catch {
                #expect(error.localizedDescription.lowercased().contains(text), "\(status): \(error.localizedDescription)")
            }
        }
    }

    @Test func aHugeListIsCut() throws {
        let items = (0..<900).map { #"{"id":"model-\#($0)"}"# }.joined(separator: ",")
        let names = try ModelCatalogue.names(in: Data(#"{"data":[\#(items)]}"#.utf8))
        #expect(names.count == ModelCatalogue.maxNames)
    }
}
