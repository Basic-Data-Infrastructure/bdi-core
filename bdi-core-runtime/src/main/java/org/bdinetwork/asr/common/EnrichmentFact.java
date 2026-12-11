package org.bdinetwork.asr.common;

/// One unit of onboarding data an [org.bdinetwork.asr.onboarding.EnrichmentStep] derived for an onboarding request. A
/// fact is descriptive: deriving one persists nothing.
///
/// @apiNote The kinds are
///          [org.bdinetwork.asr.onboarding.DerivedIdentifier], [RegisterFacts], [org.bdinetwork.asr.onboarding.VatValidity], and
///          any kind an association ships in its own module — the set is open, so extending enrichment leaves the ASR
///          core untouched.
public interface EnrichmentFact {
}
