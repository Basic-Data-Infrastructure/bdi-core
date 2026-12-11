package org.bdinetwork.asr.document.exceptions;

import org.bdinetwork.asr.error.PayloadTooLargeProblemException;

/**
 * Thrown when an upload exceeds the configured size cap for its MIME type.
 */
public class DocumentTooLargeException extends PayloadTooLargeProblemException {

    public DocumentTooLargeException(String message) {
        super(message);
    }
}
