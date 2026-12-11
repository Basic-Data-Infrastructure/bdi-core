package org.bdinetwork.asr.system.rest;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.audit.AuditFixtures;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.system.FakeSystemProvisioner;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemRepository;
import org.bdinetwork.asr.system.dto.SystemArchiveReq;
import org.bdinetwork.asr.system.dto.SystemSuspendReq;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

@QuarkusTest
@Tag("requires-database")
class ReliableAuditTest {

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    SystemRepository systemRepository;

    @Inject
    FakeSystemProvisioner systemProvisioner;

    private UUID seedParticipant() {
        return fixtures.persistBareParticipant();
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
    void suspend_fails_onAuditFailure_preventsKeycloakCall() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Fail Test");
        var systemId = seedSystem(seedParticipant(), "Fail Test", keycloakId);

        AuditFixtures.failEveryRecord();
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemSuspendReq("maintenance window"))
                .when().post("/v1/systems/" + systemId + "/suspend")
                .then().statusCode(500);

        // Verify that Keycloak was NOT called (it should still be NOT suspended)
        assertThat(systemProvisioner.isSuspended(keycloakId)).isFalse();
    }

    @Test
    @TestSecurity(user = "admin", roles = Roles.ASSOCIATION_ADMIN)
    void archive_fails_onAuditFailure_preventsKeycloakCall() {
        var keycloakId = systemProvisioner.createClient(UUID.randomUUID(), "Fail Test");
        var systemId = seedSystem(seedParticipant(), "Fail Test", keycloakId);

        AuditFixtures.failEveryRecord();
        given()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new SystemArchiveReq("decommissioned"))
                .when().delete("/v1/systems/" + systemId)
                .then().statusCode(500);

        // Verify that Keycloak was NOT called (it should still exist)
        assertThat(systemProvisioner.hasClient(keycloakId)).isTrue();
    }
}
