package org.bdinetwork.asr.participant.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.participant.ParticipantNames;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;

/// [ParticipantNames] read from each participant's non-deleted Legal Entity.
@ApplicationScoped
public class ParticipantNamesImpl implements ParticipantNames {

    private final LegalEntityRepository legalEntities;

    ParticipantNamesImpl(LegalEntityRepository legalEntities) {
        this.legalEntities = legalEntities;
    }

    @Override
    public Map<UUID, String> legalNames(Collection<UUID> participantIds) {
        var names = new HashMap<UUID, String>();
        if (participantIds.isEmpty()) {
            return names;
        }
        for (var legalEntity : legalEntities.findByParticipants(participantIds)) {
            if (legalEntity.primaryLegalName != null) {
                names.put(legalEntity.participant.id, legalEntity.primaryLegalName);
            }
        }
        return names;
    }
}
