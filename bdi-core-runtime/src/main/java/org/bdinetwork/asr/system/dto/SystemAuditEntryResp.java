package org.bdinetwork.asr.system.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.common.NameResolution;
import org.bdinetwork.asr.common.ResolvedName;
import org.bdinetwork.asr.config.Roles;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// One entry of a System's audit trail: an audit record together with who acted, named only to an association admin.
///
/// @param performedBy           the acting Keycloak `sub`; null for an actor-less entry, and for every entry read by a
///                              caller who is not an association admin
/// @param performedByName       the display name resolved from `performedBy`; null unless `performedByResolution` is
///                              `Known`
/// @param performedByResolution whether the actor was named, is a former user, or could not be named because the
///                              identity provider failed to answer; null whenever `performedBy` is
/// @param performedByAdmin      whether an association admin acted, so a reader who may not see names can still tell
///                              staff entries apart
/// @param reason                the actor's own statement of why, null when the action took none
/// @param payload               the writer's point-in-time snapshot, null when none was recorded
public record SystemAuditEntryResp(
        UUID id,
        Instant createdAt,
        String entityType,
        String entityKey,
        Action action,
        @Nullable String performedBy,
        @Nullable String performedByName,
        @Nullable NameResolution performedByResolution,
        boolean performedByAdmin,
        @Nullable String reason,
        @Nullable JsonNode payload) {

    /// Builds the association admin's view of `record`, naming its actor `performedByName`.
    public static SystemAuditEntryResp naming(AuditRecordResp record, @Nullable ResolvedName performedByName) {
        return of(record, record.performedBy(), performedByName);
    }

    /// Builds the view of `record` for a caller who may not see who acted: no sub, no name, only whether staff acted.
    public static SystemAuditEntryResp withoutActor(AuditRecordResp record) {
        return of(record, null, null);
    }

    private static SystemAuditEntryResp of(
            AuditRecordResp record,
            @Nullable String performedBy,
            @Nullable ResolvedName performedByName) {
        return new SystemAuditEntryResp(record.id(), record.createdAt(), record.entityType(), record.entityKey(),
                record.action(), performedBy, performedByName == null ? null : performedByName.name(),
                performedByName == null ? null : performedByName.resolution(), byAdmin(record), record.reason(),
                record.payload());
    }

    private static boolean byAdmin(AuditRecordResp record) {
        return Roles.ASSOCIATION_ADMIN.equals(record.actorRole());
    }
}
