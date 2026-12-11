package org.bdinetwork.asr.participant.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.common.NameResolution;
import org.jspecify.annotations.Nullable;

/// One event in a participant's activity feed (COMP-977): a suspend/reactivate of the participant itself, or a
/// suspend/unsuspend of one of its connected systems — read directly off the audit trail, the same read-only,
/// derive-nothing-from-current-state shape [org.bdinetwork.asr.onboarding.dto.OnboardingActivityResp] already uses for
/// the onboarding request's own feed. Ordering: newest first by {@link #occurredAt}.
///
/// @apiNote `notice-sent` rows are out of scope until COMP-980 lands a write point for them; this feed carries no
///          placeholder for them.
/// @param kind            what happened: `"suspended"` or `"reactivated"` for the participant itself, or
///                        `"system-suspended"`/`"system-unsuspended"` for one of its connected systems — the
///                        system-level kinds are distinctly named so they can never collide with a participant-level one
/// @param actor           the acting admin's Keycloak `sub`; null when none is recorded
/// @param actorName       the acting admin's display name, resolved at read time; null unless `actorResolution` is
///                        `Known`
/// @param actorResolution whether the actor was named, is a former user, or could not be named because the identity
///                        provider failed to answer; null when no actor is recorded
/// @param occurredAt      when the event happened
/// @param reason          the reason the audit record's payload carries; null when it carries none. A participant-level
///                        event carries the admin's own reason, as does a system suspended or unsuspended directly; a
///                        system suspension cascaded from the participant's carries `participant suspended`
/// @param motivation      why the admin judged the participant trustworthy again; only a `reactivated` event carries
///                        one, every other kind has null
public record ParticipantActivityResp(
        String kind,
        @Nullable UUID actor,
        @Nullable String actorName,
        @Nullable NameResolution actorResolution,
        Instant occurredAt,
        @Nullable String reason,
        @Nullable String motivation) {
}
