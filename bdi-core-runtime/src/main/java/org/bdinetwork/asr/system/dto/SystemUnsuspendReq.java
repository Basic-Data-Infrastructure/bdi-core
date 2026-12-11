package org.bdinetwork.asr.system.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.SYSTEM_REASON_NOT_BLANK;

/// Request body for unsuspending a system: the reason given, trimmed and written onto the audit record. The audit
/// record's createdAt is the effective date.
///
/// @param reason why the system is being unsuspended
public record SystemUnsuspendReq(@NotBlank(message = SYSTEM_REASON_NOT_BLANK) String reason) {

    public SystemUnsuspendReq {
        // Jackson passes null for a missing field; @NotBlank rejects it after construction.
        if (reason != null) {
            reason = reason.strip();
        }
    }
}
