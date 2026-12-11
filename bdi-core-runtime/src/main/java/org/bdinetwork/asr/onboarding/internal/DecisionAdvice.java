package org.bdinetwork.asr.onboarding.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.common.Rollup;
import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.onboarding.AttributeRequirement;
import org.bdinetwork.asr.onboarding.CheckResult;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.bdinetwork.asr.onboarding.Severity;
import org.bdinetwork.asr.onboarding.exceptions.DecisionOverrideBlockedException;
import org.bdinetwork.asr.onboarding.exceptions.OverrideReasonRequiredException;
import org.jspecify.annotations.Nullable;

/// One declared acceptance decision's advice at this moment: its [Evaluation#rollupOf] suggestion and the backing
/// checks that are not good. An answer against the advice is an override.
///
/// @param decisionId the decision's stable id, e.g. `terms-and-conditions-accepted`
/// @param rollup     the suggestion, or null for a decision with no backing check, which no answer overrides
/// @param notGood    the decision's backing checks that are not good, in the decision's own requirement order
record DecisionAdvice(String decisionId, @Nullable Rollup rollup, List<CheckResult> notGood) {

    DecisionAdvice {
        notGood = List.copyOf(notGood);
    }

    /// Returns the advice for every decision `evaluation` declares, in the evaluator's own declaration order.
    static List<DecisionAdvice> allOf(Evaluation evaluation) {
        return evaluation.attributeRequirements().stream()
                .map(attributeRequirement -> of(evaluation, attributeRequirement)).toList();
    }

    /// Returns the advice for the decision `evaluation` declares under `decisionId`, or empty when it declares none.
    static Optional<DecisionAdvice> of(Evaluation evaluation, String decisionId) {
        return evaluation.attributeRequirements().stream()
                .filter(attributeRequirement -> attributeRequirement.decision().id().equals(decisionId)).findFirst()
                .map(attributeRequirement -> of(evaluation, attributeRequirement));
    }

    /// Returns whether answering with `action` goes against this advice: a verify while it is not [Rollup#GREEN], or a
    /// reject while it is.
    boolean isOverriddenBy(AttributeLifecycleAction action) {
        if (rollup == null) {
            return false;
        }
        return switch (action) {
        case verify -> rollup != Rollup.GREEN;
        case reject -> rollup == Rollup.GREEN;
        };
    }

    /// Returns the check ids an answer with `action` overrides: the not-good checks for a verify against the advice,
    /// empty for every other answer.
    List<String> overriddenCheckIds(AttributeLifecycleAction action) {
        if (action != AttributeLifecycleAction.verify || !isOverriddenBy(action)) {
            return List.of();
        }
        return notGoodCheckIds();
    }

    /// Returns the ids of [#notGood], in the same order.
    List<String> notGoodCheckIds() {
        return notGood.stream().map(CheckResult::checkId).toList();
    }

    /// Refuses an answer with `action` that approve would refuse too, or that overrides this advice without a reason. A
    /// verify is refused over any not-good check [Evaluation#overridableAtApproval] does not admit under
    /// `approvalOverrideCeiling`; the ceiling does not bound a reject.
    ///
    /// @param evaluation              the Evaluation this advice was read from
    /// @param approvalOverrideCeiling the resolved country's
    ///                                [org.bdinetwork.asr.onboarding.OnboardingEvaluator#approvalOverrideCeiling()]
    /// @throws DecisionOverrideBlockedException when a verify meets a not-good check the ceiling does not admit
    /// @throws OverrideReasonRequiredException  when the answer overrides the advice and `reason` is null or blank
    void guardAnswer(
            AttributeLifecycleAction action,
            @Nullable String reason,
            Evaluation evaluation,
            Severity approvalOverrideCeiling) {
        if (action == AttributeLifecycleAction.verify) {
            var unadmitted = notGood.stream()
                    .filter(check -> !evaluation.overridableAtApproval(check, approvalOverrideCeiling)).toList();
            if (!unadmitted.isEmpty()) {
                throw new DecisionOverrideBlockedException("Acceptance decision " + decisionId
                        + " cannot be verified over failing checks that no override clears",
                        unadmitted.stream()
                                .map(check -> new ViolationError(check.checkId(), check.defaultMessage(),
                                        check.messageKey()))
                                .toList());
            }
        }
        requireReasonFor(action, reason);
    }

    /// Refuses an answer with `action` that overrides this advice without a non-blank `reason`.
    ///
    /// @throws OverrideReasonRequiredException when the answer overrides the advice and `reason` is null or blank
    void requireReasonFor(AttributeLifecycleAction action, @Nullable String reason) {
        if (isOverriddenBy(action) && !isGiven(reason)) {
            throw new OverrideReasonRequiredException("Answering acceptance decision " + decisionId + " with "
                    + action + " goes against its " + rollup + " advice and needs a reason");
        }
    }

    /// Refuses an approve that would fill any of `unanswered` with a verify against its advice without a non-blank
    /// `reason`, naming every such decision in one refusal.
    ///
    /// @throws OverrideReasonRequiredException when a fill overrides an advice and `reason` is null or blank
    static void requireApproveReasonFor(Collection<DecisionAdvice> unanswered, @Nullable String reason) {
        if (isGiven(reason)) {
            return;
        }
        var overridden = unanswered.stream().filter(advice -> advice.isOverriddenBy(AttributeLifecycleAction.verify))
                .map(DecisionAdvice::decisionId).toList();
        if (!overridden.isEmpty()) {
            throw new OverrideReasonRequiredException("Approving answers acceptance decisions "
                    + String.join(", ", overridden) + " with Yes against their advice and needs a reason");
        }
    }

    /// Returns whether `reason` states one: a blank reason counts as none.
    private static boolean isGiven(@Nullable String reason) {
        return reason != null && !reason.isBlank();
    }

    private static DecisionAdvice of(Evaluation evaluation, AttributeRequirement attributeRequirement) {
        var notGood = evaluation.checksOf(attributeRequirement).stream().filter(CheckResult::isBlocking).toList();
        return new DecisionAdvice(attributeRequirement.decision().id(),
                evaluation.rollupOf(attributeRequirement).orElse(null), notGood);
    }
}
