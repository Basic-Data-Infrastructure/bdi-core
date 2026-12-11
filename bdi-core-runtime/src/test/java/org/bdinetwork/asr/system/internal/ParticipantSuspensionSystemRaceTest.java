package org.bdinetwork.asr.system.internal;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecords;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.participant.ParticipantService;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.exceptions.ParticipantBusyException;
import org.bdinetwork.asr.system.FakeSystemProvisioner;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.SystemService.Caller;
import org.bdinetwork.asr.system.SystemStatus;
import org.bdinetwork.asr.system.exceptions.MemberOfSuspendedParticipantException;
import org.bdinetwork.asr.system.exceptions.ParticipantSuspendedException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// A Participant's suspension and every lifecycle verb on its Systems are serialized by a `PESSIMISTIC_WRITE` lock on
/// the Participant row (TDR-CORE-0063), so a suspended Participant never keeps an enabled client. The interleaving is
/// forced with two threads and latches against the real database: one transaction holds the lock open while the other
/// call is shown to be waiting on a lock in Postgres itself, then released.
@QuarkusTest
@Tag("requires-database")
class ParticipantSuspensionSystemRaceTest {

    private static final long TIMEOUT_SECONDS = 30;

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    ParticipantService participantService;

    @Inject
    SystemService systemService;

    @Inject
    AuditRecords auditRecords;

    @Inject
    FakeSystemProvisioner systemProvisioner;

    @Inject
    Instance<EntityManager> entityManager;

    private final Actor admin = new Actor(UUID.randomUUID());
    private final Caller adminCaller = new Caller(admin, true);
    private final Caller member = new Caller(new Actor(UUID.randomUUID()), false);
    private ExecutorService threads;

    @BeforeEach
    void startThreads() {
        threads = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void stopThreads() {
        threads.shutdownNow();
    }

    @Test
    @DisplayName("create while a suspension holds the participant lock: waits, then 409, and no client is created")
    void create_whileASuspensionHoldsTheParticipantLock_waits_thenIsRefusedWith409() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        int clientsBefore = systemProvisioner.clientCount();
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<System> create = threads
                .submit(() -> systemService.create(participantId, "Late ERP", null, adminCaller));
        assertWaitingOnLock(create);
        held.commit();

        assertThatThrownBy(() -> create.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(ParticipantSuspendedException.class);
        assertSuspendedWithNoEnabledClient(participantId);
        assertThat(systemProvisioner.clientCount()).as("the refused create made no Keycloak client")
                .isEqualTo(clientsBefore);
    }

    @Test
    @DisplayName("unsuspend while a suspension holds the participant lock: waits, then 409")
    void unsuspend_whileASuspensionHoldsTheParticipantLock_waits_thenIsRefusedWith409() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        systemService.suspend(system.id, adminCaller, "Direct hold");
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<Void> unsuspend = threads.submit(() -> {
            systemService.unsuspend(system.id, adminCaller, "Back");
            return null;
        });
        assertWaitingOnLock(unsuspend);
        held.commit();

        assertThatThrownBy(() -> unsuspend.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ParticipantSuspendedException.class);
        assertSuspendedWithNoEnabledClient(participantId);
    }

    @Test
    @DisplayName("suspend while a create holds the participant lock: waits, then cascades over the new system")
    void suspend_whileACreateHoldsTheParticipantLock_waits_thenCascadesOverTheNewSystem() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var held = holdLock(() -> systemService.create(participantId, "Early ERP", null, adminCaller));

        Future<Void> suspend = threads.submit(() -> {
            participantService.suspend(participantId, admin, "Unpaid fees");
            return null;
        });
        assertWaitingOnLock(suspend);
        held.commit();
        suspend.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertSuspendedWithNoEnabledClient(participantId);
        var systems = systemService.findByParticipant(participantId);
        assertThat(systems).hasSize(1);
        var cascaded = auditRecords.listForEntity("System", systems.getFirst().id.toString()).stream()
                .filter(r -> r.action() == Action.Suspended).toList();
        assertThat(cascaded).as("the new system carries a cascaded Suspended record").hasSize(1);
        assertThat(Objects.requireNonNull(cascaded.getFirst().payload()).path("cascadedFrom").path("participantId")
                .asText()).as("the cascade names this participant").isEqualTo(participantId.toString());
    }

    @Test
    @DisplayName("a direct system suspend waits for the participant lock, so an unsuspend cannot decide on stale state")
    void systemSuspend_whileTheParticipantLockIsHeld_waits() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        var held = holdLock(() -> participantService.requireParticipantForUpdate(participantId));

        Future<Void> suspend = threads.submit(() -> {
            systemService.suspend(system.id, adminCaller, "Direct hold");
            return null;
        });
        assertWaitingOnLock(suspend);
        held.commit();
        suspend.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        var state = systemService.states(List.of(systemService.findById(system.id))).get(system.id);
        assertThat(Objects.requireNonNull(state).status()).isEqualTo(SystemStatus.SUSPENDED);
    }

    @Test
    @DisplayName("a system archive waits for the participant lock")
    void archive_whileTheParticipantLockIsHeld_waits() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        var held = holdLock(() -> participantService.requireParticipantForUpdate(participantId));

        Future<Void> archive = threads.submit(() -> {
            systemService.archive(system.id, adminCaller, "Retired");
            return null;
        });
        assertWaitingOnLock(archive);
        held.commit();
        archive.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(systemProvisioner.hasClient(system.keycloakClientId)).as("the archive deleted the client").isFalse();
    }

    @Test
    @DisplayName("a lock held past asr.participant.lock-timeout: the waiting create gives up with 409 Participant busy")
    void create_whileTheLockIsHeldPastTheTimeout_isRefusedAsBusy() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        int clientsBefore = systemProvisioner.clientCount();
        var held = holdLock(() -> participantService.requireParticipantForUpdate(participantId));
        try {
            Future<System> create = threads
                    .submit(() -> systemService.create(participantId, "Late ERP", null, adminCaller));

            assertThatThrownBy(() -> create.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ParticipantBusyException.class);
            assertThat(systemProvisioner.clientCount()).isEqualTo(clientsBefore);
        } finally {
            held.commit();
        }
    }

    @Test
    @DisplayName("a member's create queued behind a suspension: waits, then 403, and no client is created")
    void memberCreate_queuedBehindASuspension_isRefusedWith403() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        int clientsBefore = systemProvisioner.clientCount();
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<System> create = threads.submit(() -> systemService.create(participantId, "Late ERP", null, member));
        assertWaitingOnLock(create);
        held.commit();

        assertRefusedAsMemberOfSuspended(create);
        assertThat(systemService.findByParticipant(participantId)).as("no system was registered").isEmpty();
        assertThat(systemProvisioner.clientCount()).as("the refused create made no Keycloak client")
                .isEqualTo(clientsBefore);
    }

    @Test
    @DisplayName("a member's update queued behind a suspension: waits, then 403, and the system is unchanged")
    void memberUpdate_queuedBehindASuspension_isRefusedWith403() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", "PO-1", adminCaller);
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<System> update = threads.submit(() -> systemService.update(system.id, "Renamed", "PO-2", member));
        assertWaitingOnLock(update);
        held.commit();

        assertRefusedAsMemberOfSuspended(update);
        var reloaded = systemService.findById(system.id);
        assertThat(reloaded.name).isEqualTo("Logiflow ERP");
        assertThat(reloaded.note).isEqualTo("PO-1");
        assertThat(recordsOf(system, Action.Modified)).as("no Modified record").isEmpty();
    }

    @Test
    @DisplayName("a member's archive queued behind a suspension: waits, then 403, and the client is not deleted")
    void memberArchive_queuedBehindASuspension_isRefusedWith403() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<Void> archive = threads.submit(() -> {
            systemService.archive(system.id, member, "Retired");
            return null;
        });
        assertWaitingOnLock(archive);
        held.commit();

        assertRefusedAsMemberOfSuspended(archive);
        assertThat(recordsOf(system, Action.Deleted)).as("no archive record").isEmpty();
        assertThat(systemProvisioner.hasClient(system.keycloakClientId)).as("the client is not deleted").isTrue();
    }

    @Test
    @DisplayName("a member's suspend queued behind a suspension: waits, then 403, and writes no record of its own")
    void memberSuspend_queuedBehindASuspension_isRefusedWith403() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<Void> suspend = threads.submit(() -> {
            systemService.suspend(system.id, member, "Mine");
            return null;
        });
        assertWaitingOnLock(suspend);
        held.commit();

        assertRefusedAsMemberOfSuspended(suspend);
        assertThat(recordsOf(system, Action.Suspended)).as("only the cascaded suspension is recorded").hasSize(1);
    }

    @Test
    @DisplayName("a member's unsuspend queued behind a suspension: waits, then 403, and the client stays disabled")
    void memberUnsuspend_queuedBehindASuspension_isRefusedWith403() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        systemService.suspend(system.id, adminCaller, "Direct hold");
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<Void> unsuspend = threads.submit(() -> {
            systemService.unsuspend(system.id, member, "Back");
            return null;
        });
        assertWaitingOnLock(unsuspend);
        held.commit();

        assertRefusedAsMemberOfSuspended(unsuspend);
        assertThat(recordsOf(system, Action.Unsuspended)).as("no Unsuspended record").isEmpty();
        assertSuspendedWithNoEnabledClient(participantId);
    }

    @Test
    @DisplayName("an admin's update queued behind a suspension still runs")
    void adminUpdate_queuedBehindASuspension_stillRuns() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        var held = holdLock(() -> participantService.suspend(participantId, admin, "Unpaid fees"));

        Future<System> update = threads.submit(() -> systemService.update(system.id, "Renamed", null, adminCaller));
        assertWaitingOnLock(update);
        held.commit();

        assertThat(update.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).name).isEqualTo("Renamed");
    }

    @Test
    @DisplayName("an update queued behind another update decides on the name that one committed, not the one it read")
    void update_queuedBehindAnotherUpdate_writesOverWhatThatOneCommitted() throws Exception {
        var participantId = fixtures.persistBareParticipant();
        var system = systemService.create(participantId, "Logiflow ERP", null, adminCaller);
        var held = holdLock(() -> systemService.update(system.id, "Renamed", null, adminCaller));

        // Back to the name it read before waiting: a stale read sees no change, so it writes and records nothing.
        Future<System> revert = threads
                .submit(() -> systemService.update(system.id, "Logiflow ERP", null, adminCaller));
        assertWaitingOnLock(revert);
        held.commit();
        revert.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertThat(systemService.findById(system.id).name).as("the queued update is not lost")
                .isEqualTo("Logiflow ERP");
        var renames = auditRecords.listForEntity("System", system.id.toString()).stream()
                .filter(r -> r.action() == Action.Modified)
                .map(r -> Objects.requireNonNull(r.payload()).path("name"))
                .map(name -> name.path("from").asText() + " -> " + name.path("to").asText()).toList();
        assertThat(renames).as("both renames are recorded, the queued one from the name the first committed")
                .containsExactlyInAnyOrder("Logiflow ERP -> Renamed", "Renamed -> Logiflow ERP");
    }

    private void assertRefusedAsMemberOfSuspended(Future<?> call) {
        assertThatThrownBy(() -> call.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                .cause().isInstanceOf(MemberOfSuspendedParticipantException.class)
                .satisfies(e -> assertThat(((MemberOfSuspendedParticipantException) e).getStatus()).isEqualTo(403));
    }

    private List<?> recordsOf(System system, Action action) {
        return auditRecords.listForEntity("System", system.id.toString()).stream().filter(r -> r.action() == action)
                .toList();
    }

    /// Runs `work` in a transaction that stays open, holding the Participant lock it took, until [Held#commit].
    private Held holdLock(Runnable work) throws InterruptedException {
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        Future<Void> holder = threads.submit(() -> {
            QuarkusTransaction.requiringNew().run(() -> {
                work.run();
                locked.countDown();
                await(release);
            });
            return null;
        });
        assertThat(locked.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        return new Held(release, holder);
    }

    private record Held(CountDownLatch release, Future<Void> holder) {
        void commit() throws Exception {
            release.countDown();
            holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }

    /// Proves `call` is blocked on the participant row lock, not merely slow: Postgres reports a backend in this
    /// database waiting on a lock while running the participant locking statement, and the call has not completed.
    private void assertWaitingOnLock(Future<?> call) throws InterruptedException {
        long deadline = java.lang.System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (backendsWaitingOnALock() == 0) {
            assertThat(call.isDone()).as("the call completed instead of waiting on the participant lock").isFalse();
            assertThat(java.lang.System.nanoTime()).as("no backend started waiting on a lock").isLessThan(deadline);
            Thread.sleep(25);
        }
        assertThat(call.isDone()).isFalse();
    }

    /// Counts backends waiting on a lock while running the participant row lock (Hibernate's `for no key update` on the
    /// `participant` table), so an unrelated lock wait in the database cannot stand in for the call under test.
    private long backendsWaitingOnALock() {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.get().createNativeQuery(
                "select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'"
                        + " and query ilike '%from participant%for no key update%'")
                .getSingleResult()).longValue());
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch never released");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void assertSuspendedWithNoEnabledClient(UUID participantId) {
        assertThat(fixtures.reloadParticipant(participantId).status).isEqualTo(Participant.Status.Suspended);
        List<System> systems = systemService.findByParticipant(participantId);
        var flags = systemProvisioner.enabledFlags(systems.stream().map(s -> s.keycloakClientId).toList());
        assertThat(flags.values()).doesNotContain(true);
    }
}
