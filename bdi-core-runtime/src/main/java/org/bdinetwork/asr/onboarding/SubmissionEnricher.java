package org.bdinetwork.asr.onboarding;

/// The [OnboardingEnricher] family an Enrichment Run resolves when a request is submitted. Its steps derive offline and
/// deterministically, such as minting an EUID or a VAT number from a stored national identifier, so derived data exists
/// before the request enters review.
public interface SubmissionEnricher extends OnboardingEnricher {
}
