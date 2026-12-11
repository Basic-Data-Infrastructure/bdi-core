package org.bdinetwork.asr.onboarding;

import java.util.List;

/// One [BooleanAttributeId] together with the [OnboardingRequirement] checks that back it, as the country's
/// [OnboardingEvaluator] composed them (see the [onboarding decision
/// record](../../../../../../../../docs/arc42/09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)).
/// The evaluator states the grouping explicitly, so no consumer reconstructs it from a tag.
///
/// @apiNote This is not the [org.bdinetwork.asr.attribute.entity.Evidence] entity: `requirements` names the checks a
///          decision is judged against, never a document or verification record. The backing is many-to-many: the same
///          requirement may appear under more than one decision. That is expected, not an edge case, and it is plain
///          list membership rather than a schema concern. No evaluator shipped today groups a requirement under two
///          decisions; the SPI still permits it.
/// @param decision     the acceptance decision these checks back
/// @param requirements the checks backing it, in the order the admin should read them; may be empty
public record AttributeRequirement(BooleanAttributeId decision, List<OnboardingRequirement> requirements) {
}
