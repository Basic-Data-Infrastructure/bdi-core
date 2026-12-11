package org.bdinetwork.asr.participant.exceptions;

import java.util.UUID;

import org.bdinetwork.asr.error.ConflictProblemException;

/// Thrown when the participant's row lock could not be taken within the configured wait, because another change to that
/// participant or one of its systems is still running (TDR-CORE-0063). Nothing was changed; the caller may retry.
public class ParticipantBusyException extends ConflictProblemException {

    /// @param cause the lock timeout Postgres reported
    public ParticipantBusyException(UUID participantId, Throwable cause) {
        super("Another change to participant %s or its systems is still in progress; try again shortly"
                .formatted(participantId), cause);
    }

    @Override
    public String getTitle() {
        return "Participant busy";
    }
}
