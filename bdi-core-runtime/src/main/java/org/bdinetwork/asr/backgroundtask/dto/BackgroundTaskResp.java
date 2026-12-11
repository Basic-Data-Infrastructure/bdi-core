package org.bdinetwork.asr.backgroundtask.dto;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.backgroundtask.TaskKind;
import org.bdinetwork.asr.backgroundtask.TaskState;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/// One Background Task as its owner's task list shows it.
///
/// @param id         the task's id, as the starting endpoint returned it
/// @param kind       what the task does
/// @param label      a human label for the task, such as the uploaded file's name
/// @param total      how many items the work covers
/// @param startedAt  when the task's work began, or when the task was accepted while it waits for a worker
/// @param finishedAt when the task finished, null while it has not
/// @param state      the derived state: [TaskState#FAILED_UNKNOWN] for a task unfinished past the stale limit
/// @param outcome    how the task ended, null while [TaskState#RUNNING]
@Schema(description = "A Background Task the caller started, in its derived state.", requiredProperties = { "id",
        "kind",
        "label", "total", "startedAt", "state" })
public record BackgroundTaskResp(
        UUID id,
        TaskKind kind,
        String label,
        int total,
        Instant startedAt,
        @Nullable Instant finishedAt,
        TaskState state,
        @Nullable TaskOutcomeResp outcome) {
}
