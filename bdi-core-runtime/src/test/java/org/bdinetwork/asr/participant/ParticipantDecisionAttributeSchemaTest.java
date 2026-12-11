package org.bdinetwork.asr.participant;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.participant.entity.Participant;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.quarkus.test.junit.QuarkusTest;

/// Pins the database-level guarantee that a Participant holds each decision attribute at most once: the partial unique
/// index `uq_participant_decision_attribute_live` allows at most one live `ParticipantDecisionAttribute` join row per
/// participant and attribute, while the participant holds as many different attributes as its request handed over. Every
/// row here is persisted straight through the [OnboardingFixtures] direct-insert helpers, bypassing
/// `ParticipantAdmissionImpl` — the sole writer — so a rejection can only come from the database itself.
@QuarkusTest
@Tag("requires-database")
class ParticipantDecisionAttributeSchemaTest {

    @Inject
    OnboardingFixtures fixtures;

    @Test
    void directInsert_secondLiveJoinToTheSameAttribute_rejectedByPartialUniqueIndex() {
        var participantId = seed();
        var attributeId = fixtures.persistBareDecisionAttribute("terms-and-conditions-accepted");
        fixtures.persistParticipantJoinToAttributeDirectly(participantId, attributeId, false);

        var thrown = catchThrowable(
                () -> fixtures.persistParticipantJoinToAttributeDirectly(participantId, attributeId, false));

        assertThat(constraintNameOf(thrown)).isEqualTo("uq_participant_decision_attribute_live");
    }

    /// The participant holds every decision row its request handed over, next to the signed Terms and Conditions.
    @Test
    void directInsert_liveJoinToADifferentAttributeOfTheSameParticipant_succeeds() {
        var participantId = seed();
        fixtures.persistParticipantDecisionAttributeDirectly(participantId, false);
        var decision = fixtures.persistBareDecisionAttribute("terms-and-conditions-accepted");

        var id = fixtures.persistParticipantJoinToAttributeDirectly(participantId, decision, false);

        assertThat(id).isNotNull();
    }

    /// A soft-deleted join does not block a fresh live one to the same attribute.
    @Test
    void directInsert_liveJoinAfterSoftDeletedOneToTheSameAttribute_succeeds() {
        var participantId = seed();
        var attributeId = fixtures.persistBareDecisionAttribute("terms-and-conditions-accepted");
        fixtures.persistParticipantJoinToAttributeDirectly(participantId, attributeId, true);

        var id = fixtures.persistParticipantJoinToAttributeDirectly(participantId, attributeId, false);

        assertThat(id).isNotNull();
    }

    /// A second participant holding its own live join is unaffected by the first's.
    @Test
    void directInsert_liveJoinForAnotherParticipant_succeeds() {
        fixtures.persistParticipantDecisionAttributeDirectly(seed(), false);

        var id = fixtures.persistParticipantDecisionAttributeDirectly(seed(), false);

        assertThat(id).isNotNull();
    }

    private UUID seed() {
        return fixtures.persistBareParticipant(Participant.Status.Active);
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
