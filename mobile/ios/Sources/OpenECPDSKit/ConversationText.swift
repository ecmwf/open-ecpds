import Foundation

/// The conversation as plain text, to copy into a message or a ticket.
public enum ConversationText {
    /// One block per question: "You:" then "Assistant:". An unanswered question says so. The evidence the model wrote is
    /// kept only when it is shown on the screen, so the copy matches what the person saw.
    public static func make(_ turns: [(question: String, answer: String?)], showEvidence: Bool = true) -> String {
        turns.map { turn in
            var block = "You: \(turn.question)\n\nAssistant: "
            if let answer = turn.answer {
                let parts = AnswerEvidence.split(answer)
                block += parts.answer.trimmingCharacters(in: .whitespacesAndNewlines)
                if showEvidence, let evidence = parts.evidence?.trimmingCharacters(in: .whitespacesAndNewlines), !evidence.isEmpty {
                    block += "\n\nEvidence: \(evidence)"
                }
            } else {
                block += "(no answer yet)"
            }
            return block
        }.joined(separator: "\n\n---\n\n")
    }
}
