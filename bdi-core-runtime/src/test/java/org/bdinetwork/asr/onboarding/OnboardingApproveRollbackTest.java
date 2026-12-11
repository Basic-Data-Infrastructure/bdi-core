package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.participant.ParticipantFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;

/// Admission and the sibling sweep share the approve transaction, so a failure while admitting undoes the whole
/// decision (COMP-379): the request is still UnderReview, no Participant exists, the identifiers are still the
/// request's, and no rival was rejected.
///
/// @implNote [ParticipantFixtures#failEveryAdmission] swaps in an admission that throws, which is how the test reaches a
///           failure without calling the admission seam itself.
@QuarkusTest
@Tag("requires-database")
class OnboardingApproveRollbackTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    @Inject
    OnboardingTransitions transitions;

    @Inject
    OnboardingFixtures fixtures;

    private final Actor admin = new Actor(UUID.randomUUID());

    @BeforeEach
    void wipe() {
        fixtures.deleteAllOnboardingData();
    }

    @Test
    void approve_admissionFails_leavesTheRequestUnderReviewWithNothingCreated() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var sibling = seedHolding(kvkNumber, Status.NeedsReview);
        var request = seedHolding(kvkNumber, Status.NeedsReview);

        ParticipantFixtures.failEveryAdmission();
        assertThatThrownBy(() -> transitions.approve(request, admin, OnboardingFixtures.APPROVE_WITH_REASON))
                .hasMessageContaining(ParticipantFixtures.ADMISSION_FAILURE);

        var reloaded = fixtures.reload(request);
        assertThat(reloaded.status()).isEqualTo(Status.NeedsReview);
        assertThat(reloaded.legalEntityIdentifiersViaJoin()).hasSize(1);
        assertThat(fixtures.allParticipants()).isEmpty();
        assertThat(fixtures.reload(sibling).status()).isEqualTo(Status.NeedsReview);
    }

    private UUID seedHolding(String kvkNumber, Status state) {
        return fixtures.aRequest().identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified)
                .in(state).id;
    }
}
