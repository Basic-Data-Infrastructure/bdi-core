package org.bdinetwork.asr.onboarding.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.common.ScopedBatch;
import org.bdinetwork.asr.onboarding.EnrichmentRuns;
import org.bdinetwork.asr.onboarding.internal.persistence.EnrichmentRunRecordRepository;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/// The hidden implementation of the [EnrichmentRuns] seam, beside the Enrichment Run internals. Reads back the status
/// and the JSON `blocked_writes` and `enricher_outcomes` columns [EnrichmentRun] writes, mapping them into the seam's
/// views.
///
/// @implNote Callers reach it through the interface: the Enrichment Run orchestrator writes, the
///           `register.no-blocked-writes` check and the evaluation read.
@ApplicationScoped
class EnrichmentRunsImpl implements EnrichmentRuns {

    /// The [#withLatestPrefetched] batch the current call runs in, keyed by request id.
    private static final ScopedBatch<UUID, EnrichmentRunRecord> PREFETCHED = new ScopedBatch<>();

    private final EnrichmentRunRecordRepository runRecords;
    private final ObjectMapper objectMapper;

    EnrichmentRunsImpl(EnrichmentRunRecordRepository runRecords, ObjectMapper objectMapper) {
        this.runRecords = runRecords;
        this.objectMapper = objectMapper;
    }

    @Override
    public Optional<LatestRun> latestFor(UUID requestId) {
        Optional<EnrichmentRunRecord> latest = PREFETCHED.read(requestId, Optional::of, Optional.empty(),
                () -> runRecords.latestFor(requestId));
        return latest.map(this::toLatestRun);
    }

    @Override
    public <T> T withLatestPrefetched(Collection<UUID> requestIds, Supplier<T> body) {
        return PREFETCHED.prefetch(requestIds, () -> runRecords.latestForEach(requestIds), body);
    }

    private LatestRun toLatestRun(EnrichmentRunRecord record) {
        return new LatestRun(RunStatus.valueOf(record.status.name()), blockedWritesOf(record), stepsOf(record));
    }

    private List<BlockedWrite> blockedWritesOf(EnrichmentRunRecord record) {
        List<BlockedIdentifierWrite> entries = read(record.blockedWrites, "blocked_writes", record,
                new TypeReference<>() {
                });
        return entries.stream()
                .map(entry -> new BlockedWrite(entry.scheme(), entry.attemptedValue(), entry.existingValue(),
                        entry.reasonOrCollision().name()))
                .toList();
    }

    private List<StepReport> stepsOf(EnrichmentRunRecord record) {
        List<EnricherOutcome> outcomes = read(record.enricherOutcomes, "enricher_outcomes", record,
                new TypeReference<>() {
                });
        return outcomes.stream().flatMap(outcome -> outcome.steps().stream()
                .map(step -> new StepReport(outcome.enricher(), step.step(),
                        StepStatus.valueOf(step.outcome().name()), step.failureReason())))
                .toList();
    }

    /// Reads a JSON array column, an absent column reading as empty.
    private <T> List<T> read(
            @Nullable String json,
            String column,
            EnrichmentRunRecord record,
            TypeReference<List<T>> type) {
        if (json == null) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException corrupted) {
            // The write side (EnrichmentRun) serialised this JSON itself; unreadable content means a corrupted row,
            // not bad input.
            throw new IllegalStateException("Corrupted " + column + " JSON on enrichment run " + record.id, corrupted);
        }
    }
}
