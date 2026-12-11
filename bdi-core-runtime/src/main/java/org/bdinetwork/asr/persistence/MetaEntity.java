package org.bdinetwork.asr.persistence;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.jspecify.annotations.Nullable;

/// The meta-field convention shared by all ASR-owned entities.
///
/// @apiNote The convention is described in `bdi-core/docs/arc42/05-building-blocks/association-register-data-model.md`.
@MappedSuperclass
public abstract class MetaEntity {

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    public Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    public @Nullable Instant updatedAt;

    @Column(name = "created_by", updatable = false)
    public @Nullable UUID createdBy;

    @Column(name = "updated_by")
    public @Nullable UUID updatedBy;

    @Column(name = "is_deleted", nullable = false)
    public boolean deleted = false;
}
