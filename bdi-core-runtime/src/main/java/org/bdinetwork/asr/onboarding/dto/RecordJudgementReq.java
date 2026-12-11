package org.bdinetwork.asr.onboarding.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.bdinetwork.asr.onboarding.Verdict;
import org.jspecify.annotations.Nullable;

import static org.bdinetwork.asr.error.ViolationMessages.JUDGEMENT_RATIONALE_NOT_BLANK;
import static org.bdinetwork.asr.error.ViolationMessages.JUDGEMENT_VERDICT_NOT_NULL;

/// Body of the `record judgement` verb: the admin's verdict on a named check, its mandatory rationale, and — when the
/// admin looked at a specific artefact to reach it — that evidence's id.
///
/// @param verdict            approved or rejected; mandatory in both directions
/// @param rationale          the admin's reasoning; Bean Validation rejects a blank rationale at the HTTP boundary,
///                           whichever verdict it accompanies
/// @param examinedEvidenceId the id of the evidence the admin examined, or null when the judgement did not turn on one
public record RecordJudgementReq(
        @NotNull(message = JUDGEMENT_VERDICT_NOT_NULL) Verdict verdict,
        @NotBlank(message = JUDGEMENT_RATIONALE_NOT_BLANK) String rationale,
        @Nullable UUID examinedEvidenceId) {
}
