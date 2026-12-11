package org.bdinetwork.asr.audit.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.audit.Action;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// One audit-trail row, published on the audit module's seam for another module's read (COMP-424): the entity it names,
/// what happened, who did it and when, and the writer's own point-in-time payload.
///
/// @apiNote `payload` stays a [JsonNode] so a caller can inspect the writer's own JSON shape without the audit module
///          publishing every writer's payload record — the same reason
///          {@link org.bdinetwork.asr.audit.rest.dto.AuditRecordResp}, its REST-boundary sibling, does.
/// @param id          the audit row's own id, so a reader can name the one row it is reporting on
/// @param performedBy the acting Keycloak `sub`, null for the actor-less anonymous intake
/// @param reason      the actor's own statement of why, null when the action took none
/// @param actorRole   the single role under which the actor acted, as [AuditRecordResp#actorRole] records it
/// @param payload     the writer's point-in-time snapshot, null when none was recorded
public record AuditEntryResp(
        UUID id,
        String entityType,
        String entityKey,
        Action action,
        @Nullable String performedBy,
        @Nullable String reason,
        @Nullable String actorRole,
        @Nullable JsonNode payload,
        Instant createdAt) {
}
