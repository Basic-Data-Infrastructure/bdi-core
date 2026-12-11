package org.bdinetwork.asr.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.bdinetwork.asr.error.ViolationMessages;
import org.jspecify.annotations.Nullable;

/// A request to update an existing System. The name and note are editable.
///
/// @param name the new system name
/// @param note the new note/reference (COMP-986), or null to clear it
public record SystemUpdateReq(
        @NotBlank(message = ViolationMessages.SYSTEM_NAME_NOT_BLANK) String name,
        @Nullable @Size(max = ViolationMessages.SYSTEM_NOTE_MAX_LENGTH, message = ViolationMessages.SYSTEM_NOTE_SIZE) String note) {
}
