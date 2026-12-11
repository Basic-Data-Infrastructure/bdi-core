package org.bdinetwork.asr.attribute;

import java.util.Set;

/// A per-(association × country) declaration of what an evidence type may attest (ADR-00032 §7): for each evidence type
/// this catalogue knows, the [AttestationTarget]/Attestation Type pairs that type's accepted evidence may attest.
/// Implementations are CDI beans, resolved per Intake Country the same way as
/// [org.bdinetwork.asr.onboarding.OnboardingEvaluator]: [#supports(String)] decides which catalogues apply, and every
/// applicable catalogue's declarations are unioned by the resolver.
///
/// @apiNote A core-supplied catalogue that ships evidence types every country shares (`AdminJudgement`,
///          `TermsAndConditionsSignature`) supports every country unconditionally, so its declarations always apply
///          alongside whichever country catalogue also claims the country. Where this seam
///          sits: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface EvidenceTypeCatalogue {

    /// Returns whether this catalogue declares attestations for the given Intake Country.
    ///
    /// @param intakeCountry ISO 3166-1 alpha-2 Intake Country, canonical upper case
    boolean supports(String intakeCountry);

    /// The (target, Attestation Type) pairs the given evidence type's accepted evidence may attest, empty when this
    /// catalogue declares nothing for that type.
    Set<AttestationDeclaration> declarationsFor(String evidenceType);

    /// One (target, Attestation Type) pair a catalogue declares for an evidence type.
    ///
    /// @param target          what the attestation is about
    /// @param attestationType one of the [AttestationType] constants
    record AttestationDeclaration(AttestationTarget target, String attestationType) {
    }
}
