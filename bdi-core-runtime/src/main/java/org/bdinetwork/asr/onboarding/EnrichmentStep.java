package org.bdinetwork.asr.onboarding;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// One atomic enrichment operation — mint an EUID, poll a register for its facts, validate a VAT number. A step derives
/// its own facts ([#enrich]) and persists its own surviving facts ([#write]).
///
/// @apiNote Country resolution and trigger family belong to the [OnboardingEnricher] that composes the step. How the run
///          drives each step through `enrich -> guard.vet -> write` is described in
///          `bdi-core/docs/arc42/05-building-blocks/onboarding-enrichment-seam.md`.
/// @param <F> the kind of fact this step emits; [EnrichmentFact] itself for a mixed-kind step
public interface EnrichmentStep<F extends EnrichmentFact> {

    /// Returns this step's stable name, recorded on the Enrichment Run outcome.
    ///
    /// @implSpec Return a fixed value, by convention the simple class name. A `getClass()`-derived name would surface
    ///           the CDI `_ClientProxy` alias for a normal-scoped bean.
    String getName();

    /// Returns the evidence types this step writes, so a check waiting on one can name this step.
    ///
    /// @implSpec Return a fixed value: the `Evidence#type` of every row [#write] records. The request's country's
    ///           catalogue turns each type into the (target, Attestation Type) pairs it attests. A step writing no
    ///           evidence keeps the empty default.
    default Set<String> producedEvidenceTypes() {
        return Set.of();
    }

    /// Derives what it can from the request and its evidence. Persists nothing.
    ///
    /// @param request the view of the request being enriched, every earlier write of the run included
    /// @return the derived facts, empty when nothing could be derived
    EnrichmentResult<F> enrich(EnrichmentView request);

    /// Derives like [#enrich(EnrichmentView)], bounded by a per-call time budget.
    ///
    /// @implSpec A synchronous step ignores `timeout`; this default delegates. A step that waits on an asynchronous
    ///           result overrides this, caps the wait at `timeout`, and returns [EnrichmentResult#timedOut()] — a
    ///           no-change result the run retries on its next pass.
    default EnrichmentResult<F> enrich(EnrichmentView request, Duration timeout) {
        return enrich(request);
    }

    /// Writes this step's surviving facts back to the request, in the order given. Every fact in `survivors` has passed
    /// the [GuardEvaluator]: this method never receives a rejected fact.
    ///
    /// @implSpec Facts arrive as this step's own kind `F`, so a single-kind step overrides this without `instanceof`.
    ///           The default is a no-op for steps that persist nothing; a deriving step writes through the writers it
    ///           injects as members (e.g. an [EvidenceWriter]).
    /// @param survivors the facts to write, a subset of this step's own [#enrich] result
    /// @param request   the request being enriched; its identifier collection may be extended in place
    default void write(List<F> survivors, OnboardingRequest request) {
        // No-op: a step with nothing to persist leaves this.
    }
}
