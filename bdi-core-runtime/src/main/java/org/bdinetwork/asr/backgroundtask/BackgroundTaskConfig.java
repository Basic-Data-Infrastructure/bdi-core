package org.bdinetwork.asr.backgroundtask;

import java.time.Duration;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/// How long a Background Task may stay unfinished before it reads as lost, and how long the task list shows it,
/// configurable under `asr.background-task`.
///
/// @apiNote Keep [#visibleFor] above [#staleAfter], or a lost task leaves the list at the moment it turns failed. Keep
///          every task kind's own work timeout below [#staleAfter], or a task already read as
///          [TaskState#FAILED_UNKNOWN] can still finish.
@ConfigMapping(prefix = "asr.background-task")
public interface BackgroundTaskConfig {

    /// Returns how long a task may stay unfinished before the task list reports it as [TaskState#FAILED_UNKNOWN].
    @WithDefault("PT20M")
    Duration staleAfter();

    /// Returns how long after its start a task stays in its owner's task list.
    @WithDefault("PT24H")
    Duration visibleFor();
}
