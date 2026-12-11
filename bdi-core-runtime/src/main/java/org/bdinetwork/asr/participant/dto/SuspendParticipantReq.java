package org.bdinetwork.asr.participant.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.SUSPEND_REASON_NOT_BLANK;

/// Body of the admin `suspend` verb: the required reason the admin gives for suspending the participant. Bean
/// Validation rejects a blank reason at the HTTP boundary; the reason is written into the Suspended transition's audit
/// record.
///
/// @param reason why the admin is suspending this participant
public record SuspendParticipantReq(@NotBlank(message = SUSPEND_REASON_NOT_BLANK) String reason) {
}
