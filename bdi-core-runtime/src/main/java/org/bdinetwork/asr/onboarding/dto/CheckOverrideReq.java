package org.bdinetwork.asr.onboarding.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.OVERRIDE_REASON_NOT_BLANK;

/// One per-check override an admin submits with `approve`: the id of the check to override plus the reason. An override
/// is honoured only while `checkId` names a check whose `acceptObs` is not good and at most the country's
/// `approvalOverrideCeiling()` (ADR-00024) — `BLOCKS_TECHNICAL` is never overridable regardless of that ceiling. The
/// reason is mandatory and is written to the decision's audit record.
///
/// @apiNote The `approve` verb refuses an override naming an unknown, already-good or non-overridable check.
/// @param checkId the id of the check to override, e.g. `register.manual-judgement`
/// @param reason  the admin's reason for overriding it
public record CheckOverrideReq(String checkId, @NotBlank(message = OVERRIDE_REASON_NOT_BLANK) String reason) {
}
