package org.bdinetwork.asr.participant.internal;

import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.participant.FakeCallerOrganizationClaim;
import org.bdinetwork.asr.participant.TokenCallerOrganizationClaim;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

/// Proves the profile read filters soft-deleted rows explicitly (COMP-385 "Defect risk to test, not assume"): no
/// `@Where`/`@SQLRestriction` exists anywhere in the model, so a mapped association would otherwise surface a
/// soft-deleted identifier or Terms and Conditions signature. A happy path alone would never catch this.
@QuarkusTest
@Tag("requires-database")
class ParticipantProfileSoftDeleteTest {

    private static final SchemeUri SCHEME_0106 = new SchemeUri("urn:iso6523:0106");

    // A KvK number unique to this test, for the same reason as in ParticipantResourceTest: the seeded rows outlive the
    // test, and reusing 68750110 breaks LegalEntityIdentifierRepositoryTest's exactly-one-row assertion.
    private static final String SOFT_DELETE_KVK = "55512345";

    @Inject
    ParticipantRepository participants;

    @Inject
    OnboardingFixtures fixtures;

    @Test
    @TestSecurity(user = "softdelete-admin", roles = Roles.REQUESTOR)
    void byId_softDeletedIdentifierAndTermsAndConditions_areAbsentFromTheResponse() {
        var organizationId = UUID.randomUUID();
        var participant = seedWithSoftDeletedRows(organizationId);
        var alias = "urn_iso6523_0106_" + organizationId.toString().replace("-", "");
        QuarkusMock.installMockForType(
                new FakeCallerOrganizationClaim(Map.of(alias, Map.of("id", organizationId.toString()))),
                TokenCallerOrganizationClaim.class);

        given().when().get("/v1/participants/" + participant.id).then().statusCode(200)
                .body("identifiers", hasSize(0)).body("termsAndConditions", is(nullValue()));
    }

    private Participant seedWithSoftDeletedRows(UUID keycloakOrganizationId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var participant = new Participant();
            participant.status = Participant.Status.Active;
            participant.keycloakOrganizationId = keycloakOrganizationId;
            participants.persist(participant);

            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = new IdentifierUri(SCHEME_0106, SOFT_DELETE_KVK);
            identifier.deleted = true;
            participant.addIdentifier(identifier);
            participants.getEntityManager().persist(identifier);

            fixtures.attachSignedTermsAndConditions(participant, AttributeWithEvidence.Status.Verified, true);

            return participant;
        });
    }
}
