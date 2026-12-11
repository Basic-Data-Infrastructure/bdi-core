package org.bdinetwork.asr.onboarding.internal;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.AttributeLifecycle;
import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.bdinetwork.asr.onboarding.PromotionPolicy;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingDecisionAttributeRepository;
import org.bdinetwork.asr.participant.IdentifierRanking;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.jspecify.annotations.Nullable;

/// Resolves the attribute set approve promotes under the association's [PromotionPolicy], and promotes it through
/// [AttributeLifecycle].
///
/// @apiNote Both verbs join the approve's transaction. Approve resolves first and refuses on [PromotionSet#refusals], so
///          a refused approve moves nothing.
@ApplicationScoped
class AttributePromotion {

    private final PromotionPolicy policy;
    private final OrganizationAliasSchemes schemes;
    private final OnboardingDecisionAttributeRepository decisions;
    private final OnboardingDecisionAttributeWriter decisionWriter;
    private final AuditRecorder auditRecorder;

    AttributePromotion(
            PromotionPolicy policy,
            OrganizationAliasSchemes schemes,
            OnboardingDecisionAttributeRepository decisions,
            OnboardingDecisionAttributeWriter decisionWriter,
            AuditRecorder auditRecorder) {
        this.policy = policy;
        this.schemes = schemes;
        this.decisions = decisions;
        this.decisionWriter = decisionWriter;
        this.auditRecorder = auditRecorder;
    }

    /// Returns the attributes approving `request` promotes, judged against `evaluation`'s declared decisions.
    PromotionSet resolve(OnboardingRequest request, Evaluation evaluation) {
        return PromotionSet.of(policy, IdentifierRanking.forCountry(schemes, request.rankingCountry()),
                request.legalEntityIdentifiersViaJoin(), DecisionAdvice.allOf(evaluation),
                decisions.answersByDecisionId(request.id));
    }

    /// Moves every `Pending` attribute in `promotion` to `Verified`, attributed to `actor` and audited.
    ///
    /// @implNote Decisions go through [OnboardingDecisionAttributeWriter#fillUnansweredDecisions], which audits them as
    ///           decision answers and refuses a fill against the advice without `reason`. Identifiers are audited as an
    ///           [IdentifierVerdict] under its entity type.
    void promote(OnboardingRequest request, PromotionSet promotion, @Nullable String reason, Actor actor) {
        decisionWriter.fillUnansweredDecisions(request, promotion.decisions(), reason, actor);
        for (var identifier : promotion.identifiers()) {
            if (identifier.validationStatus != Status.Pending) {
                continue;
            }
            var transition = AttributeLifecycle.transition(identifier.validationStatus,
                    AttributeLifecycleAction.verify);
            identifier.validationStatus = transition.to();
            identifier.updatedBy = actor.sub();
            auditRecorder.record(IdentifierVerdict.ENTITY_TYPE, identifier.id.toString(), Action.Modified,
                    actor.sub().toString(), null,
                    IdentifierVerdict.of(request.id, identifier, transition.from().name(), transition.to().name(),
                            null));
        }
    }
}
