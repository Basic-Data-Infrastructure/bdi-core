package org.bdinetwork.asr.document.exceptions;

import org.bdinetwork.asr.error.ValidationProblemException;

/**
 * Thrown when an expiry date violates the document type's policy.
 */
public class ExpiryPolicyViolationException extends ValidationProblemException {

    public ExpiryPolicyViolationException(String message) {
        super(message);
    }
}
