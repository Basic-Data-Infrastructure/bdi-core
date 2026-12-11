package org.bdinetwork.asr.onboarding;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/// The onboarding lifecycle policy thresholds, configurable under `onboarding.lifecycle`. This is the single
/// backend-owned source of truth for values that must agree between the GUI's queue markers and the (future, COMP-415)
/// reminder-mail trigger — changing one place here changes both.
@ConfigMapping(prefix = "onboarding.lifecycle")
public interface OnboardingLifecycleConfig {

    /// Returns the number of days of inactivity after which a live onboarding request is considered Overdue (see
    /// `OnboardingRequest#isLive`), when no per-status threshold applies. Both the admin queue's Overdue marker and the
    /// reminder-mail trigger read this same value.
    @WithDefault("7")
    int overdueThresholdDays();

    /// Per-status Overdue thresholds (COMP-527): each live status ages against its own configured threshold rather than
    /// the single [#overdueThresholdDays] constant. The agreed decision keeps every status at 7 days by default, but
    /// each is its own key so operators can diverge one status from the rest without changing the others.
    OverdueThresholdsByStatus overdueThresholdDaysByStatus();

    /// One threshold per live `OnboardingRequest.Status` (Created, InProgress, SentBack, NeedsReview), configurable
    /// under `onboarding.lifecycle.overdue-threshold-days-by-status`.
    interface OverdueThresholdsByStatus {

        @WithDefault("7")
        int created();

        @WithDefault("7")
        int inProgress();

        @WithDefault("7")
        int sentBack();

        @WithDefault("7")
        int needsReview();
    }
}
