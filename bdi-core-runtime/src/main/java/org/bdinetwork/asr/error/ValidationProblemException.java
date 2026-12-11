package org.bdinetwork.asr.error;

import java.util.List;

/**
 * Base class for domain exceptions that map to an HTTP 400 Bad Request response, optionally carrying field-level
 * errors.
 */
public abstract class ValidationProblemException extends ProblemException {

    private final List<ViolationError> errors;

    protected ValidationProblemException(String message) {
        this(message, List.of());
    }

    protected ValidationProblemException(String message, List<ViolationError> errors) {
        super(message);
        this.errors = errors;
    }

    protected ValidationProblemException(String message, Throwable cause) {
        super(message, cause);
        this.errors = List.of();
    }

    @Override
    public String getTitle() {
        return "Validation failed";
    }

    @Override
    public int getStatus() {
        return 400;
    }

    @Override
    public List<ViolationError> getErrors() {
        return errors;
    }
}
