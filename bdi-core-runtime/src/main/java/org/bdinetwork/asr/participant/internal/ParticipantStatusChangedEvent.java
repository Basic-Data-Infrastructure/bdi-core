package org.bdinetwork.asr.participant.internal;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.participant.entity.Participant;
import org.jspecify.annotations.Nullable;

/// An event fired whenever an admin suspends or reactivates a participant (COMP-980), the same `AFTER_SUCCESS`-observed
/// shape [org.bdinetwork.asr.onboarding.internal.OnboardingStatusChangedEvent] already uses for the applicant-facing
/// mail.
///
/// @param participant the participant whose status changed
/// @param to          the status it moved to
/// @param actor       the admin performing the transition
/// @param reason      the admin's reason, present on both a suspend and a reactivate
/// @param motivation  the admin's reactivation motivation; null for a suspend, which carries no second field
public record ParticipantStatusChangedEvent(
        Participant participant,
        Participant.Status to,
        Actor actor,
        String reason,
        @Nullable String motivation) {
}
