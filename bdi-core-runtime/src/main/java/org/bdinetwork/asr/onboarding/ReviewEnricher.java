package org.bdinetwork.asr.onboarding;

/// The [OnboardingEnricher] family an Enrichment Run resolves once an admin starts review. Its steps call external
/// sources: the KvK and CBE register polls, the GLEIF LEI lookup, the VIES VAT-validity check.
///
/// @implSpec A multi-country step (GLEIF, VIES) is composed into every supporting country's enricher, because a run
///           resolves one enricher per country and family.
public interface ReviewEnricher extends OnboardingEnricher {
}
