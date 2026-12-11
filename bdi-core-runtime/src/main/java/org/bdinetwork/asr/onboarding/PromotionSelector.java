package org.bdinetwork.asr.onboarding;

/// Names one group of an onboarding request's attributes that a [PromotionPolicy] promotes on approve.
///
/// @apiNote Sealed so the resolver's switch over selectors stays exhaustive: a new selector fails to compile there until
///          it is resolved.
public sealed interface PromotionSelector {

    /// Every acceptance decision the request's evaluator declares.
    PromotionSelector ALL_DECISION_ATTRIBUTES = new AllDecisionAttributes();

    /// The identifier whose scheme the intake country's business register issues.
    PromotionSelector PRIMARY_IDENTIFIER = new PrimaryIdentifier();

    /// Every identifier live evidence attests [org.bdinetwork.asr.attribute.AttestationType#DERIVED].
    PromotionSelector DERIVED_IDENTIFIERS = new DerivedIdentifiers();

    /// The selector behind [#ALL_DECISION_ATTRIBUTES].
    record AllDecisionAttributes() implements PromotionSelector {
    }

    /// The selector behind [#PRIMARY_IDENTIFIER].
    record PrimaryIdentifier() implements PromotionSelector {
    }

    /// The selector behind [#DERIVED_IDENTIFIERS].
    record DerivedIdentifiers() implements PromotionSelector {
    }
}
