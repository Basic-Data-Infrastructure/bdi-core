package org.bdinetwork.asr.onboarding.dto;

import jakarta.validation.constraints.NotBlank;

import static org.bdinetwork.asr.error.ViolationMessages.NOTE_TEXT_NOT_BLANK;

/// Body of the admin `add note` verb (COMP-423): the note's free text. Bean Validation rejects a blank note at the
/// HTTP boundary.
public record AddOnboardingNoteReq(@NotBlank(message = NOTE_TEXT_NOT_BLANK) String text) {
}
