package org.bdinetwork.asr.governance.exceptions;

import org.bdinetwork.asr.error.NotFoundProblemException;

/**
 * Thrown when a requested Terms and Conditions version does not exist.
 */
public class TermsAndConditionsVersionNotFoundException extends NotFoundProblemException {

    public TermsAndConditionsVersionNotFoundException(String message) {
        super(message);
    }
}
