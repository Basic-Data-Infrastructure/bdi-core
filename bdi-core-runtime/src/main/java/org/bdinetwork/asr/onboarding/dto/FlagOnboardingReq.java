package org.bdinetwork.asr.onboarding.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.FLAG_REASON_NOT_BLANK;

/// Body of the admin `flag` verb: the mandatory reason every admin reads in the marker's tooltip. Bean Validation
/// rejects a blank reason at the HTTP boundary; the aggregate re-checks it as a contract.
public record FlagOnboardingReq(@NotBlank(message = FLAG_REASON_NOT_BLANK) String reason) {
}
