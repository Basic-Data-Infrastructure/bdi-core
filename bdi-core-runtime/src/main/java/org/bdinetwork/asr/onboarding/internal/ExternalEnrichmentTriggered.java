package org.bdinetwork.asr.onboarding.internal;

import java.util.UUID;

/// Fired on every entry into review, from the requestor's `submit` and `resubmit`, so the Review Enrichment Run happens
/// off the transition's hot path.
///
/// @implNote Fired synchronously inside the transition's transaction. [AfterCommitEnrichmentDispatch] observes it after
///           commit and re-fires it asynchronously, so the run gets its own thread and transaction. The event carries
///           only the id, and the observer reloads the aggregate itself.
/// @param id the request to run Review enrichment against
record ExternalEnrichmentTriggered(UUID id) {
}
