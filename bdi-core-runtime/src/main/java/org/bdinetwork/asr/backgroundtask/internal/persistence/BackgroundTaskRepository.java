package org.bdinetwork.asr.backgroundtask.internal.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [BackgroundTaskEntity] rows, keyed by UUID.
@ApplicationScoped
public class BackgroundTaskRepository implements PanacheRepositoryBase<BackgroundTaskEntity, UUID> {

    /// Returns the tasks `ownerSub` started at or after `startedFrom`, newest first.
    public List<BackgroundTaskEntity> startedBySince(UUID ownerSub, Instant startedFrom) {
        return list("ownerSub = ?1 and startedAt >= ?2 order by startedAt desc", ownerSub, startedFrom);
    }
}
