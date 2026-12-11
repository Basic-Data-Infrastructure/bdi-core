package org.bdinetwork.asr.onboarding.dto;

import java.util.Map;

/// The onboarding lifecycle's backend-owned global settings (COMP-580): a single source of truth the admin queue GUI
/// and the (future, COMP-415) reminder-mail trigger both read, so changing one backend value changes both.
///
/// @param overdueThresholdDays         the fallback Overdue threshold, kept for backward compatibility
/// @param overdueThresholdDaysByStatus the Overdue threshold per live status (COMP-527), keyed by
///                                     `OnboardingRequest.Status` name (`Created`, `InProgress`, `SentBack`,
///                                     `NeedsReview`); the GUI ages each status against its own entry here.
public record OnboardingSettingsResp(int overdueThresholdDays, Map<String, Integer> overdueThresholdDaysByStatus) {
}
