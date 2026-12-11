package org.bdinetwork.asr.governance.exceptions;

import org.bdinetwork.asr.error.ValidationProblemException;

/**
 * Thrown when a Terms and Conditions upload request is malformed at the HTTP boundary.
 */
public class TermsAndConditionsInvalidUploadException extends ValidationProblemException {

    public TermsAndConditionsInvalidUploadException(String message) {
        super(message);
    }
}
