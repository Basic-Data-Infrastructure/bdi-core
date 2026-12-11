package org.bdinetwork.asr.onboarding.internal;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.OnboardingReminderType;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// An event fired whenever an admin sends an applicant a reminder about a stalled onboarding request. Distinct from
/// [OnboardingStatusChangedEvent] since a reminder carries no `from`/`to` status pair — `status` never moves.
///
/// @apiNote Observed `AFTER_SUCCESS` by [EmailOnboardingRequestListener] (mails the applicant) and
///          [AuditingOnboardingRequestListener] (records the act against the request with actor and timestamp).
/// @param request      the request the reminder was sent about
/// @param actor        the reminding admin
/// @param reminderType the type of reminder sent
public record OnboardingReminderSentEvent(
        OnboardingRequest request,
        Actor actor,
        OnboardingReminderType reminderType) {
}
