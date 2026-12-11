package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ValidationProblemException;
import org.bdinetwork.asr.error.ViolationError;

/**
 * Thrown when one or more spreadsheet rows fail the intake-grade gate.
 */
public class BulkImportValidationException extends ValidationProblemException {

    public BulkImportValidationException(List<ViolationError> errors) {
        super("Bulk import rejected: " + errors.size() + " row error(s)", errors);
        if (errors.isEmpty()) {
            throw new IllegalArgumentException("BulkImportValidationException must carry at least one row error");
        }
    }

    /**
     * The per-row failures, each already addressed as {@code row[N].<column>}.
     */
    public List<ViolationError> errors() {
        return getErrors();
    }
}
