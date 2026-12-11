package org.bdinetwork.asr.onboarding.dto;

/// The response to starting an eHerkenning step-up, carrying the redirect route to the broker entry page.
///
/// @apiNote The service does not know the frontend's origin, so it returns the route as data rather than an absolute
///          URL.
/// @param redirectRoute the frontend route, relative to the frontend base URL
public record StepUpStartResp(String redirectRoute) {
}
