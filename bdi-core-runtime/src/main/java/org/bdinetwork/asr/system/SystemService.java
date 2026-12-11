package org.bdinetwork.asr.system;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.system.exceptions.MemberOfSuspendedParticipantException;
import org.bdinetwork.asr.system.exceptions.ParticipantSuspendedException;
import org.bdinetwork.asr.system.exceptions.SystemArchivedException;
import org.bdinetwork.asr.system.exceptions.SystemSuspendedByAssociationException;
import org.jspecify.annotations.Nullable;

/// The system management module's seam: creating, updating and archiving systems.
public interface SystemService {

    /// Creates a new System for the given participant.
    ///
    /// @param participantId the ID of the participant operating the system
    /// @param name          the system name
    /// @param note          an optional free-form note/reference (COMP-986)
    /// @param caller        who creates the system, and whether they are an association admin
    /// @return the newly created system
    /// @throws ParticipantSuspendedException         when the participant is suspended and the caller is an association
    ///                                               admin
    /// @throws MemberOfSuspendedParticipantException when the participant is suspended and the caller is not an
    ///                                               association admin
    System create(UUID participantId, String name, @Nullable String note, Caller caller);

    /// Updates the name and note of an existing system.
    ///
    /// @param systemId the ID of the system to update
    /// @param name     the new system name
    /// @param note     the new note/reference, or null to clear it
    /// @param caller   who performs the update, and whether they are an association admin
    /// @return the updated system
    /// @throws SystemArchivedException               when the system is archived
    /// @throws MemberOfSuspendedParticipantException when the owning participant is suspended and the caller is not an
    ///                                               association admin
    System update(UUID systemId, String name, @Nullable String note, Caller caller);

    /// Archives a system: records the Deleted audit record and hard-deletes the Keycloak client.
    ///
    /// Archive is terminal and happens once: a system that already has its archive record is refused, so a caller
    /// archiving several systems must skip the archived ones or the refusal rolls back its whole transaction. A system
    /// whose Keycloak client is already gone but that has no archive record is not refused; it is archived now, which
    /// writes the missing record.
    ///
    /// @param systemId the ID of the system to archive
    /// @param caller   who performs the archive, and whether they are an association admin
    /// @param reason   why the system is archived, recorded on the audit record
    /// @throws MemberOfSuspendedParticipantException when the owning participant is suspended and the caller is not an
    ///                                               association admin
    /// @throws SystemArchivedException               when the system already has its archive record
    /// @throws jakarta.ws.rs.NotFoundException       when no system with that id exists
    void archive(UUID systemId, Caller caller, String reason);

    /// Loads a system by id.
    ///
    /// @throws jakarta.ws.rs.NotFoundException when no system with that id exists
    System findById(UUID systemId);

    /// Loads every system operated by the given participant.
    ///
    /// @param participantId the ID of the participant
    /// @return the participant's systems, in no particular order; empty when it operates none
    List<System> findByParticipant(UUID participantId);

    /// Loads every non-deleted system of every non-deleted participant.
    ///
    /// @return the live systems, in no particular order; empty when none exist
    List<System> findAllLive();

    /// Reads the state of each given system, with one archive-record query, one Keycloak read for the systems not
    /// archived and one participant-name query for the whole list.
    ///
    /// @param systems the systems to read
    /// @return each given system's id mapped to its state
    Map<UUID, SystemState> states(List<System> systems);

    /// Fetches the client secret for the given system.
    ///
    /// @param systemId the ID of the system
    /// @return the client secret, or null if the system is archived
    @Nullable
    String getClientSecret(UUID systemId);

    /// Suspends a system: disables the Keycloak client.
    ///
    /// @param systemId the ID of the system to suspend
    /// @param caller   who performs the suspension, and whether they are an association admin
    /// @param reason   why the system is suspended, recorded on the audit record
    /// @throws SystemArchivedException               when the system is archived
    /// @throws MemberOfSuspendedParticipantException when the owning participant is suspended and the caller is not an
    ///                                               association admin
    void suspend(UUID systemId, Caller caller, String reason);

    /// Suspends a system because its participant was suspended: disables the Keycloak client and records the fixed
    /// reason `participant suspended`, marking the record as cascaded from that participant (TDR-CORE-0080 rule 3). The
    /// admin's own reason belongs to the participant's record, not to the system's.
    ///
    /// @param systemId      the ID of the system to suspend
    /// @param actor         the identity who suspended the participant
    /// @param participantId the suspended participant the suspension cascades from
    /// @throws SystemArchivedException when the system is archived
    void suspendCascadedFrom(UUID systemId, Actor actor, UUID participantId);

    /// Who calls a lifecycle verb: the acting identity plus whether it holds the association-admin role. The caller
    /// states the role; whether that role may act is decided behind each verb, under the owning participant's
    /// lock (TDR-CORE-0063).
    record Caller(Actor actor, boolean associationAdmin) {
    }

    /// Unsuspends a system: enables the Keycloak client.
    ///
    /// @param systemId the ID of the system to unsuspend
    /// @param caller   who performs the unsuspension, and whether they are an association admin
    /// @param reason   why the system is unsuspended, recorded on the audit record
    /// @throws SystemArchivedException               when the system is archived and the caller is an association admin
    ///                                               (a non-admin caller of a suspended participant is refused with the
    ///                                               403 below first)
    /// @throws SystemSuspendedByAssociationException when the association suspended the system directly and the caller
    ///                                               is not an association admin
    /// @throws ParticipantSuspendedException         when the owning participant is suspended and the caller is an
    ///                                               association admin
    /// @throws MemberOfSuspendedParticipantException when the owning participant is suspended and the caller is not an
    ///                                               association admin
    void unsuspend(UUID systemId, Caller caller, String reason);
}
