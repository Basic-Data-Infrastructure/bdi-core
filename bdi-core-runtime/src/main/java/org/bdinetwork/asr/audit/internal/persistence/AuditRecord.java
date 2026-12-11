package org.bdinetwork.asr.audit.internal.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.bdinetwork.asr.audit.Action;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// An append-only audit row. The `action` column stores the seam [Action] by name.
///
/// @apiNote This entity carries a creation timestamp only, and none of the update or delete meta-fields the other
///          entities follow. Rows are never updated or deleted.
@Entity
@Table(name = "audit_record")
public class AuditRecord {

    @Id
    @GeneratedValue
    @Column(name = "audit_record_id")
    public UUID id;

    @Column(name = "entity_type", nullable = false)
    public String entityType;

    @Column(name = "entity_key", nullable = false)
    public String entityKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false)
    public Action action;

    @Column(name = "performed_by")
    public @Nullable String performedBy;

    /// The actor's own statement of why they acted, null when the action takes none.
    @Column(name = "reason")
    public @Nullable String reason;

    /// The single role under which the actor acted (TDR-CORE-0080), null when no authenticated identity of the actor
    /// wrote the record.
    @Column(name = "actor_role")
    public @Nullable String actorRole;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    public Instant createdAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload")
    public @Nullable JsonNode payload;
}
