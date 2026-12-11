package org.bdinetwork.asr.onboarding.dto;

import java.util.List;
import java.util.Map;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.common.Rollup;
import org.bdinetwork.asr.onboarding.AttestationRead;
import org.bdinetwork.asr.onboarding.AttributeRequirement;
import org.bdinetwork.asr.onboarding.CheckOutcome;
import org.bdinetwork.asr.onboarding.CheckResult;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.bdinetwork.asr.onboarding.Severity;
import org.jspecify.annotations.Nullable;

/// The wire view of a request's live [Evaluation]: the full ordered checklist, the single server-derived
/// [Rollup] stoplight, and the country's [AttributeRequirement] groups. Serves both the applicant checklist and the
/// admin approve screen. Every read recomputes it from the resolved evaluator, so it carries no id, version or timestamp
/// of its own.
///
/// @param checks                the check results in the evaluator's requirements order, each appearing once however
///                              many decisions it backs
/// @param attributeRequirements the country's full acceptance-decision set in the evaluator's order, each carrying its
///                              own backing checks and its own suggested rollup — so a client renders the grouping and
///                              its lights straight from this response, including a decision with no backing check at
///                              all. Advisory only: no service-side decision reads it.
public record EvaluationResp(
        Rollup rollup,
        List<CheckResultResp> checks,
        List<AttributeRequirementResp> attributeRequirements) {

    /// One row of the checklist: a [CheckResult] flattened for the wire.
    ///
    /// @param checkId                   stable identity of the check, the diff key across enrichment runs
    /// @param outcome                   what the check found
    /// @param submitObs                 what a not-good outcome means for the Submit gate
    /// @param acceptObs                 what a not-good outcome means for the Accept gate — exposed directly, so a
    ///                                  client never reconstructs it by re-scanning `attributeRequirements`
    /// @param messageKey                i18n key for the human message
    /// @param defaultMessage            human message used when no translation resolves
    /// @param overridableAtApproval     whether an admin's approve-time override clears this check's block, given the
    ///                                  resolved country's override ceiling
    ///                                  ([Evaluation#overridableAtApproval]). Reflects the country's composition, not
    ///                                  the outcome, so it is true on a good check too.
    /// @param evidence                  the attestations the check read to reach this outcome, each with its evidence id
    ///                                  and the support it gave
    ///                                  ([org.bdinetwork.asr.onboarding.CheckFinding#attestations]): `null` when the
    ///                                  check reads none at all, empty when it looked and found none, non-empty when it
    ///                                  found some
    /// @param restatableByAdmin         whether an admin may restate this finding — a verdict on the evidence the check
    ///                                  reads, or a judgement keyed by its check id — so a reviewing screen offers her
    ///                                  the action instead of a read-only register fact. A fixed property of the check
    ///                                  ([org.bdinetwork.asr.onboarding.OnboardingCheck#restatableByAdmin]), independent
    ///                                  of both outcome and severity, and so a different question from
    ///                                  `overridableAtApproval`: that one asks whether the country's ceiling lets a
    ///                                  *blocking* outcome be waved through at Accept, this one asks whose finding it is
    /// @param awaitingStep              the enrichment step a `PENDING` or `MISSING` check waits for, `not-configured`
    ///                                  when no step composed for the request's country produces what it consumes, and
    ///                                  null when it waits on no step. Null for every check when the reader is not an
    ///                                  admin.
    /// @param awaitingStepOutcome       `FAILED` or `TIMED_OUT` when the awaited step did so on the latest Enrichment
    ///                                  Run, null otherwise and for every check when the reader is not an admin. The
    ///                                  check's own `outcome` stays what the check found.
    /// @param awaitingStepFailureReason why the awaited step FAILED on the latest run, null for every other outcome and
    ///                                  when the reader is not an admin
    public record CheckResultResp(
            String checkId,
            CheckOutcome outcome,
            Severity submitObs,
            Severity acceptObs,
            String messageKey,
            String defaultMessage,
            boolean overridableAtApproval,
            @Nullable List<AttestationRead> evidence,
            boolean restatableByAdmin,
            @Nullable String awaitingStep,
            @Nullable String awaitingStepOutcome,
            @Nullable String awaitingStepFailureReason) {

        static CheckResultResp from(
                Evaluation evaluation,
                CheckResult result,
                Severity approvalOverrideCeiling,
                boolean admin) {
            var stepOutcome = result.awaitingStepOutcome();
            return new CheckResultResp(result.checkId(), result.outcome(), result.submitObs(), result.acceptObs(),
                    result.messageKey(), result.defaultMessage(),
                    evaluation.overridableAtApproval(result, approvalOverrideCeiling), result.evidence(),
                    result.restatableByAdmin(), admin ? result.awaitingStep() : null,
                    admin && stepOutcome != null ? stepOutcome.name() : null,
                    admin ? result.awaitingStepFailureReason() : null);
        }
    }

    /// One acceptance decision with the checks backing it: an [AttributeRequirement] group flattened for the wire,
    /// resolved against the evaluation the group belongs to.
    ///
    /// @param id               stable identity of the decision
    /// @param labelKey         i18n key for the human label
    /// @param defaultLabel     human label used when no translation resolves
    /// @param suggestedRollup  the backend's advisory stoplight for this decision, absent for a decision with no backing
    ///                         check — there is nothing to suggest from
    /// @param checks           this decision's own backing checks in their requirement order; a check shared with
    ///                         another decision appears under both
    /// @param validationStatus how the reviewing admin answered this decision: the decision attribute's own validation
    ///                         status, [Status#Pending] while unanswered and [Status#Verified] or [Status#Rejected] once
    ///                         answered. Independent of `suggestedRollup`: the suggestion is the backend's, this is the
    ///                         admin's, and the two may disagree. Null for every decision in the applicant's read
    ///                         ([EvaluationResp#forApplicant]), because a reviewer's judgement is not a decision
    ///                         communicated to the applicant.
    public record AttributeRequirementResp(
            String id,
            String labelKey,
            String defaultLabel,
            @Nullable Rollup suggestedRollup,
            List<CheckResultResp> checks,
            @Nullable Status validationStatus) {

        static AttributeRequirementResp from(
                Evaluation evaluation,
                AttributeRequirement attributeRequirement,
                @Nullable Map<String, Status> answersByDecisionId,
                Severity approvalOverrideCeiling) {
            var decision = attributeRequirement.decision();
            var answer = answersByDecisionId == null
                    ? null
                    : answersByDecisionId.getOrDefault(decision.id(), Status.Pending);
            return new AttributeRequirementResp(decision.id(), decision.labelKey(), decision.defaultLabel(),
                    evaluation.rollupOf(attributeRequirement).orElse(null),
                    evaluation.checksOf(attributeRequirement).stream()
                            .map(check -> CheckResultResp.from(evaluation, check, approvalOverrideCeiling,
                                    answersByDecisionId != null))
                            .toList(),
                    answer);
        }
    }

    /// Projects an [Evaluation] to an admin's wire view: the evaluator's decision groups with their suggested rollups,
    /// the admin's answer per decision, and each check's awaited step.
    ///
    /// @param answersByDecisionId     the admin's answers, keyed by decision id. A declared decision missing from the
    ///                                map is unanswered and reads [Status#Pending]; an answer to a decision this
    ///                                evaluation does not declare is not projected, because the read renders the
    ///                                evaluator's own decision set
    /// @param approvalOverrideCeiling the resolved country's
    ///                                [org.bdinetwork.asr.onboarding.OnboardingEvaluator#approvalOverrideCeiling()]
    public static EvaluationResp forAdmin(
            Evaluation evaluation,
            Map<String, Status> answersByDecisionId,
            Severity approvalOverrideCeiling) {
        return of(evaluation, answersByDecisionId, approvalOverrideCeiling);
    }

    /// Projects an [Evaluation] to an applicant's wire view, which discloses no admin answer and no awaited step: a
    /// reviewer's working judgement is not a decision communicated to the applicant.
    ///
    /// @param approvalOverrideCeiling the resolved country's
    ///                                [org.bdinetwork.asr.onboarding.OnboardingEvaluator#approvalOverrideCeiling()]
    public static EvaluationResp forApplicant(Evaluation evaluation, Severity approvalOverrideCeiling) {
        return of(evaluation, null, approvalOverrideCeiling);
    }

    /// Projects an [Evaluation], preserving requirements order; `answersByDecisionId` is null for a reader to whom
    /// nothing admin-only is disclosed.
    private static EvaluationResp of(
            Evaluation evaluation,
            @Nullable Map<String, Status> answersByDecisionId,
            Severity approvalOverrideCeiling) {
        return new EvaluationResp(evaluation.rollup(),
                evaluation.checks().stream().map(check -> CheckResultResp.from(evaluation, check,
                        approvalOverrideCeiling, answersByDecisionId != null)).toList(),
                evaluation.attributeRequirements().stream().map(attributeRequirement -> AttributeRequirementResp
                        .from(evaluation, attributeRequirement, answersByDecisionId, approvalOverrideCeiling))
                        .toList());
    }
}
