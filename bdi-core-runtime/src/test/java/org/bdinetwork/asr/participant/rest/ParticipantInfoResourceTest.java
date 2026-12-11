package org.bdinetwork.asr.participant.rest;

import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

/// Tests [ParticipantInfoResource]'s own HTTP-boundary contract: both `X-Account-Id` and `X-Client-Id` are required (a
/// missing, blank or malformed header is a 400), resolution falls back to the `X-Account-Id` owner, the
/// `legal_identifiers` scope gate, and the wire shape of a resolved response.
@QuarkusTest
@Tag("requires-database")
class ParticipantInfoResourceTest {

    private static final String PATH = "/v1/participantinfo";
    private static final String ACCOUNT_ID_HEADER = "X-Account-Id";
    private static final String CLIENT_ID_HEADER = "X-Client-Id";
    private static final String SCOPES_HEADER = "X-Scopes";
    private static final String LEGAL_IDENTIFIERS = "legal_identifiers";

    // A KvK number unique to this test. These rows outlive the test (no rollback, no wipe), so sharing the common
    // 68750110 fixture number would break LegalEntityIdentifierRepositoryTest, which asserts that URI resolves to
    // exactly one row.
    private static final String OWN_KVK = "71122335";

    @Inject
    OnboardingFixtures fixtures;

    private UUID seedParticipant(@Nullable UUID keycloakOrganizationId, String verifiedUri) {
        return fixtures.persistParticipantWithVerifiedIdentifier(keycloakOrganizationId, verifiedUri);
    }

    private void seedSystem(UUID participantId, UUID keycloakClientId) {
        fixtures.persistSystem(participantId, keycloakClientId);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("deny, without the legal_identifiers scope, returns empty body")
    void getParticipantInfo_deny_withoutLegalIdentifiersScope_returnsEmptyBody() {
        var body = given()
                .header(ACCOUNT_ID_HEADER, UUID.randomUUID().toString())
                .header(CLIENT_ID_HEADER, "system-" + UUID.randomUUID())
                .header(SCOPES_HEADER, "openid,email")
                .when().get(PATH)
                .then().statusCode(200)
                .extract().asString();

        assertThat(body).isEqualTo("{}");
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("deny, without a scopes header, returns empty body")
    void getParticipantInfo_deny_withoutScopesHeader_returnsEmptyBody() {
        var body = given()
                .header(ACCOUNT_ID_HEADER, UUID.randomUUID().toString())
                .header(CLIENT_ID_HEADER, "system-" + UUID.randomUUID())
                .when().get(PATH)
                .then().statusCode(200)
                .extract().asString();

        assertThat(body).isEqualTo("{}");
    }

    /// The account owner's identifier is issued as stored, whatever its scheme: the KvK, and the LEI under its ISO 6523
    /// identity `urn:iso6523:0199`. The system's own owner holds a different identifier, which must not leak in.
    @ParameterizedTest
    @CsvSource({
            "urn:iso6523:0106:" + OWN_KVK + ", urn:bdi:legal-id:euid:NLNHR.12345678",
            "urn:iso6523:0199:5493001KJTIIGC8Y1R12, urn:bdi:legal-id:euid:NLNHR.87654321" })
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("happy, resolves to the X-Account-Id owner's legal identifiers claim")
    void getParticipantInfo_happy_resolvesToAccountIdOwnerLegalIdentifiersClaim(
            String accountOwnerUri,
            String clientOwnerUri) {
        var organizationId = UUID.randomUUID();
        seedParticipant(organizationId, accountOwnerUri);

        var systemOwnerParticipantId = seedParticipant(null, clientOwnerUri);
        var keycloakClientId = UUID.randomUUID();
        seedSystem(systemOwnerParticipantId, keycloakClientId);

        var uris = given()
                .header(ACCOUNT_ID_HEADER, organizationId.toString())
                .header(CLIENT_ID_HEADER, "system-" + keycloakClientId)
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(200)
                .extract().jsonPath().getList(LEGAL_IDENTIFIERS, String.class);

        assertThat(uris).containsExactly(accountOwnerUri);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, X-Account-Id header missing, returns bad request")
    void getParticipantInfo_fails_missingAccountIdHeader_returns400() {
        given()
                .header(CLIENT_ID_HEADER, "system-" + UUID.randomUUID())
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, X-Client-Id header missing, returns bad request")
    void getParticipantInfo_fails_missingClientIdHeader_returns400() {
        given()
                .header(ACCOUNT_ID_HEADER, UUID.randomUUID().toString())
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, both headers missing, returns bad request")
    void getParticipantInfo_fails_bothHeadersMissing_returns400() {
        given()
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, blank account id header, returns bad request")
    void getParticipantInfo_fails_blankAccountIdHeader_returns400() {
        given()
                .header(ACCOUNT_ID_HEADER, "")
                .header(CLIENT_ID_HEADER, "system-" + UUID.randomUUID())
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, blank client id header, returns bad request")
    void getParticipantInfo_fails_blankClientIdHeader_returns400() {
        given()
                .header(ACCOUNT_ID_HEADER, UUID.randomUUID().toString())
                .header(CLIENT_ID_HEADER, "  ")
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("happy, scopes header with surrounding whitespace and blank entries still resolves the claim")
    void getParticipantInfo_happy_scopesHeaderWithWhitespace_stillResolvesClaim() {
        var verifiedUri = "urn:iso6523:0106:" + OWN_KVK;
        var organizationId = UUID.randomUUID();
        seedParticipant(organizationId, verifiedUri);

        var uris = given()
                .header(ACCOUNT_ID_HEADER, organizationId.toString())
                .header(CLIENT_ID_HEADER, "system-" + UUID.randomUUID())
                .header(SCOPES_HEADER, " " + LEGAL_IDENTIFIERS + " ,,openid")
                .when().get(PATH)
                .then().statusCode(200)
                .extract().jsonPath().getList(LEGAL_IDENTIFIERS, String.class);

        assertThat(uris).containsExactly(verifiedUri);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, malformed account id, returns bad request")
    void getParticipantInfo_fails_malformedAccountId_returns400() {
        given()
                .header(ACCOUNT_ID_HEADER, "not-a-uuid")
                .header(CLIENT_ID_HEADER, "system-" + UUID.randomUUID())
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, client id missing the system- prefix, returns bad request")
    void getParticipantInfo_fails_clientIdMissingSystemPrefix_returns400() {
        given()
                .header(ACCOUNT_ID_HEADER, UUID.randomUUID().toString())
                .header(CLIENT_ID_HEADER, UUID.randomUUID().toString())
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }

    @Test
    @TestSecurity(user = "external-claims-mapper", roles = Roles.READ_CLAIMS)
    @DisplayName("fails, client id not a uuid after the system- prefix, returns bad request")
    void getParticipantInfo_fails_malformedClientId_returns400() {
        given()
                .header(ACCOUNT_ID_HEADER, UUID.randomUUID().toString())
                .header(CLIENT_ID_HEADER, "system-not-a-uuid")
                .header(SCOPES_HEADER, LEGAL_IDENTIFIERS)
                .when().get(PATH)
                .then().statusCode(400);
    }
}
