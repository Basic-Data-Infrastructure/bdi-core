package org.bdinetwork.asr.error;

/**
 * Base class for domain exceptions that map to an HTTP 413 Payload Too Large response.
 */
public abstract class PayloadTooLargeProblemException extends ProblemException {

    protected PayloadTooLargeProblemException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Payload Too Large";
    }

    @Override
    public int getStatus() {
        return 413;
    }
}
