package org.bdinetwork.asr.audit.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// The admin-facing wire view of one audit record, carrying every stored field.
///
/// @apiNote `payload` stays a [JsonNode] so it serializes as a JSON object rather than a pre-serialized string, leaving
///          string rendering to the reader.
/// @param performedBy the acting Keycloak `sub`, null for the actor-less anonymous intake
/// @param reason      the actor's own statement of why, null when the action took none
/// @param actorRole   the single role under which the actor acted: `association-admin` when the actor held it, else
///                    `requestor`, else [#SYSTEM_ACTOR_ROLE] for a service account; null when no authenticated identity
///                    of the actor wrote the record, and on rows written before the role was recorded
/// @param payload     the writer's point-in-time snapshot, null when the column is SQL NULL
public record AuditRecordResp(
        UUID id,
        Instant createdAt,
        String entityType,
        String entityKey,
        Action action,
        @Nullable String performedBy,
        @Nullable String reason,
        @Nullable String actorRole,
        @Nullable JsonNode payload) {

    /// The [#actorRole] of a service-account actor, which holds neither person role.
    public static final String SYSTEM_ACTOR_ROLE = "system";

    public static AuditRecordResp from(AuditRecord record) {
        return new AuditRecordResp(record.id, record.createdAt, record.entityType, record.entityKey, record.action,
                record.performedBy, record.reason, record.actorRole, record.payload);
    }
}
