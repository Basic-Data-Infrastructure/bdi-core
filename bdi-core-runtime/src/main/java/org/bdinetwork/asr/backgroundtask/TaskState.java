package org.bdinetwork.asr.backgroundtask;

/// Where a Background Task stands, as a reader of the task list sees it.
public enum TaskState {

    /// Started and not finished, and younger than [BackgroundTaskConfig#staleAfter].
    RUNNING,

    /// Finished, and the work reported success.
    SUCCEEDED,

    /// Finished, and the work reported failure or threw.
    FAILED,

    /// Never finished, and older than [BackgroundTaskConfig#staleAfter]: the work was most likely cut off by a restart
    /// and its outcome is unknown.
    ///
    /// @apiNote Derived on every read and never stored, so the row keeps saying what is known: it never finished.
    FAILED_UNKNOWN
}
