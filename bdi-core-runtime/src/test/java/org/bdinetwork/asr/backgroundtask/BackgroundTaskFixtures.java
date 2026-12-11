package org.bdinetwork.asr.backgroundtask;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.backgroundtask.internal.persistence.BackgroundTaskEntity;
import org.bdinetwork.asr.backgroundtask.internal.persistence.BackgroundTaskRepository;
import org.jspecify.annotations.Nullable;

import io.quarkus.narayana.jta.QuarkusTransaction;

/// Writes and reads `background_task` rows directly, bypassing the seam, so a test can stage a task of any age and
/// state and check what is stored rather than what is reported.
@ApplicationScoped
public class BackgroundTaskFixtures {

    private final BackgroundTaskRepository tasks;

    BackgroundTaskFixtures(BackgroundTaskRepository tasks) {
        this.tasks = tasks;
    }

    /// Inserts a task row started `age` ago, finished `age` ago when `state` is not [TaskState#RUNNING].
    public UUID insert(UUID ownerSub, Duration age, TaskState state, @Nullable String outcomeKey) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var task = new BackgroundTaskEntity();
            task.kind = TaskKind.BULK_IMPORT;
            task.label = "staged.xlsx";
            task.total = 1;
            task.ownerSub = ownerSub;
            task.state = state;
            task.outcomeKey = outcomeKey;
            task.startedAt = Instant.now().minus(age);
            task.finishedAt = state == TaskState.RUNNING ? null : task.startedAt;
            tasks.persist(task);
            return task.id;
        });
    }

    /// What a task row stores, as opposed to what the task list reports for it.
    ///
    /// @param state the stored state, never [TaskState#FAILED_UNKNOWN]
    public record StoredTask(TaskState state, @Nullable Instant finishedAt, @Nullable String outcomeKey) {
    }

    /// The stored row, read in a fresh transaction.
    public StoredTask stored(UUID id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            var task = tasks.findById(id);
            return new StoredTask(task.state, task.finishedAt, task.outcomeKey);
        });
    }

    /// How many task rows exist in total.
    public long count() {
        return QuarkusTransaction.requiringNew().call(tasks::count);
    }
}
