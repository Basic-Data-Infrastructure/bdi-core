package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.OnboardingJudgements;
import org.bdinetwork.asr.onboarding.dto.JudgementResp;
import org.bdinetwork.asr.onboarding.dto.RecordJudgementReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestDecisionAttributeRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.hibernate.exception.ConstraintViolationException;

import io.quarkus.narayana.jta.QuarkusTransaction;

/// Default [OnboardingJudgements]: the judgement attribute row is created lazily on a check's first judgement and kept
/// forever afterward, with each judgement recorded as a fresh [Evidence] on it — so recording a second live judgement is
/// refused rather than silently mixing two verdicts on one row, while an admin who expires the first may still record a
/// new one.
///
/// @apiNote Two concurrent recordings on one check are separated by two database guards, whose loser is retried —
///          exactly as [OnboardingRequestServiceImpl#transitionDecision] already does for a decision answer. The
///          attribute row is guarded by `uq_onboarding_decision_attribute_live_judgement`, the verdict by
///          `uq_evidence_live_judgement`; the retry finds the winner's live verdict and gets the same 409 the liveness
///          check below gives a sequential caller.
@ApplicationScoped
public class OnboardingJudgementsImpl implements OnboardingJudgements {

    private static final String LIVE_ATTRIBUTE_INDEX = "uq_onboarding_decision_attribute_live_judgement";

    private static final String LIVE_VERDICT_GUARD = "uq_evidence_live_judgement";

    private final OnboardingRequestRepository requests;
    private final OnboardingDecisionAttributeRepository attributes;
    private final OnboardingRequestDecisionAttributeRepository decisionJoins;
    private final EvidenceService evidenceService;
    private final AttestationTypeResolver attestationTypes;

    OnboardingJudgementsImpl(
            OnboardingRequestRepository requests,
            OnboardingDecisionAttributeRepository attributes,
            OnboardingRequestDecisionAttributeRepository decisionJoins,
            EvidenceService evidenceService,
            AttestationTypeResolver attestationTypes) {
        this.requests = requests;
        this.attributes = attributes;
        this.decisionJoins = decisionJoins;
        this.evidenceService = evidenceService;
        this.attestationTypes = attestationTypes;
    }

    @Override
    public JudgementResp recordJudgement(UUID requestId, String checkId, Actor actor, RecordJudgementReq req) {
        if (req.rationale() == null || req.rationale().isBlank()) {
            throw new WebApplicationException("A judgement rationale is required", Response.Status.BAD_REQUEST);
        }
        try {
            return QuarkusTransaction.requiringNew().call(() -> record(requestId, checkId, actor, req));
        } catch (RuntimeException raced) {
            if (!violates(raced, LIVE_ATTRIBUTE_INDEX) && !violates(raced, LIVE_VERDICT_GUARD)) {
                throw raced;
            }
            // The loser now finds the winner's attribute row and verdict; recording into it correctly refuses with 409
            // when the winner's judgement is still live, which is the answer either caller should get either way.
            return QuarkusTransaction.requiringNew().call(() -> record(requestId, checkId, actor, req));
        }
    }

    private JudgementResp record(UUID requestId, String checkId, Actor actor, RecordJudgementReq req) {
        var request = liveRequest(requestId);

        var attribute = attributes.findJudgement(requestId, checkId).orElseGet(() -> {
            var fresh = new OnboardingDecisionAttribute();
            fresh.type = checkId;
            fresh.judgement = true;
            fresh.createdBy = actor.sub();
            attributes.persist(fresh);
            decisionJoins.persistAndFlush(OnboardingRequestDecisionAttribute.of(request, fresh, true, actor.sub()));
            return fresh;
        });

        if (attribute.liveJudgementEvidence().isPresent()) {
            throw liveJudgementConflict(requestId, checkId);
        }

        if (req.examinedEvidenceId() != null && !evidenceService.belongsToAny(request.legalEntityIdentifiersViaJoin(),
                decisionAttributesOf(request), req.examinedEvidenceId())) {
            throw new WebApplicationException(
                    "Evidence " + req.examinedEvidenceId() + " is not part of request " + requestId
                            + ", so it cannot be what was examined",
                    Response.Status.BAD_REQUEST);
        }

        var status = switch (req.verdict()) {
        case Approved -> Evidence.Status.Approved;
        case Rejected -> Evidence.Status.Rejected;
        };
        var newEvidence = new NewEvidence(EvidenceTypes.ADMIN_JUDGEMENT, Evidence.Source.ByAdmin, status, actor.sub(),
                req.rationale(), req.examinedEvidenceId());
        var evidence = evidenceService.record(attribute, newEvidence,
                attestationTypes.attestationTypes(EvidenceTypes.ADMIN_JUDGEMENT, request.intakeCountry, attribute));
        // Flushed, not merely persisted: createdAt is a @CreationTimestamp BEFORE_EXECUTION generator, populated on
        // the entity only once the insert actually runs — the response needs it right away.
        attributes.flush();

        return new JudgementResp(checkId, evidence.id, req.verdict(), req.rationale(), actor.sub(),
                evidence.createdAt, evidence.examinedEvidenceId);
    }

    @Override
    public void expireJudgement(UUID requestId, String checkId, String reason, Actor actor) {
        QuarkusTransaction.requiringNew().run(() -> {
            liveRequest(requestId);

            var evidence = attributes.findJudgement(requestId, checkId)
                    .flatMap(OnboardingDecisionAttribute::liveJudgementEvidence)
                    .orElseThrow(() -> new NotFoundException(
                            "No live judgement for check " + checkId + " on request " + requestId));

            // changeStatus writes the status directly, without consulting EvidenceLifecycle: that table only carries
            // an Approved -> expire edge, and a judgement's live evidence is Rejected exactly as often as Approved.
            evidenceService.changeStatus(evidence.id, Evidence.Status.Expired, reason, actor.sub().toString());
        });
    }

    /// Returns the request when it exists and is not soft-deleted — a judgement reads and writes against a live request
    /// only.
    ///
    /// @throws NotFoundException when no live request carries `requestId`
    private static List<OnboardingDecisionAttribute> decisionAttributesOf(OnboardingRequest request) {
        var joins = request.decisionAttributes;
        return joins == null ? List.of() : joins.stream().map(j -> j.onboardingDecisionAttribute).toList();
    }

    private OnboardingRequest liveRequest(UUID requestId) {
        return requests.findByIdOptional(requestId).filter(r -> !r.deleted)
                .orElseThrow(() -> new NotFoundException("No onboarding request with id " + requestId));
    }

    private static WebApplicationException liveJudgementConflict(UUID requestId, String checkId) {
        return new WebApplicationException("A live judgement already exists for check " + checkId + " on request "
                + requestId + "; expire it before recording a new one", Response.Status.CONFLICT);
    }

    /// Returns whether `thrown` is a violation of `constraint`, told apart by its own name so an unrelated violation is
    /// never mistaken for a lost race and handled as one.
    private static boolean violates(Throwable thrown, String constraint) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && constraint.equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
