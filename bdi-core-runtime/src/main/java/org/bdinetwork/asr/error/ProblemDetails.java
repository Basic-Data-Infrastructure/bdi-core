package org.bdinetwork.asr.error;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * The RFC 9457 problem detail. This is a pure domain record without REST-layer annotations.
 */
public record ProblemDetails(
        URI type,
        String title,
        int status,
        @Nullable String detail,
        @Nullable URI instance,
        List<ViolationError> errors,
        Map<String, Object> parameters) {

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
     * Creates a {@link ProblemDetails} from a {@link ProblemDetailProvider}, with a fallback title.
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
