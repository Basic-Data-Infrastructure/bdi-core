package org.bdinetwork.asr.onboarding;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.util.stream.Collectors.toMap;

/// The checks whose [CheckOutcome] changed across an enrichment run, derived by diffing the [Evaluation] taken before
/// the run against the one taken after. Derived on demand and never persisted.
///
/// @param changes the outcome changes, one per changed check, in the check order of the before-Evaluation
public record EvaluationDelta(List<OutcomeChange> changes) {

    /// Diffs two Evaluations of one request and reports the checks whose outcome changed. Checks are matched by
    /// [CheckResult#checkId], and an id missing from either Evaluation is left out of the diff.
    ///
    /// @return the changed checks, empty when every shared check kept its outcome
    public static EvaluationDelta between(Evaluation before, Evaluation after) {
        Map<String, CheckOutcome> outcomeAfterById = after.checks().stream()
                .collect(toMap(CheckResult::checkId, CheckResult::outcome, (first, ignored) -> first));

        List<OutcomeChange> changes = new ArrayList<>();
        for (var result : before.checks()) {
            var outcomeAfter = outcomeAfterById.get(result.checkId());
            if (outcomeAfter != null && outcomeAfter != result.outcome()) {
                changes.add(new OutcomeChange(result.checkId(), result.outcome(), outcomeAfter));
            }
        }

        return new EvaluationDelta(List.copyOf(changes));
    }

    /// Returns whether every shared check kept its outcome across the run.
    public boolean isEmpty() {
        return changes.isEmpty();
    }
}
