package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.onboarding.internal.EnrichmentRunRecord;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [EnrichmentRunRecord] rows, keyed by UUID.
@ApplicationScoped
public class EnrichmentRunRecordRepository implements PanacheRepositoryBase<EnrichmentRunRecord, UUID> {

    /// Returns the most recent Enrichment Run for `requestId`, which is what the admin review screen shows.
    ///
    /// @apiNote A re-run appends a new record, so the latest one wins.
    public Optional<EnrichmentRunRecord> latestFor(UUID requestId) {
        return find("requestId = ?1 and deleted = false order by createdAt desc", requestId).firstResultOptional();
    }

    /// Returns the most recent non-deleted Enrichment Run of each request in `requestIds` that has one, read in one
    /// statement that selects only that run per request, so older runs are never materialised.
    ///
    /// @apiNote A tie on `createdAt` yields two rows for one request; `putIfAbsent` keeps one.
    public Map<UUID, EnrichmentRunRecord> latestForEach(Collection<UUID> requestIds) {
        var latest = new LinkedHashMap<UUID, EnrichmentRunRecord>();
        list("""
                from EnrichmentRunRecord r
                where r.requestId in ?1 and r.deleted = false
                  and r.createdAt = (select max(s.createdAt) from EnrichmentRunRecord s
                                     where s.requestId = r.requestId and s.deleted = false)
                """, requestIds)
                .forEach(record -> latest.putIfAbsent(record.requestId, record));
        return latest;
    }
}
