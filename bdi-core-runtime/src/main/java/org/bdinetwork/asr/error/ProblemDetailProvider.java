package org.bdinetwork.asr.error;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * Provides the metadata required to build an RFC 9457 Problem Detail response.
 */
public interface ProblemDetailProvider {

    /**
     * @return the RFC 9457 'type' URI. Defaults to 'about:blank'.
     */
    default URI getType() {
        return URI.create("about:blank");
    }

    /**
     * @return the RFC 9457 'title'.
     */
    @Nullable
    String getTitle();

    /**
     * @return the HTTP status code.
     */
    int getStatus();

    /**
     * @return the RFC 9457 'detail'.
     */
    @Nullable
    default String getDetail() {
        return null;
    }

    /**
     * @return the list of field-level violations.
     */
    default List<ViolationError> getErrors() {
        return List.of();
    }

    /**
     * @return optional extension parameters for RFC 9457 Problem Details.
     */
    default Map<String, Object> getParameters() {
        return Map.of();
    }
}
