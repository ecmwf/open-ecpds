import Testing
@testable import OpenECPDSKit

@Suite("Answer evidence") struct AnswerEvidenceTests {
    @Test func aTrailingEvidenceSectionIsSplitOff() {
        let r = AnswerEvidence.split("Two destinations are late.\n\nEvidence:\n- ecpds_get_overview: 2 late\n- queue of abc")
        #expect(r.answer == "Two destinations are late.")
        #expect(r.evidence == "- ecpds_get_overview: 2 late\n- queue of abc")
    }

    @Test func boldAndHeadingFormsAreRecognised() {
        for head in ["**Evidence:**", "**Evidence**", "## Evidence", "### Evidence:", "evidence:", "Supporting evidence:", "__Evidence__"] {
            let r = AnswerEvidence.split("All good.\n\n\(head)\n- one read")
            #expect(r.answer == "All good." && r.evidence == "- one read", "\(head)")
        }
    }

    @Test func theFirstWordsOnTheHeadingLineAreKept() {
        let r = AnswerEvidence.split("Yes.\nEvidence: the overview shows 0 bad transfers.")
        #expect(r.evidence == "the overview shows 0 bad transfers.")
    }

    @Test func theWordInsideASentenceIsNotAHeading() {
        let text = "There is no evidence of failures.\nThe evidence is clear."
        #expect(AnswerEvidence.split(text) == SplitAnswer(answer: text, evidence: nil))
    }

    @Test func nothingIsSplitWhenThereIsNoAnswerBeforeOrNoEvidenceAfter() {
        let a = "Evidence:\n- only this"
        #expect(AnswerEvidence.split(a) == SplitAnswer(answer: a, evidence: nil))
        let b = "Fine.\nEvidence:"
        #expect(AnswerEvidence.split(b) == SplitAnswer(answer: b, evidence: nil))
    }

    @Test func otherWordingsCountOnlyAsHeadings() {
        for head in ["Sources:", "**Sources:**", "**Sources**", "Based on:", "## Sources:"] {
            let r = AnswerEvidence.split("Two are late.\n\n\(head)\n- overview")
            #expect(r.answer == "Two are late." && r.evidence == "- overview", "\(head)")
        }
        for sentence in ["Based on the overview, two are late.", "Sources of failures vary.", "Basis for this is unclear."] {
            #expect(AnswerEvidence.split("Fine.\n\(sentence)") == SplitAnswer(answer: "Fine.\n\(sentence)", evidence: nil), Comment(rawValue: sentence))
        }
    }

    @Test func theLastHeadingWinsAndNoEvidenceIsLeftAlone() {
        let r = AnswerEvidence.split("Evidence of this:\nx\nDone.\n\nEvidence:\n- real")
        #expect(r.evidence == "- real" && r.answer.hasSuffix("Done."))
        #expect(AnswerEvidence.split("Just an answer.") == SplitAnswer(answer: "Just an answer.", evidence: nil))
    }
}
