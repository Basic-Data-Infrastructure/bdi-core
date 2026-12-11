package org.bdinetwork.asr.attribute.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.jspecify.annotations.Nullable;

/// The wire view of one [Evidence], carrying its own fields plus the specialised details its `EvidenceDetailsSPI`
/// provider supplied.
///
/// @param reason                 readable free text on why the evidence has its status, or null
/// @param reasonCode             a stable code for `reason` a portal translates instead of showing `reason`, or null
/// @param details                the type-specific details, empty when no provider supports this evidence's type
/// @param createdBy              the user who recorded this evidence — for an upload, the uploader; for evidence the
///                               register recorded, the admin — resolved from `Evidence.createdBy`; null unless an admin
///                               reads it, or when no user is recorded
/// @param updatedAt              when this evidence's row last changed, `createdAt` if it never has — the date a
///                               participant profile answers "is this still current?" with (COMP-385 D2), since a status
///                               change moves this rather than `createdAt`
/// @param supersededAt           when a Replace upload superseded this evidence, null while it is still current
///                               (COMP-528)
/// @param supersededByEvidenceId the id of the evidence that replaced this one, set together with `supersededAt`
public record EvidenceResp(
        UUID id,
        String type,
        Evidence.Status validationStatus,
        Evidence.Source source,
        @Nullable String reason,
        @Nullable String reasonCode,
        Map<String, Object> details,
        Instant createdAt,
        @Nullable EvidenceCreatorResp createdBy,
        @Nullable Instant updatedAt,
        @Nullable Instant supersededAt,
        @Nullable UUID supersededByEvidenceId) {

    /// The wire view of `e` without the recorder's name, for summaries that resolve no identities.
    public static EvidenceResp from(Evidence e, Map<String, Object> details) {
        return from(e, details, null);
    }

    /// The wire view of `e`, naming its recorder as `createdBy`, already resolved by the caller.
    public static EvidenceResp from(Evidence e, Map<String, Object> details, @Nullable EvidenceCreatorResp createdBy) {
        return new EvidenceResp(e.id, e.type, e.validationStatus, e.source, e.reason, e.reasonCode, details,
                e.createdAt, createdBy, e.updatedAt, e.supersededAt, e.supersededByEvidenceId);
    }
}
