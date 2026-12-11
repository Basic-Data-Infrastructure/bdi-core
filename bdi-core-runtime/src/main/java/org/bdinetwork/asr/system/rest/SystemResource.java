package org.bdinetwork.asr.system.rest;

import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.audit.AuditRecordQuery;
import org.bdinetwork.asr.audit.dto.AuditRecordResp;
import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.common.ResolvedName;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.participant.CallerResolver;
import org.bdinetwork.asr.participant.OwnParticipantGuard;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.system.System;
import org.bdinetwork.asr.system.SystemClientId;
import org.bdinetwork.asr.system.SystemService;
import org.bdinetwork.asr.system.SystemState;
import org.bdinetwork.asr.system.dto.SystemArchiveReq;
import org.bdinetwork.asr.system.dto.SystemAuditEntryResp;
import org.bdinetwork.asr.system.dto.SystemCreateReq;
import org.bdinetwork.asr.system.dto.SystemDetailsResp;
import org.bdinetwork.asr.system.dto.SystemResp;
import org.bdinetwork.asr.system.dto.SystemSuspendReq;
import org.bdinetwork.asr.system.dto.SystemUnsuspendReq;
import org.bdinetwork.asr.system.dto.SystemUpdateReq;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/// REST surface for managing software systems operated by participants.
@Path("/v1/systems")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RunOnVirtualThread
@Tag(name = "Systems", description = "Management of software systems operated by participants.")
public class SystemResource {

    private static final String SYSTEM_EXAMPLE = """
            {
              "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "participantId": "b7c1f0e2-9d3a-4c6b-8e5f-1a2b3c4d5e6f",
              "participantName": "Acme Logistics B.V.",
              "name": "Logiflow ERP",
              "clientId": "system-3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "keycloakClientId": "d1e2f3a4-5b6c-7d8e-9f0a-1b2c3d4e5f60",
              "archived": false,
              "suspended": false,
              "suspendedByAssociation": false,
              "status": "ACTIVE",
              "relationshipType": "OWN",
              "validFrom": "2026-08-17T15:38:00Z",
              "validUntil": null
            }""";

    private static final String SYSTEM_DETAILS_EXAMPLE = """
            {
              "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "participantId": "b7c1f0e2-9d3a-4c6b-8e5f-1a2b3c4d5e6f",
              "name": "Logiflow ERP",
              "clientId": "system-3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "clientSecret": "fake-secret-3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "keycloakClientId": "d1e2f3a4-5b6c-7d8e-9f0a-1b2c3d4e5f60",
              "archived": false,
              "suspended": false,
              "suspendedByAssociation": false,
              "createdAt": "2026-08-17T15:38:00Z"
            }""";

    private static final String AUDIT_RECORD_EXAMPLE = """
            {
              "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "createdAt": "2026-06-14T10:15:30Z",
              "entityType": "System",
              "entityKey": "b7c1f0e2-9d3a-4c6b-8e5f-1a2b3c4d5e6f",
              "action": "Modified",
              "performedBy": "d1e2f3a4-5b6c-7d8e-9f0a-1b2c3d4e5f60",
              "performedByName": "Jane Admin",
              "performedByResolution": "Known",
              "performedByAdmin": true,
              "payload": { "note": { "from": null, "to": "PO-1001" } }
            }""";

    private static final String SUSPEND_EXAMPLE = """
            {
              "reason": "Client secret may have leaked; suspending until it is rotated."
            }""";

    private static final String ARCHIVE_EXAMPLE = """
            {
              "reason": "The integration this system served has been decommissioned."
            }""";

    private static final String UNSUSPEND_EXAMPLE = """
            {
              "reason": "Client secret rotated."
            }""";

    private final SystemService systemService;
    private final SecurityIdentity identity;
    private final CallerResolver callerResolver;
    private final OwnParticipantGuard guard;
    private final AuditRecordQuery auditQuery;
    private final IdentityResolver identities;

    @Inject
    public SystemResource(
            SystemService systemService,
            SecurityIdentity identity,
            CallerResolver callerResolver,
            OwnParticipantGuard guard,
            AuditRecordQuery auditQuery,
            IdentityResolver identities) {
        this.systemService = systemService;
        this.identity = identity;
        this.callerResolver = callerResolver;
        this.guard = guard;
        this.auditQuery = auditQuery;
        this.identities = identities;
    }

    @POST
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Create a new System and its Keycloak client", description = """
            Registers a new software system for a participant. This provisions a corresponding
            client in Keycloak and returns the system record (without secret). A suspended
            participant is refused, also for an association admin: register its systems
            after it is reactivated.""")
    @APIResponse(responseCode = "201", description = "The system was successfully created.", content = @Content(schema = @Schema(implementation = SystemResp.class), examples = @ExampleObject(value = SYSTEM_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role, or the caller is a member of the participant and it is suspended.")
    @APIResponse(responseCode = "404", description = "The participant ID in the request was not found, or the caller is not permitted to create systems for it.")
    @APIResponse(responseCode = "409", description = "The caller is an association admin and the participant is suspended; no system can be registered for it until it is reactivated. Also when another change to the participant or its systems holds its lock past the configured wait (title \"Participant busy\"); retry.")
    public Response create(@Valid SystemCreateReq req) {
        checkWriteOwnership(req.participantId());
        System system = systemService.create(req.participantId(), req.name(), req.note(), caller());
        return Response.status(Response.Status.CREATED).entity(toResp(system)).build();
    }

    @GET
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "List Systems and the participants they act for", description = """
            Returns every system operated by the given participant, without credentials.
            Available to the participant that owns them or an association administrator.
            An association administrator may omit participantId to list every system of
            every participant. Each system is an own system (relationshipType OWN), valid
            from its creation until its archive; suspension does not end that validity.""")
    @APIResponse(responseCode = "200", description = "The matching systems.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = SystemResp.class), examples = @ExampleObject(value = "["
            + SYSTEM_EXAMPLE + "]")))
    @APIResponse(responseCode = "400", description = "Missing participantId query parameter, for a caller that is not an association administrator.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role.")
    @APIResponse(responseCode = "404", description = "The participant ID was not found, or the caller is not permitted to list its systems.")
    public List<SystemResp> list(@QueryParam("participantId") @Nullable UUID participantId) {
        return toResps(participantId == null ? listAllForAdmin() : listForParticipant(participantId));
    }

    private List<System> listAllForAdmin() {
        if (!identity.hasRole(Roles.ASSOCIATION_ADMIN)) {
            throw new BadRequestException("Missing participantId query parameter");
        }
        return systemService.findAllLive();
    }

    private List<System> listForParticipant(UUID participantId) {
        checkReadOwnership(participantId);
        return systemService.findByParticipant(participantId);
    }

    @GET
    @Path("/{id}")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Get a System by ID, including credentials", description = """
            Returns the full details of a system, including its Keycloak client secret.
            This is only available to the participant who owns the system or an
            association administrator. While the owning participant is suspended the
            secret is withheld from its members: `clientSecret` is null for them, and
            every other field stays readable. An association administrator always
            gets the secret.""")
    @APIResponse(responseCode = "200", description = "The system details.", content = @Content(schema = @Schema(implementation = SystemDetailsResp.class), examples = @ExampleObject(value = SYSTEM_DETAILS_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role.")
    @APIResponse(responseCode = "404", description = "System not found, or caller lacks ownership.")
    public SystemDetailsResp get(@PathParam("id") UUID id) {
        System system = systemService.findById(id);
        Optional<Participant> ownParticipant = checkReadOwnership(system);
        boolean secretReadable = ownParticipant.map(SystemResource::secretReadableByMembers).orElse(true);
        var state = Objects.requireNonNull(systemService.states(List.of(system)).get(id));
        return toDetailsResp(system, secretReadable ? systemService.getClientSecret(id) : null, state);
    }

    @PUT
    @Path("/{id}")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Update a System's name and note", description = "Updates the display name and the note/reference of an existing system. Only the name and the note can be modified; a null note clears it.")
    @APIResponse(responseCode = "200", description = "The updated system record.", content = @Content(schema = @Schema(implementation = SystemResp.class), examples = @ExampleObject(value = SYSTEM_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role, or the participant is suspended.")
    @APIResponse(responseCode = "404", description = "System not found, or caller lacks ownership.")
    @APIResponse(responseCode = "409", description = "The system is archived; archive is terminal, so it cannot be changed. Also when another change to the participant or its systems holds its lock past the configured wait (title \"Participant busy\"); retry.")
    public SystemResp update(@PathParam("id") UUID id, @Valid SystemUpdateReq req) {
        System system = systemService.findById(id);
        checkWriteOwnership(system);
        system = systemService.update(id, req.name(), req.note(), caller());
        return toResp(system);
    }

    @DELETE
    @Path("/{id}")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Archive a System (hard-delete Keycloak client)", description = """
            Archives a system by deleting its associated Keycloak client. The system
            record remains in ASR but is marked as archived. The required reason is
            trimmed and written onto the Deleted audit record; that record's createdAt
            is the effective date.""")
    @APIResponse(responseCode = "204", description = """
            System archived successfully. This includes a system already listed as ARCHIVED only because its \
            Keycloak client is gone without an archive record: archiving it records the archive it lacked.""")
    @APIResponse(responseCode = "400", description = "The archive reason is missing or blank.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role, or the participant is suspended.")
    @APIResponse(responseCode = "404", description = "System not found, or caller lacks ownership.")
    @APIResponse(responseCode = "409", description = """
            Either of two refusals, told apart by the problem type. The system already has its archive \
            record (type `urn:asr:problem:system-archived`, title "System archived"): archive is terminal, \
            so this is final and must not be retried; the archive asked for is already in place. Or another \
            change to the system's participant or its systems held the participant's lock past the \
            configured wait (type `urn:asr:problem:participant-busy`, title "Participant busy"): only \
            this one is worth retrying.""")
    public Response archive(
            @PathParam("id") UUID id,
            @RequestBody(description = "The required archive reason.", content = @Content(schema = @Schema(implementation = SystemArchiveReq.class), examples = @ExampleObject(name = "archiveSystem", value = ARCHIVE_EXAMPLE))) @NotNull @Valid SystemArchiveReq req) {
        System system = systemService.findById(id);
        checkWriteOwnership(system);
        systemService.archive(id, caller(), req.reason());
        return Response.noContent().build();
    }

    @POST
    @Path("/{id}/suspend")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Suspend a System (disable Keycloak client)", description = """
            Temporarily disables the system's Keycloak client, preventing it from obtaining
            tokens. The required reason is trimmed and written onto the Suspended audit
            record; that record's createdAt is the effective date. An archived system is
            refused: archive is terminal.""")
    @APIResponse(responseCode = "204", description = "System suspended successfully.")
    @APIResponse(responseCode = "400", description = "The suspend reason is missing or blank.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role, or the participant is suspended.")
    @APIResponse(responseCode = "404", description = "System not found, or caller lacks ownership.")
    @APIResponse(responseCode = "409", description = "The system is archived; archive is terminal, so it cannot be changed. Also when another change to the participant or its systems holds its lock past the configured wait (title \"Participant busy\"); retry.")
    public Response suspend(
            @PathParam("id") UUID id,
            @RequestBody(description = "The required suspend reason.", content = @Content(schema = @Schema(implementation = SystemSuspendReq.class), examples = @ExampleObject(name = "suspendSystem", value = SUSPEND_EXAMPLE))) @NotNull @Valid SystemSuspendReq req) {
        System system = systemService.findById(id);
        checkWriteOwnership(system);
        systemService.suspend(id, caller(), req.reason());
        return Response.noContent().build();
    }

    @POST
    @Path("/{id}/unsuspend")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Unsuspend a System (enable Keycloak client)", description = """
            Re-enables a previously suspended Keycloak client. The required reason is
            trimmed and written onto the Unsuspended audit record; that record's
            createdAt is the effective date. An archived system is refused: archive is
            terminal. A suspension an association admin imposed on the system directly
            can only be lifted by an association admin. While the participant is
            suspended, every caller is refused, an association admin included: reactivate
            the participant first.""")
    @APIResponse(responseCode = "204", description = "System unsuspended successfully.")
    @APIResponse(responseCode = "400", description = "The request body is malformed, or the reason is missing or blank.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role, the caller is a member of the participant and it is suspended, or the system's suspension was imposed directly by the association and the caller is not an association admin.")
    @APIResponse(responseCode = "404", description = "System not found, or caller lacks ownership.")
    @APIResponse(responseCode = "409", description = "The system is archived (archive is terminal, so it cannot be changed), or the caller is an association admin and the system's participant is suspended (no one can unsuspend it until the participant is reactivated). Also when another change to the participant or its systems holds its lock past the configured wait (title \"Participant busy\"); retry.")
    public Response unsuspend(
            @PathParam("id") UUID id,
            @RequestBody(description = "The required unsuspend reason.", content = @Content(schema = @Schema(implementation = SystemUnsuspendReq.class), examples = @ExampleObject(name = "unsuspendSystem", value = UNSUSPEND_EXAMPLE))) @NotNull @Valid SystemUnsuspendReq req) {
        System system = systemService.findById(id);
        checkWriteOwnership(system);
        systemService.unsuspend(id, caller(), req.reason());
        return Response.noContent().build();
    }

    @GET
    @Path("/{id}/audit-trail")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Get the audit trail for a System", description = """
            Returns every audit record of this system, newest first. Who acted is named to an
            association admin only: performedByName is resolved from the acting Keycloak sub in
            performedBy, null unless performedByResolution is Known (otherwise FormerUser or Unavailable). For any other caller all three are null on every entry, and performedByAdmin
            tells whether an association admin acted.""")
    @APIResponse(responseCode = "200", description = "The audit trail for the system.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = SystemAuditEntryResp.class), examples = @ExampleObject(value = "["
            + AUDIT_RECORD_EXAMPLE + "]")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role.")
    @APIResponse(responseCode = "404", description = "System not found, or caller lacks ownership.")
    public List<SystemAuditEntryResp> getAuditTrail(@PathParam("id") UUID id) {
        System system = systemService.findById(id);
        checkReadOwnership(system);
        List<AuditRecordResp> trail = auditQuery.listForEntity("System", id.toString());
        if (!identity.hasRole(Roles.ASSOCIATION_ADMIN)) {
            return trail.stream().map(SystemAuditEntryResp::withoutActor).toList();
        }
        var names = new HashMap<String, ResolvedName>();
        return trail.stream().map(record -> {
            String actor = record.performedBy();
            return SystemAuditEntryResp.naming(record,
                    actor == null ? null : names.computeIfAbsent(actor, this::actorName));
        }).toList();
    }

    /// Resolves an actor to its display name; an actor that is not a Keycloak `sub`, such as a job, is named
    /// as recorded.
    private ResolvedName actorName(String actor) {
        try {
            return identities.resolve(UUID.fromString(actor));
        } catch (IllegalArgumentException notASub) {
            return ResolvedName.known(actor);
        }
    }

    /// Whether the members of `participant` may read its systems' client secrets: not while it is suspended
    /// (TDR-CORE-0063). An association admin is no member and always may.
    private static boolean secretReadableByMembers(Participant participant) {
        return participant.status != Participant.Status.Suspended;
    }

    private Optional<Participant> checkReadOwnership(System system) {
        return checkReadOwnership(system.participant.id);
    }

    /// @return the caller's own participant, or empty for an association admin, who reads every participant
    private Optional<Participant> checkReadOwnership(UUID participantId) {
        if (identity.hasRole(Roles.ASSOCIATION_ADMIN)) {
            return Optional.empty();
        }
        var caller = callerResolver.resolve();
        return Optional.of(guard.resolveRead(caller, participantId));
    }

    private void checkWriteOwnership(System system) {
        checkWriteOwnership(system.participant.id);
    }

    private void checkWriteOwnership(UUID participantId) {
        if (identity.hasRole(Roles.ASSOCIATION_ADMIN)) {
            return;
        }
        var caller = callerResolver.resolve();
        guard.resolveWrite(caller, participantId);
    }

    /// Who is calling, as the service needs it to re-check the member rule under the participant's lock.
    private SystemService.Caller caller() {
        return new SystemService.Caller(RequestorActor.of(identity), identity.hasRole(Roles.ASSOCIATION_ADMIN));
    }

    private SystemResp toResp(System system) {
        return toResps(List.of(system)).getFirst();
    }

    private List<SystemResp> toResps(List<System> systems) {
        return SystemResp.ofAll(systems, systemService.states(systems));
    }

    private SystemDetailsResp toDetailsResp(
            System system,
            @Nullable String clientSecret,
            SystemState state) {
        return new SystemDetailsResp(system.id, system.participant.id, system.name,
                SystemClientId.of(system.id).toString(), clientSecret, system.keycloakClientId, state.archived(),
                state.suspended(), state.suspendedByAssociation(), system.createdAt, system.note);
    }
}
