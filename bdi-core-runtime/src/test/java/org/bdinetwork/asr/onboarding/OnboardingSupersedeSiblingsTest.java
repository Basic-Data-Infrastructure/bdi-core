package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;

/// Admitting a business register identifier settles every open contest over it: each rival request naming the same
/// identifier is superseded — moved to Rejected with a machine-set note that names the identifier (COMP-379). Driven
/// through the lifecycle seam, as [OnboardingTransitionsApprovalTest] does.
@QuarkusTest
@Tag("requires-database")
class OnboardingSupersedeSiblingsTest {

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

    /// A rival loses from whichever open state it sits in — the reason it lost has nothing to do with how far along
    /// it was.
    @ParameterizedTest
    @EnumSource(value = Status.class, names = { "Created", "InProgress", "SentBack", "NeedsReview" })
    void approve_openSiblingNamingTheAdmittedIdentifier_isRejectedWithANoteNamingIt(Status siblingState) {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var sibling = seedHolding(kvkNumber, siblingState);
        var approved = seedHolding(kvkNumber, Status.NeedsReview);

        transitions.approve(approved, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var reloaded = fixtures.reload(sibling);
        assertThat(reloaded.status()).isEqualTo(Status.Declined);
        assertThat(reloaded.reviewedBy).isEqualTo(admin.sub());
        assertThat(reloaded.lastDecisionNote).contains("urn:iso6523:0106:" + kvkNumber);
    }

    @Test
    void approve_underReviewRequest_isExcludedFromItsOwnSweepAndStaysApproved() {
        var approved = seedHolding(OnboardingFixtures.uniqueKvkNumber(), Status.NeedsReview);

        transitions.approve(approved, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(fixtures.reload(approved).status()).isEqualTo(Status.Approved);
    }

    @Test
    void approve_openRequestNamingAnotherIdentifier_isLeftAlone() {
        var bystander = seedHolding(OnboardingFixtures.uniqueKvkNumber(), Status.NeedsReview);
        var approved = seedHolding(OnboardingFixtures.uniqueKvkNumber(), Status.NeedsReview);

        transitions.approve(approved, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(fixtures.reload(bystander).status()).isEqualTo(Status.NeedsReview);
    }

    @Test
    void approve_withOpenSibling_namesTheSupersededRequestInTheAdmissionSummary() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var sibling = seedHolding(kvkNumber, Status.NeedsReview);
        var approved = seedHolding(kvkNumber, Status.NeedsReview);

        var summary = transitions.approve(approved, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(summary.superseded()).singleElement().satisfies(superseded -> {
            assertThat(superseded.requestId()).isEqualTo(sibling);
            assertThat(superseded.legalName()).isEqualTo("Fixture Probe B.V.");
            assertThat(superseded.identifiers()).containsExactly("urn:iso6523:0106:" + kvkNumber);
        });
    }

    /// A Cancelled sibling naming the same identifier is invisible to the sweep (COMP-411):
    /// [OpenRequestDuplicates] filters on [org.bdinetwork.asr.onboarding.internal.OnboardingLifecycle#isOpen], and
    /// Cancelled is terminal, so the approve neither throws nor touches the cancelled sibling — the regression the
    /// ticket names for adding a new terminal state.
    @Test
    void approve_cancelledSiblingNamingTheAdmittedIdentifier_isLeftAloneAndApproveSucceeds() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var cancelledSibling = seedHolding(kvkNumber, Status.Cancelled);
        var approved = seedHolding(kvkNumber, Status.NeedsReview);

        var summary = transitions.approve(approved, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(summary.superseded()).isEmpty();
        assertThat(fixtures.reload(cancelledSibling).status()).isEqualTo(Status.Cancelled);
        assertThat(fixtures.reload(approved).status()).isEqualTo(Status.Approved);
    }

    private UUID seedHolding(String kvkNumber, Status state) {
        return fixtures.aRequest().identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified)
                .in(state).id;
    }
}
