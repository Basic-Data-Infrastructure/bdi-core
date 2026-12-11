package org.bdinetwork.asr.onboarding;

import java.util.Set;

/// One reusable onboarding check, computing what it found about an onboarding request as a [CheckFinding]: the
/// [CheckOutcome] and the attestations it read to reach it. Implementations are CDI beans that each
/// [OnboardingEvaluator] lists explicitly among its requirements.
///
/// @apiNote A check reports what it found, not what that means. The country evaluator assigns the [Severity] when it
///          composes the check into an [OnboardingRequirement], so the same check can be mandatory in one country and
///          advisory in another.
public interface OnboardingCheck {

    /// Returns this check's stable identity, e.g. `identifier.present`.
    ///
    /// @implSpec Return a fixed value. Two evaluations of one request are diffed by this id, so a renamed id reads as
    ///           one check disappearing and another appearing.
    String checkId();

    /// Returns what this check found about the request, together with the attestations it read to find it.
    ///
    /// @implSpec Derive the finding from the view alone, and persist nothing. A check that reads attestations returns
    ///           exactly those it read, through [CheckFinding#of(CheckOutcome, java.util.List)]; one that reads none
    ///           returns [CheckFinding#of(CheckOutcome)]. Report no severity; the evaluator assigns it.
    CheckFinding evaluate(CheckView request);

    /// Returns the i18n key of the human message, by convention `onboarding.evaluation.` followed by the check id.
    default String messageKey() {
        return "onboarding.evaluation." + checkId();
    }

    /// Returns the human message to show when no translation resolves for [#messageKey()].
    String defaultMessage();

    /// Returns whether an administrator may restate what this check found, so a reviewing screen offers her a verdict
    /// on it rather than showing a register-computed fact she can only read.
    ///
    /// @apiNote Distinct from `overridableAtApproval` on the wire result, which answers a different question: that one
    ///          asks whether the country's override ceiling lets an admin wave a *blocking* outcome through at Accept,
    ///          and is true on a good check too. This one asks whether the finding itself is hers to state, and is
    ///          independent of both outcome and severity — a `SATISFIED` check reading a register extract an admin may
    ///          still reject is restatable, and a `FAILED` check computing a register fact is not.
    /// @implSpec Return a fixed value: this is a property of the check's implementation, not of a given request. Return
    ///           `true` when the outcome can change because an administrator recorded a decision — a verdict on the
    ///           evidence the check reads, or a judgement keyed by its check id — and `false` (the default) for a check
    ///           computing a fact from the request or a register.
    default boolean restatableByAdmin() {
        return false;
    }

    /// Returns the (target scheme, Attestation Type) pairs this check reads from enrichment step output, so a `PENDING`
    /// finding can name the step it waits for. Any one pair's producing step can settle the check.
    ///
    /// @implSpec Return a fixed value, like [#restatableByAdmin()]. A check reading a register extract or a VIES verdict
    ///           declares every pair that can settle it, which may leave out an optional read such as a VIES trader
    ///           name; a check reading no enrichment output keeps the empty default.
    default Set<ConsumedAttestation> consumedAttestations() {
        return Set.of();
    }

}
