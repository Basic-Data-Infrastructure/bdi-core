package org.bdinetwork.asr.onboarding.dto;

/// Country-dispatch result of the authenticated edit lookup: the frontend route of the chosen provider's applicant edit
/// page, relative to the frontend's own base URL.
///
/// @apiNote The frontend resolves the value against its own base URL and does not parse it.
public record OnboardingEditResp(String editUrl) {
}
