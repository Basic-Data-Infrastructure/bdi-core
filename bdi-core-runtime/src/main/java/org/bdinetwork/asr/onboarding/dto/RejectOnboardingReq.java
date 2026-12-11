package org.bdinetwork.asr.onboarding.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.REJECTION_NOTE_NOT_BLANK;

/// Body of the admin `reject` verb: the required decision note the requestor reads as the reason. Bean Validation
/// rejects a blank note at the HTTP boundary; the bean re-checks it as a contract.
public record RejectOnboardingReq(@NotBlank(message = REJECTION_NOTE_NOT_BLANK) String note) {
}
