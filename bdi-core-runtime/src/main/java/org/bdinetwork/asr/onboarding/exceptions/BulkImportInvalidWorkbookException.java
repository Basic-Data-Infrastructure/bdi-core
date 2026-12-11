package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ValidationProblemException;

/// Raised when an uploaded bulk-import file is not a readable `.xlsx` workbook (wrong format, corrupt, or truncated).
public class BulkImportInvalidWorkbookException extends ValidationProblemException {

    public BulkImportInvalidWorkbookException(String message) {
        super(message);
    }

    public BulkImportInvalidWorkbookException(String message, Throwable cause) {
        super(message, cause);
    }
}
