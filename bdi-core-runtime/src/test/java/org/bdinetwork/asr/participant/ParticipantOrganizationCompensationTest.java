package org.bdinetwork.asr.participant;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;

/// The organization half of the approve transaction is all-or-nothing (COMP-388): an organization that cannot be
/// created fails the whole approval, and one created before a later failure is deleted again when the transaction rolls
/// back. A compensation that itself fails is swallowed, so it can never replace the failure that caused the rollback.
@QuarkusTest
@Tag("requires-database")
class ParticipantOrganizationCompensationTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    @Inject
    OnboardingTransitions transitions;

    @Inject
    FakeParticipantOrganizations organizations;

    @Inject
    OnboardingFixtures fixtures;

    private final Actor admin = new Actor(UUID.randomUUID());

    @BeforeEach
    void wipe() {
        fixtures.deleteAllOnboardingData();
        organizations.reset();
    }

    @Test
    void approve_organizationCreationFails_leavesTheRequestUnderReviewWithNothingCreated() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var sibling = seedHolding(kvkNumber, Status.NeedsReview, "Sibling B.V.");
        var requestId = seedHolding(kvkNumber, Status.NeedsReview, FakeParticipantOrganizations.CREATE_FAILS_NAME);

        assertThatThrownBy(() -> transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON))
                .hasMessageContaining("Simulated Keycloak");

        assertThat(fixtures.reload(requestId).status()).isEqualTo(Status.NeedsReview);
        assertThat(fixtures.allParticipants()).isEmpty();
        assertThat(fixtures.reload(sibling).status()).as("no sibling is superseded by a failed approval")
                .isEqualTo(Status.NeedsReview);
        assertThat(organizations.created()).isEmpty();
        assertThat(organizations.deleted()).as("nothing was created, so there is nothing to compensate").isEmpty();
    }

    @Test
    void approve_failsAfterTheOrganizationWasCreated_deletesItAgain() {
        var requestId = seedHolding(OnboardingFixtures.uniqueKvkNumber(), Status.NeedsReview,
                FakeParticipantOrganizations.MEMBER_ADD_FAILS_NAME);

        assertThatThrownBy(() -> transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON))
                .hasMessageContaining("Simulated Keycloak");

        assertThat(fixtures.reload(requestId).status()).isEqualTo(Status.NeedsReview);
        assertThat(fixtures.allParticipants()).isEmpty();
        assertThat(organizations.deleted()).containsExactly(organizations.created().getFirst().id());
    }

    /// A compensation that fails is logged at WARN and swallowed: what surfaces is still the member-add failure that
    /// rolled the transaction back, not the failed delete that followed it.
    @Test
    void approve_compensatingDeleteAlsoFails_stillSurfacesTheOriginalFailure() {
        var requestId = seedHolding(OnboardingFixtures.uniqueKvkNumber(), Status.NeedsReview,
                FakeParticipantOrganizations.DELETE_FAILS_NAME);

        assertThatThrownBy(() -> transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON))
                .hasMessageContaining("member add failure");

        assertThat(fixtures.reload(requestId).status()).isEqualTo(Status.NeedsReview);
        assertThat(fixtures.allParticipants()).isEmpty();
        assertThat(organizations.deleted()).as("the compensation was attempted before it failed").hasSize(1);
    }

    private UUID seedHolding(String kvkNumber, Status state, String legalName) {
        return fixtures.aRequest().legalName(legalName).ownedBy(UUID.randomUUID())
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified).in(state).id;
    }
}
