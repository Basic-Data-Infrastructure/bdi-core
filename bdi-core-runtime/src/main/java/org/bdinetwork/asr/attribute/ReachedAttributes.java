package org.bdinetwork.asr.attribute;

import java.util.Collection;
import java.util.List;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;

/// The attributes of one owning aggregate, such as an onboarding request, whose evidence a caller may act on: its
/// identifiers and its decision attributes.
///
/// @apiNote The owner resolves which attributes it reaches and hands them in, so the attribute module never reaches into
///          the owner to find them itself.
/// @param identifiers        the identifiers whose evidence the caller may act on
/// @param decisionAttributes the decision attributes whose evidence the caller may act on
public record ReachedAttributes(
        Collection<LegalEntityIdentifier> identifiers,
        Collection<OnboardingDecisionAttribute> decisionAttributes) {

    /// Copies both collections into unmodifiable lists.
    public ReachedAttributes {
        identifiers = List.copyOf(identifiers);
        decisionAttributes = List.copyOf(decisionAttributes);
    }
}
