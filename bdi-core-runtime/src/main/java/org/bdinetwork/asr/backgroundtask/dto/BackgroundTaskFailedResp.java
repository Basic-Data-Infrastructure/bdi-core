package org.bdinetwork.asr.backgroundtask.dto;

import org.eclipse.microprofile.openapi.annotations.extensions.Extension;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/// The outcome of a task whose work threw instead of returning an outcome, or never began.
@Schema(description = "The task's work failed unexpectedly.", extensions = @Extension(name = TaskOutcomeResp.KEY_EXTENSION, value = BackgroundTaskFailedResp.KEY))
public record BackgroundTaskFailedResp() implements TaskOutcomeResp {

    /// The outcome key.
    public static final String KEY = "backgroundTask.failed";

    @Override
    public String key() {
        return KEY;
    }
}
