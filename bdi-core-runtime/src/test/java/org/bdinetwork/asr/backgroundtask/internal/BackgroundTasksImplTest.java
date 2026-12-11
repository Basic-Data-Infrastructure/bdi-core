package org.bdinetwork.asr.backgroundtask.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import jakarta.inject.Inject;

import org.bdinetwork.asr.backgroundtask.BackgroundTaskConfig;
import org.bdinetwork.asr.backgroundtask.BackgroundTaskFixtures;
import org.bdinetwork.asr.backgroundtask.TaskKind;
import org.bdinetwork.asr.backgroundtask.TaskOutcome;
import org.bdinetwork.asr.backgroundtask.TaskState;
import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskFailedResp;
import org.bdinetwork.asr.backgroundtask.dto.TaskOutcomeResp;
import org.bdinetwork.asr.backgroundtask.internal.persistence.BackgroundTaskRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.test.junit.QuarkusTest;

/// Tests of what happens between accepting a task and a worker beginning it, over an executor the test controls: one
/// that refuses the work, and one that holds it, as a full queue does, until the test lets it run.
@QuarkusTest
@Tag("requires-database")
class BackgroundTasksImplTest {

    @Inject
    BackgroundTaskRepository repository;

    @Inject
    BackgroundTaskConfig config;

    @Inject
    CurrentIdentityAssociation identities;

    @Inject
    ObjectMapper json;

    @Inject
    BackgroundTaskFixtures fixtures;

    @Test
    void start_executorRefusesTheWork_endsTheTaskFailedUnderTheGenericKeyUnrun() {
        var ran = new AtomicBoolean();
        var tasks = withExecutor(work -> {
            throw new RejectedExecutionException("Simulated full executor");
        });

        var id = tasks.start(TaskKind.BULK_IMPORT, "refused.xlsx", 1, UUID.randomUUID(), succeedingWork(ran));

        var stored = fixtures.stored(id);
        assertThat(stored.state()).isEqualTo(TaskState.FAILED);
        assertThat(stored.outcomeKey()).isEqualTo(BackgroundTaskFailedResp.KEY);
        assertThat(stored.finishedAt()).isNotNull();
        assertThat(ran).isFalse();
    }

    /// A task that waited half its stale limit in the queue runs, and its start is the moment its work began, so its
    /// time in the queue does not count toward reading it as lost.
    @Test
    void start_taskQueuedBriefly_runsWithItsStartMovedToWhenItsWorkBegan() {
        var ran = new AtomicBoolean();
        var held = new AtomicReference<Runnable>();
        var owner = UUID.randomUUID();
        var tasks = withExecutor(held::set);
        var id = tasks.start(TaskKind.BULK_IMPORT, "queued.xlsx", 1, owner, succeedingWork(ran));
        ageStart(id, config.staleAfter().dividedBy(2));

        var begunNoEarlierThan = Instant.now();
        CompletableFuture.runAsync(held.get()).join();

        var task = tasks.visibleTo(owner).getFirst();
        assertThat(ran).isTrue();
        assertThat(task.state()).isEqualTo(TaskState.SUCCEEDED);
        assertThat(task.startedAt()).isAfterOrEqualTo(begunNoEarlierThan);
    }

    /// A task still queued when it is about to read as lost is never begun: it ends failed rather than succeeding after
    /// a reader was already told its outcome is unknown.
    @Test
    void start_taskQueuedAlmostUntilStale_endsFailedUnderTheGenericKeyUnrun() {
        var ran = new AtomicBoolean();
        var held = new AtomicReference<Runnable>();
        var id = withExecutor(held::set).start(TaskKind.BULK_IMPORT, "stale.xlsx", 1, UUID.randomUUID(),
                succeedingWork(ran));
        ageStart(id, config.staleAfter().minus(config.staleAfter().dividedBy(20)));

        CompletableFuture.runAsync(held.get()).join();

        var stored = fixtures.stored(id);
        assertThat(ran).isFalse();
        assertThat(stored.state()).isEqualTo(TaskState.FAILED);
        assertThat(stored.outcomeKey()).isEqualTo(BackgroundTaskFailedResp.KEY);
    }

    private BackgroundTasksImpl withExecutor(Executor executor) {
        return new BackgroundTasksImpl(repository, config, identities, json, executor);
    }

    private static Supplier<TaskOutcome> succeedingWork(AtomicBoolean ran) {
        return () -> {
            ran.set(true);
            return TaskOutcome.succeeded(new Done());
        };
    }

    private record Done() implements TaskOutcomeResp {

        @Override
        public String key() {
            return "test.done";
        }
    }

    /// Moves the task's accepted start `age` into the past, as if it had waited that long for a worker.
    private void ageStart(UUID id, Duration age) {
        QuarkusTransaction.requiringNew().run(() -> repository.findById(id).startedAt = Instant.now().minus(age));
    }
}
