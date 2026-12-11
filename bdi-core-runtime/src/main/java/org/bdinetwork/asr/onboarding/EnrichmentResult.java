package org.bdinetwork.asr.onboarding;

import java.util.List;

import org.bdinetwork.asr.common.EnrichmentFact;

/// The facts one [EnrichmentStep] derived for an onboarding request, plus whether the step's bounded call timed out. A
/// later fact may reference an identifier an earlier fact created.
///
/// @apiNote The step's own kind `F` travels from [EnrichmentStep#enrich] through the guard into [EnrichmentStep#write].
/// @param <F>         the kind of fact the step emits; [EnrichmentFact] itself for a mixed-kind step
/// @param facts       the facts derived, in processing order, empty when the step derived nothing
/// @param wasTimedOut whether the step's bounded call timed out, leaving the request unchanged
public record EnrichmentResult<F extends EnrichmentFact>(List<F> facts, boolean wasTimedOut) {

    /// Copies `facts` into an unmodifiable list.
    public EnrichmentResult {
        facts = List.copyOf(facts);
    }

    /// Creates a result for a step that ran to completion.
    public EnrichmentResult(List<F> facts) {
        this(facts, false);
    }

    /// Returns a result carrying no facts, for a step that could derive nothing.
    ///
    /// @apiNote Carrying no facts, it fits any step's fact kind.
    public static <F extends EnrichmentFact> EnrichmentResult<F> empty() {
        return new EnrichmentResult<>(List.of(), false);
    }

    /// Returns the no-change result of a bounded call that exceeded its timeout. The run writes nothing and retries the
    /// step on its next pass.
    ///
    /// @apiNote A persistent timeout keeps yielding no-change without blocking the run's termination.
    public static <F extends EnrichmentFact> EnrichmentResult<F> timedOut() {
        return new EnrichmentResult<>(List.of(), true);
    }

    /// Returns whether this result carries no facts. A step whose results are all empty is recorded as nothing-to-run.
    public boolean isEmpty() {
        return facts.isEmpty();
    }
}
