package org.bdinetwork.asr.attribute.dto;

import java.util.UUID;

import org.bdinetwork.asr.common.NameResolution;
import org.bdinetwork.asr.common.ResolvedName;
import org.jspecify.annotations.Nullable;

/// The user who recorded an evidence row — for an upload, the uploader; for evidence the register recorded, the admin —
/// as far as the identity provider could name them. A details provider names any other actor in the same shape
/// (`judgedBy`, `signedBy`), so a portal recognises an actor in `details` by this shape rather than by a list of keys.
///
/// @param id         the user's `sub`, which a portal shows when it has no name to show
/// @param name       the user's display name; null unless `resolution` is `Known`
/// @param resolution whether the user was named, is a former user no identity provider knows any more, or could not be
///                   named because the identity provider failed to answer
public record EvidenceCreatorResp(UUID id, @Nullable String name, NameResolution resolution) {

    public static EvidenceCreatorResp of(UUID id, ResolvedName name) {
        return new EvidenceCreatorResp(id, name.name(), name.resolution());
    }
}
