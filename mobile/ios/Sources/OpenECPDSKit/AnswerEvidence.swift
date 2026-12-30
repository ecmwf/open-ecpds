import Foundation

/// An answer split in what the person reads and the evidence the model wrote after it ("Evidence: …", as the server's
/// prompt asks for), so the app can keep the evidence in a pill instead of in the middle of the answer.
public struct SplitAnswer: Equatable, Sendable {
    public let answer: String
    /// The evidence section without its heading, nil when the model wrote none.
    public let evidence: String?
}

public enum AnswerEvidence {
    /// A line made of the word Evidence, as a heading or in bold, with or without a colon, then maybe the first words.
    /// Other wordings models use ("Sources:", "Based on:") count only with their colon, so a sentence that starts
    /// with them stays in the answer.
    private static let headings: [NSRegularExpression] = [
        #"^[ \t]*(?:#{1,6}[ \t]*)?(?:\*\*|__)?[ \t]*(?:supporting[ \t]+)?evidence(?:[ \t]+used)?[ \t]*:?[ \t]*(?:\*\*|__)?[ \t]*:?[ \t]*(.*)$"#,
        #"^[ \t]*(?:#{1,6}[ \t]*)?(?:\*\*|__)?[ \t]*(?:sources?|based[ \t]+on|data[ \t]+used|basis)[ \t]*:[ \t]*(?:\*\*|__)?[ \t]*(.*)$"#,
        #"^[ \t]*(?:#{1,6}[ \t]*)?(?:\*\*|__)[ \t]*(?:sources?|based[ \t]+on|data[ \t]+used|basis)[ \t]*(?:\*\*|__)[ \t]*:?[ \t]*(.*)$"#,
    ].map { try! NSRegularExpression(pattern: $0, options: [.anchorsMatchLines, .caseInsensitive]) }

    /// Splits at the last Evidence heading. A heading with nothing before it is left alone: then it is the answer.
    public static func split(_ text: String) -> SplitAnswer {
        let whole = NSRange(text.startIndex..., in: text)
        let found = headings.compactMap { $0.matches(in: text, range: whole).last }
        guard let match = found.max(by: { $0.range.location < $1.range.location }),
              let start = Range(match.range, in: text),
              let rest = Range(match.range(at: 1), in: text) else { return SplitAnswer(answer: text, evidence: nil) }
        let before = String(text[..<start.lowerBound]).trimmingCharacters(in: .whitespacesAndNewlines)
        let first = String(text[rest])
        let after = String(text[start.upperBound...])
        let evidence = (first + after).trimmingCharacters(in: .whitespacesAndNewlines)
        guard !before.isEmpty, !evidence.isEmpty else { return SplitAnswer(answer: text, evidence: nil) }
        return SplitAnswer(answer: before, evidence: evidence)
    }
}
