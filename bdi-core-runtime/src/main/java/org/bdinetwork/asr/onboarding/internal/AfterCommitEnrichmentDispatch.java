package org.bdinetwork.asr.onboarding.internal;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;

/// An observer that re-fires [ExternalEnrichmentTriggered] asynchronously, onto the managed executor, once the
/// transaction that fired it has committed. The register poll therefore starts after the `* -> UnderReview` transition
/// committed and reads the committed row. A rolled-back transition never reaches this observer, so it never spends a
/// call.
///
/// @apiNote Synchronous fire selects only `@Observes` observers and asynchronous fire only `@ObservesAsync` ones, so the
///          re-fire cannot loop back here; it lands once in [EnrichmentRun#onExternalEnrichmentTriggered].
/// @implNote [EnrichmentInFlight] counts each re-fire until its observer's transaction completes. Delivery is at most
///           once — no retry, no outbox. The admin's manual "Enrich now" trigger recovers a lost run, and a failed one
///           is visible as a FAILED [EnrichmentRunRecord].
@ApplicationScoped
class AfterCommitEnrichmentDispatch {

    private final Event<ExternalEnrichmentTriggered> asyncTrigger;

    private final EnrichmentInFlight inFlight;

    AfterCommitEnrichmentDispatch(Event<ExternalEnrichmentTriggered> asyncTrigger, EnrichmentInFlight inFlight) {
        this.asyncTrigger = asyncTrigger;
        this.inFlight = inFlight;
    }

    void afterTransitionCommitted(
            @Observes(during = TransactionPhase.AFTER_SUCCESS) ExternalEnrichmentTriggered triggered) {
        inFlight.runDispatched();
        try {
            asyncTrigger.fireAsync(triggered).whenComplete((delivered, failure) -> inFlight.runFinished());
        } catch (RuntimeException dispatchFailure) {
            inFlight.runFinished();
            throw dispatchFailure;
        }
    }
}
