package org.bdinetwork.asr.error;

import java.net.URI;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Base class for all domain exceptions that provide RFC 9457 Problem Detail metadata.
 */
public abstract class ProblemException extends RuntimeException implements ProblemDetailProvider {

    protected ProblemException(String message) {
        super(message);
    }

    protected ProblemException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public URI getType() {
        return Failures.urnFromClass(getClass());
    }

    @Override
    @Nullable
    public String getTitle() {
        return null;
    }

    @Override
    @Nullable
    public String getDetail() {
        return getMessage();
    }

    @Override
    public List<ViolationError> getErrors() {
        return List.of();
    }
}
