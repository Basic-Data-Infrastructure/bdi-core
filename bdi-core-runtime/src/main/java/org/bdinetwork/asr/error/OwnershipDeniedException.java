package org.bdinetwork.asr.error;

import java.net.URI;

/**
 * Thrown when a data-dependent ownership check fails. Maps to an HTTP 403 Forbidden response.
 */
public class OwnershipDeniedException extends ProblemException {

    public OwnershipDeniedException(String message) {
        super(message);
    }

    @Override
    public URI getType() {
        return Failures.urn("ownership-denied");
    }

    @Override
    public String getTitle() {
        return "Ownership denied";
    }

    @Override
    public int getStatus() {
        return 403;
    }
}
