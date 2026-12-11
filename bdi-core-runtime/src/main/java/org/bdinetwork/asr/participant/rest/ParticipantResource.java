package org.bdinetwork.asr.participant.rest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.attribute.EvidenceAudience;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.participant.CallerResolver;
import org.bdinetwork.asr.participant.OwnParticipantGuard;
import org.bdinetwork.asr.participant.ParticipantService;
import org.bdinetwork.asr.participant.dto.ParticipantActivityResp;
import org.bdinetwork.asr.participant.dto.ParticipantProfileResp;
import org.bdinetwork.asr.participant.dto.ParticipantSummaryResp;
import org.bdinetwork.asr.participant.dto.ReactivateParticipantReq;
import org.bdinetwork.asr.participant.dto.SuspendParticipantReq;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.ParticipantActivityAssembler;
import org.bdinetwork.asr.participant.internal.ParticipantProfileAssembler;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntity;
import org.bdinetwork.asr.participant.internal.persistence.LegalEntityRepository;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/// The read surface over participant profiles: the association back office's list of every participant, and a
/// requestor's own-organization view. The edge stays coarse (role only); row-level authorization for the by-id read is
/// [OwnParticipantGuard]'s job — keyed on the token's `organization` claim for a requestor, and lifted for an
/// association admin, whose remit is every participant (ADR-00027 Amendment 1 point 3).
@Path("/v1/participants")
@RunOnVirtualThread
@Tag(name = "Participants", description = "Participant profiles: the admin list-all and a caller's own profile.")
public class ParticipantResource {

    private static final String SUMMARY_EXAMPLE = """
            {
              "participantId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "legalName": "Acme Logistics B.V.",
              "status": "Active",
              "city": "Amsterdam",
              "countryCode": "NL",
              "createdAt": "2026-06-10T10:15:30Z"
            }""";

    private static final String PROFILE_EXAMPLE = """
            {
              "participantId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "status": "Active",
              "legalEntity": {
                "primaryLegalName": "Acme Logistics B.V.",
                "street": "Kade",
                "houseNumber": "5",
                "addition": null,
                "postalCode": "1011AB",
                "city": "Amsterdam",
                "countryCode": "NL",
                "verified": true
              },
              "identifiers": [
                {
                  "id": "b7c1f0e2-9d3a-4c6b-8e5f-1a2b3c4d5e6f",
                  "identifierUri": "urn:iso6523:0106:68750110",
                  "validationStatus": "Verified",
                  "evidence": []
                }
              ],
              "termsAndConditions": {
                "validationStatus": "Verified",
                "signedAt": "2026-06-10T10:15:30Z",
                "evidence": []
              },
              "contacts": [],
              "linkedSystems": {
                "endpoints": [],
                "m2mClients": []
              }
            }""";

    private static final String SUSPEND_EXAMPLE = """
            {
              "reason": "Repeated failures to renew the LEI registration."
            }""";

    private static final String REACTIVATE_EXAMPLE = """
            {
              "reason": "LEI registration renewed and verified.",
              "motivation": "No further compliance concerns; the participant has resolved every open issue."
            }""";

    private final CallerResolver callerResolver;
    private final OwnParticipantGuard guard;
    private final ParticipantProfileAssembler assembler;
    private final ParticipantActivityAssembler activityAssembler;
    private final ParticipantRepository participants;
    private final LegalEntityRepository legalEntities;
    private final ParticipantService participantService;
    private final SecurityIdentity identity;

    public ParticipantResource(
            CallerResolver callerResolver,
            OwnParticipantGuard guard,
            ParticipantProfileAssembler assembler,
            ParticipantActivityAssembler activityAssembler,
            ParticipantRepository participants,
            LegalEntityRepository legalEntities,
            ParticipantService participantService,
            SecurityIdentity identity) {
        this.callerResolver = callerResolver;
        this.guard = guard;
        this.assembler = assembler;
        this.activityAssembler = activityAssembler;
        this.participants = participants;
        this.legalEntities = legalEntities;
        this.participantService = participantService;
        this.identity = identity;
    }

    /// Returns one row per live participant in the association, independent of the caller's Keycloak organization
    /// membership — restricted to `ASSOCIATION_ADMIN`, since it exposes every organization's participants rather than
    /// only the caller's own.
    ///
    /// @return every non-deleted participant, `[]` when none
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "List every participant (association back office)", description = """
            Returns a summary of every non-deleted participant across every Keycloak
            organization, oldest `createdAt` first, as a JSON array. Unbounded: this
            endpoint takes no query parameters, so the entire set is returned with no
            limit.""")
    @APIResponse(responseCode = "200", description = "Every participant, oldest first; `[]` when none.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = ParticipantSummaryResp.class), examples = @ExampleObject(value = "["
            + SUMMARY_EXAMPLE + "]")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    public List<ParticipantSummaryResp> list() {
        return toSummaries(participants.listLive());
    }

    /// Returns the calling requestor's own participants, scoped by the token's `organization` claim.
    ///
    /// @implNote The literal `mine` sub-path resolves ahead of the `{participantId}` template.
    /// @return the caller's own participants, `[]` when none
    @GET
    @Path("/mine")
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "List the caller's own participants", description = """
            Returns a summary of every participant associated with the caller's organization(s),
            as a JSON array. Derived from the organization claims in the caller's token.""")
    @APIResponse(responseCode = "200", description = "The list of participants; `[]` when none.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = ParticipantSummaryResp.class), examples = @ExampleObject(value = "["
            + SUMMARY_EXAMPLE + "]")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor or association-admin role.")
    public List<ParticipantSummaryResp> mine() {
        var caller = callerResolver.resolve();
        var own = caller.organizationIds().stream().map(participants::findByKeycloakOrganizationId)
                .flatMap(Optional::stream).toList();
        return toSummaries(own);
    }

    @GET
    @Path("/{participantId}")
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @Operation(summary = "Read a participant's own-organization profile", description = """
            Returns the full read-only profile view of a participant. Includes the legal entity
            details, identifiers, Terms and Conditions signature, contacts, and linked systems.
            Restricted to the participant's owner or an association administrator.""")
    @APIResponse(responseCode = "200", description = "The participant profile.", content = @Content(schema = @Schema(implementation = ParticipantProfileResp.class), examples = @ExampleObject(value = PROFILE_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller is not authorized to read this participant's profile.")
    @APIResponse(responseCode = "404", description = "Participant not found.")
    public ParticipantProfileResp byId(@PathParam("participantId") UUID participantId) {
        // An association admin reads any participant, matching the list-all this profile is reached from; a requestor
        // reads only what their own organization claim covers. Role first, since the admin path must not depend on an
        // organization claim the back office has no reason to carry.
        if (identity.hasRole(Roles.ASSOCIATION_ADMIN)) {
            return assembler.assemble(guard.resolveAsAssociationAdmin(participantId), EvidenceAudience.Admin);
        }
        var caller = callerResolver.resolve();
        var participant = guard.resolve(caller, participantId);
        return assembler.assemble(participant, EvidenceAudience.ProfileReader);
    }

    /// Returns a participant's activity feed for the admin portal's Activities tab (COMP-977): every suspend/reactivate
    /// of the participant itself, folded with every suspend/unsuspend of its connected systems, newest first. Read side
    /// only — restricted to `ASSOCIATION_ADMIN`, the audience of the tab this serves.
    ///
    /// @return the participant's activity feed, `[]` when it has none
    @GET
    @Path("/{participantId}/activities")
    @Produces(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "Read a participant's activity feed", description = """
            Returns every recorded suspend/reactivate of the participant itself, folded with every
            suspend/unsuspend of its connected systems, newest first. Restricted to an association
            administrator.""")
    @APIResponse(responseCode = "200", description = "The participant's activity feed; `[]` when it has none.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = ParticipantActivityResp.class)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "Participant not found.")
    public List<ParticipantActivityResp> activities(@PathParam("participantId") UUID participantId) {
        return activityAssembler.listActivity(participantId);
    }

    @POST
    @Path("/{participantId}/suspend")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "Suspend a participant", description = "Suspends the participant, cascading to its connected systems. Legal only from Active. The reason is required and is written to the audit record.")
    @APIResponse(responseCode = "204", description = "Participant suspended successfully.")
    @APIResponse(responseCode = "400", description = "The reason is missing or blank.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "Participant not found.")
    @APIResponse(responseCode = "409", description = "Participant is not Active. Also when another change to the participant or its systems holds its lock past the configured wait (title \"Participant busy\"); retry.")
    public Response suspend(
            @PathParam("participantId") UUID participantId,
            @RequestBody(description = "The required suspend reason.", content = @Content(schema = @Schema(implementation = SuspendParticipantReq.class), examples = @ExampleObject(value = SUSPEND_EXAMPLE))) @Valid SuspendParticipantReq body) {
        Actor actor = RequestorActor.of(identity);
        participantService.suspend(participantId, actor, body.reason());
        return Response.noContent().build();
    }

    @POST
    @Path("/{participantId}/reactivate")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @Operation(summary = "Reactivate a suspended participant", description = "Restores a Suspended participant to Active. Legal only from Suspended; does not reactivate connected systems. Both the reason and motivation are required and are written to the audit record.")
    @APIResponse(responseCode = "204", description = "Participant reactivated successfully.")
    @APIResponse(responseCode = "400", description = "The reason or motivation is missing or blank.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "Participant not found.")
    @APIResponse(responseCode = "409", description = "Participant is not Suspended. Also when another change to the participant or its systems holds its lock past the configured wait (title \"Participant busy\"); retry.")
    public Response reactivate(
            @PathParam("participantId") UUID participantId,
            @RequestBody(description = "The required reactivate reason and motivation.", content = @Content(schema = @Schema(implementation = ReactivateParticipantReq.class), examples = @ExampleObject(value = REACTIVATE_EXAMPLE))) @Valid ReactivateParticipantReq body) {
        Actor actor = RequestorActor.of(identity);
        participantService.reactivate(participantId, actor, body.reason(), body.motivation());
        return Response.noContent().build();
    }

    /// Maps every participant to its summary in one batched legal-entity lookup, instead of one query per row.
    ///
    /// Uses a null-safe accumulator rather than [Collectors#toMap] because `primaryLegalName` is nullable and `toMap`'s
    /// default accumulator rejects null values via `Objects.requireNonNull`.
    private List<ParticipantSummaryResp> toSummaries(List<Participant> rows) {
        var legalEntitiesByParticipant = legalEntities.findByParticipants(rows.stream().map(p -> p.id).toList())
                .stream()
                .collect(HashMap<UUID, LegalEntity>::new, (map, le) -> map.put(le.participant.id, le),
                        HashMap::putAll);
        return rows.stream().map(participant -> toSummary(participant, legalEntitiesByParticipant)).toList();
    }

    private ParticipantSummaryResp toSummary(
            Participant participant,
            Map<UUID, LegalEntity> legalEntitiesByParticipant) {
        var legalEntity = legalEntitiesByParticipant.get(participant.id);
        return new ParticipantSummaryResp(participant.id, legalEntity == null ? null : legalEntity.primaryLegalName,
                participant.status, legalEntity == null ? null : legalEntity.city,
                legalEntity == null ? null : legalEntity.countryCode, participant.createdAt);
    }
}
