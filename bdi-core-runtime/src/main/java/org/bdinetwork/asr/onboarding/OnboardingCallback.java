package org.bdinetwork.asr.onboarding;

import java.net.URI;

import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.OnboardingCreatedResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingReqResp;

/// The core-side half of the onboarding SPI: an [OnboardingProvider] collects the intake data, the core persists it and
/// derives the applicant-facing confirmation. The exchange is DTO-in/DTO-out, so a provider never sees the core's JPA
/// model and no JAX-RS type crosses this seam — the provider builds the HTTP response itself.
///
/// @apiNote Where this half sits in the seam: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface OnboardingCallback {

    /// The applicant-facing confirmation of a completed intake: the stored request's canonical back-office location and
    /// the body telling the applicant where to continue.
    record IntakeConfirmation(URI location, OnboardingCreatedResp body) {
    }

    /// Persists a new onboarding request in `Created` state. The intake country travels inside `request`, stamped
    /// server-side by [CreateOnboardingReq#withIntakeCountry].
    ///
    /// @apiNote The intake country is the country whose provider handled the intake, distinct from the optional address
    ///          country inside the payload.
    /// @param request        validated intake payload, intake country already stamped
    /// @param applicantEmail the applicant's email, taken from the provider's own per-country DTO's validated
    ///                       `applicantEmail`
    /// @return view of the stored request, carrying a warning when an identifier already has an open request, and
    ///         without `applicantUserId` when the applicant's account is already claimed
    /// @throws org.bdinetwork.asr.onboarding.exceptions.ActiveParticipantExistsException when an identifier belongs to
    ///                                                                                   a participant
    OnboardingReqResp save(CreateOnboardingReq request, String applicantEmail);

    /// Derives the confirmation of a completed intake, which the provider renders as its 201 response.
    IntakeConfirmation onboardingSucceeded(OnboardingReqResp saved);
}
