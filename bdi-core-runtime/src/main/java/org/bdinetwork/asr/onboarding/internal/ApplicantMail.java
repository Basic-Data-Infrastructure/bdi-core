package org.bdinetwork.asr.onboarding.internal;

import java.util.Locale;
import java.util.Optional;

import org.bdinetwork.asr.common.RecipientLocales;
import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// What every mail to an applicant resolves the same way, whichever observer sends it: the locale it renders in, the
/// name it greets, and the absolute portal link its call-to-action points at. Shared by
/// [EmailOnboardingRequestListener] and [ApplicantInvitationListener] so a change to any of them lands once.
///
/// @implNote Reads the request on the caller's thread: an observer that sends asynchronously must call these before it
///           leaves the transaction's thread (ADR-00012).
final class ApplicantMail {

    private ApplicantMail() {
    }

    /// The locale a mail to the applicant renders in: [RecipientLocales]' ladder, with the locale of the request's
    /// account, the request's own locale as the intake step, and its [OnboardingRequest#mailCountry] as the
    /// country step.
    static Locale localeFor(OnboardingRequest request, ApplicantAccountProvisioner accountProvisioner) {
        var applicantUserId = request.applicantUserId;
        Optional<Locale> account = applicantUserId != null ? accountProvisioner.getLocale(applicantUserId)
                : Optional.empty();
        return RecipientLocales.resolve(account, request.preferredLocale(), request.mailCountry());
    }

    /// The name a mail to the applicant greets: the applicant's own, or a generic "Applicant" when the request
    /// has none.
    static String greetingName(OnboardingRequest request) {
        return request.applicantName != null ? request.applicantName : "Applicant";
    }

    /// The absolute portal link for `route`, a path relative to the portal's base URL.
    ///
    /// @param portalBaseUrl the participant portal's base URL, with or without a trailing slash
    static String portalUrl(String portalBaseUrl, String route) {
        var base = portalBaseUrl.endsWith("/") ? portalBaseUrl.substring(0, portalBaseUrl.length() - 1) : portalBaseUrl;
        return base + route;
    }
}
