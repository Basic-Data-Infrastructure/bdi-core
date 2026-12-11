package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import org.bdinetwork.asr.common.Rollup;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.jspecify.annotations.Nullable;

/// One declared [BooleanAttributeId] as the admin answered it at Accept/Reject time, with the backend's own suggestion
/// and the checks that stood against it. A snapshot: the [Evaluation] behind it is derived on demand and gone the moment
/// the transaction ends, so what the admin saw is only knowable from what is written here.
///
/// @param decisionId      the decision's stable id, e.g. `terms-and-conditions-accepted`
/// @param suggestedRollup the backend's suggestion at that moment, or null for a decision with no backing check at all —
///                        there was nothing to suggest from
/// @param notGoodCheckIds the ids of that decision's backing checks that were not good, in the decision's own
///                        requirement order; empty when every check was good
public record AcceptedDecision(String decisionId, @Nullable Rollup suggestedRollup, List<String> notGoodCheckIds) {

    /// Returns whether the admin answered this decision against the backend's suggestion — accepted despite anything
    /// other than [Rollup#GREEN]. A decision with no backing check carries no suggestion, so it is never an override.
    public boolean overridden() {
        return suggestedRollup != null && suggestedRollup != Rollup.GREEN;
    }

    /// Snapshots every decision the evaluation declares, in the evaluator's own declaration order.
    public static List<AcceptedDecision> of(Evaluation evaluation) {
        return DecisionAdvice.allOf(evaluation).stream()
                .map(advice -> new AcceptedDecision(advice.decisionId(), advice.rollup(), advice.notGoodCheckIds()))
                .toList();
    }

    /// The entries of `accepted` the admin answered against a negative suggestion — the "overridden/ignored decisions"
    /// the audit trail names.
    public static List<AcceptedDecision> overriddenIn(List<AcceptedDecision> accepted) {
        return accepted.stream().filter(AcceptedDecision::overridden).toList();
    }
}
