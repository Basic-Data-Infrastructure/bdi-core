package org.bdinetwork.asr.onboarding.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.AttributeLifecycle;
import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.AttributeTransitions;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestDecisionAttributeRepository;
import org.jspecify.annotations.Nullable;

import static org.bdinetwork.asr.audit.Action.Modified;

/// Default [OnboardingDecisionAttributeWriter]: opens a request's decision rows at submit and fills the unanswered ones
/// at approve, each inside the calling verb's transaction, so a verb that rolls back leaves its rows as they stood.
@ApplicationScoped
class OnboardingDecisionAttributeWriterImpl implements OnboardingDecisionAttributeWriter {

    private final OnboardingDecisionAttributeRepository decisions;
    private final OnboardingRequestDecisionAttributeRepository decisionJoins;
    private final AuditRecorder auditRecorder;

    OnboardingDecisionAttributeWriterImpl(
            OnboardingDecisionAttributeRepository decisions,
            OnboardingRequestDecisionAttributeRepository decisionJoins,
            AuditRecorder auditRecorder) {
        this.decisions = decisions;
        this.decisionJoins = decisionJoins;
        this.auditRecorder = auditRecorder;
    }

    @Override
    public void openPendingDecisions(OnboardingRequest request, Set<String> declaredDecisionIds, Actor actor) {
        var held = decisions.answersByDecisionId(request.id).keySet();
        for (var decisionId : declaredDecisionIds) {
            if (held.contains(decisionId)) {
                continue;
            }
            var pending = new OnboardingDecisionAttribute();
            pending.type = decisionId;
            pending.createdBy = actor.sub();
            decisions.persist(pending);
            decisionJoins.persist(OnboardingRequestDecisionAttribute.of(request, pending, true, actor.sub()));
        }
    }

    @Override
    public void fillUnansweredDecisions(
            OnboardingRequest request,
            List<DecisionAdvice> declared,
            @Nullable String reason,
            Actor actor) {
        var unanswered = new LinkedHashMap<DecisionAdvice, OnboardingDecisionAttribute>();
        for (var advice : declared) {
            decisions.findAnswer(request.id, advice.decisionId())
                    .filter(row -> row.validationStatus == AttributeWithEvidence.Status.Pending)
                    .ifPresent(row -> unanswered.put(advice, row));
        }
        DecisionAdvice.requireApproveReasonFor(unanswered.keySet(), reason);

        unanswered.forEach((advice, row) -> {
            var transition = AttributeLifecycle.decisionAnswer(row.validationStatus, AttributeLifecycleAction.verify);
            row.validationStatus = transition.to();
            row.updatedBy = actor.sub();

            var overridden = advice.isOverriddenBy(AttributeLifecycleAction.verify);
            var overrideReason = overridden ? reason : null;
            auditRecorder.record(AttributeTransitions.DECISION_AUDIT_ENTITY_TYPE, request.id.toString(), Modified,
                    actor.sub().toString(), overrideReason,
                    new AttributeTransitions.DecisionAnswer(advice.decisionId(), transition.from().name(),
                            transition.to().name(), overrideReason,
                            advice.overriddenCheckIds(AttributeLifecycleAction.verify)));
        });
    }
}
