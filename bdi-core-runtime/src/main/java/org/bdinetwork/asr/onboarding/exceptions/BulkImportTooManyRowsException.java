package org.bdinetwork.asr.onboarding.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

import org.bdinetwork.asr.error.ValidationProblemException;

/**
 * Thrown when a bulk-import upload's parsed data-row count exceeds the configured maximum.
 */
public class BulkImportTooManyRowsException extends ValidationProblemException {

    private final int rows;
    private final int maxRows;

    public BulkImportTooManyRowsException(int rows, int maxRows, String message) {
        super(message);
        this.rows = rows;
        this.maxRows = maxRows;
    }

    public BulkImportTooManyRowsException(String message) {
        this(0, 0, message);
    }

    public int getRows() {
        return rows;
    }

    public int getMaxRows() {
        return maxRows;
    }

    @Override
    public Map<String, Object> getParameters() {
        var params = new LinkedHashMap<String, Object>();
        if (rows > 0) {
            params.put("rows", rows);
        }
        if (maxRows > 0) {
            params.put("maxRows", maxRows);
        }
        return params;
    }
}
