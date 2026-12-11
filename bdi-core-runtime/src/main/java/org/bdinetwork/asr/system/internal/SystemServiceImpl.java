package org.bdinetwork.asr.system.internal;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.audit.AuditRecords;
import org.bdinetwork.asr.audit.FieldChanges;
import org.bdinetwork.asr.audit.dto.AuditEntryResp;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.participant.ParticipantNames;
import org.bdinetwork.asr.participant.ParticipantService;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemProvisioner;
import org.bdinetwork.asr.system.SystemRepository;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.SystemState;
import org.bdinetwork.asr.system.exceptions.MemberOfSuspendedParticipantException;
import org.bdinetwork.asr.system.exceptions.ParticipantSuspendedException;
import org.bdinetwork.asr.system.exceptions.SystemArchivedException;
import org.bdinetwork.asr.system.exceptions.SystemSuspendedByAssociationException;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;

/// Implementation of [SystemService] managing the System lifecycle.
@ApplicationScoped
public class SystemServiceImpl implements SystemService {

    /// The reason every suspension cascaded from a participant's suspension records.
    private static final String CASCADED_SUSPENSION_REASON = "participant suspended";

    /// The payload field that marks a suspension as cascaded from the participant's own.
    ///
    /// @implNote Must equal the name of [CascadedSuspension]'s `cascadedFrom` component, which is what the payload is
    ///           serialized from. If the two drift apart, every cascaded suspension reads as a direct association one.
    private static final String CASCADED_FROM = "cascadedFrom";

    /// The action of a system's archive record, which [#archiveTimestamps] alone interprets.
    private static final Action ARCHIVE_ACTION = Action.Deleted;

    /// The records [#states] reads: the archive, and the suspensions and unsuspensions that tell who imposed one.
    private static final Set<Action> LIFECYCLE_ACTIONS = Set.of(ARCHIVE_ACTION, Action.Suspended, Action.Unsuspended);

    private final SystemRepository systemRepository;
    private final ParticipantService participantService;
    private final SystemProvisioner systemProvisioner;
    private final AuditRecorder auditRecorder;
    private final AuditRecords auditRecords;
    private final ParticipantNames participantNames;

    SystemServiceImpl(
            SystemRepository systemRepository,
            ParticipantService participantService,
            SystemProvisioner systemProvisioner,
            AuditRecorder auditRecorder,
            AuditRecords auditRecords,
            ParticipantNames participantNames) {
        this.systemRepository = systemRepository;
        this.participantService = participantService;
        this.systemProvisioner = systemProvisioner;
        this.auditRecorder = auditRecorder;
        this.auditRecords = auditRecords;
        this.participantNames = participantNames;
    }

    @Override
    @Transactional
    public System create(UUID participantId, String name, @Nullable String note, Caller caller) {
        Actor actor = caller.actor();
        System system = new System();
        system.name = name;
        system.note = note;
        system.createdBy = actor.sub();

        // The lock comes before the insert, so the new row is only ever written while the participant is not Suspended
        // and a suspension that waited for this transaction cascades over it.
        system.participant = lockOwnerAndRefuseWhileSuspended(participantId, caller);
        systemRepository.persist(system);
        auditRecorder.record("System", system.id.toString(), Action.Added, actor.sub().toString(),
                null,
                new SystemSnapshot(name));
        systemRepository.flush();

        system.keycloakClientId = systemProvisioner.createClient(system.id, name);

        return system;
    }

    private record SystemSnapshot(String name) {
    }

    @Override
    @Transactional
    public System update(UUID systemId, String name, @Nullable String note, Caller caller) {
        Actor actor = caller.actor();
        lockOwnerAndRefuseMember(systemId, caller);
        System system = findLive(systemId);
        var changes = new FieldChanges().field("name", system.name, name).field("note", system.note, note);
        system.name = name;
        system.note = note;
        system.updatedBy = actor.sub();

        if (!changes.isEmpty()) {
            auditRecorder.record("System", system.id.toString(), Action.Modified, actor.sub().toString(), null,
                    changes);
        }

        return system;
    }

    /// The payload of a reason-carrying lifecycle record. It repeats the record's own reason because the System
    /// activity view reads it from here.
    private record Reason(String reason) {
    }

    /// The payload of a suspension that cascaded from the participant's own: the reason, and where it came from.
    ///
    /// @implNote The `cascadedFrom` component's name is the payload field [SystemServiceImpl#CASCADED_FROM] looks for;
    ///           renaming it means changing that constant too.
    private record CascadedSuspension(String reason, CascadedFrom cascadedFrom) {
    }

    /// The participant a cascaded suspension came from.
    private record CascadedFrom(UUID participantId) {
    }

    /// @implNote A system that already has an archive record ([#hasArchiveRecord]) is refused with
    ///           [SystemArchivedException] before any record or Keycloak call, because archive is terminal. The refusal
    ///           keys on that record and not on [#states], which also reads a missing client as archived: the client is
    ///           deleted before the transaction commits, so a commit lost after the delete leaves a system that
    ///           [#states] shows as archived with no archive record, and archiving it again must still write one. A
    ///           Keycloak 404 on that repair counts as the delete already done. Deleting after the commit would let a
    ///           Keycloak failure leave a committed archive record, which [#states] trusts, on a client that still
    ///           issues tokens.
    @Override
    @Transactional
    public void archive(UUID systemId, Caller caller, String reason) {
        Actor actor = caller.actor();
        lockOwnerAndRefuseMember(systemId, caller);
        System system = findById(systemId);
        if (hasArchiveRecord(system)) {
            throw new SystemArchivedException(systemId);
        }
        try {
            auditRecorder.record("System", system.id.toString(), ARCHIVE_ACTION, actor.sub().toString(), reason,
                    new Reason(reason));
            systemRepository.flush();
            // A row without a client id has nothing in Keycloak to delete; states() reads it the same way.
            if (system.keycloakClientId != null) {
                systemProvisioner.deleteClient(system.keycloakClientId);
            }
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                // Already gone from Keycloak: by definition the hard-delete is already done (COMP-39).
                return;
            }
            throw e;
        }
    }

    @Override
    public System findById(UUID systemId) {
        return systemRepository.findByIdOptional(systemId)
                .orElseThrow(() -> new NotFoundException("System not found: " + systemId));
    }

    @Override
    public List<System> findByParticipant(UUID participantId) {
        return systemRepository.findByParticipantId(participantId);
    }

    @Override
    public List<System> findAllLive() {
        return systemRepository.listLive();
    }

    /// @implNote A system with an archive record is archived without asking Keycloak: archive writes that record in the
    ///           transaction that hard-deletes the client, so the record proves a completed delete rather than mirroring
    ///           a flag, and archiving is terminal. Every other system's state comes from one bulk Keycloak read. Who
    ///           imposed a suspension comes from the same lifecycle records, read in one query.
    @Override
    public Map<UUID, SystemState> states(List<System> systems) {
        var systemIds = systems.stream().map(system -> system.id.toString()).toList();
        List<AuditEntryResp> lifecycle = auditRecords.listForEntities("System", systemIds, LIFECYCLE_ACTIONS);
        Map<String, Instant> archivedAtBySystem = archiveTimestamps(lifecycle);
        Set<String> suspendedByAssociation = directAssociationSuspensionsInForce(lifecycle);
        List<UUID> clientsToRead = systems.stream()
                .filter(system -> !archivedAtBySystem.containsKey(system.id.toString()))
                .map(system -> system.keycloakClientId).filter(Objects::nonNull).toList();
        Map<UUID, Boolean> enabledByClient = clientsToRead.isEmpty() ? Map.of()
                : systemProvisioner.enabledFlags(clientsToRead);
        Map<UUID, String> namesByParticipant = participantNames.legalNames(
                systems.stream().map(system -> system.participant.id).distinct().toList());
        var states = new HashMap<UUID, SystemState>();
        for (System system : systems) {
            Instant archivedAt = archivedAtBySystem.get(system.id.toString());
            Boolean enabled = archivedAt != null ? null : clientEnabled(enabledByClient, system);
            boolean isArchived = enabled == null;
            boolean isSuspended = Boolean.FALSE.equals(enabled);
            states.put(system.id, new SystemState(isArchived, isSuspended,
                    isSuspended && suspendedByAssociation.contains(system.id.toString()), archivedAt,
                    namesByParticipant.get(system.participant.id)));
        }
        return states;
    }

    /// Looks up whether the system's client is enabled; null when it has no client, either never provisioned or gone.
    private static @Nullable Boolean clientEnabled(Map<UUID, Boolean> enabledByClient, System system) {
        return system.keycloakClientId == null ? null : enabledByClient.get(system.keycloakClientId);
    }

    /// Finds a system that is not archived; archive is terminal, so no edit or lifecycle verb applies to it. Archived
    /// means what [#states] says, so a system whose client was removed outside ASR is refused too.
    private System findLive(UUID systemId) {
        System system = findById(systemId);
        if (stateOf(system).archived()) {
            throw new SystemArchivedException(systemId);
        }
        return system;
    }

    private SystemState stateOf(System system) {
        return Objects.requireNonNull(states(List.of(system)).get(system.id));
    }

    /// Whether the system has its archive record: the one fact archive refuses on. It is read through
    /// [#archiveTimestamps], the same interpretation [#states] uses, so the refusal and the archived-at date cannot
    /// disagree on what an archive record is. [#states] also shows a system archived when its client is gone; that alone
    /// does not refuse archive, which then writes the missing record.
    private boolean hasArchiveRecord(System system) {
        String key = system.id.toString();
        return archiveTimestamps(auditRecords.listForEntities("System", List.of(key), Set.of(ARCHIVE_ACTION)))
                .containsKey(key);
    }

    /// Maps each system that has an archive record to the record's timestamp, when its authority ended: the only place
    /// that says which audit entries are archive records. When a system holds more than one (archive refuses a second
    /// today, but older data may hold two), the earliest is its end. The entries arrive newest first, so the last one
    /// written to the map wins.
    private static Map<String, Instant> archiveTimestamps(List<AuditEntryResp> lifecycle) {
        var timestamps = new HashMap<String, Instant>();
        for (var entry : lifecycle) {
            if (entry.action() == ARCHIVE_ACTION) {
                timestamps.put(entry.entityKey(), entry.createdAt());
            }
        }
        return timestamps;
    }

    /// Finds the systems with a direct association-admin suspension still in force: one recorded after the system's
    /// latest unsuspend. A suspension cascaded from the participant is not direct, even though an association admin
    /// wrote it, so after the participant's reactivation it is the member's to lift (TDR-CORE-0040).
    private static Set<String> directAssociationSuspensionsInForce(List<AuditEntryResp> lifecycle) {
        var inForce = new HashSet<String>();
        var settled = new HashSet<String>();
        for (var entry : lifecycle) {
            String systemId = entry.entityKey();
            if (settled.contains(systemId)) {
                continue;
            }
            if (entry.action() == Action.Unsuspended) {
                settled.add(systemId);
            } else if (entry.action() == Action.Suspended && isDirectAssociationSuspension(entry)) {
                inForce.add(systemId);
                settled.add(systemId);
            }
        }
        return inForce;
    }

    private static boolean isDirectAssociationSuspension(AuditEntryResp suspension) {
        JsonNode payload = suspension.payload();
        boolean cascaded = payload != null && payload.has(CASCADED_FROM);
        return Roles.ASSOCIATION_ADMIN.equals(suspension.actorRole()) && !cascaded;
    }

    @Override
    public @Nullable String getClientSecret(UUID systemId) {
        System system = findById(systemId);
        try {
            return systemProvisioner.getClientSecret(system.keycloakClientId);
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                // The client is gone from Keycloak: by definition the system is archived (COMP-39).
                return null;
            }
            throw e;
        }
    }

    @Override
    @Transactional
    public void suspend(UUID systemId, Caller caller, String reason) {
        lockOwnerAndRefuseMember(systemId, caller);
        suspend(findLive(systemId), caller.actor(), reason, new Reason(reason));
    }

    /// @implNote The refusal of an archived system leaves the participant's transaction committable: it comes before
    ///           any write, and the participant's suspension skips that system rather than failing over it. It takes no
    ///           participant lock of its own: it runs inside the participant's suspension, which already holds it.
    @Override
    @Transactional(dontRollbackOn = SystemArchivedException.class)
    public void suspendCascadedFrom(UUID systemId, Actor actor, UUID participantId) {
        suspend(findLive(systemId), actor, CASCADED_SUSPENSION_REASON,
                new CascadedSuspension(CASCADED_SUSPENSION_REASON, new CascadedFrom(participantId)));
    }

    private void suspend(System system, Actor actor, String reason, Object payload) {
        auditRecorder.record("System", system.id.toString(), Action.Suspended, actor.sub().toString(), reason,
                payload);
        systemRepository.flush();
        systemProvisioner.suspend(system.keycloakClientId);
    }

    /// @implNote The participant lock comes first, and the system's state is read under it. Every lifecycle verb on the
    ///           participant's systems takes the same lock, so the check and the write see the same state: no archive or
    ///           direct suspension can land between them. For the association admin, archive is checked before the
    ///           participant's suspension: archive is terminal, so telling the admin to reactivate the participant first
    ///           would send them through a re-admission that cannot help. A non-admin caller is refused earlier still:
    ///           the member rule runs before the archive check, so a member of a suspended participant gets
    ///           `MemberOfSuspendedParticipantException` (403) even on an archived system.
    @Override
    @Transactional
    public void unsuspend(UUID systemId, Caller caller, String reason) {
        Participant owner = lockOwnerAndRefuseMember(systemId, caller);
        System system = findById(systemId);
        SystemState state = stateOf(system);
        if (state.archived()) {
            throw new SystemArchivedException(systemId);
        }
        refuseWhileSuspended(owner);
        checkMayLiftSuspension(system, state, caller);
        auditRecorder.record("System", system.id.toString(), Action.Unsuspended, caller.actor().sub().toString(),
                reason,
                new Reason(reason));
        systemRepository.flush();
        systemProvisioner.unsuspend(system.keycloakClientId);
    }

    /// The step shared by the verbs that would put a working client in a participant's hands ([#create] and
    /// [#unsuspend]): lock the owning participant, then refuse while it is Suspended — a member with 403
    /// ([MemberOfSuspendedParticipantException]), an association admin with 409 ([ParticipantSuspendedException]). The
    /// lock is the one [org.bdinetwork.asr.participant.ParticipantService#suspend] takes (TDR-CORE-0063).
    ///
    /// @implNote Call it before the verb writes or enables anything, so the refusal comes before any side effect.
    private Participant lockOwnerAndRefuseWhileSuspended(UUID participantId, Caller caller) {
        Participant participant = participantService.requireParticipantForUpdate(participantId);
        refuseMemberWhileSuspended(participant, caller);
        refuseWhileSuspended(participant);
        return participant;
    }

    /// Locks the system's owning participant like [#lockOwner], then refuses a caller who is not an association admin
    /// while that participant is Suspended. The REST layer refuses such a member before the service runs, but outside
    /// any lock: a member whose write waited on the lock behind the suspension is refused here, after it
    /// committed (TDR-CORE-0063).
    private Participant lockOwnerAndRefuseMember(UUID systemId, Caller caller) {
        Participant owner = lockOwner(systemId);
        refuseMemberWhileSuspended(owner, caller);
        return owner;
    }

    private static void refuseMemberWhileSuspended(Participant participant, Caller caller) {
        if (!caller.associationAdmin() && participant.status == Participant.Status.Suspended) {
            throw new MemberOfSuspendedParticipantException(participant.id);
        }
    }

    /// Locks the system's owning participant, so this verb serializes against the participant's suspension and against
    /// every other lifecycle verb on its systems (TDR-CORE-0063). Load the system only after it returns.
    ///
    /// @apiNote It reads the owner's id alone and does not load the system, so the system enters the persistence context
    ///          only once the lock is granted. Loaded before the wait, a verb queued behind another write would decide
    ///          on, and dirty-check against, the columns as they were before that write committed: an update back to the
    ///          old name would then write and record nothing.
    /// @throws NotFoundException when no system has that id
    private Participant lockOwner(UUID systemId) {
        UUID ownerId = systemRepository.findOwnerId(systemId)
                .orElseThrow(() -> new NotFoundException("System not found: " + systemId));
        return participantService.requireParticipantForUpdate(ownerId);
    }

    private static void refuseWhileSuspended(Participant participant) {
        if (participant.status == Participant.Status.Suspended) {
            throw new ParticipantSuspendedException(participant.id);
        }
    }

    /// Refuses a caller who is not an association admin lifting a suspension the association imposed on the system
    /// directly (TDR-CORE-0040).
    private void checkMayLiftSuspension(System system, SystemState state, Caller caller) {
        if (caller.associationAdmin()) {
            return;
        }
        if (state.suspendedByAssociation()) {
            throw new SystemSuspendedByAssociationException(system.id);
        }
    }
}
