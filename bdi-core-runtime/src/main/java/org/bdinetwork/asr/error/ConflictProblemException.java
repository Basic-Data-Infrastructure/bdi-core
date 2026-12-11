package org.bdinetwork.asr.error;

/**
 * Base class for domain exceptions that map to an HTTP 409 Conflict response.
 */
public abstract class ConflictProblemException extends ProblemException {

    protected ConflictProblemException(String message) {
        super(message);
    }

    protected ConflictProblemException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public int getStatus() {
        return 409;
    }
}
