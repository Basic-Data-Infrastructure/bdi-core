package org.bdinetwork.asr.backgroundtask.dto;

import org.eclipse.microprofile.openapi.annotations.extensions.Extension;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/// The outcome of a task read as [org.bdinetwork.asr.backgroundtask.TaskState#FAILED_UNKNOWN]: it never finished, and
/// how its work ended is unknown.
@Schema(description = "The task never finished; how its work ended is unknown.", extensions = @Extension(name = TaskOutcomeResp.KEY_EXTENSION, value = BackgroundTaskOutcomeUnknownResp.KEY))
public record BackgroundTaskOutcomeUnknownResp() implements TaskOutcomeResp {

    /// The outcome key.
    public static final String KEY = "backgroundTask.outcomeUnknown";

    @Override
    public String key() {
        return KEY;
    }
}
