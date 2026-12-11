package org.bdinetwork.asr.backgroundtask.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bdinetwork.asr.backgroundtask.BackgroundTaskConfig;
import org.bdinetwork.asr.backgroundtask.BackgroundTasks;
import org.bdinetwork.asr.backgroundtask.TaskKind;
import org.bdinetwork.asr.backgroundtask.TaskOutcome;
import org.bdinetwork.asr.backgroundtask.TaskState;
import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskFailedResp;
import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskOutcomeUnknownResp;
import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskResp;
import org.bdinetwork.asr.backgroundtask.dto.TaskOutcomeResp;
import org.bdinetwork.asr.backgroundtask.internal.persistence.BackgroundTaskEntity;
import org.bdinetwork.asr.backgroundtask.internal.persistence.BackgroundTaskRepository;
import org.eclipse.microprofile.context.ManagedExecutor;
import org.eclipse.microprofile.context.ThreadContext;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.quarkus.arc.Arc;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.context.api.ManagedExecutorConfig;

/// Runs Background Tasks on a managed executor and keeps their rows. See [BackgroundTasks] for the contract.
///
/// @implNote The executor clears the CDI and transaction contexts, so the work never joins the request's context or a
///           transaction of the starting thread. The caller's [SecurityIdentity] is captured on the starting thread and
///           set on the worker's own request context instead, which is what an audit write reads its actor role from.
///
///           At most four tasks run at once; more wait in the executor's queue. A worker stamps `startedAt` again when it
///           picks a task up, so a running task's age, and with it the stale reading, counts from when its work began.
///           A task still queued within a tenth of `staleAfter` of reading stale is not begun but ends [TaskState#FAILED]
///           unrun, so a task once read as [TaskState#FAILED_UNKNOWN] never succeeds afterwards. The tenth covers the
///           moment between that check and its commit, in which a reader still sees the queued start.
@ApplicationScoped
class BackgroundTasksImpl implements BackgroundTasks {

    private static final Logger log = Logger.getLogger(BackgroundTasksImpl.class);

    private final BackgroundTaskRepository tasks;
    private final BackgroundTaskConfig config;
    private final CurrentIdentityAssociation identities;
    private final ObjectMapper json;
    private final Executor executor;

    @Inject
    BackgroundTasksImpl(
            BackgroundTaskRepository tasks,
            BackgroundTaskConfig config,
            CurrentIdentityAssociation identities,
            ObjectMapper json,
            @ManagedExecutorConfig(maxAsync = 4, maxQueued = -1, cleared = { ThreadContext.CDI,
                    ThreadContext.TRANSACTION }) ManagedExecutor executor) {
        this(tasks, config, identities, json, (Executor) executor::runAsync);
    }

    /// Takes the executor that runs the work, so a test can hold or refuse it.
    BackgroundTasksImpl(
            BackgroundTaskRepository tasks,
            BackgroundTaskConfig config,
            CurrentIdentityAssociation identities,
            ObjectMapper json,
            Executor executor) {
        this.tasks = tasks;
        this.config = config;
        this.identities = identities;
        this.json = json;
        this.executor = executor;
    }

    @Override
    public UUID start(TaskKind kind, String label, int total, UUID ownerSub, Supplier<TaskOutcome> work) {
        var identity = identities.getIdentity();
        UUID id = QuarkusTransaction.requiringNew().call(() -> insertRunning(kind, label, total, ownerSub));
        try {
            executor.execute(() -> runAs(identity, id, work));
        } catch (RejectedExecutionException rejected) {
            log.errorf(rejected, "Background task %s (%s) could not be scheduled", id, kind);
            finish(id, TaskOutcome.failed(new BackgroundTaskFailedResp()));
        }
        return id;
    }

    @Override
    public List<BackgroundTaskResp> visibleTo(UUID ownerSub) {
        var now = Instant.now();
        var staleBefore = now.minus(config.staleAfter());
        return QuarkusTransaction.joiningExisting().call(() -> tasks
                .startedBySince(ownerSub, now.minus(config.visibleFor())).stream()
                .map(task -> asSeen(task, staleBefore)).toList());
    }

    private UUID insertRunning(TaskKind kind, String label, int total, UUID ownerSub) {
        var task = new BackgroundTaskEntity();
        task.kind = kind;
        task.label = label;
        task.total = total;
        task.ownerSub = ownerSub;
        task.state = TaskState.RUNNING;
        task.startedAt = Instant.now();
        tasks.persist(task);
        return task.id;
    }

    /// Runs the work as `identity` in a request context of the worker's own, then records how it ended.
    private void runAs(@Nullable SecurityIdentity identity, UUID id, Supplier<TaskOutcome> work) {
        if (!begin(id)) {
            return;
        }
        var requestContext = Arc.container().requestContext();
        boolean activatedHere = !requestContext.isActive();
        if (activatedHere) {
            requestContext.activate();
        }
        try {
            if (identity != null) {
                identities.setIdentity(identity);
            }
            finish(id, outcomeOf(id, work));
        } finally {
            if (activatedHere) {
                requestContext.terminate();
            }
        }
    }

    /// Stamps the moment the work begins as the task's start, or ends a task that waited too long in the queue unrun.
    ///
    /// @return whether the work may run
    private boolean begin(UUID id) {
        var now = Instant.now();
        var latestQueuedStart = now.minus(config.staleAfter()).plus(config.staleAfter().dividedBy(10));
        boolean begun = QuarkusTransaction.requiringNew().call(() -> {
            var task = tasks.findById(id);
            if (task.startedAt.isBefore(latestQueuedStart)) {
                return false;
            }
            task.startedAt = now;
            return true;
        });
        if (!begun) {
            log.errorf("Background task %s waited too long for a worker and was not run", id);
            finish(id, TaskOutcome.failed(new BackgroundTaskFailedResp()));
        }
        return begun;
    }

    private static TaskOutcome outcomeOf(UUID id, Supplier<TaskOutcome> work) {
        try {
            return work.get();
        } catch (RuntimeException | Error failed) {
            log.errorf(failed, "Background task %s failed", id);
            return TaskOutcome.failed(new BackgroundTaskFailedResp());
        }
    }

    /// Writes the finish row in a transaction of its own.
    ///
    /// @implNote A failed write is logged and leaves the row unfinished, which reads as [TaskState#FAILED_UNKNOWN] once
    ///           stale: the outcome is then genuinely unknown to every reader.
    private void finish(UUID id, TaskOutcome outcome) {
        try {
            QuarkusTransaction.requiringNew().run(() -> {
                var task = tasks.findById(id);
                task.state = outcome.state();
                task.outcomeKey = outcome.outcome().key();
                task.outcomeParams = paramsOf(outcome.outcome());
                task.finishedAt = Instant.now();
            });
        } catch (RuntimeException notRecorded) {
            log.errorf(notRecorded, "Background task %s ended %s (%s) but its finish could not be recorded", id,
                    outcome.state(), outcome.outcome().key());
        }
    }

    /// The outcome record's properties other than its key, which has a column of its own.
    private ObjectNode paramsOf(TaskOutcomeResp outcome) {
        ObjectNode params = json.valueToTree(outcome);
        params.remove("key");
        return params;
    }

    private BackgroundTaskResp asSeen(BackgroundTaskEntity task, Instant staleBefore) {
        boolean lost = task.finishedAt == null && task.startedAt.isBefore(staleBefore);
        var state = lost ? TaskState.FAILED_UNKNOWN : task.state;
        return new BackgroundTaskResp(task.id, task.kind, task.label, task.total, task.startedAt, task.finishedAt,
                state, lost ? new BackgroundTaskOutcomeUnknownResp() : recordedOutcome(task));
    }

    private @Nullable TaskOutcomeResp recordedOutcome(BackgroundTaskEntity task) {
        if (task.outcomeKey == null) {
            return null;
        }
        var outcome = json.createObjectNode().put("key", task.outcomeKey);
        if (task.outcomeParams instanceof ObjectNode params) {
            outcome.setAll(params);
        }
        return new RecordedOutcome(outcome);
    }
}
