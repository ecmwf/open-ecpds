import Testing
@testable import OpenECPDSKit

@Suite("Copying the conversation") struct ConversationTextTests {
    static let turns: [(question: String, answer: String?)] = [
        ("How many destinations?", "There are 12.\n\nEvidence: the overview, 1 read."),
        ("And the stuck ones?", nil),
    ]

    @Test func eachQuestionIsFollowedByItsAnswer() {
        let text = ConversationText.make(Self.turns)
        #expect(text.hasPrefix("You: How many destinations?\n\nAssistant: There are 12."))
        #expect(text.contains("Evidence: the overview, 1 read."))
        #expect(text.contains("\n\n---\n\nYou: And the stuck ones?\n\nAssistant: (no answer yet)"))
    }

    @Test func theEvidenceIsLeftOutWhenItIsHidden() {
        let text = ConversationText.make(Self.turns, showEvidence: false)
        #expect(!text.contains("Evidence"))
        #expect(text.contains("There are 12."))
    }

    @Test func anEmptyConversationIsEmpty() {
        #expect(ConversationText.make([]) == "")
    }
}
