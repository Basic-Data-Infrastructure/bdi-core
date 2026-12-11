package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.dto.EditOnboardingReq;

/// The DTO-only edit surface a country [OnboardingProvider] gets. A provider's per-country edit `PUT` re-mints its
/// national-format payload into an [EditOnboardingReq] and applies it through this one method. The ownership,
/// editable-state, pre-submission-only-identifier and duplicate guards run behind it.
///
/// @apiNote The wider core-only lifecycle surface is [org.bdinetwork.asr.onboarding.OnboardingTransitions]; the seam
///          between them is drawn in `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface OnboardingEditor {

    /// Applies the requestor's edit to their own request. Writes data only, leaving `status` untouched.
    ///
    /// @param actor the acting requestor, who must own the request
    /// @param edit  the editable subset to apply; identifiers it carries are re-minted and applied in
    ///              `Created`/`InProgress` only
    /// @throws SecurityException                                                            when the actor does not own
    ///                                                                                      the request
    /// @throws org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException      when the request is outside
    ///                                                                                      its editable window, or an
    ///                                                                                      identifier edit arrives on a
    ///                                                                                      request past
    ///                                                                                      Created/InProgress
    /// @throws org.bdinetwork.asr.onboarding.exceptions.DuplicateOnboardingRequestException when an edited identifier
    ///                                                                                      collides with another open
    ///                                                                                      request
    /// @throws org.bdinetwork.asr.onboarding.exceptions.ActiveParticipantExistsException    when an edited identifier is
    ///                                                                                      already held by
    ///                                                                                      a participant
    void edit(UUID requestId, Actor actor, EditOnboardingReq edit);
}
