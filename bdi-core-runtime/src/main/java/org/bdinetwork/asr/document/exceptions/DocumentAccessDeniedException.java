package org.bdinetwork.asr.document.exceptions;

import org.bdinetwork.asr.error.OwnershipDeniedException;

/**
 * Thrown when access is denied to a document.
 */
public class DocumentAccessDeniedException extends OwnershipDeniedException {

    public DocumentAccessDeniedException(String message) {
        super(message);
    }
}
