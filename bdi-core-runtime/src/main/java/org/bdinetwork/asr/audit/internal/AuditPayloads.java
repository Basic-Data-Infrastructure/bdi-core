package org.bdinetwork.asr.audit.internal;

import jakarta.enterprise.context.ApplicationScoped;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/// Serializes a typed object into the `JsonNode` held as an
/// [org.bdinetwork.asr.audit.internal.persistence.AuditRecord] payload. The caller chooses the shape — a field-level
/// diff or a full point-in-time snapshot — and this turns it into structural JSON.
///
/// @implNote Serialization runs through the application default [ObjectMapper], so all payloads share its ISO-8601 date
///           format. The JSON carries no Java class hint, which keeps the stored trail independent of class names.
@ApplicationScoped
public class AuditPayloads {

    private final ObjectMapper mapper;

    AuditPayloads(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /// Serializes `value` to a `JsonNode` for storage as an audit payload.
    ///
    /// @param value the object to serialize, typically a small record capturing the change
    /// @return the serialized JSON tree, or null when `value` is null, keeping the column SQL NULL
    public @Nullable JsonNode of(@Nullable Object value) {
        return value == null ? null : mapper.valueToTree(value);
    }
}
