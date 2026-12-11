package org.bdinetwork.asr.onboarding.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/// Admin view of the latest Enrichment Run for a request: whether register data is present, absent with its failure
/// reason, or partially blocked. The review screen renders it so a failed register poll and every blocked identifier
/// write reaches the admin as an explicit decision.
///
/// @apiNote One outcome per enricher rides along, so a run shared by several enrichers shows which one broke.
/// @param trigger          the lifecycle trigger that started the run: `SUBMISSION`, `REVIEW` or `MANUAL`
/// @param status           `CONFLICT` when a guard blocked a write and so ended the run, else `FAILED` as soon as any
///                         enricher failed, else `SUCCEEDED`
/// @param failureReason    the step whose guard conflict ended the run and the joined reasons of every failing enricher,
///                         or null on success
/// @param blockedWrites    the identifier writes the write-guard skipped and surfaced, empty when none
/// @param enricherOutcomes one outcome per enricher the run resolved, in execution order; empty when the run resolved no
///                         enricher
/// @param ranAt            when the run was recorded
public record EnrichmentRunResp(
        UUID id,
        String trigger,
        String status,
        @Nullable String failureReason,
        List<BlockedWriteResp> blockedWrites,
        List<EnricherOutcomeResp> enricherOutcomes,
        Instant ranAt) {

    public EnrichmentRunResp {
        blockedWrites = List.copyOf(blockedWrites);
        enricherOutcomes = List.copyOf(enricherOutcomes);
    }

    /// One identifier write a guard blocked: the enricher derived `attemptedValue` under `scheme`, which conflicts with
    /// the request's `existingValue`. The admin reads it as a discrepancy to decide on.
    ///
    /// @param existingValue the protected identifier for `COLLISION`, the Intake Country for `FOREIGN_COUNTRY`, the
    ///                      legal name for `NAME_MISMATCH`
    /// @param reason        `COLLISION`, `FOREIGN_COUNTRY` or `NAME_MISMATCH`
    public record BlockedWriteResp(String scheme, String attemptedValue, String existingValue, String reason) {
    }

    /// One enricher's own outcome inside the run: `OK` (derived or recorded something), `FAILED` (threw, with its own
    /// `failureReason` and the `failedStep` that threw), `NOTHING_TO_RUN` (ran and derived nothing) or `TIMED_OUT`
    /// (never completed within its per-call budget).
    ///
    /// @param failedStep the failing step's own name, null for every outcome but FAILED and for an outcome recorded
    ///                   without a failedStep
    public record EnricherOutcomeResp(
            String enricher,
            String outcome,
            @Nullable String failureReason,
            @Nullable String failedStep) {
    }
}
