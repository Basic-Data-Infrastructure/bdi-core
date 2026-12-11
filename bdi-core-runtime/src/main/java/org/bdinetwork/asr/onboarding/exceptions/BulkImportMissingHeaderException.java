package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ValidationProblemException;

/// Raised when an uploaded bulk-import spreadsheet has no header row.
public class BulkImportMissingHeaderException extends ValidationProblemException {

    public BulkImportMissingHeaderException(String message) {
        super(message);
    }
}
