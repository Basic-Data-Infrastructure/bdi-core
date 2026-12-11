package org.bdinetwork.asr.governance.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when a new Terms and Conditions version's (version, locale) pair already names a non-deleted row.
 */
public class DuplicateTermsAndConditionsVersionException extends ConflictProblemException {

    public DuplicateTermsAndConditionsVersionException(String message) {
        super(message);
    }
}
