package org.bdinetwork.asr.participant.internal;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttestationType;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecords;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentService;
import org.bdinetwork.asr.document.DocumentTypes;
import org.bdinetwork.asr.document.NewDocument;
import org.bdinetwork.asr.governance.entity.TermsAndConditions;
import org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature;
import org.bdinetwork.asr.onboarding.FakeApplicantAccountProvisioner;
import org.bdinetwork.asr.onboarding.FakeEmailProvider;
import org.bdinetwork.asr.onboarding.FakeIdentityResolver;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.FakeCallerOrganizationClaim;
import org.bdinetwork.asr.participant.TokenCallerOrganizationClaim;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.Contact;
import org.bdinetwork.asr.participant.internal.persistence.ContactRepository;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntity;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantDecisionAttributeRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantProfileAttributeSchema;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantProfileAttributeSchemaRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.FakeSystemProvisioner;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemRepository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.MAP;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.http.ContentType;

/// The requestor-facing profile read endpoints, end to end through RestAssured, with the `organization` claim
/// substituted via a [FakeCallerOrganizationClaim] `QuarkusMock` install (COMP-385/COMP-396).
@QuarkusTest
@Tag("requires-database")
class ParticipantResourceTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    // A KvK number unique to this test. These rows outlive the test (no rollback, no wipe), so sharing the common
    // 68750110 fixture number would break LegalEntityIdentifierRepositoryTest, which asserts that URI resolves to
    // exactly one row.
    private static final String OWN_KVK = "90210044";

    @Inject
    ParticipantRepository participants;

    @Inject
    LegalEntityRepository legalEntities;

    @Inject
    ContactRepository contacts;

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    EvidenceService evidenceService;

    @Inject
    OnboardingTransitions transitions;

    @Inject
    SystemRepository systems;

    @Inject
    FakeSystemProvisioner systemProvisioner;

    @Inject
    AuditRecords auditRecords;

    @Inject
    FakeEmailProvider emailProvider;

    @Inject
    FakeIdentityResolver identities;

    @Inject
    FakeApplicantAccountProvisioner accounts;

    @Inject
    ParticipantProfileAttributeSchemaRepository attributeSchemas;

    @Inject
    DocumentService documentService;

    @Inject
    ParticipantDecisionAttributeRepository participantDecisionAttributes;

    private void claimingOrganization(UUID organizationId) {
        QuarkusMock.installMockForType(
                new FakeCallerOrganizationClaim(
                        Map.of(aliasOf(organizationId), Map.of("id", organizationId.toString()))),
                TokenCallerOrganizationClaim.class);
    }

    private void claimingOrganizations(UUID first, UUID second) {
        QuarkusMock.installMockForType(
                new FakeCallerOrganizationClaim(Map.of(aliasOf(first), Map.of("id", first.toString()), aliasOf(second),
                        Map.of("id", second.toString()))),
                TokenCallerOrganizationClaim.class);
    }

    private String aliasOf(UUID organizationId) {
        return "urn_iso6523_0106_" + organizationId.toString().replace("-", "");
    }

    @Test
    @TestSecurity(user = "northsea-admin", roles = Roles.REQUESTOR)
    void byId_withLinkedSystems_returnsSystems() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        var system = seedSystem(participant, "Test System");
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("linkedSystems.m2mClients", hasSize(1))
                .body("linkedSystems.m2mClients[0].id", is(system.id.toString()))
                .body("linkedSystems.m2mClients[0].name", is("Test System"));
    }

    private System seedSystem(Participant participant, String name) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var system = new System();
            system.participant = participant;
            system.name = name;
            system.keycloakClientId = UUID.randomUUID();
            systems.persist(system);
            return system;
        });
    }

    @Test
    @TestSecurity(user = "northsea-admin", roles = Roles.REQUESTOR)
    void byId_ownOrganizationsParticipant_returns200_ok() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("participantId", is(participant.id.toString()))
                .body("status", is("Active"))
                .body("legalEntity.primaryLegalName", is("Own Org B.V."))
                .body("legalEntity.website", is(nullValue()))
                .body("identifiers", hasSize(1))
                .body("identifiers[0].identifierUri", is("urn:iso6523:0106:" + OWN_KVK))
                .body("identifiers[0].evidence", hasSize(1))
                .body("identifiers[0].evidence[0].updatedAt", not(emptyOrNullString()))
                .body("termsAndConditions.validationStatus", is("Verified"))
                .body("contacts", hasSize(1))
                .body("contacts[0].contactType", is("Primary"))
                .body("linkedSystems.endpoints", hasSize(0))
                .body("linkedSystems.m2mClients", hasSize(0))
                .body("$", not(hasKey("keycloakOrganizationId")))
                .body("$", not(hasKey("ownerUserId")))
                .body("legalEntity", not(hasKey("legalEntityId")));
    }

    /// COMP-988: a website recorded on the Participant's schema-backed profile attributes reaches the
    /// own-profile response.
    @Test
    @TestSecurity(user = "northsea-admin", roles = Roles.REQUESTOR)
    void byId_withWebsiteAttribute_returnsWebsite() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        QuarkusTransaction.requiringNew().run(() -> {
            var reloaded = participants.findById(participant.id);
            var attributes = Objects.requireNonNull(reloaded.profileAttributes);
            ((ObjectNode) attributes).put("website", "https://example.org");
        });
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("legalEntity.website", is("https://example.org"));
    }

    /// TDR-CORE-0050: `participant_profile_attribute_schema` is seeded with the website attribute definition.
    @Test
    void participantProfileAttributeSchema_seededWithWebsiteAttributeDefinition() {
        List<ParticipantProfileAttributeSchema> schemas = attributeSchemas.listAll();

        assertThat(schemas).extracting(schema -> schema.key).containsExactly("website");
        assertThat(schemas).filteredOn(schema -> schema.key.equals("website")).singleElement()
                .satisfies(schema -> assertThat(schema.valueType)
                        .isEqualTo(ParticipantProfileAttributeSchema.ValueType.String));
    }

    /// The verification tab's four columns (COMP-397): every evidence row must carry its type, how it was validated,
    /// its status and a date, and the profile must carry no `checks` at all — the tab shows evidence only, never check
    /// outcomes. Asserted on the payload rather than the rendered page, so a missing column fails as a named field
    /// instead of an empty table cell.
    @Test
    @TestSecurity(user = "northsea-admin", roles = Roles.REQUESTOR)
    void byId_evidence_carriesTypeSourceStatusAndDate_andNoChecks() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("identifiers[0].evidence[0].type", is("KvkCheck"))
                .body("identifiers[0].evidence[0].source", is("Automatic"))
                .body("identifiers[0].evidence[0].validationStatus", is("Approved"))
                .body("identifiers[0].evidence[0].updatedAt", not(emptyOrNullString()))
                .body("$", not(hasKey("checks")));
    }

    /// Only an admin sees names: a member of an accepted participant learns that the register recorded or judged their
    /// evidence, never which admin did.
    @Test
    @TestSecurity(user = "northsea-admin", roles = Roles.REQUESTOR)
    void byId_evidenceTheRegisterRecorded_namesNoAdminToTheMember() {
        var organizationId = UUID.randomUUID();
        var participant = seedProfileJudgedBy("Jane Admin", organizationId);
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("identifiers[0].evidence.find { it.source == 'ByAdmin' }.createdBy", nullValue())
                .body("identifiers[0].evidence.find { it.source == 'ByAdmin' }.details", not(hasKey("judgedBy")));
    }

    @Test
    @TestSecurity(user = "naming-back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_associationAdmin_evidenceTheRegisterRecorded_namesTheAdmin() {
        var participant = seedProfileJudgedBy("Jane Admin", UUID.randomUUID());
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("identifiers[0].evidence.find { it.source == 'ByAdmin' }.createdBy.name", is("Jane Admin"))
                .body("identifiers[0].evidence.find { it.source == 'ByAdmin' }.details.judgedBy.name", is("Jane Admin"))
                .body("identifiers[0].evidence.find { it.source == 'ByAdmin' }.details.judgedBy.resolution",
                        is("Known"));
    }

    @Test
    @TestSecurity(user = "northsea-admin", roles = Roles.REQUESTOR)
    void byId_termsAndConditionsSignatureEvidence_namesNoSignerToTheMember() {
        var organizationId = UUID.randomUUID();
        var participant = seedProfileSignedTermsBy(UUID.randomUUID(), "Sam Signer", organizationId);
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("termsAndConditions.evidence[0].type", is("TermsAndConditionsSignature"))
                .body("termsAndConditions.evidence[0].createdBy", nullValue())
                .body("termsAndConditions.evidence[0].details", not(hasKey("signerUserId")))
                .body("termsAndConditions.evidence[0].details", not(hasKey("signedBy")))
                .body("termsAndConditions.evidence[0].details.version", not(emptyOrNullString()));
    }

    @Test
    @TestSecurity(user = "naming-back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_associationAdmin_termsAndConditionsSignatureEvidence_namesTheSigner() {
        var signerSub = UUID.randomUUID();
        var participant = seedProfileSignedTermsBy(signerSub, "Sam Signer", UUID.randomUUID());
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("termsAndConditions.evidence[0].type", is("TermsAndConditionsSignature"))
                .body("termsAndConditions.evidence[0].details.signerUserId", is(signerSub.toString()))
                .body("termsAndConditions.evidence[0].details.signedBy.name", is("Sam Signer"))
                .body("termsAndConditions.evidence[0].details.signedBy.resolution", is("Known"));
    }

    /// Seeds a full profile whose first identifier carries an admin judgement recorded by an admin named `adminName`.
    private Participant seedProfileJudgedBy(String adminName, UUID organizationId) {
        var participant = seedFullProfile(organizationId);
        var adminSub = UUID.randomUUID();
        identities.set(adminSub, adminName);
        QuarkusTransaction.requiringNew().run(() -> evidenceService.record(
                participants.findById(participant.id).identifiersViaJoin().getFirst(),
                new NewEvidence(EvidenceTypes.ADMIN_JUDGEMENT, Evidence.Source.ByAdmin, Evidence.Status.Approved,
                        adminSub),
                Set.of(AttestationType.PRESENT)));
        return participant;
    }

    private Participant seedProfileSignedTermsBy(UUID signerSub, String signerName, UUID organizationId) {
        var participant = seedFullProfile(organizationId);
        identities.set(signerSub, signerName);
        var docId = QuarkusTransaction.requiringNew().call(() -> {
            var caller = new CallerContext(UUID.randomUUID(), Set.of());
            var newDoc = new NewDocument(
                    DocumentTypes.TERMS_AND_CONDITIONS, "application/pdf", "terms.pdf", null);
            return documentService.store(caller, newDoc,
                    new ByteArrayInputStream("%PDF-1.5 content".getBytes())).id();
        });
        QuarkusTransaction.requiringNew().run(() -> {
            var signed = participantDecisionAttributes
                    .findTermsAndConditionsSignedForParticipant(participant.id).orElseThrow();
            var tc = new TermsAndConditions();
            tc.version = "1.0.0";
            tc.locale = "en-test-" + UUID.randomUUID();
            tc.documentId = docId;
            tc.isCurrent = false;
            participants.getEntityManager().persist(tc);

            var signature = new TermsAndConditionsSignature();
            signature.termsAndConditions = tc;
            signature.signerUserId = signerSub;
            participants.getEntityManager().persist(signature);

            var evidence = new Evidence();
            evidence.type = EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE;
            evidence.validationStatus = Evidence.Status.Approved;
            evidence.source = Evidence.Source.ByParticipant;
            evidence.termsAndConditionsSignature = signature;
            signed.addEvidence(evidence, Set.of(AttestationType.ACCEPTED));
            participants.getEntityManager().persist(evidence);
        });
        return participant;
    }

    @Test
    @TestSecurity(user = "alpine-admin", roles = Roles.REQUESTOR)
    void byId_anotherOrganizationsParticipant_failsWith404() {
        var ownedOrganization = UUID.randomUUID();
        var otherOrganization = UUID.randomUUID();
        var otherParticipant = seedFullProfile(otherOrganization);
        claimingOrganization(ownedOrganization);

        given().when().get("/v1/participants/" + otherParticipant.id).then().statusCode(404);
    }

    /// The admin counterpart to [#byId_anotherOrganizationsParticipant_failsWith404]: an association admin reaches a
    /// profile from the list-all, which spans every organization, so the by-id read must span it too. Without this the
    /// back office can list every participant and open only the one organization the admin happens to sit in — the
    /// defect behind the dev realm's `anneke`, a member of North Sea Logistics alone, getting a `404` on every other
    /// seeded participant.
    @Test
    @TestSecurity(user = "back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_associationAdmin_anotherOrganizationsParticipant_returns200_ok() {
        var otherParticipant = seedFullProfile(UUID.randomUUID(), "Other Org B.V.");
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants/" + otherParticipant.id).then().statusCode(200)
                .body("participantId", is(otherParticipant.id.toString()))
                .body("legalEntity.primaryLegalName", is("Other Org B.V."));
    }

    /// A request whose applicant gave no address country is admitted with the country its intake was stamped with, and
    /// the profile read reports it.
    @Test
    @TestSecurity(user = "country-back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_participantAdmittedFromAnIntakeOnlyCountryRequest_returnsThatCountry() {
        var request = fixtures.aRequest().legalName("Intake Country B.V.").ownedBy(UUID.randomUUID())
                .address("Kade 5", "1011 AB", "Amsterdam", null).country("NL")
                .identifier(SCHEME_0106, OnboardingFixtures.uniqueKvkNumber(), AttributeWithEvidence.Status.Verified)
                .in(OnboardingRequest.Status.NeedsReview);
        var summary = transitions.approve(request.id, new Actor(UUID.randomUUID()),
                OnboardingFixtures.APPROVE_WITH_REASON);
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants/" + summary.participantId()).then().statusCode(200)
                .body("legalEntity.countryCode", is("NL"));
    }

    /// An association admin carrying no `organization` claim at all is the realistic back-office token: the read must
    /// not depend on a claim the admin has no reason to hold (contrast
    /// [#byId_callerWithNoOrganizationClaim_failsWith403_notWith404], which is the requestor's rule).
    @Test
    @TestSecurity(user = "claimless-back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_associationAdminWithNoOrganizationClaim_returns200_ok() {
        var participant = seedFullProfile(UUID.randomUUID(), "Claimless Read B.V.");
        QuarkusMock.installMockForType(new FakeCallerOrganizationClaim(null), TokenCallerOrganizationClaim.class);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("participantId", is(participant.id.toString()));
    }

    /// The by-id counterpart to [#list_softDeletedParticipant_isExcluded]: lifting the membership rule for an admin
    /// must not also lift the soft-delete filter, or a row the association has deleted stays readable by id.
    @Test
    @TestSecurity(user = "deleting-back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_associationAdmin_softDeletedParticipant_failsWith404() {
        var participant = seedFullProfile(UUID.randomUUID(), "Deleted Read B.V.");
        QuarkusTransaction.requiringNew().run(() -> {
            var managed = participants.findById(participant.id);
            managed.deleted = true;
            participants.persist(managed);
        });

        given().when().get("/v1/participants/" + participant.id).then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "unknown-id-back-office-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_associationAdmin_unknownParticipant_failsWith404() {
        given().when().get("/v1/participants/" + UUID.randomUUID()).then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "listing-admin", roles = Roles.REQUESTOR)
    void mine_ownOrganization_returns200_ok() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/mine").then().statusCode(200).body("size()", is(1))
                .body("[0].participantId", is(participant.id.toString()))
                .body("[0].legalName", is("Own Org B.V.")).body("[0].status", is("Active"));
    }

    /// The requestor's own list behaves the same even for a caller who also happens to hold the admin role and is a
    /// member of an organization — `/mine` always scopes by the caller's own claim, never by role.
    @Test
    @TestSecurity(user = "listing-admin-member", roles = { Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    void mine_adminWhoIsAlsoOrganizationMember_returnsOwnParticipantOnly() {
        var organizationId = UUID.randomUUID();
        var ownParticipant = seedFullProfile(organizationId);
        seedFullProfile(UUID.randomUUID());
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/mine").then().statusCode(200).body("size()", is(1))
                .body("[0].participantId", is(ownParticipant.id.toString()));
    }

    /// The selector's data source (COMP-397): a caller seated in two Keycloak organizations must get BOTH participants,
    /// otherwise the "switch organisation" selector can only ever offer a subset of what the caller holds — and a
    /// single-holding caller would be routed straight past it to the wrong sole profile.
    @Test
    @TestSecurity(user = "two-org-admin", roles = Roles.REQUESTOR)
    void mine_callerSeatedInTwoOrganizations_returnsBothParticipants() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var firstParticipant = seedFullProfile(first);
        var secondParticipant = seedFullProfile(second);
        claimingOrganizations(first, second);

        given().when().get("/v1/participants/mine").then().statusCode(200).body("size()", is(2))
                .body("participantId",
                        containsInAnyOrder(firstParticipant.id.toString(), secondParticipant.id.toString()));
    }

    @Test
    @TestSecurity(user = "no-role-user", roles = "user")
    void mine_wrongRole_returns403_forbidden() {
        given().when().get("/v1/participants/mine").then().statusCode(403);
    }

    @Test
    void mine_unauthenticated_returns401() {
        given().when().get("/v1/participants/mine").then().statusCode(401);
    }

    /// COMP-600: the admin list-all sees a participant independent of the caller's own Keycloak organization membership
    /// — the row is not reachable at all through `/mine` for this admin.
    @Test
    @TestSecurity(user = "association-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_associationAdmin_returns200_ok_regardlessOfOwnOrganizationMembership() {
        var otherOrganization = UUID.randomUUID();
        var participant = seedFullProfile(otherOrganization);
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants").then().statusCode(200)
                .body("participantId", hasItem(participant.id.toString()))
                .body("find { it.participantId == '" + participant.id + "' }.legalName", is("Own Org B.V."))
                .body("find { it.participantId == '" + participant.id + "' }.status", is("Active"));
    }

    /// The profile carries the participant's own `created_at`, so a detail view needs no list read for it.
    @Test
    @TestSecurity(user = "created-at-admin", roles = Roles.REQUESTOR)
    void byId_profile_carriesTheParticipantsCreatedAt() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        var registered = Instant.parse("2024-03-05T10:15:30Z");
        backdate(participant.id, registered);
        claimingOrganization(organizationId);

        var createdAt = given().when().get("/v1/participants/" + participant.id).then().statusCode(200).extract()
                .path("createdAt").toString();

        assertThat(Instant.parse(createdAt)).isEqualTo(registered);
    }

    /// COMP-953: the admin Participants list's Location and Registered-since columns need `city`, `countryCode` and
    /// `createdAt` on every summary row, not just the requestor-facing profile read.
    @Test
    @TestSecurity(user = "location-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_summaryRow_carriesCityCountryCodeAndCreatedAt() {
        var participant = seedFullProfile(UUID.randomUUID());
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.city", is("Amsterdam"))
                .body("find { it.participantId == '" + participant.id + "' }.countryCode", is("NL"))
                .body("find { it.participantId == '" + participant.id + "' }.createdAt", not(emptyOrNullString()));
    }

    /// The `/mine` counterpart to [#list_summaryRow_carriesCityCountryCodeAndCreatedAt] — the same fields feed a
    /// participant's own view of its holdings, not only the admin list-all.
    @Test
    @TestSecurity(user = "location-lister", roles = Roles.REQUESTOR)
    void mine_summaryRow_carriesCityCountryCodeAndCreatedAt() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/mine").then().statusCode(200)
                .body("[0].city", is("Amsterdam"))
                .body("[0].countryCode", is("NL"))
                .body("[0].createdAt", not(emptyOrNullString()));
    }

    /// The soft-deleted-legal-entity counterpart to [#list_softDeletedLegalEntity_legalNameIsAbsent]: `city` and
    /// `countryCode` must go absent alongside `legalName`, not leak a stale address for a legal entity the batched
    /// lookup can no longer see.
    @Test
    @TestSecurity(user = "deleted-legal-entity-location-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_softDeletedLegalEntity_cityAndCountryCodeAreAbsent() {
        var participant = seedFullProfile(UUID.randomUUID());
        QuarkusTransaction.requiringNew().run(() -> {
            var managed = legalEntities.find("participant.id", participant.id).firstResult();
            managed.deleted = true;
            legalEntities.persist(managed);
        });
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.city", is((Object) null))
                .body("find { it.participantId == '" + participant.id + "' }.countryCode", is((Object) null));
    }

    /// Ordering contract: oldest `createdAt` first, matching the onboarding-requests admin list-all convention —
    /// otherwise the back-office table reshuffles between refreshes on incidental Postgres return order. Seeded out of
    /// order and backdated to fixed instants, so the assert cannot pass by insertion-order coincidence.
    @Test
    @TestSecurity(user = "ordering-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_ordersByOldestCreatedAtFirst() {
        var base = Instant.now();
        var newest = seedFullProfile(UUID.randomUUID());
        var oldest = seedFullProfile(UUID.randomUUID());
        var middle = seedFullProfile(UUID.randomUUID());
        backdate(newest.id, base.plusSeconds(300));
        backdate(oldest.id, base.plusSeconds(100));
        backdate(middle.id, base.plusSeconds(200));
        claimingOrganization(UUID.randomUUID());

        var ids = given().when().get("/v1/participants").then().statusCode(200).extract().body()
                .jsonPath().getList("participantId", String.class);

        assertThat(ids.indexOf(oldest.id.toString())).isLessThan(ids.indexOf(middle.id.toString()));
        assertThat(ids.indexOf(middle.id.toString())).isLessThan(ids.indexOf(newest.id.toString()));
    }

    /// Overrides the `@CreationTimestamp`-generated `created_at` after insert (Hibernate ignores any value set through
    /// the entity before persist).
    private void backdate(UUID participantId, Instant when) {
        QuarkusTransaction.requiringNew().run(() -> participants.getEntityManager()
                .createNativeQuery("update participant set created_at = :ts where participant_id = :id")
                .setParameter("ts", when).setParameter("id", participantId).executeUpdate());
    }

    @Test
    @TestSecurity(user = "requestor-only", roles = Roles.REQUESTOR)
    void list_requestor_returns403_forbidden() {
        given().when().get("/v1/participants").then().statusCode(403);
    }

    @Test
    void list_unauthenticated_returns401() {
        given().when().get("/v1/participants").then().statusCode(401);
    }

    /// A soft-deleted participant is filtered explicitly in [ParticipantRepository#listLive] (no `@SQLRestriction` in
    /// this codebase) and must never surface in the admin list-all.
    @Test
    @TestSecurity(user = "association-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_softDeletedParticipant_isExcluded() {
        var participant = seedFullProfile(UUID.randomUUID());
        QuarkusTransaction.requiringNew().run(() -> {
            var managed = participants.findById(participant.id);
            managed.deleted = true;
            participants.persist(managed);
        });

        given().when().get("/v1/participants").then().statusCode(200)
                .body("participantId", not(hasItem(participant.id.toString())));
    }

    /// The `/mine` counterpart to [#list_softDeletedParticipant_isExcluded]: a soft-deleted participant must be
    /// invisible to its OWN requestor too, not merely to the admin list-all — the asymmetry a partial fix would leave
    /// behind is a requestor who can still see (and act on) a participant the association has already deleted.
    @Test
    @TestSecurity(user = "own-deleted-lister", roles = Roles.REQUESTOR)
    void mine_softDeletedOwnParticipant_isExcluded() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        QuarkusTransaction.requiringNew().run(() -> {
            var managed = participants.findById(participant.id);
            managed.deleted = true;
            participants.persist(managed);
        });
        claimingOrganization(organizationId);

        given().when().get("/v1/participants/mine").then().statusCode(200).body("size()", is(0));
    }

    /// A soft-deleted LEGAL ENTITY (participant still live) must not surface a stale legal name via the batched lookup
    /// in `toSummary()` — the row should still appear (the participant itself is live) but with no legal name,
    /// consistent with [LegalEntityRepository#findByParticipant] filtering `deleted = false`.
    @Test
    @TestSecurity(user = "deleted-legal-entity-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_softDeletedLegalEntity_legalNameIsAbsent() {
        var participant = seedFullProfile(UUID.randomUUID());
        QuarkusTransaction.requiringNew().run(() -> {
            var managed = legalEntities.find("participant.id", participant.id).firstResult();
            managed.deleted = true;
            legalEntities.persist(managed);
        });
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.legalName", is((Object) null));
    }

    /// COMP-408. The portal collapses 403 and 404 into one "not found" view on purpose — distinguishing them would leak
    /// whether a participant id exists. The cost is diagnostic, and it has already misled a diagnosis once: a session
    /// whose admission never seated it in a Keycloak organization renders exactly the same page as a wrong id and a
    /// missing row. So the distinction is asserted HERE, where it is observable, rather than through the browser.
    @Test
    @TestSecurity(user = "claimless-admin", roles = Roles.REQUESTOR)
    void byId_callerWithNoOrganizationClaim_failsWith403_notWith404() {
        var participant = seedFullProfile(UUID.randomUUID());
        claimingNothing();

        // 403, not 404: the caller is refused for holding no organization at all, which is a different failure from
        // asking for a row that is not theirs (that case is byId_anotherOrganizationsParticipant_failsWith404).
        given().when().get("/v1/participants/" + participant.id).then().statusCode(403);
    }

    /// The `/mine` counterpart: an absent claim and "holds nothing" must stay distinguishable at the API even though
    /// the portal shows one state for both. An empty collection here, never an error.
    @Test
    @TestSecurity(user = "claimless-lister", roles = Roles.REQUESTOR)
    void mine_callerWithNoOrganizationClaim_returns200_empty() {
        seedFullProfile(UUID.randomUUID());
        claimingNothing();

        given().when().get("/v1/participants/mine").then().statusCode(200).body("size()", is(0));
    }

    /// A caller whose token carries no `organization` claim at all — the real shape of a session Keycloak admitted but
    /// never seated in an organization.
    private void claimingNothing() {
        QuarkusMock.installMockForType(new FakeCallerOrganizationClaim(null), TokenCallerOrganizationClaim.class);
    }

    /// A batched-lookup cross-check for [ParticipantResource#toSummary]: several participants with distinct legal
    /// names, in the admin list-all, must each keep their OWN name rather than one row's name leaking onto another's —
    /// the failure mode a wrong `Map` key (or a wrong join) in the batched lookup would introduce.
    @Test
    @TestSecurity(user = "batch-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_multipleParticipants_eachKeepsItsOwnLegalName() {
        var first = seedFullProfile(UUID.randomUUID(), "First Org B.V.");
        var second = seedFullProfile(UUID.randomUUID(), "Second Org B.V.");
        var third = seedFullProfile(UUID.randomUUID(), "Third Org B.V.");
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + first.id + "' }.legalName", is("First Org B.V."))
                .body("find { it.participantId == '" + second.id + "' }.legalName", is("Second Org B.V."))
                .body("find { it.participantId == '" + third.id + "' }.legalName", is("Third Org B.V."));
    }

    /// Same cross-check as [#list_multipleParticipants_eachKeepsItsOwnLegalName], through `/mine` for a caller seated
    /// in several organizations.
    @Test
    @TestSecurity(user = "batch-mine-admin", roles = Roles.REQUESTOR)
    void mine_multipleParticipants_eachKeepsItsOwnLegalName() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var firstParticipant = seedFullProfile(first, "First Own B.V.");
        var secondParticipant = seedFullProfile(second, "Second Own B.V.");
        claimingOrganizations(first, second);

        given().when().get("/v1/participants/mine").then().statusCode(200)
                .body("find { it.participantId == '" + firstParticipant.id + "' }.legalName", is("First Own B.V."))
                .body("find { it.participantId == '" + secondParticipant.id + "' }.legalName", is("Second Own B.V."));
    }

    /// COMP-631 regression: `primaryLegalName` is nullable (see [LegalEntity]), and the batched lookup in
    /// `toSummaries()` must not throw when a non-deleted legal entity has no name recorded yet — it must surface as
    /// `legalName: null` in the summary, exactly as the pre-batching per-row lookup did.
    @Test
    @TestSecurity(user = "null-name-admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_participantWithNullPrimaryLegalName_returns200_withNullLegalName() {
        var participant = seedFullProfile(UUID.randomUUID(), null);
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.legalName", is((Object) null));
    }

    /// The profile carries the stored admission time, not anything derived from the evidence on file.
    @Test
    @TestSecurity(user = "admitted-at-admin", roles = Roles.REQUESTOR)
    void byId_profile_carriesTheParticipantsAdmittedAt() {
        var organizationId = UUID.randomUUID();
        var participant = seedFullProfile(organizationId);
        var admitted = Instant.parse("2024-04-06T08:00:00Z");
        stampAdmittedAt(participant.id, admitted);
        claimingOrganization(organizationId);

        String admittedAt = given().when().get("/v1/participants/" + participant.id).then().statusCode(200).extract()
                .path("admittedAt");

        assertThat(admittedAt).as("profile admittedAt").isNotNull();
        assertThat(Instant.parse(admittedAt)).isEqualTo(admitted);
    }

    /// Reactivating is a re-admission: the participant is active again from the moment of reactivation, so its
    /// active-since time moves to that moment.
    @Test
    @TestSecurity(user = "admitted-at-reactivate-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_afterSuspend_movesAdmittedAtToTheReactivation() {
        var participant = seedParticipant(Participant.Status.Active);
        stampAdmittedAt(participant.id, Instant.parse("2024-04-06T08:00:00Z"));
        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        var before = Instant.now().truncatedTo(ChronoUnit.MICROS);
        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(204);
        var after = Instant.now();

        var reloaded = QuarkusTransaction.requiringNew().call(() -> participants.findById(participant.id));
        assertThat(reloaded.status).isEqualTo(Participant.Status.Active);
        assertThat(reloaded.admittedAt).isBetween(before, after);
    }

    /// Suspending pauses a participant without ending the period it has been active in: the time stays what it was.
    @Test
    @TestSecurity(user = "admitted-at-suspend-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_leavesAdmittedAtUnchanged() {
        var participant = seedParticipant(Participant.Status.Active);
        var admitted = Instant.parse("2024-04-06T08:00:00Z");
        stampAdmittedAt(participant.id, admitted);

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        var reloaded = QuarkusTransaction.requiringNew().call(() -> participants.findById(participant.id));
        assertThat(reloaded.status).isEqualTo(Participant.Status.Suspended);
        assertThat(reloaded.admittedAt).isEqualTo(admitted);
    }

    /// Gives a seeded participant a known admission time, which no endpoint sets directly.
    private void stampAdmittedAt(UUID participantId, Instant when) {
        QuarkusTransaction.requiringNew().run(() -> participants.getEntityManager()
                .createNativeQuery("update participant set admitted_at = :when where participant_id = :id")
                .setParameter("when", when).setParameter("id", participantId).executeUpdate());
    }

    private static final String SUSPEND_BODY = "{\"reason\":\"Repeated compliance failures.\"}";
    private static final String REACTIVATE_BODY = "{\"reason\":\"Issue resolved.\",\"motivation\":\"No further concerns.\"}";

    @Test
    @TestSecurity(user = "suspend-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_cascadesToConnectedSystems() {
        var participant = seedParticipant(Participant.Status.Active);
        var system = seedProvisionedSystem(participant, "Cascaded System");

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.status", is("Suspended"));
        assertThat(systemProvisioner.isSuspended(system.keycloakClientId)).isTrue();
        var systemTrail = auditRecords.listForEntity("System", system.id.toString());
        assertThat(systemTrail).as("the cascaded System Suspended record carries the fixed cascade reason and origin")
                .anySatisfy(audit -> {
                    assertThat(audit.action()).isEqualTo(Action.Suspended);
                    assertThat(audit.reason()).isEqualTo("participant suspended");
                    assertThat(Objects.requireNonNull(audit.payload()).path("reason").asText())
                            .isEqualTo("participant suspended");
                    assertThat(audit.payload().path("cascadedFrom").path("participantId").asText())
                            .isEqualTo(participant.id.toString());
                });
    }

    /// A participant's suspension reason stays on the participant's own record; every system it cascades to records the
    /// fixed reason "participant suspended", the acting admin, and the participant it cascaded from.
    @Test
    @TestSecurity(user = "suspend-two-systems-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_cascadedSystemsRecordFixedReasonWhileParticipantKeepsItsOwn() {
        var adminSub = UUID.nameUUIDFromBytes("suspend-two-systems-admin".getBytes(StandardCharsets.UTF_8));
        var participant = seedParticipant(Participant.Status.Active);
        var first = seedProvisionedSystem(participant, "First Cascaded System");
        var second = seedProvisionedSystem(participant, "Second Cascaded System");

        given().contentType(ContentType.JSON).body("{\"reason\":\"test investigation\"}").when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        for (var system : List.of(first, second)) {
            var trail = given().when().get("/v1/systems/" + system.id + "/audit-trail").then().statusCode(200)
                    .extract().jsonPath().getList("", Map.class);
            assertThat(trail).as("system %s records the cascade with the fixed reason", system.id)
                    .anySatisfy(r -> {
                        assertThat(r.get("action")).isEqualTo("Suspended");
                        assertThat(r.get("reason")).isEqualTo("participant suspended");
                        assertThat(r.get("performedBy")).isEqualTo(adminSub.toString());
                        assertThat(r.get("payload")).asInstanceOf(MAP).extractingByKey("reason")
                                .isEqualTo("participant suspended");
                        assertThat(r.get("payload")).asInstanceOf(MAP).extractingByKey("cascadedFrom")
                                .asInstanceOf(MAP).extractingByKey("participantId")
                                .isEqualTo(participant.id.toString());
                    });
        }

        var participantTrail = auditRecords.listForEntity("Participant", participant.id.toString());
        assertThat(participantTrail).as("the participant's own record keeps the admin's reason")
                .anySatisfy(audit -> {
                    assertThat(audit.action()).isEqualTo(Action.Suspended);
                    assertThat(audit.reason()).isEqualTo("test investigation");
                    assertThat(Objects.requireNonNull(audit.payload()).path("reason").asText())
                            .isEqualTo("test investigation");
                });

        var lookupsBefore = identities.resolveCount(adminSub);
        var activities = given().when().get("/v1/participants/" + participant.id + "/activities").then()
                .statusCode(200).extract().jsonPath().getList("", Map.class);
        assertThat(activities).filteredOn(a -> "suspended".equals(a.get("kind")))
                .singleElement().extracting(a -> a.get("reason")).isEqualTo("test investigation");
        assertThat(activities).filteredOn(a -> "system-suspended".equals(a.get("kind")))
                .hasSize(2).allSatisfy(a -> assertThat(a.get("reason")).isEqualTo("participant suspended"));
        assertThat(identities.resolveCount(adminSub) - lookupsBefore)
                .as("three entries by one admin cost one lookup, not one per entry").isEqualTo(1);
    }

    /// An archived system does not stop the participant's suspension from cascading to its live systems.
    @Test
    @TestSecurity(user = "suspend-archived-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_cascadesPastArchivedSystem() {
        var participant = seedParticipant(Participant.Status.Active);
        var archived = seedProvisionedSystem(participant, "Archived System");
        var live = seedProvisionedSystem(participant, "Live System");
        given().contentType(ContentType.JSON).body("{\"reason\":\"decommissioned\"}").when()
                .delete("/v1/systems/" + archived.id).then().statusCode(204);

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.status", is("Suspended"));
        assertThat(systemProvisioner.isSuspended(live.keycloakClientId)).isTrue();
    }

    @Test
    @TestSecurity(user = "suspend-conflict-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_deny_whenNotActive() {
        var participant = seedParticipant(Participant.Status.Suspended);

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(409);
    }

    @Test
    @TestSecurity(user = "suspend-noreason-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_deny_whenReasonMissing() {
        var participant = seedParticipant(Participant.Status.Active);

        given().contentType(ContentType.JSON).body("{}").when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "suspend-blankreason-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_deny_whenReasonBlank() {
        var participant = seedParticipant(Participant.Status.Active);

        given().contentType(ContentType.JSON).body("{\"reason\":\"   \"}").when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "suspend-audit-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_writesAuditRecordWithActorAndReason() {
        var participant = seedParticipant(Participant.Status.Active);

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        var trail = auditRecords.listForEntity("Participant", participant.id.toString());
        assertThat(trail).as("an audit record for the suspend").isNotEmpty();
        var audit = trail.get(0);
        assertThat(audit.action()).isEqualTo(Action.Suspended);
        assertThat(audit.performedBy()).as("the acting admin's Keycloak sub").isNotBlank();
        assertThat(audit.reason()).as("the reason sits on the record itself (TDR-CORE-0080)")
                .isEqualTo("Repeated compliance failures.");
        assertThat(Objects.requireNonNull(audit.payload()).path("reason").asText())
                .isEqualTo("Repeated compliance failures.");
    }

    @Test
    @TestSecurity(user = "reactivate-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_happy_doesNotReactivateConnectedSystems() {
        var participant = seedParticipant(Participant.Status.Suspended);
        var system = seedProvisionedSystem(participant, "Stays Suspended");
        systemProvisioner.suspend(system.keycloakClientId);

        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(204);

        given().when().get("/v1/participants").then().statusCode(200)
                .body("find { it.participantId == '" + participant.id + "' }.status", is("Active"));
        assertThat(systemProvisioner.isSuspended(system.keycloakClientId)).isTrue();
    }

    @Test
    @TestSecurity(user = "reactivate-conflict-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_deny_whenNotSuspended() {
        var participant = seedParticipant(Participant.Status.Active);

        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(409);
    }

    @Test
    @TestSecurity(user = "reactivate-noreason-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_deny_whenReasonMissing() {
        var participant = seedParticipant(Participant.Status.Suspended);

        given().contentType(ContentType.JSON).body("{\"motivation\":\"No further concerns.\"}").when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "reactivate-nomotivation-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_deny_whenMotivationMissing() {
        var participant = seedParticipant(Participant.Status.Suspended);

        given().contentType(ContentType.JSON).body("{\"reason\":\"Issue resolved.\"}").when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "reactivate-blankmotivation-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_deny_whenMotivationBlank() {
        var participant = seedParticipant(Participant.Status.Suspended);

        given().contentType(ContentType.JSON).body("{\"reason\":\"Issue resolved.\",\"motivation\":\"  \"}").when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "reactivate-audit-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_happy_writesAuditRecordWithActorReasonAndMotivation() {
        var participant = seedParticipant(Participant.Status.Suspended);

        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(204);

        var trail = auditRecords.listForEntity("Participant", participant.id.toString());
        assertThat(trail).as("an audit record for the reactivate").isNotEmpty();
        var audit = trail.get(0);
        assertThat(audit.action()).isEqualTo(Action.Unsuspended);
        assertThat(audit.performedBy()).as("the acting admin's Keycloak sub").isNotBlank();
        assertThat(audit.reason()).as("the reason sits on the record itself (TDR-CORE-0080)")
                .isEqualTo("Issue resolved.");
        assertThat(Objects.requireNonNull(audit.payload()).path("reason").asText()).isEqualTo("Issue resolved.");
        assertThat(audit.payload().path("motivation").asText()).as("the motivation stays a payload detail")
                .isEqualTo("No further concerns.");
    }

    /// The motivation is part of the logged reactivation decision, so the activity feed shows it beside the reason; a
    /// suspend records no motivation and shows none.
    @Test
    @TestSecurity(user = "activities-motivation-admin", roles = Roles.ASSOCIATION_ADMIN)
    void activities_happy_reactivatedEventCarriesTheMotivation() {
        var participant = seedParticipant(Participant.Status.Active);
        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);
        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(204);

        var activities = given().when().get("/v1/participants/" + participant.id + "/activities").then()
                .statusCode(200).extract().jsonPath().getList("", Map.class);

        assertThat(activities).filteredOn(a -> "reactivated".equals(a.get("kind"))).singleElement()
                .satisfies(a -> {
                    assertThat(a.get("reason")).isEqualTo("Issue resolved.");
                    assertThat(a.get("motivation")).isEqualTo("No further concerns.");
                });
        assertThat(activities).filteredOn(a -> "suspended".equals(a.get("kind"))).singleElement()
                .extracting(a -> a.get("motivation")).isNull();
    }

    /// An actor no identity provider knows reads as a former user, and one the provider could not be asked about as
    /// unavailable: in both the name is null, never the raw sub.
    @Test
    @TestSecurity(user = "activities-unresolved-admin", roles = Roles.ASSOCIATION_ADMIN)
    void activities_ofAnActorThatDoesNotResolve_carriesTheResolutionAndNoName() {
        var actorSub = UUID.nameUUIDFromBytes("activities-unresolved-admin".getBytes(StandardCharsets.UTF_8));
        var participant = seedParticipant(Participant.Status.Active);
        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        var former = given().when().get("/v1/participants/" + participant.id + "/activities").then().statusCode(200)
                .extract().jsonPath();
        assertThat(former.getString("find { it.kind == 'suspended' }.actorName")).isNull();
        assertThat(former.getString("find { it.kind == 'suspended' }.actorResolution")).isEqualTo("FormerUser");

        identities.setUnavailable(actorSub);
        var unavailable = given().when().get("/v1/participants/" + participant.id + "/activities").then()
                .statusCode(200).extract().jsonPath();
        assertThat(unavailable.getString("find { it.kind == 'suspended' }.actorName")).isNull();
        assertThat(unavailable.getString("find { it.kind == 'suspended' }.actorResolution")).isEqualTo("Unavailable");
    }

    /// COMP-977: the Activities tab folds a participant's own suspend/reactivate rows with its connected systems'
    /// suspend/unsuspend rows, newest first.
    @Test
    @TestSecurity(user = "activities-admin", roles = Roles.ASSOCIATION_ADMIN)
    void activities_happy_foldsParticipantAndSystemEventsNewestFirst() {
        var actorSub = UUID.nameUUIDFromBytes("activities-admin".getBytes(StandardCharsets.UTF_8));
        identities.set(actorSub, "Jane Admin");

        var participant = seedParticipant(Participant.Status.Active);
        var system = seedProvisionedSystem(participant, "Activity System");

        // Suspending the participant cascades to its connected system (ParticipantServiceImpl#cascadeSuspend), so
        // this one call already writes both a "suspended" (Participant) and a "system-suspended" (System) row.
        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        // The system cannot be unsuspended while its participant is suspended, so reactivate first.
        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(204);
        given().contentType(ContentType.JSON).body("{\"reason\":\"Cleared by the participant.\"}").when()
                .post("/v1/systems/" + system.id + "/unsuspend").then().statusCode(204);

        var systemTrail = given().when().get("/v1/systems/" + system.id + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(systemTrail).as("the cascaded System Suspended row carries the fixed cascade reason")
                .anySatisfy(r -> {
                    assertThat(r.get("action")).isEqualTo("Suspended");
                    assertThat(r.get("payload")).asInstanceOf(MAP)
                            .extractingByKey("reason")
                            .isEqualTo("participant suspended");
                });

        var body = given().when().get("/v1/participants/" + participant.id + "/activities").then().statusCode(200)
                .extract().jsonPath();
        var kinds = body.getList("kind", String.class);

        assertThat(kinds).hasSize(4);
        assertThat(kinds.get(0)).as("newest first: the explicit unsuspend happened after the cascaded suspend")
                .isEqualTo("system-unsuspended");
        assertThat(kinds.get(1)).as("the reactivation preceded the unsuspend").isEqualTo("reactivated");
        assertThat(kinds.subList(2, 4)).as("the cascaded suspend wrote both a participant and a system row")
                .containsExactlyInAnyOrder("suspended", "system-suspended");
        assertThat(body.getUUID("[0].actor")).as("actor of the explicit, admin-initiated unsuspend is recorded")
                .isNotNull();
        assertThat(body.getString("[0].actorName"))
                .as("actorName of a Suspended-kind entry is resolved via IdentityResolver (COMP-978)")
                .isEqualTo("Jane Admin");
        assertThat(body.getString("[0].actorResolution")).isEqualTo("Known");
        assertThat(body.getString("[0].occurredAt"))
                .as("occurredAt of the explicit, admin-initiated unsuspend is recorded").isNotNull();
    }

    @Test
    @TestSecurity(user = "activities-requestor", roles = Roles.REQUESTOR)
    void activities_deny_notAssociationAdmin_failsWith403() {
        var participant = seedParticipant(Participant.Status.Active);

        given().when().get("/v1/participants/" + participant.id + "/activities").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "activities-admin-404", roles = Roles.ASSOCIATION_ADMIN)
    void activities_deny_unknownParticipant_failsWith404() {
        given().when().get("/v1/participants/" + UUID.randomUUID() + "/activities").then().statusCode(404);
    }

    /// COMP-980: Suspend/Reactivate notify the participant's primary contact by email — the admin-portal copy claimed
    /// this already, but COMP-882 explicitly left it out of scope.
    @Test
    @TestSecurity(user = "suspend-email-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_notifiesPrimaryContactByEmail() {
        var participant = seedParticipantWithPrimaryContact(Participant.Status.Active, "notify@ownorg.example");
        emailProvider.clear();

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        var sent = emailProvider.getSentRequests().get(0);
        assertThat(sent.to()).isEqualTo("notify@ownorg.example");
        assertThat(sent.subject()).isEqualTo("email_participant_subject_suspended");
        assertThat(sent.templateId()).isEqualTo("participant-suspended.html");
        assertThat(sent.data()).containsEntry("reason", "Repeated compliance failures.");
    }

    @Test
    @TestSecurity(user = "reactivate-email-admin", roles = Roles.ASSOCIATION_ADMIN)
    void reactivate_happy_notifiesPrimaryContactByEmail() {
        var participant = seedParticipantWithPrimaryContact(Participant.Status.Suspended, "notify2@ownorg.example");
        emailProvider.clear();

        given().contentType(ContentType.JSON).body(REACTIVATE_BODY).when()
                .post("/v1/participants/" + participant.id + "/reactivate").then().statusCode(204);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).hasSize(1);
        var sent = emailProvider.getSentRequests().get(0);
        assertThat(sent.to()).isEqualTo("notify2@ownorg.example");
        assertThat(sent.subject()).isEqualTo("email_participant_subject_reactivated");
        assertThat(sent.templateId()).isEqualTo("participant-reactivated.html");
        assertThat(sent.data()).containsEntry("reason", "Issue resolved.");
        assertThat(sent.data()).containsEntry("motivation", "No further concerns.");
    }

    @Test
    @TestSecurity(user = "suspend-noemail-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_noPrimaryContact_skipsNotificationWithoutFailingTheSuspend() {
        var participant = seedParticipant(Participant.Status.Active);
        emailProvider.clear();

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        settle();
        assertThat(emailProvider.getSentRequests()).isEmpty();
    }

    /// TDR-CORE-0084: an account-backed contact stores no name or e-mail; the profile shows what Keycloak holds for the
    /// account, next to the phone the contact row stores.
    @Test
    @TestSecurity(user = "account-contact-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_accountBackedPrimaryContact_showsTheNameAndEmailTheAccountHolds() {
        var owner = accounts.seedNamedAccount("owner-" + UUID.randomUUID() + "@account.example", "Olga Owner");
        var participant = seedParticipantWithAccountBackedPrimaryContact(Participant.Status.Active, owner);
        var changed = "moved-" + UUID.randomUUID() + "@account.example";
        accounts.changeEmail(owner, changed);
        claimingOrganization(UUID.randomUUID());

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("contacts", hasSize(1))
                .body("contacts[0].contactType", is("Primary"))
                .body("contacts[0].fullName", is("Olga Owner"))
                .body("contacts[0].email", is(changed))
                .body("contacts[0].phone", is("+31 10 5550101"));
    }

    @Test
    @TestSecurity(user = "account-contact-outage-admin", roles = Roles.ASSOCIATION_ADMIN)
    void byId_accountLookupOutage_stillRendersTheContact_withoutNameOrEmail() {
        var owner = accounts.seedNamedAccount("outage-" + UUID.randomUUID() + "@account.example", "Otto Outage");
        var participant = seedParticipantWithAccountBackedPrimaryContact(Participant.Status.Active, owner);
        claimingOrganization(UUID.randomUUID());
        accounts.setLookupOutage(true);
        try {
            given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                    .body("contacts", hasSize(1))
                    .body("contacts[0].contactType", is("Primary"))
                    .body("contacts[0].fullName", is(nullValue()))
                    .body("contacts[0].email", is(nullValue()))
                    .body("contacts[0].phone", is("+31 10 5550101"));
        } finally {
            accounts.setLookupOutage(false);
        }
    }

    /// Changing the owner's e-mail in Keycloak is all it takes for the next suspend mail to go to the new address.
    @Test
    @TestSecurity(user = "account-suspend-email-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_accountBackedPrimaryContact_notifiesTheAddressTheAccountHoldsNow() {
        var owner = accounts.seedNamedAccount("before-" + UUID.randomUUID() + "@account.example", "Olga Owner");
        var participant = seedParticipantWithAccountBackedPrimaryContact(Participant.Status.Active, owner);
        var changed = "after-" + UUID.randomUUID() + "@account.example";
        accounts.changeEmail(owner, changed);
        emailProvider.clear();

        given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

        waitForEmails(1);
        assertThat(emailProvider.getSentRequests()).singleElement().extracting(sent -> sent.to()).isEqualTo(changed);
    }

    @Test
    @TestSecurity(user = "account-suspend-outage-admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_accountLookupOutage_suspendsWithoutSendingAMail() {
        var owner = accounts.seedNamedAccount("down-" + UUID.randomUUID() + "@account.example", "Dana Down");
        var participant = seedParticipantWithAccountBackedPrimaryContact(Participant.Status.Active, owner);
        emailProvider.clear();
        accounts.setLookupOutage(true);
        try {
            given().contentType(ContentType.JSON).body(SUSPEND_BODY).when()
                    .post("/v1/participants/" + participant.id + "/suspend").then().statusCode(204);

            settle();
            assertThat(emailProvider.getSentRequests()).isEmpty();
        } finally {
            accounts.setLookupOutage(false);
        }
        assertThat(QuarkusTransaction.requiringNew().call(() -> participants.findById(participant.id).status))
                .isEqualTo(Participant.Status.Suspended);
    }

    private Participant seedParticipantWithAccountBackedPrimaryContact(Participant.Status status, UUID owner) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = status;
            participant.ownerUserId = owner;
            participants.persist(participant);

            var legalEntity = new LegalEntity();
            legalEntity.participant = participant;
            legalEntity.primaryLegalName = "Account Backed Org B.V.";
            legalEntities.persist(legalEntity);

            var contact = new Contact();
            contact.legalEntity = legalEntity;
            contact.contactType = Contact.ContactType.Primary;
            contact.keycloakUserId = owner;
            contact.phone = "+31 10 5550101";
            contacts.persist(contact);

            return participant;
        });
    }

    private Participant seedParticipantWithPrimaryContact(Participant.Status status, String email) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = status;
            participants.persist(participant);

            var legalEntity = new LegalEntity();
            legalEntity.participant = participant;
            legalEntity.primaryLegalName = "Notified Org B.V.";
            legalEntities.persist(legalEntity);

            var contact = new Contact();
            contact.legalEntity = legalEntity;
            contact.contactType = Contact.ContactType.Primary;
            contact.fullName = "Notified Owner";
            contact.email = email;
            contacts.persist(contact);

            return participant;
        });
    }

    /// A short settle window for the async AFTER_SUCCESS mail observer, so a stray mail would have landed before a
    /// negative assertion runs.
    private void settle() {
        try {
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private void waitForEmails(int count) {
        long start = java.lang.System.currentTimeMillis();
        while (emailProvider.getSentRequests().size() < count && java.lang.System.currentTimeMillis() - start < 5000) {
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(e);
            }
        }
    }

    private Participant seedParticipant(Participant.Status status) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = status;
            participants.persist(participant);
            return participant;
        });
    }

    /// Unlike [#seedSystem], provisions the Keycloak client through [FakeSystemProvisioner] so
    /// `systemProvisioner.isSuspended(...)` and cascading suspend can actually resolve the client.
    private System seedProvisionedSystem(Participant participant, String name) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var system = new System();
            system.participant = participant;
            system.name = name;
            system.keycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), name);
            systems.persist(system);
            return system;
        });
    }

    private Participant seedFullProfile(UUID keycloakOrganizationId) {
        return seedFullProfile(keycloakOrganizationId, "Own Org B.V.");
    }

    private Participant seedFullProfile(UUID keycloakOrganizationId, @Nullable String legalName) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participant.keycloakOrganizationId = keycloakOrganizationId;
            participant.profileAttributes = JsonNodeFactory.instance.objectNode();
            participants.persist(participant);

            var legalEntity = new LegalEntity();
            legalEntity.participant = participant;
            legalEntity.primaryLegalName = legalName;
            legalEntity.street = "Kade";
            legalEntity.houseNumber = "5";
            legalEntity.postalCode = "1011AB";
            legalEntity.city = "Amsterdam";
            legalEntity.countryCode = "NL";
            legalEntity.verified = true;
            legalEntities.persist(legalEntity);

            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = new IdentifierUri(SCHEME_0106, OWN_KVK);
            participant.addIdentifier(identifier);
            participants.getEntityManager().persist(identifier);
            evidenceService.record(identifier, new NewEvidence(EvidenceTypes.KVK_CHECK, Evidence.Source.Automatic,
                    Evidence.Status.Approved, null), Set.of(AttestationType.PRESENT));

            fixtures.attachSignedTermsAndConditions(participant, AttributeWithEvidence.Status.Verified, false);

            var contact = new Contact();
            contact.legalEntity = legalEntity;
            contact.contactType = Contact.ContactType.Primary;
            contact.fullName = "Own Owner";
            contact.email = "owner@ownorg.example";
            contacts.persist(contact);

            return participant;
        });
    }
}
