package org.bdinetwork.asr.document.exceptions;

import org.bdinetwork.asr.error.UnsupportedMediaTypeProblemException;

/**
 * Thrown when an upload's MIME type is not on the configured ingest allow-list.
 */
public class DisallowedMimeTypeException extends UnsupportedMediaTypeProblemException {

    public DisallowedMimeTypeException(String message) {
        super(message);
    }
}
