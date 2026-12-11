package org.bdinetwork.asr.system.exceptions;

import java.util.UUID;

import org.bdinetwork.asr.error.ProblemException;

/// Thrown when a member of a Suspended Participant writes to one of its systems (TDR-CORE-0063). It is raised under the
/// Participant lock, so it also refuses a write that waited behind the suspension.
///
/// @apiNote The REST layer refuses most such writes earlier, with a 403 whose problem body differs from this one. A
///          client must branch on the 403 status, not on the problem type or title.
public class MemberOfSuspendedParticipantException extends ProblemException {

    public MemberOfSuspendedParticipantException(UUID participantId) {
        super("Participant %s is suspended; its members cannot change its systems".formatted(participantId));
    }

    @Override
    public String getTitle() {
        return "Participant suspended";
    }

    @Override
    public int getStatus() {
        return 403;
    }
}
