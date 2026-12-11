package org.bdinetwork.asr.onboarding;

/// One check whose [CheckOutcome] changed between the evaluation before and the evaluation after an enrichment run.
///
/// @param checkId the stable id of the changed check, e.g. `identifier.verified`
public record OutcomeChange(String checkId, CheckOutcome before, CheckOutcome after) {
}
