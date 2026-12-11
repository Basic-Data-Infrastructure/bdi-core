package org.bdinetwork.asr.participant.internal.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [LegalEntity] rows, keyed by UUID.
@ApplicationScoped
public class LegalEntityRepository implements PanacheRepositoryBase<LegalEntity, UUID> {

    /// Returns the non-deleted legal entity of a participant, of which there is at most one.
    public Optional<LegalEntity> findByParticipant(UUID participantId) {
        return find("participant.id = ?1 and deleted = false", participantId).firstResultOptional();
    }

    /// Returns every non-deleted legal entity whose participant id is among `participantIds`, in one query — the
    /// batched counterpart to [#findByParticipant], for callers that would otherwise issue one query per participant.
    public List<LegalEntity> findByParticipants(Collection<UUID> participantIds) {
        return list("participant.id in ?1 and deleted = false", participantIds);
    }
}
