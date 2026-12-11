package org.bdinetwork.asr.document.exceptions;

import org.bdinetwork.asr.error.NotFoundProblemException;

/**
 * Thrown when a requested document does not exist.
 */
public class DocumentNotFoundException extends NotFoundProblemException {
    public DocumentNotFoundException(String message) {
        super(message);
    }
}
