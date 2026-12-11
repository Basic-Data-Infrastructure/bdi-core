package org.bdinetwork.asr.participant.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.NotificationOptions;
import jakarta.enterprise.util.TypeLiteral;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.SystemState;
import org.bdinetwork.asr.system.exceptions.SystemArchivedException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/// Plain-JVM unit test for [ParticipantServiceImpl].
///
/// [ParticipantServiceImpl#requireParticipant] is the [ParticipantService] seam op that replaced
/// [org.bdinetwork.asr.system.internal.SystemServiceImpl]'s own `findByIdOptional(...).orElseThrow(NotFoundException)`.
/// Pins both arms — found and not-found — so the `NotFoundException` contract `SystemServiceImpl` relies on survives
/// independently of any test that only exercises it incidentally through a happy path.
///
/// [ParticipantServiceImpl#suspend] cascades onto systems read as active; a system archived after that read must not
/// fail the participant's suspension.
class ParticipantServiceImplTest {

    private static final IdentifierUri KVK = new IdentifierUri(new SchemeUri("urn:iso6523:0106"), "12345678");

    private final UUID participantId = UUID.randomUUID();

    @Test
    void requireParticipant_found_returnsParticipant() {
        var participant = new Participant();
        participant.id = participantId;
        var service = newService(new StubParticipantRepository(Optional.of(participant)));

        assertThat(service.requireParticipant(participantId)).isSameAs(participant);
    }

    @Test
    void requireParticipant_notFound_throwsNotFoundExceptionNamingTheId() {
        var service = newService(new StubParticipantRepository(Optional.empty()));

        assertThatThrownBy(() -> service.requireParticipant(participantId)).isInstanceOf(NotFoundException.class)
                .hasMessageContaining(participantId.toString());
    }

    /// The first system is archived between the state read and its cascade: it is skipped, and the cascade carries on.
    @Test
    void suspend_systemArchivedAfterTheStateRead_isSkipped_andTheCascadeCarriesOn() {
        var participant = new Participant();
        participant.id = participantId;
        participant.status = Participant.Status.Active;
        var archivedMeanwhile = system(participant);
        var active = system(participant);
        var systemService = new CascadeRecordingSystemService(archivedMeanwhile.id);
        var statusChanged = new RecordingStatusChangedEvent();
        var service = new ParticipantServiceImpl(new StubParticipantRepository(Optional.of(participant)),
                systemService, new IgnoringAuditRecorder(), statusChanged);

        service.suspend(participantId, new Actor(UUID.randomUUID()), "Unpaid fees");

        assertThat(participant.status).isEqualTo(Participant.Status.Suspended);
        assertThat(systemService.cascaded).containsExactly(active.id);
        assertThat(statusChanged.fired).singleElement()
                .satisfies(event -> assertThat(event.to()).isEqualTo(Participant.Status.Suspended));
    }

    @Test
    @DisplayName("holder read inside prefetch -> from batch")
    void isIdentifierHeld_insideAPrefetch_answersFromTheBatch() {
        var repository = new HoldersParticipantRepository(Map.of(KVK, Set.of(UUID.randomUUID())));
        var service = newService(repository);

        var held = service.withIdentifierHoldersPrefetched(List.of(KVK), () -> service.isIdentifierHeld(KVK));

        assertThat(held).isTrue();
    }

    @Test
    @DisplayName("holder read after prefetch -> database again")
    void isIdentifierHeld_afterThePrefetchReturns_readsTheDatabaseAgain() {
        var repository = new HoldersParticipantRepository(Map.of(KVK, Set.of(UUID.randomUUID())));
        var service = newService(repository);
        service.withIdentifierHoldersPrefetched(List.of(KVK), () -> service.isIdentifierHeld(KVK));

        assertThat(service.isIdentifierHeld(KVK)).isFalse();
    }

    @Test
    @DisplayName("holder read after prefetch body threw -> database again")
    void isIdentifierHeld_afterThePrefetchBodyThrew_readsTheDatabaseAgain() {
        var repository = new HoldersParticipantRepository(Map.of(KVK, Set.of(UUID.randomUUID())));
        var service = newService(repository);

        assertThatThrownBy(() -> service.withIdentifierHoldersPrefetched(List.of(KVK), () -> {
            throw new IllegalStateException("row mapping failed");
        })).hasMessage("row mapping failed");

        assertThat(service.isIdentifierHeld(KVK)).isFalse();
    }

    private static org.bdinetwork.asr.system.System system(Participant participant) {
        var system = new org.bdinetwork.asr.system.System();
        system.id = UUID.randomUUID();
        system.participant = participant;
        participant.systems.add(system);
        return system;
    }

    private ParticipantServiceImpl newService(ParticipantRepository participants) {
        return new ParticipantServiceImpl(participants, new UnreachedSystemService(), new UnreachedAuditRecorder(),
                new UnreachedStatusChangedEvent());
    }

    /// Overrides [ParticipantRepository#findByIdOptional] with a canned answer instead of relying on the Panache
    /// default method, which only works under Quarkus's build-time bytecode transformation and would otherwise fail
    /// outside a `@QuarkusTest`.
    private static final class StubParticipantRepository extends ParticipantRepository {

        private final Optional<Participant> answer;

        StubParticipantRepository(Optional<Participant> answer) {
            this.answer = answer;
        }

        @Override
        public Optional<Participant> findByIdOptional(UUID id) {
            return answer;
        }

        @Override
        public Optional<Participant> findByIdForUpdate(UUID id) {
            return answer;
        }
    }

    /// A database in which nobody holds any identifier, while its batch read answers `batched`: a read that reports a
    /// holder can only have come from the batch.
    private static final class HoldersParticipantRepository extends ParticipantRepository {

        private final Map<IdentifierUri, Set<UUID>> batched;

        HoldersParticipantRepository(Map<IdentifierUri, Set<UUID>> batched) {
            this.batched = batched;
        }

        @Override
        public boolean isIdentifierHeldByOtherThan(IdentifierUri identifierUri, @Nullable UUID excludedParticipantId) {
            return false;
        }

        @Override
        public Map<IdentifierUri, Set<UUID>> holdersOf(Collection<IdentifierUri> identifierUris) {
            return batched;
        }
    }

    /// [#requireParticipant] never reaches [SystemService]; every method throws, so any call is a test bug.
    private static class UnreachedSystemService implements SystemService {

        @Override
        public org.bdinetwork.asr.system.System create(
                UUID participantId,
                String name,
                @Nullable String note,
                Caller caller) {
            throw new UnsupportedOperationException();
        }

        @Override
        public org.bdinetwork.asr.system.System update(
                UUID systemId,
                String name,
                @Nullable String note,
                Caller caller) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void archive(UUID systemId, Caller caller, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public org.bdinetwork.asr.system.System findById(UUID systemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<org.bdinetwork.asr.system.System> findByParticipant(UUID participantId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<org.bdinetwork.asr.system.System> findAllLive() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<UUID, org.bdinetwork.asr.system.SystemState> states(List<org.bdinetwork.asr.system.System> systems) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String getClientSecret(UUID systemId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void suspend(UUID systemId, Caller caller, String reason) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void suspendCascadedFrom(UUID systemId, Actor actor, UUID participantId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unsuspend(UUID systemId, Caller caller, String reason) {
            throw new UnsupportedOperationException();
        }
    }

    /// Reads every system as active, refuses the cascade onto the one archived meanwhile, and records the rest.
    private static final class CascadeRecordingSystemService extends UnreachedSystemService {

        private final UUID archivedMeanwhile;
        private final List<UUID> cascaded = new ArrayList<>();

        CascadeRecordingSystemService(UUID archivedMeanwhile) {
            this.archivedMeanwhile = archivedMeanwhile;
        }

        @Override
        public Map<UUID, SystemState> states(List<org.bdinetwork.asr.system.System> systems) {
            var states = new HashMap<UUID, SystemState>();
            systems.forEach(system -> states.put(system.id, new SystemState(false, false, false, null, null)));
            return states;
        }

        @Override
        public void suspendCascadedFrom(UUID systemId, Actor actor, UUID participantId) {
            if (systemId.equals(archivedMeanwhile)) {
                throw new SystemArchivedException(systemId);
            }
            cascaded.add(systemId);
        }
    }

    /// Accepts and drops every audit record; the cascade test asserts on the cascade, not on the trail.
    private static final class IgnoringAuditRecorder implements AuditRecorder {

        @Override
        public void record(
                String entityType,
                String entityKey,
                Action action,
                @Nullable String actor,
                @Nullable String reason,
                @Nullable Object payload) {
        }
    }

    /// Collects every fired [ParticipantStatusChangedEvent] in [#fired]; any other [Event] method is a test bug.
    private static final class RecordingStatusChangedEvent extends UnreachedStatusChangedEvent {

        private final List<ParticipantStatusChangedEvent> fired = new ArrayList<>();

        @Override
        public void fire(ParticipantStatusChangedEvent event) {
            fired.add(event);
        }
    }

    /// [#requireParticipant] never reaches [AuditRecorder]; any call is a test bug.
    private static final class UnreachedAuditRecorder implements AuditRecorder {

        @Override
        public void record(
                String entityType,
                String entityKey,
                Action action,
                @Nullable String actor,
                @Nullable String reason,
                @Nullable Object payload) {
            throw new UnsupportedOperationException();
        }
    }

    /// [#requireParticipant] never fires [ParticipantStatusChangedEvent]; any call is a test bug.
    private static class UnreachedStatusChangedEvent implements Event<ParticipantStatusChangedEvent> {

        @Override
        public void fire(ParticipantStatusChangedEvent event) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <U extends ParticipantStatusChangedEvent> CompletionStage<U> fireAsync(U event) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <U extends ParticipantStatusChangedEvent> CompletionStage<U> fireAsync(
                U event,
                NotificationOptions options) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Event<ParticipantStatusChangedEvent> select(java.lang.annotation.Annotation... qualifiers) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <U extends ParticipantStatusChangedEvent> Event<U> select(
                Class<U> subtype,
                java.lang.annotation.Annotation... qualifiers) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <U extends ParticipantStatusChangedEvent> Event<U> select(
                TypeLiteral<U> subtype,
                java.lang.annotation.Annotation... qualifiers) {
            throw new UnsupportedOperationException();
        }
    }
}
