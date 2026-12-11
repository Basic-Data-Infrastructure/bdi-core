package org.bdinetwork.asr.backgroundtask.dto;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonProperty;

/// How a finished Background Task ended: an outcome key and the data that fills the translated message the key selects.
/// Each outcome key has a record of its own, and `key` tells them apart on the wire.
///
/// @apiNote The data is message parameters only: ids, row numbers, field paths and translation keys. A client words
///          every message from its own catalogue.
/// @implSpec An implementation is a record that names its key in [#KEY_EXTENSION] on its class-level `@Schema`, and
///           returns that same key from [#key()]. The published contract lists every such record as one of this
///           schema's variants.
@Schema(description = "How a finished Background Task ended. key selects the translated message; the other properties"
        + " fill it and hold data only.")
public interface TaskOutcomeResp {

    /// The `@Schema` extension through which an outcome record names its outcome key to the published contract.
    String KEY_EXTENSION = "x-outcome-key";

    /// Returns the translation key of the outcome message, such as `bulkImport.succeeded`.
    @JsonProperty("key")
    String key();
}
