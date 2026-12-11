package org.bdinetwork.asr.onboarding.internal;

import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.context.ApplicationScoped;

/// Counts the asynchronous review-start enrichment runs that were dispatched and have not finished yet, so a caller
/// that must not race a run's late commit (the integration-test fixtures' wipe) can wait until none is in flight.
///
/// @apiNote A run counts from the moment [AfterCommitEnrichmentDispatch] hands it to the executor, which happens in the
///          committing thread, until the observer's transaction has committed or failed. The gauge observes the
///          dispatch; it changes nothing about it.
@ApplicationScoped
public class EnrichmentInFlight {

    private final AtomicInteger inFlight = new AtomicInteger();

    void runDispatched() {
        inFlight.incrementAndGet();
    }

    void runFinished() {
        inFlight.decrementAndGet();
    }

    /// The number of dispatched runs that have not finished.
    public int count() {
        return inFlight.get();
    }

    /// Whether no dispatched run is still in flight.
    public boolean isSettled() {
        return count() == 0;
    }
}
