package org.bdinetwork.asr.backgroundtask.internal;

import org.bdinetwork.asr.backgroundtask.dto.TaskOutcomeResp;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.node.ObjectNode;

/// An outcome read back from its task row, written to the wire as the outcome record stored it.
///
/// @apiNote The task row holds the JSON that the work's own outcome record wrote, so the stored form already has that
///          record's shape.
final class RecordedOutcome implements TaskOutcomeResp {

    private final ObjectNode json;

    /// Takes the stored outcome, its `key` property included.
    RecordedOutcome(ObjectNode json) {
        this.json = json;
    }

    @Override
    public String key() {
        return json.path("key").asText();
    }

    @JsonValue
    ObjectNode json() {
        return json;
    }
}
