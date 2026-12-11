package org.bdinetwork.asr.system.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.bdinetwork.asr.error.ViolationMessages;
import org.jspecify.annotations.Nullable;

/// A request to create a new System.
///
/// @param participantId the ID of the participant operating the system
/// @param name          the system name
/// @param note          an optional free-form note/reference (COMP-986)
public record SystemCreateReq(
        @NotNull(message = ViolationMessages.PARTICIPANT_ID_NOT_NULL) UUID participantId,
        @NotBlank(message = ViolationMessages.SYSTEM_NAME_NOT_BLANK) String name,
        @Nullable @Size(max = ViolationMessages.SYSTEM_NOTE_MAX_LENGTH, message = ViolationMessages.SYSTEM_NOTE_SIZE) String note) {
}
