package org.bdinetwork.asr.onboarding.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

import org.bdinetwork.asr.error.PayloadTooLargeProblemException;

/**
 * Thrown when a bulk-import upload exceeds the configured maximum upload size.
 */
public class BulkImportUploadTooLargeException extends PayloadTooLargeProblemException {

    private final long maxBytes;

    public BulkImportUploadTooLargeException(long maxBytes, String message) {
        super(message);
        this.maxBytes = maxBytes;
    }

    public BulkImportUploadTooLargeException(String message) {
        this(0, message);
    }

    public long getMaxBytes() {
        return maxBytes;
    }

    @Override
    public Map<String, Object> getParameters() {
        var params = new LinkedHashMap<String, Object>();
        if (maxBytes > 0) {
            params.put("maxBytes", maxBytes);
        }
        return params;
    }
}
