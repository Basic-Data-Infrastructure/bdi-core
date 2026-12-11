package org.bdinetwork.asr.onboarding;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

/// The read model of the latest Enrichment Run for a request: how it ended, the identifier writes its guard blocked,
/// and each step's own outcome. The pure `register.no-blocked-writes` check reads the blocked writes offline; the
/// evaluation reads the step outcomes to say why an awaited step has not delivered.
///
/// @implNote The implementation lives beside the Enrichment Run internals in `org.bdinetwork.asr.onboarding.internal`;
///           the marketplace checks that judge against it see only this interface.
public interface EnrichmentRuns {

    /// Returns the latest Enrichment Run recorded for `requestId`.
    ///
    /// @return empty while no Enrichment Run has run for this request, the state in which `register.no-blocked-writes`
    ///         reports pending
    Optional<LatestRun> latestFor(UUID requestId);

    /// Loads the latest Enrichment Run of every request in `requestIds` in one statement and runs `body`, in which
    /// [#latestFor] answers for any of them from that batch.
    ///
    /// @apiNote The batch is visible to `body` on the calling thread only, and to nothing after `body` returns or
    ///          throws. A seam that does not batch just runs `body`.
    default <T> T withLatestPrefetched(Collection<UUID> requestIds, Supplier<T> body) {
        return body.get();
    }

    /// The offline read model the checks and the evaluation judge from.
    ///
    /// @param blockedWrites every identifier write the guard blocked on this run, empty when it blocked none
    /// @param steps         one report per step that ran, in execution order; a step the run ended before is absent
    record LatestRun(RunStatus status, List<BlockedWrite> blockedWrites, List<StepReport> steps) {

        /// Copies both lists into unmodifiable lists.
        public LatestRun {
            blockedWrites = List.copyOf(blockedWrites);
            steps = List.copyOf(steps);
        }

        /// Returns the report of the step named `step`, empty when that step did not run.
        ///
        /// @implNote A Manual run runs both trigger families, so one step can report from two enrichers; a `FAILED` or
        ///           `TIMED_OUT` report wins over the others, so that a clean pass never hides a failure.
        public Optional<StepReport> step(String step) {
            var reports = steps.stream().filter(report -> report.step().equals(step)).toList();
            return reports.stream().filter(StepReport::failedOrTimedOut).findFirst()
                    .or(() -> reports.stream().findFirst());
        }
    }

    /// How a run ended: CONFLICT when a guard blocked a write and so ended it, FAILED when an enricher threw,
    /// else SUCCEEDED.
    enum RunStatus {
        SUCCEEDED, FAILED, CONFLICT
    }

    /// One identifier write the guard refused: a step derived `attemptedValue` under `scheme`, which conflicts with the
    /// request's `existingValue` for `reason` (`COLLISION`, `FOREIGN_COUNTRY` or `NAME_MISMATCH`).
    record BlockedWrite(String scheme, String attemptedValue, String existingValue, String reason) {
    }

    /// One step's outcome on the run, folded across its passes.
    ///
    /// @param enricher      the name of the assembled enricher the step ran in
    /// @param step          the step's own [EnrichmentStep#getName()]
    /// @param failureReason why the step FAILED, null for every other outcome
    record StepReport(String enricher, String step, StepStatus outcome, @Nullable String failureReason) {

        /// Returns whether the step failed or exceeded its per-call timeout on every pass.
        public boolean failedOrTimedOut() {
            return outcome == StepStatus.FAILED || outcome == StepStatus.TIMED_OUT;
        }
    }

    /// What one step did on the run: derived something, threw, derived nothing, or exceeded its per-call timeout on
    /// every pass.
    enum StepStatus {
        OK, FAILED, NOTHING_TO_RUN, TIMED_OUT
    }
}
