package org.bdinetwork.asr.participant.internal;

import java.time.Instant;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.ScopedBatch;
import org.bdinetwork.asr.participant.ParticipantService;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.SystemStatus;
import org.bdinetwork.asr.system.exceptions.SystemArchivedException;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

/// Implementation of [ParticipantService] managing the `Active`/`Suspended` lifecycle.
@ApplicationScoped
public class ParticipantServiceImpl implements ParticipantService {

    private static final Logger log = Logger.getLogger(ParticipantServiceImpl.class);

    /// The [#withIdentifierHoldersPrefetched] batch the current call runs in: the holders of each identifier asked for.
    private static final ScopedBatch<IdentifierUri, Set<UUID>> PREFETCHED = new ScopedBatch<>();

    private final ParticipantRepository participants;
    private final SystemService systemService;
    private final AuditRecorder auditRecorder;
    private final Event<ParticipantStatusChangedEvent> statusChanged;

    ParticipantServiceImpl(
            ParticipantRepository participants,
            SystemService systemService,
            AuditRecorder auditRecorder,
            Event<ParticipantStatusChangedEvent> statusChanged) {
        this.participants = participants;
        this.systemService = systemService;
        this.auditRecorder = auditRecorder;
        this.statusChanged = statusChanged;
    }

    @Override
    @Transactional
    public void suspend(UUID participantId, Actor actor, String reason) {
        Participant participant = findByIdForUpdate(participantId);
        requireStatus(participant, Participant.Status.Active);

        participant.status = Participant.Status.Suspended;
        auditRecorder.record("Participant", participant.id.toString(), Action.Suspended, actor.sub().toString(),
                reason, new SuspendReason(reason));

        // Only active systems cascade: an archived one has no client left and refuses the verb, and a suspended one
        // keeps the suspension it already has. ASR's own archive cannot land after this read, because it takes the
        // participant lock this suspension holds; a client removed outside ASR still can, and is skipped the same way.
        var states = systemService.states(participant.systems);
        for (System system : participant.systems) {
            if (Objects.requireNonNull(states.get(system.id)).status() == SystemStatus.ACTIVE) {
                cascadeSuspend(system, actor, participant.id);
            }
        }

        statusChanged.fire(new ParticipantStatusChangedEvent(participant, Participant.Status.Suspended, actor, reason,
                null));
    }

    @Override
    @Transactional
    public void reactivate(UUID participantId, Actor actor, String reason, String motivation) {
        Participant participant = findByIdForUpdate(participantId);
        requireStatus(participant, Participant.Status.Suspended);

        participant.status = Participant.Status.Active;
        participant.admittedAt = Instant.now();
        auditRecorder.record("Participant", participant.id.toString(), Action.Unsuspended, actor.sub().toString(),
                reason, new ReactivateReason(reason, motivation));

        statusChanged.fire(new ParticipantStatusChangedEvent(participant, Participant.Status.Active, actor, reason,
                motivation));
    }

    @Override
    public Participant requireParticipant(UUID participantId) {
        return findById(participantId);
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public Participant requireParticipantForUpdate(UUID participantId) {
        return findByIdForUpdate(participantId);
    }

    @Override
    public boolean isIdentifierHeld(IdentifierUri identifierUri) {
        return isIdentifierHeldByOtherThan(identifierUri, null);
    }

    @Override
    public boolean isIdentifierHeldByOtherThan(IdentifierUri identifierUri, @Nullable UUID excludedParticipantId) {
        return PREFETCHED.read(identifierUri,
                holders -> holders.stream().anyMatch(holder -> !holder.equals(excludedParticipantId)), false,
                () -> participants.isIdentifierHeldByOtherThan(identifierUri, excludedParticipantId));
    }

    @Override
    public <T> T withIdentifierHoldersPrefetched(Collection<IdentifierUri> identifierUris, Supplier<T> body) {
        return PREFETCHED.prefetch(identifierUris, () -> participants.holdersOf(identifierUris), body);
    }

    /// The audit payload of a suspend: why the admin suspended this participant.
    private record SuspendReason(String reason) {
    }

    /// The audit payload of a reactivate: why the admin reactivated this participant, and why it now warrants
    /// trust again.
    private record ReactivateReason(String reason, String motivation) {
    }

    /// Suspends one system read as active, skipping it when it reads as archived by now. Only a client removed outside
    /// ASR can cause that, since ASR's archive waits for the participant lock this suspension holds. Archive is
    /// terminal, so its client can no longer authenticate either way.
    private void cascadeSuspend(System system, Actor actor, UUID participantId) {
        try {
            systemService.suspendCascadedFrom(system.id, actor, participantId);
        } catch (SystemArchivedException e) {
            log.debugf("Skipped cascading the suspension of participant %s onto system %s: archived after the state"
                    + " read", participantId, system.id);
        }
    }

    private Participant findById(UUID participantId) {
        return found(participants.findByIdOptional(participantId), participantId);
    }

    private Participant findByIdForUpdate(UUID participantId) {
        return found(participants.findByIdForUpdate(participantId), participantId);
    }

    private static Participant found(Optional<Participant> participant, UUID participantId) {
        return participant.orElseThrow(() -> new NotFoundException("Participant not found: " + participantId));
    }

    private void requireStatus(Participant participant, Participant.Status expected) {
        if (participant.status != expected) {
            throw new WebApplicationException("Participant %s is not %s: %s".formatted(participant.id, expected,
                    participant.status), Response.Status.CONFLICT);
        }
    }
}
