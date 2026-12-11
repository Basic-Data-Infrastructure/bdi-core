package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ValidationProblemException;

/// Raised when a bulk-import upload carries no `file` part.
public class BulkImportMissingFileException extends ValidationProblemException {

    public BulkImportMissingFileException(String message) {
        super(message);
    }
}
