package org.bdinetwork.asr.error;

/**
 * Base class for domain exceptions that map to an HTTP 404 Not Found response.
 */
public abstract class NotFoundProblemException extends ProblemException {

    protected NotFoundProblemException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Not Found";
    }

    @Override
    public int getStatus() {
        return 404;
    }
}
