package org.bdinetwork.asr.backgroundtask.rest;

import java.util.List;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.bdinetwork.asr.backgroundtask.BackgroundTasks;
import org.bdinetwork.asr.backgroundtask.dto.BackgroundTaskResp;
import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.Roles;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/// A REST resource that lists the caller's own Background Tasks (TDR-CORE-0085) to an association admin. Each admin
/// reads only the tasks they started, as one list.
@Path("/v1/background-tasks")
@Produces(MediaType.APPLICATION_JSON)
@RunOnVirtualThread
@Tag(name = "Background Tasks", description = "Work the caller started that runs after the request returned.")
public class BackgroundTaskResource {

    private static final String TASKS_EXAMPLE = """
            [
              {
                "id": "6f1c2d3e-4b5a-4c7d-8e9f-0a1b2c3d4e5f",
                "kind": "BULK_IMPORT",
                "label": "november-intake.xlsx",
                "total": 2,
                "startedAt": "2026-10-26T09:14:03Z",
                "finishedAt": "2026-10-26T09:14:41Z",
                "state": "SUCCEEDED",
                "outcome": {
                  "key": "bulkImport.succeeded",
                  "created": ["3fa85f64-5717-4562-b3fc-2c963f66afa6", "7c9e6679-7425-40de-944b-e07fc1f90ae7"],
                  "warnings": [
                    {
                      "row": 3,
                      "key": "onboarding.request.duplicateInProgress",
                      "column": "KVK",
                      "params": { "identifier": "12345678" }
                    }
                  ]
                }
              }
            ]""";

    private final BackgroundTasks backgroundTasks;
    private final SecurityIdentity identity;

    BackgroundTaskResource(BackgroundTasks backgroundTasks, SecurityIdentity identity) {
        this.backgroundTasks = backgroundTasks;
        this.identity = identity;
    }

    /// Lists the tasks the caller started within the visibility window, newest first.
    ///
    /// @return 200 with the caller's tasks, each in its derived state
    @GET
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "List the caller's Background Tasks (admin)", description = """
            Returns the Background Tasks the caller started within the configured visibility window
            (asr.background-task.visible-for), newest first. A task unfinished for longer than
            asr.background-task.stale-after is reported as FAILED_UNKNOWN with the outcome
            backgroundTask.outcomeUnknown. A finished task's outcome.key selects the translated message
            and picks the outcome's variant, whose other properties fill the message with data only.""")
    @APIResponse(responseCode = "200", description = "The caller's tasks, newest first.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = BackgroundTaskResp.class), examples = @ExampleObject(value = TASKS_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    public List<BackgroundTaskResp> list() {
        return backgroundTasks.visibleTo(RequestorActor.of(identity).sub());
    }
}
