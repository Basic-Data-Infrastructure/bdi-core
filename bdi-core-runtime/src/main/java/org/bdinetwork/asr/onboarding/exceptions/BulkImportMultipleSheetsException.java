package org.bdinetwork.asr.onboarding.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

import org.bdinetwork.asr.error.ValidationProblemException;

/// Raised when an uploaded bulk-import workbook contains multiple sheets rather than exactly one.
public class BulkImportMultipleSheetsException extends ValidationProblemException {

    private final int sheets;

    public BulkImportMultipleSheetsException(int sheets, String message) {
        super(message);
        this.sheets = sheets;
    }

    public BulkImportMultipleSheetsException(String message) {
        this(0, message);
    }

    public int getSheets() {
        return sheets;
    }

    @Override
    public Map<String, Object> getParameters() {
        var params = new LinkedHashMap<String, Object>();
        if (sheets > 0) {
            params.put("sheets", sheets);
        }
        return params;
    }
}
