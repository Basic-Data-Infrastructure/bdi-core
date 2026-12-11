package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when an onboarding request is blocked because a participant with the same business register
 * identifier already exists.
 */
public class ActiveParticipantExistsException extends ConflictProblemException {
    public ActiveParticipantExistsException(String message) {
        super(message);
    }

    /// Returns the refusal for an identifier as a person reads it, `KvK 68750110` or `München HRB 12345`.
    public static String messageFor(String identifierLabel) {
        return "A participant with " + identifierLabel + " already exists";
    }

    @Override
    public String getTitle() {
        return "Participant exists";
    }
}
