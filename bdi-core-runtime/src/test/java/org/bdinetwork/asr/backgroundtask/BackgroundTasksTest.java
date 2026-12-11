package org.bdinetwork.asr.backgroundtask;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskFailedResp;
import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskResp;
import org.bdinetwork.asr.backgroundtask.dto.TaskOutcomeResp;
import org.bdinetwork.asr.config.Roles;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.junit.QuarkusTest;

/// Seam tests of [BackgroundTasks]: the task row exists when `start` returns, the work's outcome is recorded, a
/// throwing work ends FAILED under the generic key with nothing of the throwable recorded, and the work runs under the
/// starting caller's identity.
///
/// @implNote No `@TestSecurity`: its identity is application-wide and visible on every thread, so a worker would see it
///           whether or not the seam restored anything. The identity is set on this test's own request context instead.
@QuarkusTest
@Tag("requires-database")
class BackgroundTasksTest {

    @Inject
    BackgroundTasks backgroundTasks;

    @Inject
    BackgroundTaskFixtures fixtures;

    @Inject
    CurrentIdentityAssociation identities;

    @Inject
    ObjectMapper json;

    @Test
    void start_recordsTheRowBeforeReturning_andTheWorksOutcomeOnceItEnds() {
        var owner = UUID.randomUUID();
        var id = backgroundTasks.start(TaskKind.BULK_IMPORT, "seam.xlsx", 3, owner,
                () -> TaskOutcome.succeeded(new CreatedOutcome(List.of("a", "b"))));

        assertThat(fixtures.stored(id)).isNotNull();
        var task = awaitFinished(owner, id);
        assertThat(task.state()).isEqualTo(TaskState.SUCCEEDED);
        assertThat(task.outcome()).isNotNull().extracting(TaskOutcomeResp::key).isEqualTo(CreatedOutcome.KEY);
        assertThat(json.convertValue(task.outcome(), CreatedOutcome.class))
                .isEqualTo(new CreatedOutcome(List.of("a", "b")));
        assertThat(task.label()).isEqualTo("seam.xlsx");
        assertThat(task.total()).isEqualTo(3);
        assertThat(task.finishedAt()).isNotNull();
    }

    @Test
    void start_workThrows_endsFailedUnderTheGenericKey_recordingNothingOfTheThrowable() {
        var owner = UUID.randomUUID();
        var id = backgroundTasks.start(TaskKind.BULK_IMPORT, "boom.xlsx", 1, owner, () -> {
            throw new IllegalStateException("leaked@secret.example at line 42");
        });

        var task = awaitFinished(owner, id);
        assertThat(task.state()).isEqualTo(TaskState.FAILED);
        assertThat(json.valueToTree(task.outcome()).toString())
                .isEqualTo("{\"key\":\"" + BackgroundTaskFailedResp.KEY + "\"}");
    }

    @Test
    void start_runsTheWorkUnderTheStartingCallersIdentity() {
        var owner = UUID.randomUUID();
        identities.setIdentity(QuarkusSecurityIdentity.builder().setPrincipal(new QuarkusPrincipal("starter"))
                .addRole(Roles.ASSOCIATION_ADMIN).build());

        var id = backgroundTasks.start(TaskKind.BULK_IMPORT, "who.xlsx", 1, owner, () -> {
            var seen = identities.getIdentity();
            var name = seen.isAnonymous() ? "" : seen.getPrincipal().getName();
            return TaskOutcome.succeeded(new SeenOutcome(name, seen.hasRole(Roles.ASSOCIATION_ADMIN)));
        });

        var task = awaitFinished(owner, id);
        assertThat(json.convertValue(task.outcome(), SeenOutcome.class)).isEqualTo(new SeenOutcome("starter", true));
    }

    /// The outcome read back is the JSON the work's own outcome record wrote, its key included.
    @Test
    void visibleTo_returnsTheOutcomeAsItsRecordWroteIt() {
        var owner = UUID.randomUUID();
        var id = backgroundTasks.start(TaskKind.BULK_IMPORT, "shape.xlsx", 1, owner,
                () -> TaskOutcome.failed(new SeenOutcome("x", false)));

        var task = awaitFinished(owner, id);
        assertThat(json.<JsonNode>valueToTree(task.outcome())).isEqualTo(json.valueToTree(new SeenOutcome("x", false)));
    }

    private record CreatedOutcome(List<String> created) implements TaskOutcomeResp {

        static final String KEY = "test.created";

        @Override
        public String key() {
            return KEY;
        }
    }

    private record SeenOutcome(String name, boolean admin) implements TaskOutcomeResp {

        @Override
        public String key() {
            return "test.seen";
        }
    }

    private BackgroundTaskResp awaitFinished(UUID owner, UUID id) {
        return await().atMost(Duration.ofSeconds(20)).until(
                () -> backgroundTasks.visibleTo(owner).stream().filter(task -> task.id().equals(id)).findFirst()
                        .filter(task -> task.state() != TaskState.RUNNING).orElse(null),
                task -> task != null);
    }
}
