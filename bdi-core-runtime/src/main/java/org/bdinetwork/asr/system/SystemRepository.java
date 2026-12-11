package org.bdinetwork.asr.system;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [System] rows, keyed by UUID.
@ApplicationScoped
public class SystemRepository implements PanacheRepositoryBase<System, UUID> {

    /// Finds every non-deleted system operated by the given participant.
    ///
    /// @param participantId the ID of the participant
    /// @return the participant's systems, in no particular order; empty when it operates none
    public List<System> findByParticipantId(UUID participantId) {
        return list("participant.id = ?1 and deleted = false", participantId);
    }

    /// Finds every non-deleted system whose participant is not deleted either.
    ///
    /// @return the live systems, in no particular order; empty when none exist
    public List<System> listLive() {
        return list("deleted = false and participant.deleted = false");
    }

    /// Finds the id of the participant that operates the system, without loading the system itself. A caller that must
    /// lock the owner before reading the system uses it, so the system is first loaded under the lock.
    ///
    /// @param systemId the ID of the system, deleted or not
    /// @return the owning participant's ID; empty when no system has that ID
    public Optional<UUID> findOwnerId(UUID systemId) {
        return getEntityManager()
                .createQuery("select s.participant.id from System s where s.id = :id", UUID.class)
                .setParameter("id", systemId)
                .getResultStream()
                .findFirst();
    }
}
