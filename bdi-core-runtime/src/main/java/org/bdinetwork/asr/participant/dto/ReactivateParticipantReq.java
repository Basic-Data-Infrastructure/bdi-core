package org.bdinetwork.asr.participant.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.REACTIVATE_MOTIVATION_NOT_BLANK;
import static org.bdinetwork.asr.error.ViolationMessages.REACTIVATE_REASON_NOT_BLANK;

/// Body of the admin `reactivate` verb: the required reason and motivation the admin gives for restoring a suspended
/// participant to `Active`. `motivation` is required only here — reactivating undoes a deliberate prior suspension, so
/// the admin justifies both what changed (`reason`) and why it now warrants trust again (`motivation`). Bean Validation
/// rejects either field blank at the HTTP boundary; both are written into the Unsuspended transition's audit record.
///
/// @param reason     why the admin is reactivating this participant
/// @param motivation why the participant now warrants being trusted again
public record ReactivateParticipantReq(
        @NotBlank(message = REACTIVATE_REASON_NOT_BLANK) String reason,
        @NotBlank(message = REACTIVATE_MOTIVATION_NOT_BLANK) String motivation) {
}
