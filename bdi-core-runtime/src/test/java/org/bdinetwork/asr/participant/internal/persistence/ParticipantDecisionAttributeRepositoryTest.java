package org.bdinetwork.asr.participant.internal.persistence;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// [ParticipantDecisionAttributeRepository#findTermsAndConditionsSignedForParticipant]'s cardinality contract against a
/// real Postgres: exactly one live join returns that row, none returns empty, and a soft-deleted join never masks a
/// live one.
@QuarkusTest
@Tag("requires-database")
class ParticipantDecisionAttributeRepositoryTest {

    @Inject
    ParticipantDecisionAttributeRepository repository;

    @Inject
    OnboardingFixtures fixtures;

    @Test
    void findTermsAndConditionsSignedForParticipant_oneLiveJoin_returnsThatRow() {
        var participantId = fixtures.persistBareParticipant();

        var attributeId = QuarkusTransaction.requiringNew()
                .call(() -> fixtures.attachSignedTermsAndConditions(fixtures.reloadParticipant(participantId),
                        AttributeWithEvidence.Status.Verified, false));

        var found = QuarkusTransaction.requiringNew()
                .call(() -> repository.findTermsAndConditionsSignedForParticipant(participantId));

        assertThat(found).isPresent();
        assertThat(found.orElseThrow().id).isEqualTo(attributeId);
    }

    /// An admitted participant holds its request's decision rows through the same join, so the reader has to pick the
    /// signed Terms and Conditions out by type rather than take the participant's only join.
    @Test
    void findTermsAndConditionsSignedForParticipant_alongsideDecisionRows_returnsTheSignedTerms() {
        var participantId = fixtures.persistBareParticipant();
        fixtures.persistParticipantJoinToAttributeDirectly(participantId,
                fixtures.persistBareDecisionAttribute("contact-person-identity"), false);
        var attributeId = QuarkusTransaction.requiringNew()
                .call(() -> fixtures.attachSignedTermsAndConditions(fixtures.reloadParticipant(participantId),
                        AttributeWithEvidence.Status.Verified, false));
        fixtures.persistParticipantJoinToAttributeDirectly(participantId,
                fixtures.persistBareDecisionAttribute("valid-registered-company"), false);

        var found = QuarkusTransaction.requiringNew()
                .call(() -> repository.findTermsAndConditionsSignedForParticipant(participantId));

        assertThat(found).isPresent();
        assertThat(found.orElseThrow().id).isEqualTo(attributeId);
    }

    @Test
    void findTermsAndConditionsSignedForParticipant_noJoinAtAll_returnsEmpty() {
        var participantId = fixtures.persistBareParticipant();

        var found = QuarkusTransaction.requiringNew()
                .call(() -> repository.findTermsAndConditionsSignedForParticipant(participantId));

        assertThat(found).isEmpty();
    }

    @Test
    void findTermsAndConditionsSignedForParticipant_softDeletedJoinPlusLiveOne_returnsTheLiveRow() {
        var participantId = fixtures.persistBareParticipant();

        QuarkusTransaction.requiringNew()
                .run(() -> fixtures.attachSignedTermsAndConditions(fixtures.reloadParticipant(participantId),
                        AttributeWithEvidence.Status.Verified, true));
        var liveAttributeId = QuarkusTransaction.requiringNew()
                .call(() -> fixtures.attachSignedTermsAndConditions(fixtures.reloadParticipant(participantId),
                        AttributeWithEvidence.Status.Verified, false));

        var found = QuarkusTransaction.requiringNew()
                .call(() -> repository.findTermsAndConditionsSignedForParticipant(participantId));

        assertThat(found).isPresent();
        assertThat(found.orElseThrow().id).isEqualTo(liveAttributeId);
    }

    /// The reader filters twice: the join must be live AND the attribute it points at must be. Every other shape here
    /// is seeded through [OnboardingFixtures#attachSignedTermsAndConditions], which keeps the two flags equal, so only a
    /// direct insert can tell the second filter apart from the first.
    @Test
    void findTermsAndConditionsSignedForParticipant_liveJoinOverSoftDeletedAttribute_returnsEmpty() {
        var participantId = fixtures.persistBareParticipant();

        fixtures.persistParticipantDecisionAttributeDirectly(participantId, false, true);

        var found = QuarkusTransaction.requiringNew()
                .call(() -> repository.findTermsAndConditionsSignedForParticipant(participantId));

        assertThat(found).isEmpty();
    }
}
