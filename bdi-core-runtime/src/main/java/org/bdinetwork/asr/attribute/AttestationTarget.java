package org.bdinetwork.asr.attribute;

import org.bdinetwork.asr.common.SchemeUri;

/// What an [EvidenceTypeCatalogue] declaration names as attested (ADR-00032 §3): one Legal Entity Identifier scheme,
/// one Onboarding Decision Attribute id, or — for an evidence type whose backed attribute varies per record rather than
/// being fixed by the type itself — any identifier or any decision attribute.
public sealed interface AttestationTarget {

    /// One Legal Entity Identifier scheme, e.g. the KvK scheme `urn:iso6523:0106`.
    record IdentifierScheme(SchemeUri scheme) implements AttestationTarget {
    }

    /// Any Legal Entity Identifier, whatever its scheme — the target an uploaded mandate names is whichever identifier
    /// of the request it was uploaded against, not one scheme fixed by the evidence type.
    record AnyIdentifierScheme() implements AttestationTarget {
    }

    /// One Onboarding Decision Attribute, named by its stable id, e.g.
    /// [org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute#TERMS_AND_CONDITIONS_ACCEPTED].
    record DecisionAttribute(String id) implements AttestationTarget {
    }

    /// Any Onboarding Decision Attribute — the target an [EvidenceTypes#ADMIN_JUDGEMENT] row names is whichever check's
    /// id it was recorded against, not one fixed by the evidence type.
    record AnyDecisionAttribute() implements AttestationTarget {
    }

    static AttestationTarget identifierScheme(SchemeUri scheme) {
        return new IdentifierScheme(scheme);
    }

    static AttestationTarget anyIdentifierScheme() {
        return new AnyIdentifierScheme();
    }

    static AttestationTarget decisionAttribute(String id) {
        return new DecisionAttribute(id);
    }

    static AttestationTarget anyDecisionAttribute() {
        return new AnyDecisionAttribute();
    }
}
