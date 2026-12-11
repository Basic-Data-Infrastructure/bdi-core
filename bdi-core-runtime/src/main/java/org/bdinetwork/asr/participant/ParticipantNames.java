package org.bdinetwork.asr.participant;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/// The participant module's seam for the names participants are shown by, read for a sibling module that lists them.
@FunctionalInterface
public interface ParticipantNames {

    /// Looks up the legal name of each of `participantIds` in one query.
    ///
    /// @return each participant that has a legal name recorded, mapped to it; one without has no entry
    Map<UUID, String> legalNames(Collection<UUID> participantIds);
}
