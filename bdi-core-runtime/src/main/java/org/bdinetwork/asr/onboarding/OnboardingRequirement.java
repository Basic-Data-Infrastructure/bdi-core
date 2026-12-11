package org.bdinetwork.asr.onboarding;

/// One onboarding requirement of a country: a reusable [OnboardingCheck] paired with the two independent
/// [Severity] observations that country assigns its outcome — `submitObs` for the Submit gate, `acceptObs` for the
/// Accept gate (ADR-00024). A country's onboarding requirements are an ordered list of these, so adding a check to a
/// country adds one requirement, and a check backing both gates states both severities on the one requirement rather
/// than being listed twice.
///
/// @apiNote A check is severity-blind, and this triple is where its outcome gains a meaning. The same check can be
///          mandatory in one country and advisory in another. Which [BooleanAttributeId]s a requirement backs is stated
///          separately, by the evaluator's [AttributeRequirement] groups (see the [onboarding decision
///          record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md))
///          — one requirement may back several decisions.
/// @param submitObs what a not-good outcome of this check means for the Submit gate
/// @param acceptObs what a not-good outcome of this check means for the Accept gate
public record OnboardingRequirement(OnboardingCheck check, Severity submitObs, Severity acceptObs) {

    /// Runs the check against the request once and pairs its finding — the outcome and the attestations it read — with
    /// this requirement's two severities and whether an administrator may restate the finding.
    public CheckResult evaluate(CheckView request) {
        var finding = check.evaluate(request);
        return new CheckResult(check.checkId(), finding.outcome(), submitObs, acceptObs, check.messageKey(),
                check.defaultMessage(), finding.attestations(), check.restatableByAdmin());
    }
}
