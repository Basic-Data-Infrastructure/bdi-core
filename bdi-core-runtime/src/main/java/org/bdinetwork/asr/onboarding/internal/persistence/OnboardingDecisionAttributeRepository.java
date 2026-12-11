package org.bdinetwork.asr.onboarding.internal.persistence;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [OnboardingDecisionAttribute] rows, keyed by UUID.
@ApplicationScoped
public class OnboardingDecisionAttributeRepository
        implements
        PanacheRepositoryBase<OnboardingDecisionAttribute, UUID> {

    /// The set of attribute ids a request holds, reached through its join rather than a direct association — see
    /// [org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttribute].
    private static final String OF_REQUEST = "id in (select j.onboardingDecisionAttribute.id from "
            + "OnboardingRequestDecisionAttribute j where j.onboardingRequest.id = ?1)";

    /// The live judgement row of the check bound to `?2` on the request bound to `?1`.
    private static final String JUDGEMENT_OF_CHECK = OF_REQUEST
            + " and judgement = true and type = ?2 and deleted = false";

    /// The answer rows: those this table carries for an acceptance decision, as opposed to a judgement row (`judgement
    /// = true`), whose `type` is an open-ended check id that may equal a decision id.
    private static final String ANSWER_ROWS = OF_REQUEST + " and deleted = false and judgement = false";

    /// Returns the request's row for one acceptance decision, or empty while the request holds none. There is at most
    /// one, which the writers revise rather than append to.
    ///
    /// @implNote `singleResultOptional`, not `firstResult`: the partial unique index
    ///           `uq_onboarding_decision_attribute_live` makes a second live row impossible, so a second one showing up
    ///           here is a broken invariant that should be read as such rather than silently picked between.
    public Optional<OnboardingDecisionAttribute> findAnswer(UUID requestId, String decisionId) {
        return find(ANSWER_ROWS + " and type = ?2", requestId, decisionId).singleResultOptional();
    }

    /// Returns a request's acceptance decisions by decision id, an unanswered one as [Status#Pending]. A decision the
    /// request holds no row for is absent, so each caller decides for itself how that reads.
    ///
    /// @throws IllegalStateException when one decision has two live answer rows — impossible while
    ///                               `uq_onboarding_decision_attribute_live` holds, and hidden rather than reported if
    ///                               this quietly kept the first of the two
    public Map<String, Status> answersByDecisionId(UUID requestId) {
        return find(ANSWER_ROWS, requestId).list().stream()
                .collect(Collectors.toMap(row -> row.type, row -> row.validationStatus, (first, second) -> {
                    throw new IllegalStateException(
                            "Two live answer rows for one acceptance decision of request " + requestId);
                }, LinkedHashMap::new));
    }

    /// Returns the request's live judgement attribute for `checkId`, or empty while nobody has judged it yet. There is
    /// at most one, since the partial unique index `uq_onboarding_decision_attribute_live_judgement` restricts the
    /// request's join rows on (`onboardingRequest`, `type`) where the join is live and `is_judgement` holds — exactly
    /// what a judgement row's join is.
    public Optional<OnboardingDecisionAttribute> findJudgement(UUID requestId, String checkId) {
        return find(JUDGEMENT_OF_CHECK, requestId, checkId).singleResultOptional();
    }
}
