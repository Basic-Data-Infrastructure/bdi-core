package org.bdinetwork.asr.onboarding.dto;

import java.util.List;
import java.util.Map;

import org.bdinetwork.asr.onboarding.FieldOption;

/// Country-dispatch result of the anonymous intake lookup: the frontend route of the chosen provider's intake entry
/// page, relative to the frontend's own base URL, plus the fixed option sets of that provider's intake fields.
///
/// @apiNote The route travels as data rather than as a redirect, because the intake pages live on the frontend, whose
///          origin the service does not know. The frontend resolves the value against its own base URL and does not
///          parse it.
///
///          `fieldOptions` is keyed by intake field name and is empty — never absent — for a provider whose intake has
///          no field picking from a fixed set, so one response shape serves every country.
///
///          Also the answer of the module's own `OnboardingRoutes.intake(String)` lookup, which the resource returns
///          unchanged: the lookup result and the response body are the same two components, and the module publishes
///          both from its seam.
public record OnboardingIntakeResp(String entryUrl, Map<String, List<FieldOption>> fieldOptions) {
}
