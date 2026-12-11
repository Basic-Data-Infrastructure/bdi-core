package org.bdinetwork.asr.onboarding;

/// One admin-facing acceptance decision a country requires before an onboarding request may be approved — e.g. "Valid,
/// registered company" for NL. An [OnboardingEvaluator] declares its own decision set and states, as
/// [AttributeRequirement], which [OnboardingRequirement] checks back each (see the [onboarding decision
/// record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)).
/// Advisory towards the admin's judgement: no service-side decision (submit, approve, reject, send-back) reads an
/// BooleanAttributeId — [Severity] alone is enforced.
///
/// @apiNote A decision may have no backing requirement at all — NL's "Identity of the contact person" is judged by the
///          admin alone (ADR-00032 §4) — and is still declared so it stays discoverable and answerable.
/// @param id           stable identity of the decision, e.g. `valid-registered-company`
/// @param labelKey     i18n key of the human label, by convention `onboarding.evaluation.decision.` followed by the id
/// @param defaultLabel human label to show when no translation resolves
public record BooleanAttributeId(String id, String labelKey, String defaultLabel) {

    public BooleanAttributeId(String id, String defaultLabel) {
        this(id, "onboarding.evaluation.decision." + id, defaultLabel);
    }
}
