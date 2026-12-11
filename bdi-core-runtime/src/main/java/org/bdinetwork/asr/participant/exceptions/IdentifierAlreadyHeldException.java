package org.bdinetwork.asr.participant.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when admission is asked to admit a request whose business register identifier a Participant already holds.
 */
public class IdentifierAlreadyHeldException extends ConflictProblemException {

    public IdentifierAlreadyHeldException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Identifier already held";
    }
}
