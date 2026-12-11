package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ValidationProblemException;

/**
 * Thrown when an admin's {@code approve} names an override that is not currently overridable.
 */
public class InvalidOverrideException extends ValidationProblemException {

    public InvalidOverrideException(String message) {
        super(message);
    }
}
