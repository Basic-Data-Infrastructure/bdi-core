package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.GuardView;

/// One atomic guard inside an assembled [org.bdinetwork.asr.onboarding.GuardEvaluator]. A step vets the facts an
/// enrichment step proposed, before that step writes, and returns the survivors plus any [BlockedIdentifierWrite]s to
/// surface.
///
/// @apiNote The assembled guard folds its steps in order, handing each one the previous step's survivors. A step holds
///          no state and the verdict is a value, so a step is shared across concurrent runs.
/// @implSpec Vetting drops facts and admits facts; it does not alter one.
interface GuardStep {

    /// Vets `proposed` for `request`, returning the survivors and any blocked writes.
    ///
    /// @param <F>      the kind of fact the vetted step emits; the survivors keep it
    /// @param request  the view of the request being enriched
    /// @param proposed the facts handed to this step, in processing order
    <F extends EnrichmentFact> GuardVerdict<F> vet(GuardView request, List<F> proposed);
}
