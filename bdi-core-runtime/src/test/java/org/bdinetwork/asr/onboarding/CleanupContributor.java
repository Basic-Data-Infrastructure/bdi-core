package org.bdinetwork.asr.onboarding;

/// A test-side hook an association assembly implements as a CDI bean to clear the rows its own plugins keep about
/// onboarding data. [OnboardingFixtures#deleteAllOnboardingData] calls every contributor inside its wipe transaction,
/// before it deletes the rows those plugin tables reference, so Core's fixtures stay free of any plugin class.
public interface CleanupContributor {

    /// Deletes the rows this contributor's tables hold against onboarding data. Runs in the caller's transaction.
    void deleteRowsReferencingOnboarding();
}
