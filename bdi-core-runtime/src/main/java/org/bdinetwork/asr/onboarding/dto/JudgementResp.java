package org.bdinetwork.asr.onboarding.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.onboarding.Verdict;
import org.jspecify.annotations.Nullable;

/// The persisted admin judgement, returned after recording it.
///
/// @param checkId            the check this judgement was recorded against
/// @param evidenceId         the id of the evidence row backing this judgement
/// @param verdict            the recorded verdict
/// @param rationale          the admin's reasoning
/// @param judgedBy           the acting admin's Keycloak `sub`
/// @param judgedAt           when the judgement was recorded
/// @param examinedEvidenceId the evidence examined to reach it, or null when there was none
public record JudgementResp(
        String checkId,
        UUID evidenceId,
        Verdict verdict,
        String rationale,
        UUID judgedBy,
        Instant judgedAt,
        @Nullable UUID examinedEvidenceId) {
}
