package org.bdinetwork.asr.participant;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.participant.exceptions.IdentifierAlreadyHeldException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.test.junit.QuarkusTest;

/// Approving an onboarding request gives the admitted Participant its own Keycloak organization (COMP-388). Driven
/// through the lifecycle seam, so what is asserted is the behaviour of the approve verb rather than a call on a
/// collaborator: the organization id lands on the Participant row, and the applicant holds a seat in the organization.
@QuarkusTest
@Tag("requires-database")
class ParticipantOrganizationAdmissionTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    @Inject
    OnboardingTransitions transitions;

    @Inject
    ParticipantAdmission admission;

    @Inject
    FakeParticipantOrganizations organizations;

    @Inject
    OnboardingFixtures fixtures;

    private final Actor admin = new Actor(UUID.randomUUID());

    private final UUID applicant = UUID.randomUUID();

    @BeforeEach
    void wipe() {
        fixtures.deleteAllOnboardingData();
        organizations.reset();
    }

    @Test
    void approve_underReviewRequest_recordsTheCreatedOrganizationIdOnTheParticipant() {
        var requestId = seedApprovable(OnboardingFixtures.uniqueKvkNumber()).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var organization = onlyCreatedOrganization();
        assertThat(fixtures.allParticipants()).singleElement()
                .satisfies(participant -> assertThat(participant.keycloakOrganizationId).isEqualTo(organization.id()));
    }

    @Test
    void approve_underReviewRequest_createsOneOrganizationWithRecognizableNameAndStableAlias() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var requestId = seedApprovable(kvkNumber).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var participant = fixtures.allParticipants().getFirst();
        var expectedAlias = "participant-" + participant.id;
        var organization = onlyCreatedOrganization();

        assertThat(organization.name()).isEqualTo("Organised Probe B.V. (KvK " + kvkNumber + ")");
        assertThat(organization.organizationAlias()).isEqualTo(expectedAlias);
        assertThat(organization.description()).isEqualTo("Admitted from onboarding request " + requestId);
    }

    /// Verifies that two distinct requests with identical legal names but distinct identifiers are admitted without
    /// conflict, each receiving a disambiguated organization name (TDR-CORE-0054).
    @Test
    void approve_twoRequestsWithSameLegalNameAndDifferentIdentifiers_createsBothOrganizationsWithDisambiguatedNames() {
        var kvk1 = OnboardingFixtures.uniqueKvkNumber();
        var kvk2 = OnboardingFixtures.uniqueKvkNumber();

        var req1 = fixtures.aRequest().legalName("Shared Logistics B.V.").ownedBy(applicant)
                .address("Kade 1", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, kvk1, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview);
        var req2 = fixtures.aRequest().legalName("Shared Logistics B.V.").ownedBy(UUID.randomUUID())
                .address("Kade 2", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, kvk2, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview);

        transitions.approve(req1.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);
        transitions.approve(req2.id, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var created = organizations.created();
        assertThat(created).hasSize(2);
        assertThat(created.get(0).name()).isEqualTo("Shared Logistics B.V. (KvK " + kvk1 + ")");
        assertThat(created.get(1).name()).isEqualTo("Shared Logistics B.V. (KvK " + kvk2 + ")");
        assertThat(created.get(0).organizationAlias()).isNotEqualTo(created.get(1).organizationAlias());
    }

    @Test
    void approve_belgianRequestWithKboIdentifier_formatsOrganizationNameWithKbo() {
        var kboNumber = "0123456789";
        var schemeKbo = new SchemeUri("urn:iso6523:0208");
        var requestId = fixtures.aRequest().legalName("Belgian Freight N.V.").ownedBy(applicant)
                .address("Rue de la Loi 1", "1000", "Bruxelles", "BE")
                .country("BE")
                .identifier(schemeKbo, kboNumber, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var organization = onlyCreatedOrganization();
        assertThat(organization.name()).isEqualTo("Belgian Freight N.V. (KBO " + kboNumber + ")");
    }

    @Test
    void approve_requestWithLongLegalNameExceeding255Chars_truncatesLegalNameAndPreservesDisambiguatingSuffix() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var longLegalName = "A".repeat(300);
        var requestId = fixtures.aRequest().legalName(longLegalName).ownedBy(applicant)
                .address("Kade 1", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var organization = onlyCreatedOrganization();
        var expectedSuffix = " (KvK " + kvkNumber + ")";
        var expectedPrefix = "A".repeat(255 - expectedSuffix.length());
        assertThat(organization.name()).hasSize(255).isEqualTo(expectedPrefix + expectedSuffix);
    }

    @Test
    void approve_underReviewRequest_seatsTheApplicantAsUnmanagedMember() {
        var requestId = seedApprovable(OnboardingFixtures.uniqueKvkNumber()).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(organizations.unmanagedMembersOf(onlyCreatedOrganization().id())).containsExactly(applicant);
    }

    /// The admitted Participant becomes active at the approval decision itself: one admission, one instant.
    @Test
    void approve_underReviewRequest_stampsTheApprovalTimeAsTheParticipantsAdmissionTime() {
        var requestId = seedApprovable(OnboardingFixtures.uniqueKvkNumber()).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var reviewedAt = fixtures.reload(requestId).reviewedAt;
        assertThat(reviewedAt).isNotNull();
        assertThat(fixtures.allParticipants()).singleElement()
                .satisfies(participant -> assertThat(participant.admittedAt).isEqualTo(reviewedAt));
    }

    /// The Primary contact's name and e-mail come only from the applicant's account, so a request without one cannot be
    /// admitted: the refusal mints no organization and creates no Participant.
    @Test
    void approve_requestWithoutApplicantAccount_refusesAndCreatesNothing() {
        var requestId = fixtures.aRequest().legalName("Ownerless B.V.").withoutApplicantAccount()
                .address("Kade 5", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview).id;

        assertThatThrownBy(() -> transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("no applicant account");
        assertThat(organizations.created()).isEmpty();
        assertThat(fixtures.allParticipants()).isEmpty();
    }

    /// Admission is approve's to call: the guard reads the status, not the review time, since resubmit, send back,
    /// reject and archive stamp a review time too.
    @Test
    void admit_requestNotApproved_refusesAndCreatesNoParticipant() {
        var underReview = seedApprovable(OnboardingFixtures.uniqueKvkNumber()).id;

        assertThatThrownBy(() -> fixtures.withRequest(underReview, request -> admission.admit(request, admin)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("NeedsReview");
        assertThat(fixtures.allParticipants()).isEmpty();
    }

    /// Admission refuses an identifier a Participant already holds (COMP-379), and that has to hold for the
    /// organization too: the refusal mints no second organization and leaves the first Participant's recorded id alone.
    ///
    /// @implNote The refusal runs before the organization is minted, so there is nothing for the rollback compensation
    ///           to undo here — that path is [ParticipantOrganizationCompensationTest]'s subject.
    @Test
    void admit_identifierAlreadyHeldByAParticipant_mintsNoSecondOrganization() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        transitions.approve(seedApprovable(kvkNumber).id, admin, OnboardingFixtures.APPROVE_WITH_REASON);
        var firstOrganizationId = onlyCreatedOrganization().id();
        var rerun = fixtures.aRequest().identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified)
                .in(Status.Created).id;

        assertThatThrownBy(() -> fixtures.withRequest(rerun, request -> admission.admit(request, admin)))
                .isInstanceOf(IdentifierAlreadyHeldException.class);

        assertThat(organizations.created()).hasSize(1);
        assertThat(fixtures.allParticipants()).singleElement().satisfies(
                participant -> assertThat(participant.keycloakOrganizationId).isEqualTo(firstOrganizationId));
    }

    /// COMP-988: a request carrying a website is admitted with that value under the `website` profile attribute key.
    @Test
    void approve_withWebsite_writesWebsiteAsProfileAttribute() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var requestId = fixtures.aRequest().legalName("Organised Probe B.V.").ownedBy(applicant)
                .address("Kade 5", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified)
                .website("https://example.org").in(Status.NeedsReview).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(fixtures.allParticipants()).singleElement().satisfies(participant -> {
            var attributes = participant.profileAttributes;
            if (attributes == null) {
                throw new AssertionError("Expected participant.profileAttributes to be set");
            }
            assertThat(attributes.get("website").asText()).isEqualTo("https://example.org");
        });
    }

    /// COMP-988: a request without a website leaves the `website` key absent from the profile attributes entirely,
    /// rather than writing a null or empty value.
    @Test
    void approve_withoutWebsite_omitsWebsiteProfileAttribute() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var requestId = fixtures.aRequest().legalName("Organised Probe B.V.").ownedBy(applicant)
                .address("Kade 5", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(fixtures.allParticipants()).singleElement().satisfies(participant -> {
            var attributes = participant.profileAttributes;
            assertThat(attributes == null || !attributes.hasNonNull("website")).isTrue();
        });
    }

    /// TDR-CORE-0084: the owner becomes the Primary contact by reference, so the suspend/reactivate mail reaches an
    /// onboarded participant and follows the owner's e-mail in Keycloak. Only the phone, which Keycloak does not hold,
    /// is stored.
    @Test
    void approve_underReviewRequest_writesOneAccountBackedPrimaryContactForTheOwner() {
        var requestId = fixtures.aRequest().legalName("Contact Probe B.V.").ownedBy(applicant)
                .representativePhone("+31 20 5550199").address("Kade 5", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(Status.NeedsReview).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        var participant = fixtures.allParticipants().getFirst();
        assertThat(ParticipantFixtures.storedContactsOf(participant.id)).singleElement().satisfies(contact -> {
            assertThat(contact.contactType()).isEqualTo("Primary");
            assertThat(contact.keycloakUserId()).isEqualTo(applicant);
            assertThat(contact.fullName()).isNull();
            assertThat(contact.email()).isNull();
            assertThat(contact.phone()).isEqualTo("+31 20 5550199");
        });
    }

    @Test
    void approve_withVerifiedIdentifiers_passesThemToOrganizationProvisioner() {
        var kvkNumber = OnboardingFixtures.uniqueKvkNumber();
        var uri = new IdentifierUri(SCHEME_0106, kvkNumber);
        var requestId = seedApprovable(kvkNumber).id;

        transitions.approve(requestId, admin, OnboardingFixtures.APPROVE_WITH_REASON);

        assertThat(onlyCreatedOrganization().identifiers()).containsExactly(uri);
    }

    private FakeParticipantOrganizations.CreatedOrganization onlyCreatedOrganization() {
        assertThat(organizations.created()).hasSize(1);
        return organizations.created().getFirst();
    }

    /// An NL request the NL evaluator clears above ADVISORY: a full registered address plus one verified KvK identifier
    /// — the identifier the organization alias is minted from.
    private OnboardingRequest seedApprovable(String kvkNumber) {
        return fixtures.aRequest().legalName("Organised Probe B.V.").ownedBy(applicant)
                .address("Kade 5", "1011 AB", "Amsterdam", "NL")
                .identifier(SCHEME_0106, kvkNumber, AttributeWithEvidence.Status.Verified).in(Status.NeedsReview);
    }
}
