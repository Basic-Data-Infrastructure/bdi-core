package org.bdinetwork.asr.system.internal;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.transaction.Status;
import jakarta.transaction.TransactionManager;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.system.FakeSystemProvisioner;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemRepository;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.exceptions.SystemArchivedException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// A participant's suspension skips a system archived after it read the system as active. That skip only holds if the
/// refused cascade leaves the participant's transaction committable, which the `@Transactional` interceptor decides, so
/// it needs the real container.
@QuarkusTest
@Tag("requires-database")
class SystemCascadeArchivedTransactionTest {

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    SystemRepository systemRepository;

    @Inject
    SystemService systemService;

    @Inject
    FakeSystemProvisioner systemProvisioner;

    @Inject
    TransactionManager transactionManager;

    private final Actor admin = new Actor(UUID.randomUUID());

    @Test
    void suspendCascadedFrom_archivedSystem_isRefused_andLeavesTheCallersTransactionCommittable() {
        var participantId = fixtures.persistBareParticipant();
        var systemId = seedSystem(participantId);
        systemService.archive(systemId, new SystemService.Caller(admin, true), "Decommissioned");

        QuarkusTransaction.requiringNew().run(() -> {
            assertThatThrownBy(() -> systemService.suspendCascadedFrom(systemId, admin, participantId))
                    .isInstanceOf(SystemArchivedException.class);
            assertThat(status()).isEqualTo(Status.STATUS_ACTIVE);
        });
    }

    private UUID seedSystem(UUID participantId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var system = new System();
            system.participant = fixtures.reloadParticipant(participantId);
            system.name = "Logiflow ERP";
            system.keycloakClientId = systemProvisioner.createClient(UUID.randomUUID(), "erp");
            systemRepository.persist(system);
            return system.id;
        });
    }

    private int status() {
        try {
            return transactionManager.getStatus();
        } catch (jakarta.transaction.SystemException e) {
            throw new IllegalStateException(e);
        }
    }
}
