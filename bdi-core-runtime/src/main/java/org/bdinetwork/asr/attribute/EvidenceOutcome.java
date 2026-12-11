package org.bdinetwork.asr.attribute;

/// The outcome of one interactive evidence verification round: [Matched], [Mismatched] or [Abandoned]. The permitted
/// set is closed, so a caller switches over it exhaustively.
///
/// @apiNote A [Mismatched] round is recorded as failure evidence, which is what makes it a guard against fraud and
///          mistakes. What the service records for each
///          case: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public sealed interface EvidenceOutcome
        permits EvidenceOutcome.Matched, EvidenceOutcome.Mismatched, EvidenceOutcome.Abandoned {

    /// The broker proved claims, and the identifier it proved equals the subject.
    record Matched() implements EvidenceOutcome {
    }

    /// The broker proved claims for an identifier other than the subject.
    record Mismatched() implements EvidenceOutcome {
    }

    /// No usable claims came back; the round was abandoned or failed.
    record Abandoned() implements EvidenceOutcome {
    }
}
