package org.bdinetwork.asr.onboarding.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.common.NameResolution;
import org.jspecify.annotations.Nullable;

/// One event in the admin dashboard's cross-request recent-activity feed (COMP-431): the same recorded-event vocabulary
/// as {@link OnboardingActivityResp} (a real status transition, a marker/lifecycle act, a reminder sent, or a note
/// added), carrying the owning request's id and legal name so the dashboard can render and link to it without a second
/// read per row.
///
/// @param requestId       the onboarding request the event belongs to
/// @param legalName       that request's legal name, at read time
/// @param kind            what happened, same vocabulary as {@link OnboardingActivityResp#kind}
/// @param actor           the acting identity's Keycloak `sub`; null when none is recorded
/// @param actorName       the acting identity's display name, resolved at read time; null unless `actorResolution` is
///                        `Known`
/// @param actorResolution whether the actor was named, is a former user, or could not be named because the identity
///                        provider failed to answer; null when no actor is recorded
/// @param occurredAt      when the event happened
/// @param reason          the decision note, the flag/unflag reason, or the note's own text; null when the event
///                        carries none
public record RecentActivityResp(
        UUID requestId,
        String legalName,
        String kind,
        @Nullable UUID actor,
        @Nullable String actorName,
        @Nullable NameResolution actorResolution,
        Instant occurredAt,
        @Nullable String reason) {
}
