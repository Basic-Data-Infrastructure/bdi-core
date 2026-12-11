package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import org.jspecify.annotations.Nullable;

/// The outcome of one enricher inside one Enrichment Run, serialised as a JSON array on [EnrichmentRunRecord]. Each
/// enricher carries its own outcome, so a partial failure names the enricher that broke:
///
/// - OK — the enricher ran and derived or recorded something;
/// - FAILED — the enricher threw, and `failureReason` says why;
/// - NOTHING_TO_RUN — the enricher ran and derived nothing (an empty [org.bdinetwork.asr.onboarding.EnrichmentResult]);
/// - TIMED_OUT — the enricher's bounded call exceeded its per-call timeout on every pass and never completed.
///
/// @apiNote The four outcomes let the admin tell a broken register poll from a lookup that found nothing, and a slow or
///          unreachable source from one that had nothing to contribute. TIMED_OUT and NOTHING_TO_RUN both leave the
///          request unchanged; the manual "Enrich now" re-run recovers a TIMED_OUT source.
/// @param enricher      the enricher's simple class name, the same name the run-level failure summary uses
/// @param failureReason why this enricher FAILED, null for every other outcome
/// @param failedStep    the [EnrichmentStep#getName()] of the step that threw, null for every other outcome and for an
///                      outcome recorded without a failedStep
/// @param steps         one outcome per step that ran, in composition order; a step the run ended before is absent, and
///                      a row recorded without steps reads as empty
public record EnricherOutcome(
        String enricher,
        Outcome outcome,
        @Nullable String failureReason,
        @Nullable String failedStep,
        List<StepOutcome> steps) {

    public enum Outcome {
        OK, FAILED, NOTHING_TO_RUN, TIMED_OUT
    }

    /// Copies `steps` into an unmodifiable list, reading a JSON row without the key as empty.
    public EnricherOutcome {
        steps = steps == null ? List.of() : List.copyOf(steps);
    }

    static EnricherOutcome ok(String enricher, List<StepOutcome> steps) {
        return new EnricherOutcome(enricher, Outcome.OK, null, null, steps);
    }

    /// Returns a TIMED_OUT outcome for a bounded call that never completed across the run's passes.
    static EnricherOutcome timedOut(String enricher, List<StepOutcome> steps) {
        return new EnricherOutcome(enricher, Outcome.TIMED_OUT, null, null, steps);
    }

    /// Returns a FAILED outcome carrying `failureReason` and the name of the step that threw.
    ///
    /// @apiNote Callers derive the reason from a caught exception via [org.bdinetwork.asr.common.Failures#reasonOf], so
    ///          a message-less exception does not land as the literal "null" in the run-level summary.
    static EnricherOutcome failed(
            String enricher,
            String failureReason,
            @Nullable String failedStep,
            List<StepOutcome> steps) {
        return new EnricherOutcome(enricher, Outcome.FAILED, failureReason, failedStep, steps);
    }

    static EnricherOutcome nothingToRun(String enricher, List<StepOutcome> steps) {
        return new EnricherOutcome(enricher, Outcome.NOTHING_TO_RUN, null, null, steps);
    }
}
