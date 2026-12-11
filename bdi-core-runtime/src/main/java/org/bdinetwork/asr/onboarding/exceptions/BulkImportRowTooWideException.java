package org.bdinetwork.asr.onboarding.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

import org.bdinetwork.asr.error.ValidationProblemException;

/// Raised when an uploaded bulk-import row carries data past the template's last column.
public class BulkImportRowTooWideException extends ValidationProblemException {

    private final int row;
    private final int column;

    public BulkImportRowTooWideException(int row, int column, String message) {
        super(message);
        this.row = row;
        this.column = column;
    }

    public BulkImportRowTooWideException(String message) {
        this(0, 0, message);
    }

    public int getRow() {
        return row;
    }

    public int getColumn() {
        return column;
    }

    @Override
    public Map<String, Object> getParameters() {
        var params = new LinkedHashMap<String, Object>();
        if (row > 0) {
            params.put("row", row);
        }
        if (column > 0) {
            params.put("column", column);
        }
        return params;
    }
}
