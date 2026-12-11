package org.bdinetwork.asr.system.exceptions;

import java.util.UUID;

import org.bdinetwork.asr.error.ConflictProblemException;

/// Thrown when a System is registered for, or unsuspended on, a Participant that is Suspended. Not even an association
/// admin may do either while the hold lasts: it would put a working client in the hands of a suspended
/// organization (TDR-CORE-0063).
public class ParticipantSuspendedException extends ConflictProblemException {

    public ParticipantSuspendedException(UUID participantId) {
        super("Participant %s is suspended; reactivate it before registering or unsuspending its systems"
                .formatted(participantId));
    }

    @Override
    public String getTitle() {
        return "Participant suspended";
    }
}
