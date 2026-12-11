package org.bdinetwork.asr.onboarding.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.common.NameResolution;
import org.bdinetwork.asr.common.ResolvedName;
import org.jspecify.annotations.Nullable;

/// One free-text admin note on a request: its author (the Keycloak `sub` that wrote it) and when it was written.
/// Visible to every admin, not only its author.
///
/// @param id               the note's own id
/// @param authorSub        the acting admin's Keycloak `sub` at the time the note was written
/// @param authorName       the author's display name resolved at read time; null unless `authorResolution` is `Known`,
///                         never the raw `sub` — sent as an explicit null, as every other actor name in the API is
/// @param authorResolution whether the author was named, is a former user no identity provider knows any more, or could
///                         not be named because the identity provider failed to answer — which passes once it answers
///                         again, so a portal can tell it apart from a former user
/// @param text             the note's free text
/// @param createdAt        when the note was written
public record OnboardingNoteResp(
        UUID id,
        UUID authorSub,
        @Nullable String authorName,
        NameResolution authorResolution,
        String text,
        Instant createdAt) {

    public static OnboardingNoteResp of(UUID id, UUID authorSub, ResolvedName author, String text, Instant createdAt) {
        return new OnboardingNoteResp(id, authorSub, author.name(), author.resolution(), text, createdAt);
    }
}
