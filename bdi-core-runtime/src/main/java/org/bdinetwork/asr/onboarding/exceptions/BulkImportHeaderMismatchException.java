package org.bdinetwork.asr.onboarding.exceptions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bdinetwork.asr.error.ValidationProblemException;

/// Raised when an uploaded bulk-import workbook's header row does not match the expected template columns in order.
public class BulkImportHeaderMismatchException extends ValidationProblemException {

    private final List<String> expectedHeaders;

    public BulkImportHeaderMismatchException(List<String> expectedHeaders, String message) {
        super(message);
        this.expectedHeaders = expectedHeaders != null ? List.copyOf(expectedHeaders) : List.of();
    }

    public BulkImportHeaderMismatchException(String message) {
        this(List.of(), message);
    }

    public List<String> getExpectedHeaders() {
        return expectedHeaders;
    }

    @Override
    public Map<String, Object> getParameters() {
        var params = new LinkedHashMap<String, Object>();
        if (!expectedHeaders.isEmpty()) {
            params.put("expectedHeaders", expectedHeaders);
        }
        return params;
    }
}
