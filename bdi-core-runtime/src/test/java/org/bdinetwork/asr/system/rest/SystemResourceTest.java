package org.bdinetwork.asr.system.rest;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.FakeIdentityResolver;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.participant.FakeCallerOrganizationClaim;
import org.bdinetwork.asr.participant.TokenCallerOrganizationClaim;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.system.FakeSystemProvisioner;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemRepository;
import org.bdinetwork.asr.system.dto.SystemArchiveReq;
import org.bdinetwork.asr.system.dto.SystemCreateReq;
import org.bdinetwork.asr.system.dto.SystemDetailsResp;
import org.bdinetwork.asr.system.dto.SystemSuspendReq;
import org.bdinetwork.asr.system.dto.SystemUnsuspendReq;
import org.bdinetwork.asr.system.dto.SystemUpdateReq;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.MAP;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;

@QuarkusTest
@Tag("requires-database")
class SystemResourceTest {

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    SystemRepository systemRepository;

    @Inject
    FakeSystemProvisioner systemProvisioner;

    @Inject
    FakeIdentityResolver identities;

    @Inject
    AuditRecorder auditRecorder;

    @Inject
    TestIdentityAssociation testIdentity;

    private UUID seedParticipant() {
        return seedParticipant(null);
    }

    private UUID seedParticipant(@Nullable UUID organizationId) {
        return seedParticipant(organizationId, Participant.Status.Active);
    }

    private UUID seedParticipant(@Nullable UUID organizationId, Participant.Status status) {
        return fixtures.persistBareParticipant(status, organizationId);
    }

    private void claimingOrganization(UUID organizationId) {
        var alias = "urn_iso6523_0106_" + organizationId.toString().replace("-", "");
        QuarkusMock.installMockForType(
                new FakeCallerOrganizationClaim(Map.of(alias, Map.of("id", organizationId.toString()))),
                TokenCallerOrganizationClaim.class);
    }

    private UUID seedSystem(UUID participantId, String name, UUID keycloakClientId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var s = new System();
            s.participant = fixtures.reloadParticipant(participantId);
            s.name = name;
            s.keycloakClientId = keycloakClientId;
            systemRepository.persist(s);
            return s.id;
        });
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void create_happy_asAdmin() {
        var participantId = seedParticipant();
        var name = "Test System";

        var req = new SystemCreateReq(participantId, name, null);

        var respId = given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().post("/v1/systems")
                .then().statusCode(201)
                .extract().jsonPath().getUUID("id");

        assertThat(respId).isNotNull();
        var system = systemRepository.findByIdOptional(respId).orElseThrow();
        assertThat(system.name).isEqualTo(name);
        assertThat(system.keycloakClientId).isNotNull();
        assertThat(systemProvisioner.hasClient(system.keycloakClientId)).isTrue();
        assertThat(system.participant.id).isEqualTo(participantId);
    }

    /// GET /v1/systems?participantId= returns the caller's own systems, association-admin bypasses ownership, and a
    /// foreign participantId is rejected by the same guard as the single-system GET.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_happy_asAdmin_returnsParticipantsSystems() {
        var participantId = seedParticipant();
        seedSystem(participantId, "System A", UUID.randomUUID());
        seedSystem(participantId, "System B", UUID.randomUUID());

        var names = given()
                .when().get("/v1/systems?participantId=" + participantId)
                .then().statusCode(200)
                .extract().jsonPath().getList("name", String.class);

        assertThat(names).containsExactlyInAnyOrder("System A", "System B");
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void list_happy_asRequestor_forOwnParticipant() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);
        seedSystem(participantId, "My System", UUID.randomUUID());

        given()
                .when().get("/v1/systems?participantId=" + participantId)
                .then().statusCode(200)
                .body("size()", is(1))
                .body("[0].name", is("My System"));
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void list_deny_anotherOrgsParticipant() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);
        seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        given()
                .when().get("/v1/systems?participantId=" + otherParticipantId)
                .then().statusCode(404);
    }

    /// Only an association admin may omit `participantId`; a requestor still names whose systems it lists.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void list_fails_missingParticipantId_asRequestor() {
        given()
                .when().get("/v1/systems")
                .then().statusCode(400);
    }

    /// Without `participantId` an association admin lists every system of every participant, named, each an own system
    /// with one status and a validity running from its creation until its archive audit record; suspension does not
    /// end it.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void listAll_asAdmin_spansParticipants_withNameStatusRelationshipTypeAndValidity() {
        var firstParticipant = fixtures.persistNamedParticipant("North Sea Logistics B.V.");
        var secondParticipant = fixtures.persistNamedParticipant("Antwerp Freight Analytics BV");
        var liveId = seedSystem(firstParticipant, "Live", systemProvisioner.createClient(UUID.randomUUID(), "live"));
        var suspendedClient = systemProvisioner.createClient(UUID.randomUUID(), "suspended");
        systemProvisioner.suspend(suspendedClient);
        var suspendedId = seedSystem(secondParticipant, "Suspended", suspendedClient);
        var archivedId = seedSystem(secondParticipant, "Archived",
                systemProvisioner.createClient(UUID.randomUUID(), "archived"));
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + archivedId)
                .then().statusCode(204);
        var archivedAt = given()
                .when().get("/v1/systems/" + archivedId + "/audit-trail")
                .then().statusCode(200)
                .extract().jsonPath().getString("find { it.action == 'Deleted' }.createdAt");

        var rows = listAllById();

        assertThat(rows.get(liveId))
                .containsEntry("participantId", firstParticipant.toString())
                .containsEntry("participantName", "North Sea Logistics B.V.")
                .containsEntry("status", "ACTIVE")
                .containsEntry("relationshipType", "OWN")
                .containsEntry("archived", false)
                .containsEntry("suspended", false)
                .containsEntry("validUntil", null)
                .extractingByKey("validFrom").isNotNull();
        assertThat(rows.get(suspendedId))
                .containsEntry("participantId", secondParticipant.toString())
                .containsEntry("participantName", "Antwerp Freight Analytics BV")
                .containsEntry("status", "SUSPENDED")
                .containsEntry("suspended", true)
                .containsEntry("validUntil", null);
        assertThat(rows.get(archivedId))
                .containsEntry("status", "ARCHIVED")
                .containsEntry("archived", true)
                .containsEntry("validUntil", archivedAt);
    }

    /// A system whose Keycloak client vanished without an archive through ASR is still listed as archived; with no
    /// archive audit record its validity has no recorded end. A participant with no legal entity yet has no name.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void listAll_clientRemovedOutsideAsr_archivedWithoutValidUntil() {
        var systemId = seedSystem(seedParticipant(), "Orphaned", UUID.randomUUID());

        assertThat(listAllById().get(systemId))
                .containsEntry("status", "ARCHIVED")
                .containsEntry("archived", true)
                .containsEntry("participantName", null)
                .containsEntry("validUntil", null);
    }

    /// The overview reads Keycloak once for the whole list rather than twice per system, and never carries a
    /// client secret.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void listAll_readsKeycloakInBulk_andCarriesNoSecret() {
        var participantId = seedParticipant();
        seedSystem(participantId, "One", systemProvisioner.createClient(UUID.randomUUID(), "one"));
        seedSystem(participantId, "Two", systemProvisioner.createClient(UUID.randomUUID(), "two"));
        systemProvisioner.resetReadCounts();

        var rows = listAllById();

        assertThat(systemProvisioner.bulkReads()).isEqualTo(1);
        assertThat(systemProvisioner.singleClientReads()).isZero();
        assertThat(rows.values()).isNotEmpty().allSatisfy(row -> assertThat(row).doesNotContainKey("clientSecret"));
    }

    /// Soft-deleted rows are not part of the register: the overview leaves out a deleted system and every system of a
    /// deleted participant.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void listAll_leavesOutSoftDeletedSystemsAndParticipants() {
        var liveParticipant = seedParticipant();
        var deletedParticipant = seedParticipant();
        var keptId = seedSystem(liveParticipant, "Kept", systemProvisioner.createClient(UUID.randomUUID(), "kept"));
        var deletedSystemId = seedSystem(liveParticipant, "Deleted system",
                systemProvisioner.createClient(UUID.randomUUID(), "deleted"));
        var orphanedId = seedSystem(deletedParticipant, "Of deleted participant",
                systemProvisioner.createClient(UUID.randomUUID(), "orphaned"));
        QuarkusTransaction.requiringNew().run(() -> systemRepository.findById(deletedSystemId).deleted = true);
        fixtures.runWithParticipant(deletedParticipant, participant -> participant.deleted = true);

        var rows = listAllById();

        assertThat(rows).containsKey(keptId).doesNotContainKeys(deletedSystemId, orphanedId);
    }

    /// Each audit-trail entry names who acted, resolved from the acting Keycloak `sub`, so a reader never sees a
    /// raw id.
    @Test
    @TestSecurity(user = "trail-admin", roles = Roles.ASSOCIATION_ADMIN)
    void getAuditTrail_namesTheActor() {
        var actorSub = subOf("trail-admin");
        identities.set(actorSub, "Jane Admin");
        var systemId = seedSystem(seedParticipant(), "Named Actor",
                systemProvisioner.createClient(UUID.randomUUID(), "named"));
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("rotating secret"))
                .when().post("/v1/systems/" + systemId + "/suspend")
                .then().statusCode(204);

        given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .body("find { it.action == 'Suspended' }.performedBy", is(actorSub.toString()))
                .body("find { it.action == 'Suspended' }.performedByName", is("Jane Admin"))
                .body("find { it.action == 'Suspended' }.performedByResolution", is("Known"))
                .body("find { it.action == 'Suspended' }.performedByAdmin", is(true));
    }

    /// A requestor reading their own system's trail learns that an association admin acted, never who: no admin name
    /// and no sub of anyone acting reaches them, because only an association admin sees names.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void getAuditTrail_asRequestor_marksAdminEntriesWithoutNamingAnyone() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);
        identities.set(subOf("trail-admin"), "Jane Admin");
        identities.set(subOf("requestor"), "Rita Requestor");
        var systemId = given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemCreateReq(participantId, "Requestor Reads", null))
                .when().post("/v1/systems")
                .then().statusCode(201)
                .extract().jsonPath().getUUID("id");

        actingAs("trail-admin", Roles.ASSOCIATION_ADMIN);
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("rotating secret"))
                .when().post("/v1/systems/" + systemId + "/suspend")
                .then().statusCode(204);

        actingAs("requestor", Roles.REQUESTOR);
        given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .body("action", contains("Suspended", "Added"))
                .body("performedBy", everyItem(nullValue()))
                .body("performedByName", everyItem(nullValue()))
                .body("performedByResolution", everyItem(nullValue()))
                .body("find { it.action == 'Suspended' }.performedByAdmin", is(true))
                .body("find { it.action == 'Added' }.performedByAdmin", is(false));
    }

    private void actingAs(String principal, String role) {
        testIdentity.setTestIdentity(QuarkusSecurityIdentity.builder().setPrincipal(new QuarkusPrincipal(principal))
                .addRoles(Set.of(role)).build());
    }

    /// The per-participant list and the overview agree: neither shows a soft-deleted system.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void list_forParticipant_leavesOutSoftDeletedSystem() {
        var participantId = seedParticipant();
        seedSystem(participantId, "Kept", systemProvisioner.createClient(UUID.randomUUID(), "kept"));
        var deletedId = seedSystem(participantId, "Deleted", systemProvisioner.createClient(UUID.randomUUID(), "del"));
        QuarkusTransaction.requiringNew().run(() -> systemRepository.findById(deletedId).deleted = true);

        given()
                .when().get("/v1/systems?participantId=" + participantId)
                .then().statusCode(200)
                .body("name", contains("Kept"));
    }

    /// An actor no identity provider knows is a former user and one it could not be asked about is unavailable: the
    /// name is null in both, never the raw sub.
    @Test
    @TestSecurity(user = "trail-unresolved-admin", roles = Roles.ASSOCIATION_ADMIN)
    void getAuditTrail_actorThatDoesNotResolve_carriesTheResolutionAndNoName() {
        var actorSub = subOf("trail-unresolved-admin");
        var systemId = seedSystem(seedParticipant(), "Unresolved Actor",
                systemProvisioner.createClient(UUID.randomUUID(), "unresolved"));
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("rotating secret"))
                .when().post("/v1/systems/" + systemId + "/suspend")
                .then().statusCode(204);

        given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .body("find { it.action == 'Suspended' }.performedBy", is(actorSub.toString()))
                .body("find { it.action == 'Suspended' }.performedByName", nullValue())
                .body("find { it.action == 'Suspended' }.performedByResolution", is("FormerUser"));

        identities.setUnavailable(actorSub);
        given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .body("find { it.action == 'Suspended' }.performedByName", nullValue())
                .body("find { it.action == 'Suspended' }.performedByResolution", is("Unavailable"));
    }

    /// An entry whose actor is not a Keycloak `sub` (a job or migrated row) still renders, named as recorded, instead
    /// of failing the whole trail.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void getAuditTrail_actorThatIsNoSub_isNamedAsRecorded() {
        var systemId = seedSystem(seedParticipant(), "Job Touched",
                systemProvisioner.createClient(UUID.randomUUID(), "job"));
        QuarkusTransaction.requiringNew()
                .run(() -> auditRecorder.record("System", systemId.toString(), Action.Modified, "nightly-job", null,
                        null));

        given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .body("find { it.action == 'Modified' }.performedByName", is("nightly-job"));
    }

    /// Archiving an already archived system is refused: archive is terminal, so the first archive's record stays the
    /// only one and its timestamp is the end of the validity.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void listAll_archivedTwice_secondIsRefusedAndValidUntilIsTheFirstArchive() {
        var systemId = seedSystem(seedParticipant(), "Twice",
                systemProvisioner.createClient(UUID.randomUUID(), "twice"));
        archive(systemId).statusCode(204);
        archive(systemId).statusCode(409).body("title", is("System archived"));

        List<String> archives = deletedRecordTimestamps(systemId);

        assertThat(archives).hasSize(1);
        assertThat(listAllById().get(systemId)).containsEntry("validUntil", archives.getFirst());
    }

    /// The repair path: the client is already gone from Keycloak but no archive record was committed, so archiving
    /// still succeeds and writes the one record. The fake answers the delete of the missing client with 404, as Keycloak
    /// does, so this goes through archive's already-gone branch end to end.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_clientGoneWithoutArchiveRecord_writesOneDeletedRecord() {
        var clientId = systemProvisioner.createClient(UUID.randomUUID(), "orphan");
        var systemId = seedSystem(seedParticipant(), "Orphan", clientId);
        systemProvisioner.deleteClient(clientId);

        archive(systemId).statusCode(204);

        assertThat(deletedRecordTimestamps(systemId)).hasSize(1);
    }

    /// The refusal does not depend on who asks again: neither the owning requestor nor an association admin can archive
    /// what that requestor archived, and the one record keeps the first actor and reason. Admin-first is
    /// [#listAll_archivedTwice_secondIsRefusedAndValidUntilIsTheFirstArchive].
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void archive_deny_alreadyArchivedByTheRequestor_asEitherRole() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);
        var systemId = seedSystem(participantId, "Owned",
                systemProvisioner.createClient(UUID.randomUUID(), "owned"));
        archive(systemId).statusCode(204);

        archive(systemId, "again").statusCode(409).body("title", is("System archived"));
        actingAs("admin", Roles.ASSOCIATION_ADMIN);
        archive(systemId, "again").statusCode(409).body("title", is("System archived"));

        assertThat(deletedRecords(systemId)).singleElement().satisfies(record -> assertThat(record)
                .containsEntry("performedBy", subOf("requestor").toString())
                .containsEntry("reason", DEFAULT_ARCHIVE_REASON));
    }

    /// Ownership is checked before archive state: another org's archived system answers 404, never a 409 that would
    /// reveal it exists and is archived, and the refused attempt writes no second archive record.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void archive_deny_anotherOrgsArchivedSystem() {
        var otherSystemId = seedArchivedSystemOfAnotherOrg();

        archive(otherSystemId).statusCode(404);

        actingAs("admin", Roles.ASSOCIATION_ADMIN);
        assertThat(deletedRecords(otherSystemId)).hasSize(1);
    }

    /// The reason [#archive(UUID)] sends when a test does not care which reason is recorded.
    private static final String DEFAULT_ARCHIVE_REASON = "decommissioned";

    /// The Keycloak `sub` the test identity provider derives for `principal`.
    private static UUID subOf(String principal) {
        return UUID.nameUUIDFromBytes(principal.getBytes(StandardCharsets.UTF_8));
    }

    private io.restassured.response.ValidatableResponse archive(UUID systemId) {
        return archive(systemId, DEFAULT_ARCHIVE_REASON);
    }

    private io.restassured.response.ValidatableResponse archive(UUID systemId, String reason) {
        return given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq(reason))
                .when().delete("/v1/systems/" + systemId)
                .then();
    }

    private List<Map<String, Object>> deletedRecords(UUID systemId) {
        return given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .extract().jsonPath().getList("findAll { it.action == 'Deleted' }");
    }

    private List<String> deletedRecordTimestamps(UUID systemId) {
        return deletedRecords(systemId).stream().map(record -> (String) record.get("createdAt")).toList();
    }

    private Map<UUID, Map<String, Object>> listAllById() {
        List<Map<String, Object>> rows = given()
                .when().get("/v1/systems")
                .then().statusCode(200)
                .extract().jsonPath().getList("$");
        return rows.stream().collect(Collectors.toMap(row -> UUID.fromString((String) row.get("id")), row -> row));
    }

    /// the note is optional at create, and round-trips through the create response, the GET, and a subsequent
    /// update — matching how `name` already behaves.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void create_withNote_roundTripsThroughGetAndUpdate() {
        var participantId = seedParticipant();
        var req = new SystemCreateReq(participantId, "System with note", "Internal asset tag: LOG-042");

        var respId = given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().post("/v1/systems")
                .then().statusCode(201)
                .body("note", is("Internal asset tag: LOG-042"))
                .extract().jsonPath().getUUID("id");

        given().when().get("/v1/systems/" + respId).then().statusCode(200)
                .body("note", is("Internal asset tag: LOG-042"));

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemUpdateReq("System with note", "Updated reference"))
                .when().put("/v1/systems/" + respId)
                .then().statusCode(200)
                .body("note", is("Updated reference"));

        given().when().get("/v1/systems/" + respId).then().statusCode(200)
                .body("note", is("Updated reference"));
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void getAuditTrail_happy() {
        var participantId = seedParticipant();
        var name = "Audited System";

        // 1. Create triggers "Added"
        var respId = given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemCreateReq(participantId, name, null))
                .when().post("/v1/systems")
                .then().statusCode(201)
                .extract().jsonPath().getUUID("id");

        // 2. Update triggers "Modified"
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemUpdateReq("Updated Name", null))
                .when().put("/v1/systems/" + respId)
                .then().statusCode(200);

        // 3. Archive triggers "Deleted"
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + respId)
                .then().statusCode(204);

        // Fetch trail
        var trail = given()
                .when().get("/v1/systems/" + respId + "/audit-trail")
                .then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);

        assertThat(trail).hasSize(3);
        assertThat(trail.get(0).get("action")).isEqualTo("Deleted");

        assertThat(trail.get(1).get("action")).isEqualTo("Modified");
        Map<String, Object> modifiedPayload = (Map<String, Object>) trail.get(1).get("payload");
        java.util.Objects.requireNonNull(modifiedPayload);
        assertThat(modifiedPayload).as("a field edit records {<field>: {from, to}} (TDR-CORE-0080)")
                .isEqualTo(Map.of("name", Map.of("from", name, "to", "Updated Name")));

        assertThat(trail.get(2).get("action")).isEqualTo("Added");
        Map<String, Object> addedPayload = (Map<String, Object>) trail.get(2).get("payload");
        java.util.Objects.requireNonNull(addedPayload);
        assertThat(addedPayload.get("name")).isEqualTo(name);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void getAuditTrail_deny_anotherOrgsSystem() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);

        var otherSystemId = seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        given()
                .when().get("/v1/systems/" + otherSystemId + "/audit-trail")
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void getAuditTrail_fails_notFound() {
        given()
                .when().get("/v1/systems/" + UUID.randomUUID() + "/audit-trail")
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void create_happy_asRequestor_forOwnParticipant() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);

        var name = "Requestor System";
        var req = new SystemCreateReq(participantId, name, null);

        var respId = given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().post("/v1/systems")
                .then().statusCode(201)
                .extract().jsonPath().getUUID("id");

        assertThat(respId).isNotNull();
        var system = systemRepository.findByIdOptional(respId).orElseThrow();
        assertThat(system.name).isEqualTo(name);
        assertThat(system.participant.id).isEqualTo(participantId);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void create_fails_asRequestor_forOtherParticipant() {
        var ownOrgId = UUID.randomUUID();
        seedParticipant(ownOrgId);
        claimingOrganization(ownOrgId);

        var otherOrgId = UUID.randomUUID();
        var otherParticipantId = seedParticipant(otherOrgId);

        var name = "Rival System";
        var req = new SystemCreateReq(otherParticipantId, name, null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().post("/v1/systems")
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void update_happy_updatesName() {
        var participantId = seedParticipant();
        var systemId = seedSystem(participantId, "Old Name",
                systemProvisioner.createClient(UUID.randomUUID(), "client"));

        var newName = "New Name";
        var req = new SystemUpdateReq(newName, null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().put("/v1/systems/" + systemId)
                .then().statusCode(200);

        var updated = systemRepository.findByIdOptional(systemId).orElseThrow();
        assertThat(updated.name).isEqualTo(newName);
    }

    /// A field edit records `{<field>: {from, to}}` for every field it changed, and nothing for one it left
    /// alone (TDR-CORE-0080).
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void update_happy_recordsEveryChangedFieldAsFromTo() {
        var systemId = seedSystem(seedParticipant(), "Old Name",
                systemProvisioner.createClient(UUID.randomUUID(), "client"));

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("New Name", "Runs nightly"))
                .when().put("/v1/systems/" + systemId).then().statusCode(200);
        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("Newer Name", "Runs nightly"))
                .when().put("/v1/systems/" + systemId).then().statusCode(200);

        var modified = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("findAll { it.action == 'Modified' }.payload", Map.class);
        assertThat(modified).containsExactlyInAnyOrder(
                Map.of("name", Map.of("from", "Old Name", "to", "New Name"),
                        "note", nullableChange(null, "Runs nightly")),
                Map.of("name", Map.of("from", "New Name", "to", "Newer Name")));
    }

    /// An edit that changes nothing leaves nothing on the append-only trail.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void update_happy_unchangedNameAndNote_recordsNoModifiedEntry() {
        var systemId = seedSystem(seedParticipant(), "Same Name",
                systemProvisioner.createClient(UUID.randomUUID(), "client"));

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("Same Name", null))
                .when().put("/v1/systems/" + systemId).then().statusCode(200);

        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).noneSatisfy(r -> assertThat(r.get("action")).isEqualTo("Modified"));
    }

    /// Archive is terminal: an edit of an archived system is refused, even one that would change nothing, and leaves
    /// the record and its trail as they were.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void update_deny_whenArchived() {
        var systemId = seedSystem(seedParticipant(), "Logiflow ERP",
                systemProvisioner.createClient(UUID.randomUUID(), "logiflow"));
        given().contentType(MediaType.APPLICATION_JSON).body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + systemId).then().statusCode(204);

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("Renamed After Archive", "late"))
                .when().put("/v1/systems/" + systemId).then().statusCode(409);
        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("Logiflow ERP", null))
                .when().put("/v1/systems/" + systemId).then().statusCode(409);

        given().when().get("/v1/systems/" + systemId).then().statusCode(200)
                .body("name", is("Logiflow ERP"))
                .body("note", is((Object) null));
        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).noneSatisfy(r -> assertThat(r.get("action")).isEqualTo("Modified"));
    }

    /// Archive is terminal: suspending an archived system is refused before anything is written.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_deny_whenArchived() {
        var systemId = seedArchivedSystem("Logiflow ERP");

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemSuspendReq("test"))
                .when().post("/v1/systems/" + systemId + "/suspend").then().statusCode(409)
                .body("title", is("System archived"));

        assertThat(auditActions(systemId)).doesNotContain("Suspended");
    }

    /// Archive is terminal: unsuspending an archived system is refused before anything is written.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void unsuspend_deny_whenArchived() {
        var systemId = seedArchivedSystem("Logiflow ERP");

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUnsuspendReq("test"))
                .when().post("/v1/systems/" + systemId + "/unsuspend").then().statusCode(409)
                .body("title", is("System archived"));

        assertThat(auditActions(systemId)).doesNotContain("Unsuspended");
    }

    /// A system whose client was removed outside ASR is archived though it has no archive record, so a rename is
    /// refused like any other change to an archived system.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void update_deny_whenClientRemovedOutsideAsr() {
        var systemId = seedSystem(seedParticipant(), "Orphaned", UUID.randomUUID());

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("Renamed", null))
                .when().put("/v1/systems/" + systemId).then().statusCode(409)
                .body("title", is("System archived"));

        assertThat(auditActions(systemId)).doesNotContain("Modified");
    }

    /// A suspend of a system whose client was removed outside ASR answers the documented 409, not Keycloak's 404.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_deny_whenClientRemovedOutsideAsr() {
        var systemId = seedSystem(seedParticipant(), "Orphaned", UUID.randomUUID());

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemSuspendReq("test"))
                .when().post("/v1/systems/" + systemId + "/suspend").then().statusCode(409)
                .body("title", is("System archived"));

        assertThat(auditActions(systemId)).doesNotContain("Suspended");
    }

    /// Archiving a system whose client was removed outside ASR is allowed: it records the archive, which gives the
    /// system its archive date.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_happy_whenClientRemovedOutsideAsr_recordsTheArchive() {
        var systemId = seedSystem(seedParticipant(), "Orphaned", UUID.randomUUID());

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + systemId).then().statusCode(204);

        assertThat(auditActions(systemId)).contains("Deleted");
        assertThat(listAllById().get(systemId)).doesNotContainEntry("validUntil", null);
    }

    /// Ownership is checked before archive state: another org's archived system answers 404, never a 409 that would
    /// reveal it exists and is archived.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void suspend_deny_anotherOrgsArchivedSystem() {
        var otherSystemId = seedArchivedSystemOfAnotherOrg();

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemSuspendReq("test"))
                .when().post("/v1/systems/" + otherSystemId + "/suspend").then().statusCode(404);
    }

    /// Ownership is checked before archive state: another org's archived system answers 404, never a 409 that would
    /// reveal it exists and is archived.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_deny_anotherOrgsArchivedSystem() {
        var otherSystemId = seedArchivedSystemOfAnotherOrg();

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUnsuspendReq("test"))
                .when().post("/v1/systems/" + otherSystemId + "/unsuspend").then().statusCode(404);
    }

    /// Seeds the archive record directly: the requestor running the test may not archive another org's system.
    private UUID seedArchivedSystemOfAnotherOrg() {
        var myOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        claimingOrganization(myOrg);
        var systemId = seedSystem(seedParticipant(UUID.randomUUID()), "Other System", UUID.randomUUID());
        QuarkusTransaction.requiringNew()
                .run(() -> auditRecorder.record("System", systemId.toString(), Action.Deleted, "admin",
                        "decommissioned", null));
        return systemId;
    }

    private UUID seedArchivedSystem(String name) {
        var systemId = seedSystem(seedParticipant(), name, systemProvisioner.createClient(UUID.randomUUID(), name));
        given().contentType(MediaType.APPLICATION_JSON).body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + systemId).then().statusCode(204);
        return systemId;
    }

    private List<Object> auditActions(UUID systemId) {
        return given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("action");
    }

    private static Map<String, @Nullable Object> nullableChange(@Nullable Object from, @Nullable Object to) {
        var change = new HashMap<String, @Nullable Object>();
        change.put("from", from);
        change.put("to", to);
        return change;
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_happy_hardDeletesKeycloakClient() {
        var participantId = seedParticipant();
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "test");
        var systemId = seedSystem(participantId, "To Archive", keycloakId);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + systemId)
                .then().statusCode(204);

        var archived = systemRepository.findByIdOptional(systemId).orElseThrow();
        assertThat(archived.deleted).isFalse(); // No longer soft-deleted in ASR (derived state)
        assertThat(systemProvisioner.hasClient(keycloakId)).isFalse();

        // Should still be found by findById (used in GET), but marked as archived
        given()
                .when().get("/v1/systems/" + systemId)
                .then().statusCode(200)
                .body("archived", is(true))
                .body("clientSecret", is((Object) null));
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void get_happy_ownSystem() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);

        var keycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), "My System");
        var systemId = seedSystem(participantId, "My System", keycloakClientId);

        given()
                .when().get("/v1/systems/" + systemId)
                .then().statusCode(200)
                .body("id", is(systemId.toString()))
                .body("name", is("My System"))
                .body("clientId", is("system-" + systemId))
                .body("clientSecret",
                        is("fake-secret-" + keycloakClientId));
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void get_deny_anotherOrgsSystem() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);

        var otherSystemId = seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        given()
                .when().get("/v1/systems/" + otherSystemId)
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void update_happy_ownSystem() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);

        var keycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), "Old Name");
        var systemId = seedSystem(participantId, "Old Name", keycloakClientId);

        var req = new SystemUpdateReq("New Name", null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().put("/v1/systems/" + systemId)
                .then().statusCode(200);

        assertThat(systemRepository.findByIdOptional(systemId).get().name).isEqualTo("New Name");
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void archive_happy_ownSystem() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);

        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "test");
        var systemId = seedSystem(participantId, "To Archive", keycloakId);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + systemId)
                .then().statusCode(204);

        assertThat(systemRepository.findByIdOptional(systemId).get().deleted).isFalse();
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void create_deny_asRequestor() {
        var participantId = seedParticipant();
        var req = new SystemCreateReq(participantId, "Forbidden System", null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().post("/v1/systems")
                .then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void update_deny_anotherOrgsSystem() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);

        var otherSystemId = seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        var req = new SystemUpdateReq("Attempted Update", null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().put("/v1/systems/" + otherSystemId)
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void archive_deny_anotherOrgsSystem() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);

        var otherSystemId = seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + otherSystemId)
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "arda", roles = { Roles.REQUESTOR })
    void get_whenKeycloakClientIsMissing_showsAsArchived() {
        // 1. Seed a participant and a system
        var organizationId = UUID.randomUUID();
        claimingOrganization(organizationId);

        var participantId = seedParticipant(organizationId);
        var systemId = seedSystem(participantId, "Logiflow", UUID.randomUUID());

        // 2. Request details. Should succeed but show archived: true and secret: null
        var resp = given()
                .contentType(MediaType.APPLICATION_JSON)
                .when().get("/v1/systems/" + systemId)
                .then().statusCode(200)
                .extract().as(SystemDetailsResp.class);

        assertThat(resp.archived()).isTrue();
        assertThat(resp.clientSecret()).isNull();

        // 3. Verify the system is present in the participant profile list and marked as archived
        var linkedSystems = given()
                .contentType(MediaType.APPLICATION_JSON)
                .when().get("/v1/participants/" + participantId)
                .then().statusCode(200)
                .extract().jsonPath().getList("linkedSystems.m2mClients", Map.class);

        assertThat(linkedSystems).hasSize(1);
        assertThat(linkedSystems.get(0).get("archived")).isEqualTo(true);

        // 4. Verify the system record still exists but is NOT marked as deleted in DB (derived state)
        var system = QuarkusTransaction.requiringNew().call(() -> systemRepository.findByIdOptional(systemId));
        assertThat(system).isPresent();
        assertThat(system.get().deleted).isFalse();
    }

    @Test
    @TestSecurity(user = "arda", roles = { Roles.REQUESTOR })
    void get_whenKeycloakClientExists_showsAsActive() {
        // 1. Seed a participant
        var organizationId = UUID.randomUUID();
        claimingOrganization(organizationId);
        var participantId = seedParticipant(organizationId);

        // 2. Provision a client in Keycloak (fake)
        var keycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), "Logiflow");

        // 3. Seed the system in ASR database linked to the client
        var systemId = seedSystem(participantId, "Logiflow", keycloakClientId);

        // 4. Request details. Should succeed and show archived: false and a secret
        var resp = given()
                .contentType(MediaType.APPLICATION_JSON)
                .when().get("/v1/systems/" + systemId)
                .then().statusCode(200)
                .extract().as(SystemDetailsResp.class);

        assertThat(resp.archived()).isFalse();
        assertThat(resp.clientSecret()).isEqualTo("fake-secret-" + keycloakClientId);

        // 5. Verify the system is present in the participant profile list and marked as active
        var linkedSystems = given()
                .contentType(MediaType.APPLICATION_JSON)
                .when().get("/v1/participants/" + participantId)
                .then().statusCode(200)
                .extract().jsonPath().getList("linkedSystems.m2mClients", Map.class);

        assertThat(linkedSystems).hasSize(1);
        assertThat(linkedSystems.get(0).get("archived")).isEqualTo(false);
    }

    @Test
    @TestSecurity(user = "arda", roles = { Roles.REQUESTOR })
    void get_whenMixedSystemsExist_reportsCorrectStatus() {
        // 1. Seed a participant
        var organizationId = UUID.randomUUID();
        claimingOrganization(organizationId);
        var participantId = seedParticipant(organizationId);

        // 2. Provision two clients in Keycloak: one for an active system, one for an archived system
        var activeKeycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), "Logiflow Active");
        var archivedKeycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), "Logiflow Archived");

        // Delete the second client to simulate archiving
        systemProvisioner.deleteClient(archivedKeycloakClientId);

        // 3. Seed both systems in ASR database
        seedSystem(participantId, "Logiflow Active", activeKeycloakClientId);
        seedSystem(participantId, "Logiflow Archived", archivedKeycloakClientId);

        // 4. Verify the participant profile list shows both systems with correct archived status
        var linkedSystems = given()
                .contentType(MediaType.APPLICATION_JSON)
                .when().get("/v1/participants/" + participantId)
                .then().statusCode(200)
                .extract().jsonPath().getList("linkedSystems.m2mClients", Map.class);

        assertThat(linkedSystems).hasSize(2);

        var activeSys = linkedSystems.stream().filter(s -> "Logiflow Active".equals(s.get("name"))).findFirst()
                .orElseThrow();
        assertThat(activeSys.get("archived")).isEqualTo(false);

        var archivedSys = linkedSystems.stream().filter(s -> "Logiflow Archived".equals(s.get("name"))).findFirst()
                .orElseThrow();
        assertThat(archivedSys.get("archived")).isEqualTo(true);
    }

    @Test
    @TestSecurity(user = "arda", roles = { Roles.REQUESTOR })
    void get_whenMultipleActiveSystemsExist_reportsAllAsActive() {
        // 1. Seed a participant
        var organizationId = UUID.randomUUID();
        claimingOrganization(organizationId);
        var participantId = seedParticipant(organizationId);

        // 2. Provision two clients in Keycloak
        var client1Id = systemProvisioner.createClient(UUID.randomUUID(), "Logiflow 1");
        var client2Id = systemProvisioner.createClient(UUID.randomUUID(), "Logiflow 2");

        // 3. Seed both systems in ASR database
        seedSystem(participantId, "Logiflow 1", client1Id);
        seedSystem(participantId, "Logiflow 2", client2Id);

        // 4. Verify the participant profile list shows both systems as active
        var linkedSystems = given()
                .contentType(MediaType.APPLICATION_JSON)
                .when().get("/v1/participants/" + participantId)
                .then().statusCode(200)
                .extract().jsonPath().getList("linkedSystems.m2mClients", Map.class);

        assertThat(linkedSystems).hasSize(2);
        assertThat(linkedSystems).allSatisfy(s -> assertThat(s.get("archived")).isEqualTo(false));
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy() {
        var participantId = seedParticipant();
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "To Suspend");
        var systemId = seedSystem(participantId, "To Suspend", keycloakId);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("maintenance window"))
                .when().post("/v1/systems/" + systemId + "/suspend")
                .then().statusCode(204);

        assertThat(systemProvisioner.isSuspended(keycloakId)).isTrue();

        given()
                .when().get("/v1/systems/" + systemId)
                .then().statusCode(200)
                .body("suspended", is(true));

        // 5. Verify audit log
        var trail = given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).anySatisfy(r -> {
            assertThat(r.get("action")).isEqualTo("Suspended");
            assertThat(r.get("reason")).as("a direct suspend records the admin's own reason")
                    .isEqualTo("maintenance window");
            assertThat(r.get("payload")).asInstanceOf(MAP)
                    .extractingByKey("reason").isEqualTo("maintenance window");
            assertThat(r.get("createdAt")).as("createdAt is the effective date").isNotNull();
        });
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_happy_recordsTrimmedReasonInAuditPayload() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Suspend Trim");
        var systemId = seedSystem(seedParticipant(), "Suspend Trim", keycloakId);

        given().contentType(MediaType.APPLICATION_JSON).body("{\"reason\":\"\\t maintenance window  \"}")
                .when().post("/v1/systems/" + systemId + "/suspend").then().statusCode(204);

        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).anySatisfy(r -> {
            assertThat(r.get("action")).isEqualTo("Suspended");
            assertThat(r.get("reason")).as("the reason sits on the record itself (TDR-CORE-0080)")
                    .isEqualTo("maintenance window");
            assertThat(r.get("payload")).asInstanceOf(MAP)
                    .extractingByKey("reason").isEqualTo("maintenance window");
        });
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void suspend_deny_missingOrBlankReason_failsWith400AndLeavesClientEnabled() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "No Reason");
        var systemId = seedSystem(seedParticipant(), "No Reason", keycloakId);

        given().contentType(MediaType.APPLICATION_JSON).body("{\"reason\":\"  \"}")
                .when().post("/v1/systems/" + systemId + "/suspend").then().statusCode(400);
        given().contentType(MediaType.APPLICATION_JSON)
                .when().post("/v1/systems/" + systemId + "/suspend").then().statusCode(400);

        assertThat(systemProvisioner.isSuspended(keycloakId)).isFalse();
        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).noneSatisfy(r -> assertThat(r.get("action")).isEqualTo("Suspended"));
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_happy_recordsTrimmedReasonInAuditPayload() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Archive Reason");
        var systemId = seedSystem(seedParticipant(), "Archive Reason", keycloakId);

        given().contentType(MediaType.APPLICATION_JSON).body("{\"reason\":\"  decommissioned \\n\"}")
                .when().delete("/v1/systems/" + systemId).then().statusCode(204);

        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).anySatisfy(r -> {
            assertThat(r.get("action")).isEqualTo("Deleted");
            assertThat(r.get("reason")).as("the reason sits on the record itself (TDR-CORE-0080)")
                    .isEqualTo("decommissioned");
            assertThat(r.get("payload")).asInstanceOf(MAP)
                    .extractingByKey("reason").isEqualTo("decommissioned");
        });
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_deny_missingOrBlankReason_failsWith400AndKeepsClient() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Archive No Reason");
        var systemId = seedSystem(seedParticipant(), "Archive No Reason", keycloakId);

        given().contentType(MediaType.APPLICATION_JSON).body("{\"reason\":\"\"}")
                .when().delete("/v1/systems/" + systemId).then().statusCode(400);
        given().contentType(MediaType.APPLICATION_JSON)
                .when().delete("/v1/systems/" + systemId).then().statusCode(400);

        assertThat(systemProvisioner.hasClient(keycloakId)).isTrue();
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void unsuspend_happy_withReason_recordsTrimmedReasonInAuditPayload() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Unsuspend Reason");
        var systemId = seedSystem(seedParticipant(), "Unsuspend Reason", keycloakId);
        systemProvisioner.suspend(keycloakId);

        given().contentType(MediaType.APPLICATION_JSON).body("{\"reason\":\" issue resolved  \"}")
                .when().post("/v1/systems/" + systemId + "/unsuspend").then().statusCode(204);

        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).anySatisfy(r -> {
            assertThat(r.get("action")).isEqualTo("Unsuspended");
            assertThat(r.get("reason")).as("the reason sits on the record itself (TDR-CORE-0080)")
                    .isEqualTo("issue resolved");
            assertThat(r.get("payload")).asInstanceOf(MAP)
                    .extractingByKey("reason").isEqualTo("issue resolved");
        });
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void unsuspend_happy() {
        var participantId = seedParticipant();
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "To Unsuspend");
        var systemId = seedSystem(participantId, "To Unsuspend", keycloakId);

        systemProvisioner.suspend(keycloakId);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemUnsuspendReq("issue resolved"))
                .when().post("/v1/systems/" + systemId + "/unsuspend")
                .then().statusCode(204);

        assertThat(systemProvisioner.isSuspended(keycloakId)).isFalse();

        given()
                .when().get("/v1/systems/" + systemId)
                .then().statusCode(200)
                .body("suspended", is(false));

        // 5. Verify audit log
        var trail = given()
                .when().get("/v1/systems/" + systemId + "/audit-trail")
                .then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).anySatisfy(r -> {
            assertThat(r.get("action")).isEqualTo("Unsuspended");
            assertThat(r.get("reason")).isEqualTo("issue resolved");
        });
    }

    /// Unsuspending is a lifecycle decision like suspending, so it takes a reason too (TDR-CORE-0080).
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void unsuspend_deny_missingOrBlankReason_failsWith400AndLeavesClientSuspended() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Unsuspend No Reason");
        var systemId = seedSystem(seedParticipant(), "Unsuspend No Reason", keycloakId);
        systemProvisioner.suspend(keycloakId);

        given().contentType(MediaType.APPLICATION_JSON).body("{\"reason\":\" \"}")
                .when().post("/v1/systems/" + systemId + "/unsuspend").then().statusCode(400);
        given().contentType(MediaType.APPLICATION_JSON)
                .when().post("/v1/systems/" + systemId + "/unsuspend").then().statusCode(400);

        assertThat(systemProvisioner.isSuspended(keycloakId)).isTrue();
        var trail = given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("", Map.class);
        assertThat(trail).noneSatisfy(r -> assertThat(r.get("action")).isEqualTo("Unsuspended"));
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void suspend_deny_anotherOrgsSystem() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);

        var otherSystemId = seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("maintenance window"))
                .when().post("/v1/systems/" + otherSystemId + "/suspend")
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_deny_anotherOrgsSystem() {
        var myOrg = UUID.randomUUID();
        var otherOrg = UUID.randomUUID();
        seedParticipant(myOrg);
        var otherParticipantId = seedParticipant(otherOrg);
        claimingOrganization(myOrg);

        var otherSystemId = seedSystem(otherParticipantId, "Other System", UUID.randomUUID());

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemUnsuspendReq("issue resolved"))
                .when().post("/v1/systems/" + otherSystemId + "/unsuspend")
                .then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void list_happy_asRequestor_suspendedParticipantAllowed() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        given()
                .when().get("/v1/systems?participantId=" + participantId)
                .then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void get_happy_asRequestor_suspendedParticipantAllowed() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        var sysId = seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        given()
                .when().get("/v1/systems/" + sysId)
                .then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void getAuditTrail_happy_asRequestor_suspendedParticipantAllowed() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        var sysId = seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        given()
                .when().get("/v1/systems/" + sysId + "/audit-trail")
                .then().statusCode(200);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void create_fails_asRequestor_whenParticipantSuspended() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);

        var req = new SystemCreateReq(participantId, "New System", null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().post("/v1/systems")
                .then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void update_fails_asRequestor_whenParticipantSuspended() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        var sysId = seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        var req = new SystemUpdateReq("Updated Name", null);

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(req)
                .when().put("/v1/systems/" + sysId)
                .then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void archive_fails_asRequestor_whenParticipantSuspended() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        var sysId = seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + sysId)
                .then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void suspend_fails_asRequestor_whenParticipantSuspended() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        var sysId = seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("maintenance window"))
                .when().post("/v1/systems/" + sysId + "/suspend")
                .then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_fails_asRequestor_whenParticipantSuspended() {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId, Participant.Status.Suspended);
        claimingOrganization(orgId);
        var sysId = seedSystem(participantId, "Existing Sys", UUID.randomUUID());

        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemUnsuspendReq("issue resolved"))
                .when().post("/v1/systems/" + sysId + "/unsuspend")
                .then().statusCode(403);
    }

    /// Not even an association admin may put a working client in a suspended participant's hands: unsuspend is refused,
    /// the client stays disabled and no `Unsuspended` record is written (TDR-CORE-0063).
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void unsuspend_conflict_asAdmin_whenParticipantSuspended() {
        var member = memberSystem("Held");
        suspendParticipant(member.participantId());

        unsuspendSystem(member.systemId()).statusCode(409).body("title", equalTo("Participant suspended"));

        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isTrue();
        assertThat(trailActions(member.systemId())).doesNotContain("Unsuspended");
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void create_conflict_asAdmin_whenParticipantSuspended() {
        var participantId = seedParticipant(null, Participant.Status.Suspended);
        var clientsBefore = systemProvisioner.clientCount();

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemCreateReq(participantId, "New System", null))
                .when().post("/v1/systems")
                .then().statusCode(409).body("title", equalTo("Participant suspended"));

        assertThat(systemRepository.findByParticipantId(participantId)).isEmpty();
        assertThat(systemProvisioner.clientCount()).isEqualTo(clientsBefore);
    }

    /// The admin's other verbs stay open on a suspended participant's system, and reactivation reopens unsuspend
    /// and create.
    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void adminKeepsUpdateAndSuspend_andRegainsUnsuspendAndCreate_afterReactivation() {
        var member = memberSystem("Held Too");
        suspendParticipant(member.participantId());

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemUpdateReq("Renamed", null))
                .when().put("/v1/systems/" + member.systemId()).then().statusCode(200);
        suspendSystem(member.systemId());

        reactivateParticipant(member.participantId());
        unsuspendSystem(member.systemId()).statusCode(204);
        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isFalse();
        given().contentType(MediaType.APPLICATION_JSON)
                .body(new SystemCreateReq(member.participantId(), "Second", null))
                .when().post("/v1/systems").then().statusCode(201);
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_succeeds_asAdmin_whenParticipantSuspended() {
        var member = memberSystem("Archived While Held");
        suspendParticipant(member.participantId());

        given().contentType(MediaType.APPLICATION_JSON).body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + member.systemId()).then().statusCode(204);
    }

    private static final String PARTICIPANT_SUSPEND_BODY = "{\"reason\":\"Repeated compliance failures.\"}";
    private static final String PARTICIPANT_REACTIVATE_BODY = "{\"reason\":\"Issue resolved.\",\"motivation\":\"No further concerns.\"}";

    /// A member's own organisation, a provisioned system of it, and the member signed in as its requestor.
    private record MemberSystem(UUID participantId, UUID systemId, UUID keycloakClientId) {
    }

    private MemberSystem memberSystem(String name) {
        var orgId = UUID.randomUUID();
        var participantId = seedParticipant(orgId);
        claimingOrganization(orgId);
        var keycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), name);
        return new MemberSystem(participantId, seedSystem(participantId, name, keycloakClientId), keycloakClientId);
    }

    private void suspendSystem(UUID systemId) {
        given().contentType(MediaType.APPLICATION_JSON).body(new SystemSuspendReq("security finding"))
                .when().post("/v1/systems/" + systemId + "/suspend").then().statusCode(204);
    }

    private ValidatableResponse unsuspendSystem(UUID systemId) {
        return given().contentType(MediaType.APPLICATION_JSON).body(new SystemUnsuspendReq("issue resolved"))
                .when().post("/v1/systems/" + systemId + "/unsuspend").then();
    }

    private void suspendAndReactivateParticipant(UUID participantId) {
        suspendParticipant(participantId);
        reactivateParticipant(participantId);
    }

    private void suspendParticipant(UUID participantId) {
        given().contentType(MediaType.APPLICATION_JSON).body(PARTICIPANT_SUSPEND_BODY)
                .when().post("/v1/participants/" + participantId + "/suspend").then().statusCode(204);
    }

    private void reactivateParticipant(UUID participantId) {
        given().contentType(MediaType.APPLICATION_JSON).body(PARTICIPANT_REACTIVATE_BODY)
                .when().post("/v1/participants/" + participantId + "/reactivate").then().statusCode(204);
    }

    private List<String> trailActions(UUID systemId) {
        return given().when().get("/v1/systems/" + systemId + "/audit-trail").then().statusCode(200)
                .extract().jsonPath().getList("action", String.class);
    }

    /// A member cannot lift a suspension an association admin imposed on the system directly: the client stays disabled
    /// and nothing is recorded. The admin who imposed it still can.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_deny_asRequestor_whileDirectAdminSuspensionInForce_adminStillMay() {
        var member = memberSystem("Admin Suspended");
        actingAs("lifting-admin", Roles.ASSOCIATION_ADMIN);
        suspendSystem(member.systemId());

        actingAs("requestor", Roles.REQUESTOR);
        unsuspendSystem(member.systemId()).statusCode(403);

        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isTrue();
        assertThat(trailActions(member.systemId())).doesNotContain("Unsuspended");

        actingAs("lifting-admin", Roles.ASSOCIATION_ADMIN);
        unsuspendSystem(member.systemId()).statusCode(204);
        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isFalse();
    }

    /// A suspension cascaded from the participant is the member's to lift once the participant is active again: after
    /// reactivation the member's manual unsuspend re-enables the client, so it can get a token again.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_happy_asRequestor_cascadedSuspensionAfterReactivation_enablesTheClient() {
        var member = memberSystem("Cascaded");
        actingAs("cascade-admin", Roles.ASSOCIATION_ADMIN);
        suspendAndReactivateParticipant(member.participantId());
        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isTrue();

        actingAs("requestor", Roles.REQUESTOR);
        unsuspendSystem(member.systemId()).statusCode(204);

        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isFalse();
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_happy_asRequestor_ownSuspension() {
        var member = memberSystem("Own Suspension");
        suspendSystem(member.systemId());

        unsuspendSystem(member.systemId()).statusCode(204);

        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isFalse();
    }

    /// The participant's suspension cascades only to active systems, so it skips a system an admin had already
    /// suspended directly: the trail keeps its single `Suspended` record, and that direct suspension alone keeps the
    /// system admin-only after the participant is reactivated.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void unsuspend_deny_asRequestor_directAdminSuspensionSurvivesParticipantSuspendAndReactivate_staysAdminOnly() {
        var member = memberSystem("Admin Then Cascade");
        actingAs("cascade-admin", Roles.ASSOCIATION_ADMIN);
        suspendSystem(member.systemId());
        suspendAndReactivateParticipant(member.participantId());
        assertThat(trailActions(member.systemId())).as("the cascade skipped the already suspended system")
                .containsOnlyOnce("Suspended");

        actingAs("requestor", Roles.REQUESTOR);
        unsuspendSystem(member.systemId()).statusCode(403);

        assertThat(systemProvisioner.isSuspended(member.keycloakClientId())).isTrue();
        given().when().get("/v1/systems/" + member.systemId()).then().statusCode(200)
                .body("suspendedByAssociation", is(true));
    }

    /// The flag tells whether the current suspension was imposed by the association directly, on list and detail alike:
    /// false while not suspended, false for the member's own suspension and for a cascaded one.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void listAndGet_carryWhetherTheSuspensionWasImposedByTheAssociation() {
        var member = memberSystem("Flagged");
        var participantId = member.participantId();
        var ownKeycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Own");
        var own = seedSystem(participantId, "Own", ownKeycloakId);
        var activeKeycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Active");
        var active = seedSystem(participantId, "Active", activeKeycloakId);
        suspendSystem(own);
        actingAs("flag-admin", Roles.ASSOCIATION_ADMIN);
        suspendSystem(member.systemId());

        actingAs("requestor", Roles.REQUESTOR);
        assertFlags(participantId, Map.of(member.systemId(), true, own, false, active, false));

        var cascadedOrg = UUID.randomUUID();
        var cascadedParticipant = seedParticipant(cascadedOrg);
        var cascaded = seedSystem(cascadedParticipant, "Cascaded",
                systemProvisioner.createClient(UUID.randomUUID(), "Cascaded"));
        actingAs("flag-admin", Roles.ASSOCIATION_ADMIN);
        suspendParticipant(cascadedParticipant);
        assertFlags(cascadedParticipant, Map.of(cascaded, false));
        reactivateParticipant(cascadedParticipant);
        assertFlags(cascadedParticipant, Map.of(cascaded, false));
    }

    private void assertFlags(UUID participantId, Map<UUID, Boolean> expected) {
        var listed = given().when().get("/v1/systems?participantId=" + participantId).then().statusCode(200)
                .extract().jsonPath().getList("", Map.class).stream()
                .collect(Collectors.toMap(s -> UUID.fromString((String) s.get("id")),
                        s -> s.get("suspendedByAssociation")));
        assertThat(listed).containsExactlyInAnyOrderEntriesOf(expected);
        expected.forEach((systemId, flag) -> given().when().get("/v1/systems/" + systemId).then().statusCode(200)
                .body("suspendedByAssociation", is(flag)));
    }

    /// While the participant is suspended the detail read withholds the client secret from its members, and the rest of
    /// the system stays readable. Reactivation hands the secret back.
    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void get_asRequestor_whileParticipantSuspended_withholdsTheSecret_untilReactivated() {
        var member = memberSystem("Withheld");
        actingAs("hold-admin", Roles.ASSOCIATION_ADMIN);
        given().contentType(MediaType.APPLICATION_JSON).body(PARTICIPANT_SUSPEND_BODY)
                .when().post("/v1/participants/" + member.participantId() + "/suspend").then().statusCode(204);

        actingAs("requestor", Roles.REQUESTOR);
        given().when().get("/v1/systems/" + member.systemId()).then().statusCode(200)
                .body("clientSecret", nullValue())
                .body("name", is("Withheld"));

        actingAs("hold-admin", Roles.ASSOCIATION_ADMIN);
        given().contentType(MediaType.APPLICATION_JSON).body(PARTICIPANT_REACTIVATE_BODY)
                .when().post("/v1/participants/" + member.participantId() + "/reactivate").then().statusCode(204);

        actingAs("requestor", Roles.REQUESTOR);
        given().when().get("/v1/systems/" + member.systemId()).then().statusCode(200)
                .body("clientSecret", notNullValue());
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void get_asAssociationAdmin_returnsTheSecretWhateverTheParticipantStatus() {
        for (var status : Participant.Status.values()) {
            var participantId = seedParticipant(UUID.randomUUID(), status);
            var systemId = seedSystem(participantId, "Admin Reads " + status,
                    systemProvisioner.createClient(UUID.randomUUID(), "Admin Reads " + status));

            given().when().get("/v1/systems/" + systemId).then().statusCode(200)
                    .body("clientSecret", notNullValue());
        }
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void get_asRequestor_ofActiveParticipant_returnsTheSecret() {
        var member = memberSystem("Active Member");

        given().when().get("/v1/systems/" + member.systemId()).then().statusCode(200)
                .body("clientSecret", notNullValue());
    }
}
