package org.bdinetwork.asr.governance.exceptions;

import org.bdinetwork.asr.error.UnsupportedMediaTypeProblemException;

/**
 * Thrown when a Terms and Conditions upload's declared or sniffed content type is not {@code application/pdf}.
 */
public class TermsAndConditionsUnsupportedMediaTypeException extends UnsupportedMediaTypeProblemException {

    public TermsAndConditionsUnsupportedMediaTypeException(String message) {
        super(message);
    }
}
