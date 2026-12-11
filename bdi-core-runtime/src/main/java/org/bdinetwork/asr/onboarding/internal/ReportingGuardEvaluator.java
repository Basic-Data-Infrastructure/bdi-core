package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import org.bdinetwork.asr.common.EnrichmentFact;
import org.bdinetwork.asr.onboarding.GuardEvaluator;
import org.bdinetwork.asr.onboarding.GuardView;

/// A [GuardEvaluator] that also reports the identifier writes it blocked, for the Enrichment Run record.
///
/// @apiNote [GuardEvaluator#vet] returns survivors alone, so blocked-write reporting rides this core-internal extension:
///          the SPI package does not know [BlockedIdentifierWrite]. [OnboardingGuards] accepts no other guard, since the
///          run ends on a conflict only when the guard reports the write it blocked.
interface ReportingGuardEvaluator extends GuardEvaluator {

    /// Vets `proposed` and returns the full verdict — survivors plus blocked writes.
    <F extends EnrichmentFact> GuardVerdict<F> vetReporting(GuardView request, List<F> proposed);

    /// Returns the survivors of [#vetReporting], discarding the blocked-write report.
    @Override
    default <F extends EnrichmentFact> List<F> vet(GuardView request, List<F> proposed) {
        return vetReporting(request, proposed).survivors();
    }
}
