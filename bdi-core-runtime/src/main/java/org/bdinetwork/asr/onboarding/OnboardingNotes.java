package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.dto.OnboardingNoteResp;

/// Free-text admin notes on an onboarding request (COMP-423) — a concept distinct from
/// [org.bdinetwork.asr.onboarding.entity.OnboardingRequest#lastDecisionNote], which a decision (reject/sendBack)
/// overwrites: adding a note never touches either `lastDecisionNote` or `status`, and every admin sees every note, not
/// only its own.
public interface OnboardingNotes {

    /// Returns a request's notes, newest first.
    ///
    /// @throws NotFoundException when no non-deleted request with that id exists
    List<OnboardingNoteResp> listNotes(UUID requestId);

    /// Records a new note on the request, attributed to `actor`. Leaves `status` and `lastDecisionNote` untouched.
    ///
    /// @return the persisted note
    /// @throws NotFoundException when no non-deleted request with that id exists
    OnboardingNoteResp addNote(UUID requestId, Actor actor, String text);
}
