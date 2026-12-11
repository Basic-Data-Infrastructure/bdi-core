package org.bdinetwork.asr.attribute.entity;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.quarkus.test.junit.QuarkusTest;

/// Pins the database-level guarantee the revisable acceptance answer rests on (TDR-CORE-0018): the partial unique index
/// `uq_onboarding_decision_attribute_live` allows at most one live join row per (request, type), so a revision can only
/// ever be an upsert. Every row these tests persist goes straight through
/// [OnboardingFixtures#persistDecisionAttributeDirectly], bypassing the writer, so a rejection can only come from the
/// database itself.
///
/// The index sits on `onboarding_request_decision_attribute (onboarding_request_id, type)` and is partial on that join's
/// `live` flag. The two tests labelled Collision are each one of the collisions a total `UNIQUE(onboarding_request_id,
/// type)` would cause. The factory that makes `type` copy the index keys on is pinned separately, needing no database,
/// in `org.bdinetwork.asr.onboarding.entity.OnboardingRequestDecisionAttributeFactoryTest`.
@QuarkusTest
@Tag("requires-database")
class OnboardingDecisionAttributeSchemaTest {

    private static final String DECISION = "valid-registered-company";

    private static final String SIGNED_TERMS = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;

    @Inject
    OnboardingFixtures fixtures;

    @Test
    void directInsert_secondLiveAnswerForSameDecision_rejectedByPartialUniqueIndex() {
        var requestId = seed();
        answerRow(requestId, DECISION);

        var thrown = catchThrowable(() -> answerRow(requestId, DECISION));

        assertThat(constraintNameOf(thrown)).isEqualTo("uq_onboarding_decision_attribute_live");
    }

    /// The same decision id under two different requests is two different answers, and neither blocks the other.
    @Test
    void directInsert_sameDecisionUnderAnotherRequest_succeeds() {
        answerRow(seed(), DECISION);

        assertThat(answerRow(seed(), DECISION)).isNotNull();
    }

    /// Collision 1: unsigning the Terms and Conditions soft-deletes the row and re-signing mints a fresh one, so a
    /// request holds several with only one live. A soft-deleted row's join is not live.
    @Test
    void directInsert_liveRowAfterSoftDeletedOneOfSameType_succeeds() {
        var requestId = seed();
        fixtures.persistDecisionAttributeDirectly(requestId, SIGNED_TERMS, true);

        assertThat(answerRow(requestId, SIGNED_TERMS)).isNotNull();
    }

    /// Collision 2: the signed T&C row and another decision's answer live side by side under one request, told apart by
    /// `type` alone — so the index has to be keyed by `type` and not by the request.
    @Test
    void directInsert_signedTermsAlongsideADecisionAnswer_succeeds() {
        var requestId = seed();
        answerRow(requestId, SIGNED_TERMS);

        assertThat(answerRow(requestId, DECISION)).isNotNull();
    }

    /// A request not yet submitted, so it holds none of the decision rows submit opens, seeded *without* the default
    /// signed Terms and Conditions — those rows are the ones under test, so the tests write their own rather than assert
    /// against the fixture's.
    private UUID seed() {
        return fixtures.aRequest().withoutSignedTermsAndConditions().in(Status.InProgress).id;
    }

    private UUID answerRow(UUID requestId, String type) {
        return fixtures.persistDecisionAttributeDirectly(requestId, type, false);
    }

    private static String constraintNameOf(Throwable thrown) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                return String.valueOf(violation.getConstraintName());
            }
        }
        throw new AssertionError("no ConstraintViolationException in the cause chain of " + thrown, thrown);
    }
}
