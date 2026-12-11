package org.bdinetwork.asr.onboarding;

import java.util.List;

import org.jspecify.annotations.Nullable;

/// One entry in an [Evaluation]: the outcome of a single check together with the two [Severity] observations the
/// [OnboardingEvaluator] assigned it (ADR-00024), and the attestations the check read to reach that outcome
/// ([CheckFinding]). Derived on demand and never persisted.
///
/// @apiNote A result carries no grouping of its own. Which [BooleanAttributeId] a check backs is stated by the
///          evaluator's [AttributeRequirement] groups (see the [onboarding decision
///          record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)),
///          where one check may back several decisions at once.
/// @param checkId                   stable identity of the check, e.g. `identifier.present`
/// @param outcome                   outcome of the check
/// @param submitObs                 what a not-good outcome means for the Submit gate
/// @param acceptObs                 what a not-good outcome means for the Accept gate
/// @param messageKey                i18n key of the human message
/// @param defaultMessage            human message to show when no translation resolves
/// @param evidence                  the attestations the check read to reach this outcome
///                                  ([CheckFinding#attestations]): `null` when the check reads none at all, empty when
///                                  it looked and found none, non-empty — in a stable order — when it found some
/// @param restatableByAdmin         whether an administrator may restate this finding
///                                  ([OnboardingCheck#restatableByAdmin]), so a reviewing screen offers her a verdict on
///                                  it
/// @param awaitingStep              the name of the composed enrichment step a `PENDING` or `MISSING` check waits for,
///                                  [#NOT_CONFIGURED] when no composed step can produce what it consumes, and `null`
///                                  when it waits on no step. [OnboardingEvaluator#evaluationOf] always leaves it
///                                  `null`; the service fills it in when it serves the evaluation.
/// @param awaitingStepOutcome       FAILED or TIMED_OUT when the awaited step did so on the latest Enrichment Run, and
///                                  `null` otherwise; the service fills it in alongside `awaitingStep`
/// @param awaitingStepFailureReason why the awaited step FAILED on the latest run, `null` for every other outcome
public record CheckResult(
        String checkId,
        CheckOutcome outcome,
        Severity submitObs,
        Severity acceptObs,
        String messageKey,
        String defaultMessage,
        @Nullable List<AttestationRead> evidence,
        boolean restatableByAdmin,
        @Nullable String awaitingStep,
        EnrichmentRuns.@Nullable StepStatus awaitingStepOutcome,
        @Nullable String awaitingStepFailureReason) {

    /// The [#awaitingStep()] of a check that waits for output no step composed for its country produces.
    public static final String NOT_CONFIGURED = "not-configured";

    /// Creates a result that waits on no enrichment step.
    public CheckResult(
            String checkId,
            CheckOutcome outcome,
            Severity submitObs,
            Severity acceptObs,
            String messageKey,
            String defaultMessage,
            @Nullable List<AttestationRead> evidence,
            boolean restatableByAdmin) {
        this(checkId, outcome, submitObs, acceptObs, messageKey, defaultMessage, evidence, restatableByAdmin, null,
                null,
                null);
    }

    /// Convenience constructor for a check that reads no attestations and whose finding is the register's, not
    /// an administrator's.
    public CheckResult(
            String checkId,
            CheckOutcome outcome,
            Severity submitObs,
            Severity acceptObs,
            String messageKey,
            String defaultMessage) {
        this(checkId, outcome, submitObs, acceptObs, messageKey, defaultMessage, null, false, null, null, null);
    }

    /// Returns this result naming `step` as the one it waits for.
    public CheckResult withAwaitingStep(@Nullable String step) {
        return new CheckResult(checkId, outcome, submitObs, acceptObs, messageKey, defaultMessage, evidence,
                restatableByAdmin, step, awaitingStepOutcome, awaitingStepFailureReason);
    }

    /// Returns this result recording that its awaited step ended `stepOutcome` on the latest Enrichment Run.
    ///
    /// @param failureReason why the step FAILED, null for a timeout
    public CheckResult withAwaitingStepFailure(EnrichmentRuns.StepStatus stepOutcome, @Nullable String failureReason) {
        return new CheckResult(checkId, outcome, submitObs, acceptObs, messageKey, defaultMessage, evidence,
                restatableByAdmin, awaitingStep, stepOutcome, failureReason);
    }

    /// Returns whether this result blocks: the outcome is not good, so the assigned severities take effect.
    public boolean isBlocking() {
        return !outcome.isGood();
    }
}
