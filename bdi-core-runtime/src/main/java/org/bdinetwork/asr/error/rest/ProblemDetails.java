package org.bdinetwork.asr.error.rest;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.bdinetwork.asr.error.ProblemDetailProvider;
import org.bdinetwork.asr.error.ViolationError;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonInclude;

/// The RFC 9457 problem detail this service returns for every failure. Empty members are omitted from the wire.
///
/// @param errors     the per-field validation detail, empty for a failure with no field-level cause
/// @param parameters extension members serialized as top-level JSON properties
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ProblemDetails(
        URI type,
        String title,
        int status,
        @Nullable String detail,
        @Nullable URI instance,
        List<ViolationError> errors,
        @JsonAnyGetter Map<String, Object> parameters) {

    public ProblemDetails(
            URI type,
            String title,
            int status,
            @Nullable String detail,
            @Nullable URI instance,
            List<ViolationError> errors) {
        this(type, title, status, detail, instance, errors, Map.of());
    }

    /**
     * Creates a {@link ProblemDetails} DTO from a {@link ProblemDetailProvider}, using a fallback title if the provider
     * returns null.
     */
    public static ProblemDetails from(ProblemDetailProvider provider, String title) {
        return new ProblemDetails(
                provider.getType(),
                title,
                provider.getStatus(),
                provider.getDetail(),
                null,
                provider.getErrors(),
                provider.getParameters());
    }
}
