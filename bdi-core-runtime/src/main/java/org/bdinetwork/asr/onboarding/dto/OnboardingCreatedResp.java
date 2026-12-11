package org.bdinetwork.asr.onboarding.dto;

/// Intake confirmation: the stored onboarding request view plus the frontend route where the applicant continues,
/// relative to the frontend's base URL. The route is the login-protected applicant edit page for this request, carrying
/// the `requestId` as a query parameter.
///
/// @apiNote The applicant reaches the page after setting a password through the Keycloak mail sent at intake.
public record OnboardingCreatedResp(OnboardingReqResp request, String continueUrl) {
}
