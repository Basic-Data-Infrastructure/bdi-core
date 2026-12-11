package org.bdinetwork.asr.backgroundtask;

import java.util.Objects;

import org.bdinetwork.asr.backgroundtask.dto.TaskOutcomeResp;

/// How a Background Task's work ended: a final state and the outcome its owner's task list shows.
///
/// @param state   [TaskState#SUCCEEDED] or [TaskState#FAILED]
/// @param outcome the outcome record of the task's kind, its key selecting the translated message
public record TaskOutcome(TaskState state, TaskOutcomeResp outcome) {

    /// The compact constructor rejects a state a finished task cannot take.
    ///
    /// @throws IllegalArgumentException when `state` is neither [TaskState#SUCCEEDED] nor [TaskState#FAILED]
    public TaskOutcome {
        Objects.requireNonNull(state, "state must not be null");
        Objects.requireNonNull(outcome, "outcome must not be null");
        if (state != TaskState.SUCCEEDED && state != TaskState.FAILED) {
            throw new IllegalArgumentException("A finished task is SUCCEEDED or FAILED, not " + state);
        }
    }

    /// A successful outcome.
    public static TaskOutcome succeeded(TaskOutcomeResp outcome) {
        return new TaskOutcome(TaskState.SUCCEEDED, outcome);
    }

    /// A failed outcome.
    public static TaskOutcome failed(TaskOutcomeResp outcome) {
        return new TaskOutcome(TaskState.FAILED, outcome);
    }
}
