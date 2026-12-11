package org.bdinetwork.asr.error;

/**
 * Base class for domain exceptions that map to an HTTP 415 Unsupported Media Type response.
 */
public abstract class UnsupportedMediaTypeProblemException extends ProblemException {

    protected UnsupportedMediaTypeProblemException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Unsupported Media Type";
    }

    @Override
    public int getStatus() {
        return 415;
    }
}
