package org.bdinetwork.asr.audit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.annotation.JsonValue;

/// The audit payload of a field edit: each changed field mapped to its old and new value under `from` and `to`. A field
/// whose value did not change is left out.
///
/// @apiNote Pass it as the payload to [AuditRecorder#record]; the field names are the writer's own.
public final class FieldChanges {

    private final Map<String, Change> changes = new LinkedHashMap<>();

    /// Records `field` when `from` and `to` differ, and ignores it otherwise.
    ///
    /// @return this, for chaining
    public FieldChanges field(String field, @Nullable Object from, @Nullable Object to) {
        if (!Objects.equals(from, to)) {
            changes.put(field, new Change(from, to));
        }
        return this;
    }

    /// Returns whether no field changed.
    public boolean isEmpty() {
        return changes.isEmpty();
    }

    @JsonValue
    Map<String, Change> asMap() {
        return Collections.unmodifiableMap(changes);
    }

    /// One field's old and new value; either may be null.
    record Change(@Nullable Object from, @Nullable Object to) {
    }
}
