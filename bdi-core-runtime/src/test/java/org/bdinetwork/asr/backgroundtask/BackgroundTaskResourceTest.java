package org.bdinetwork.asr.backgroundtask;

import java.time.Duration;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskOutcomeUnknownResp;
import org.bdinetwork.asr.config.Roles;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

/// HTTP-seam tests of `GET /v1/background-tasks` over rows staged directly: the caller sees only their own tasks, only
/// within `visible-for`, newest first, and an old unfinished task reads as lost without that reading being written. Each
/// test acts as an admin of its own, so rows staged by one test never reach another's list.
@QuarkusTest
@Tag("requires-database")
class BackgroundTaskResourceTest {

    private static final String PATH = "/v1/background-tasks";

    private static final String OWN_ADMIN = "6a0e4c1d-2b3f-4a5e-8c7d-9e0f1a2b3c01";
    private static final String WINDOW_ADMIN = "6a0e4c1d-2b3f-4a5e-8c7d-9e0f1a2b3c02";
    private static final String STALE_ADMIN = "6a0e4c1d-2b3f-4a5e-8c7d-9e0f1a2b3c03";

    @Inject
    BackgroundTaskFixtures fixtures;

    @Test
    @TestSecurity(user = OWN_ADMIN, roles = Roles.ASSOCIATION_ADMIN)
    void list_returns200WithOnlyTheCallersTasks_newestFirst() {
        var owner = UUID.fromString(OWN_ADMIN);
        var older = fixtures.insert(owner, Duration.ofMinutes(5), TaskState.SUCCEEDED, "bulkImport.succeeded");
        var newer = fixtures.insert(owner, Duration.ofMinutes(1), TaskState.RUNNING, null);
        var someoneElses = fixtures.insert(UUID.randomUUID(), Duration.ofMinutes(2), TaskState.SUCCEEDED,
                "bulkImport.succeeded");

        given().when().get(PATH).then().statusCode(200)
                .body("id", contains(newer.toString(), older.toString()))
                .body("id", not(hasItem(someoneElses.toString())))
                .body("[0].state", is("RUNNING"))
                .body("[1].state", is("SUCCEEDED"))
                .body("[0].outcome", nullValue())
                .body("[1].outcome.key", is("bulkImport.succeeded"))
                .body("[1].kind", is("BULK_IMPORT"));
    }

    @Test
    @TestSecurity(user = WINDOW_ADMIN, roles = Roles.ASSOCIATION_ADMIN)
    void list_leavesOutATaskStartedBeforeTheVisibilityWindow() {
        var owner = UUID.fromString(WINDOW_ADMIN);
        var recent = fixtures.insert(owner, Duration.ofHours(23), TaskState.FAILED, "bulkImport.rowsRejected");
        var expired = fixtures.insert(owner, Duration.ofHours(25), TaskState.FAILED, "bulkImport.rowsRejected");

        given().when().get(PATH).then().statusCode(200)
                .body("id", hasItem(recent.toString()))
                .body("id", not(hasItem(expired.toString())));
    }

    @Test
    @TestSecurity(user = STALE_ADMIN, roles = Roles.ASSOCIATION_ADMIN)
    void list_readsAnUnfinishedTaskPastStaleAfterAsFailedUnknown_withoutWritingIt() {
        var owner = UUID.fromString(STALE_ADMIN);
        var lost = fixtures.insert(owner, Duration.ofMinutes(21), TaskState.RUNNING, null);
        var live = fixtures.insert(owner, Duration.ofMinutes(19), TaskState.RUNNING, null);

        given().when().get(PATH).then().statusCode(200)
                .body("find { it.id == '" + lost + "' }.state", is("FAILED_UNKNOWN"))
                .body("find { it.id == '" + lost + "' }.outcome.key", is(BackgroundTaskOutcomeUnknownResp.KEY))
                .body("find { it.id == '" + live + "' }.state", is("RUNNING"));

        var stored = fixtures.stored(lost);
        assertThat(stored.state()).isEqualTo(TaskState.RUNNING);
        assertThat(stored.finishedAt()).isNull();
        assertThat(stored.outcomeKey()).isNull();
    }

    @Test
    @TestSecurity(user = "requestor", roles = Roles.REQUESTOR)
    void list_asRequestor_returns403() {
        given().when().get(PATH).then().statusCode(403);
    }

    @Test
    void list_withoutToken_returns401() {
        given().when().get(PATH).then().statusCode(401);
    }
}
