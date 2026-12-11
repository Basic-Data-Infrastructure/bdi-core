package org.bdinetwork.asr.onboarding.internal;

import org.jspecify.annotations.Nullable;

/// The outcome of one [org.bdinetwork.asr.onboarding.EnrichmentStep] inside one Enrichment Run, folded across the run's
/// passes and serialised inside its enricher's [EnricherOutcome]. The outcome values mean what they mean for the
/// enricher, applied to this one step.
///
/// @param step          the step's own [org.bdinetwork.asr.onboarding.EnrichmentStep#getName()]
/// @param failureReason why this step FAILED, null for every other outcome
public record StepOutcome(String step, EnricherOutcome.Outcome outcome, @Nullable String failureReason) {
}
