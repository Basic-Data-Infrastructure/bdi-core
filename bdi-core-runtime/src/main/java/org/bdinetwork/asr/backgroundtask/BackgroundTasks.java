package org.bdinetwork.asr.backgroundtask;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskResp;

/// The Background Task module's seam: runs a piece of work off the request thread and records the run (TDR-CORE-0085).
///
/// The start row is committed before the work begins. The finish row is written in a transaction of its own after the
/// work ends, so work that rolls back still leaves a [TaskState#FAILED] record.
///
/// @apiNote Each piece of work runs at most once. A run cut off by a restart stays unfinished and reads as
///          [TaskState#FAILED_UNKNOWN] once older than [BackgroundTaskConfig#staleAfter].
public interface BackgroundTasks {

    /// Records a new running task and starts its work on a worker thread, under the caller's security identity. Work
    /// that throws ends the task [TaskState#FAILED] with a [BackgroundTaskFailedResp] outcome.
    ///
    /// @implSpec The identity is restored on the worker thread in a request context of its own, so what the work writes
    ///           is attributed to the caller as if written during the request. The throwable goes to the log, and the
    ///           outcome carries the failure key alone.
    ///
    /// @param kind     what the task does
    /// @param label    a human label for the task, such as the uploaded file's name
    /// @param total    how many items the work covers
    /// @param ownerSub the starting user's Keycloak `sub`; only this user sees the task
    /// @param work     the work, returning how it ended
    /// @return the task's id, committed before this method returns
    UUID start(TaskKind kind, String label, int total, UUID ownerSub, Supplier<TaskOutcome> work);

    /// Returns the tasks `ownerSub` started within [BackgroundTaskConfig#visibleFor], newest first, each in its
    /// derived state.
    List<BackgroundTaskResp> visibleTo(UUID ownerSub);
}
