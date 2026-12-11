package org.bdinetwork.asr.error;

import java.util.Map;

import jakarta.validation.ConstraintViolation;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonInclude;

/// One field-level validation failure. `key` is the message-template identifier the frontend translates against, so it
/// stays independent of the server locale.
///
/// @param column the human-facing name of what the failure concerns, when `field` is not what the reader sees — the bulk
///               import names the spreadsheet column here while `field` keeps the API field. Omitted from the wire when
///               null.
/// @param params the values the message names, by placeholder name (`max`, `identifier`, ...), so a client can fill them
///               into its own sentence for `key`. Never null; omitted from the wire when empty.
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ViolationError(
        String field,
        String message,
        String key,
        @Nullable String column,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<String, String> params) {

    /// Normalises `params` to an immutable, never-null map: no parameters is the empty map.
    public ViolationError {
        params = params == null ? Map.of() : Map.copyOf(params);
    }

    /// A violation with no separate human-facing column and no parameters.
    public ViolationError(String field, String message, String key) {
        this(field, message, key, null, Map.of());
    }

    /// A violation with a human-facing column and no parameters.
    public ViolationError(String field, String message, String key, @Nullable String column) {
        this(field, message, key, column, Map.of());
    }

    /// Maps a Bean Validation {@link ConstraintViolation} onto a {@link ViolationError}.
    public static ViolationError from(ConstraintViolation<?> violation) {
        return ConstraintViolationMapper.map(violation);
    }
}
