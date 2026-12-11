package org.bdinetwork.asr.onboarding.rest;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.attribute.EvidenceAudience;
import org.bdinetwork.asr.attribute.EvidenceLifecycleAction;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.dto.EvidenceResp;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.ContentDispositions;
import org.bdinetwork.asr.common.RequestorActor;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.onboarding.AttributeTransitions;
import org.bdinetwork.asr.onboarding.OnboardingActivity;
import org.bdinetwork.asr.onboarding.OnboardingEnrichment;
import org.bdinetwork.asr.onboarding.OnboardingJudgements;
import org.bdinetwork.asr.onboarding.OnboardingNotes;
import org.bdinetwork.asr.onboarding.OnboardingReads;
import org.bdinetwork.asr.onboarding.OnboardingReminderType;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.OutcomeChange;
import org.bdinetwork.asr.onboarding.dto.AddOnboardingNoteReq;
import org.bdinetwork.asr.onboarding.dto.AdminOnboardingReqResp;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingResp;
import org.bdinetwork.asr.onboarding.dto.DecisionAnswerReq;
import org.bdinetwork.asr.onboarding.dto.EnrichmentRunResp;
import org.bdinetwork.asr.onboarding.dto.EvaluationResp;
import org.bdinetwork.asr.onboarding.dto.FlagOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.JudgementResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingActivityResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingNoteResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingReqResp;
import org.bdinetwork.asr.onboarding.dto.RecentActivityResp;
import org.bdinetwork.asr.onboarding.dto.RecordJudgementReq;
import org.bdinetwork.asr.onboarding.dto.RejectOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.SendBackReq;
import org.bdinetwork.asr.onboarding.exceptions.ReasonRequiredException;
import org.bdinetwork.asr.participant.OrganizationAliasSchemes;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.ExampleObject;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.common.annotation.RunOnVirtualThread;

/// The REST surface over onboarding requests: the association back office's reads and review verbs, plus the owning
/// requestor's own reads, submit and resubmit. Each method carries a coarse role check; ownership and lifecycle guards
/// live behind [OnboardingTransitions].
///
/// @apiNote Intake belongs to the country providers, each taking POSTs at its association's own
///          `/v1/onboarding/<association>-{country}`. The association application documents the review workflow
///          this serves.
@Path("/v1/onboarding-requests")
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Onboarding Requests", description = "Association back-office reads of onboarding requests.")
public class OnboardingRequestResource {

    private static final String JUDGEMENT_EXAMPLE = """
            {
              "checkId": "register.manual-judgement",
              "evidenceId": "9c1f0e7a-2b3d-4c5e-8f60-1a2b3c4d5e6f",
              "verdict": "Approved",
              "rationale": "Confirmed the register extract by phone with the chamber.",
              "judgedBy": "8f1a0b2c-3d4e-5f60-8712-93a4b5c6d7e8",
              "judgedAt": "2026-06-10T10:15:30Z",
              "examinedEvidenceId": "5d4c3b2a-1f0e-4a9b-8c7d-6e5f4a3b2c1d"
            }""";

    private static final String RECORD_JUDGEMENT_EXAMPLE = """
            {
              "verdict": "Approved",
              "rationale": "Confirmed the register extract by phone with the chamber.",
              "examinedEvidenceId": "5d4c3b2a-1f0e-4a9b-8c7d-6e5f4a3b2c1d"
            }""";

    private static final String REQUEST_EXAMPLE = """
            {
              "requestId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
              "status": "NeedsReview",
              "submittedAt": "2026-06-10T10:15:30Z",
              "legalName": "Acme Logistics B.V.",
              "identifierUri": { "scheme": { "value": "urn:iso6523:0106" }, "value": "12345678" },
              "identifierLabel": "KvK 12345678",
              "applicantName": "Alice Applicant",
              "applicantEmail": "alice@acme.example",
              "street": "Kade",
              "houseNumber": "5",
              "addition": null,
              "postalCode": "1011AB",
              "city": "Amsterdam",
              "countryCode": "NL",
              "intakeCountry": "NL",
              "participantId": null,
              "applicantUserId": null
            }""";

    /// A live evaluation of a request whose country has no evaluator of its own: the two identifier checks are good and
    /// `register.manual-judgement` awaits the admin, so the rollup is ATTENTION. The Default-Evaluator floor groups its
    /// evidence under one decision, which the reviewing admin has already verified — the answer is the decision
    /// attribute's own status and is independent of the backend's `suggestedRollup`. The shape mirrors [EvaluationResp].
    private static final String EVALUATION_EXAMPLE = """
            {
              "rollup": "ATTENTION",
              "checks": [
                {
                  "checkId": "identifier.present",
                  "outcome": "SATISFIED",
                  "submitObs": "BLOCKS",
                  "acceptObs": "BLOCKS_TECHNICAL",
                  "messageKey": "onboarding.evaluation.identifier.present",
                  "defaultMessage": "The onboarding request must carry a business register identifier."
                },
                {
                  "checkId": "identifier.available",
                  "outcome": "SATISFIED",
                  "submitObs": "ADVISORY",
                  "acceptObs": "BLOCKS_TECHNICAL",
                  "messageKey": "onboarding.evaluation.identifier.available",
                  "defaultMessage": "The identifier must not already be held by a participant."
                },
                {
                  "checkId": "register.manual-judgement",
                  "outcome": "AWAITING_JUDGEMENT",
                  "submitObs": "ADVISORY",
                  "acceptObs": "BLOCKS",
                  "overridableAtApproval": true,
                  "messageKey": "onboarding.evaluation.register.manual-judgement",
                  "defaultMessage": "Register-specific requirements await an administrator's judgement."
                }
              ],
              "attributeRequirements": [
                {
                  "id": "registration-confirmed",
                  "labelKey": "onboarding.evaluation.decision.registration-confirmed",
                  "defaultLabel": "Registration confirmed",
                  "suggestedRollup": "ATTENTION",
                  "checks": [
                    {
                      "checkId": "register.manual-judgement",
                      "outcome": "AWAITING_JUDGEMENT",
                      "submitObs": "ADVISORY",
                      "acceptObs": "BLOCKS",
                      "overridableAtApproval": true,
                      "messageKey": "onboarding.evaluation.register.manual-judgement",
                      "defaultMessage": "Register-specific requirements await an administrator's judgement."
                    }
                  ],
                  "validationStatus": "Verified"
                }
              ]
            }""";

    /// The approve body description. The worked example carries a decision reason plus one override clearing the
    /// overridable `register.manual-judgement` check. The shape mirrors [ApproveOnboardingReq].
    private static final String APPROVE_BODY_DESCRIPTION = """
            The optional approve decision: an overall reason and per-check overrides. \
            Each override clears a check whose acceptObs the resolved country's override \
            ceiling admits (ADR-00024) — BLOCKS_TECHNICAL is never overridable regardless \
            of that ceiling. A clean approve may omit the body entirely.""";

    private static final String ASSESSMENT_BODY_DESCRIPTION = """
            The admin's reason for the assessment. Mandatory: a call without a body, without \
            a reason or with a blank reason is refused with 400 and changes nothing. The reason \
            is recorded on the assessment's audit record and shown on its Activity event.""";

    private static final String ASSESSMENT_EXAMPLE = """
            {
              "reason": "Signing authority confirmed against the deed of incorporation."
            }""";

    private static final String APPROVE_EXAMPLE = """
            {
              "reason": "Register checked manually against the KvK extract; applicant is bona fide.",
              "overrides": [
                {
                  "checkId": "register.manual-judgement",
                  "reason": "Verified the registration by phone with the chamber of commerce."
                }
              ]
            }""";

    /// A worked admission summary: the applicant became a participant holding one KvK identifier, and one rival open
    /// request naming the same identifier lost. The shape mirrors [ApproveOnboardingResp].
    private static final String APPROVE_SUMMARY_EXAMPLE = """
            {
              "participantId": "3f1b2c0a-9d44-4a1e-9c1e-8b7a6d5e4c3b",
              "identifiers": ["urn:iso6523:0106:68750110"],
              "superseded": [
                {
                  "requestId": "b2d4e6f8-1a3c-4e5f-8a9b-0c1d2e3f4a5b",
                  "legalName": "Rival Logistics B.V.",
                  "identifiers": ["urn:iso6523:0106:68750110"]
                }
              ]
            }""";

    /// A worked "Enrich now" response, as the bare JSON array the endpoint returns: the EUID run moved
    /// `identifier.euid.verified` from NOT_APPLICABLE (no EUID yet) to PENDING (EUID minted, awaiting verification). A
    /// run that changed nothing returns `[]`. The shape mirrors [OutcomeChange].
    private static final String ENRICH_DELTA_EXAMPLE = """
            [
              {
                "checkId": "identifier.euid.verified",
                "before": "NOT_APPLICABLE",
                "after": "PENDING"
              }
            ]""";

    private final OnboardingReads reads;
    private final OnboardingEnrichment enrichment;
    private final AttributeTransitions attributes;
    private final OnboardingTransitions transitions;
    private final EvidenceService evidenceService;
    private final OnboardingNotes notes;
    private final OnboardingJudgements judgements;
    private final OnboardingActivity activity;
    private final SecurityIdentity identity;
    private final OrganizationAliasSchemes schemes;

    OnboardingRequestResource(
            OnboardingReads reads,
            OnboardingEnrichment enrichment,
            AttributeTransitions attributes,
            OnboardingTransitions transitions,
            EvidenceService evidenceService,
            OnboardingNotes notes,
            OnboardingJudgements judgements,
            OnboardingActivity activity,
            SecurityIdentity identity,
            OrganizationAliasSchemes schemes) {
        this.reads = reads;
        this.enrichment = enrichment;
        this.attributes = attributes;
        this.transitions = transitions;
        this.evidenceService = evidenceService;
        this.notes = notes;
        this.judgements = judgements;
        this.activity = activity;
        this.identity = identity;
        this.schemes = schemes;
    }

    /// Returns every non-deleted request across all statuses for the association back office, oldest submission first,
    /// as a bare JSON array. The response carries the whole queue: this endpoint takes no query parameters and applies
    /// no limit.
    ///
    /// @return the onboarding queue in FIFO triage order, `[]` when empty
    @GET
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "List onboarding requests (association back office)", description = """
            Returns every non-deleted onboarding request across all statuses,
            oldest submission first, as a JSON array. Unbounded: this endpoint takes no
            query parameters, so the entire queue is returned with no limit.""")
    @APIResponse(responseCode = "200", description = "The onboarding queue, oldest first; `[]` when empty.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = AdminOnboardingReqResp.class), examples = @ExampleObject(value = "["
            + REQUEST_EXAMPLE + "]")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    public List<AdminOnboardingReqResp> list() {
        return reads.list();
    }

    /// Returns the calling requestor's own non-deleted requests across all statuses, as a bare JSON array. Open
    /// requests (Created, InProgress, SentBack, NeedsReview) come first, then the terminal ones, newest submission first
    /// within each group. Also the sole promotion seam for the applicant's first authenticated read: any of the caller's
    /// own still-Created requests are promoted to InProgress here (COMP-410), idempotently.
    ///
    /// @implNote Scoped by the caller's Keycloak `sub` from [#actor]. The literal `mine` sub-path resolves ahead of the
    ///           `{requestId}` template.
    /// @return the caller's own onboarding requests, `[]` when none
    @GET
    @Path("mine")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "List my onboarding requests (requestor)", description = """
            Returns every non-deleted onboarding request owned by the calling requestor,
            across all statuses, as a JSON array. Ordered open-first (Created, InProgress,
            SentBack, NeedsReview) then terminal (Approved, Declined), newest
            submission first within each group. Owner-scoped to the caller's identity, so a
            requestor never sees another requestor's request; an empty result is `[]`. This
            read also promotes any of the caller's own Created requests to InProgress,
            idempotently — the applicant's first authenticated read is the only trigger that
            promotes past Created.""")
    @APIResponse(responseCode = "200", description = "The caller's own requests, open-first then newest; `[]` when none.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = OnboardingReqResp.class), examples = @ExampleObject(value = "["
            + REQUEST_EXAMPLE + "]")))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the requestor role.")
    public List<OnboardingReqResp> mine() {
        return reads.listOwnedBy(actor().sub());
    }

    /// Returns the newest recorded events across every onboarding request (COMP-431: the admin dashboard's recent
    /// activity panel) — the same recorded-event vocabulary as {@link #listActivity}, never values derived from a
    /// request's current status.
    ///
    /// @implNote The literal `activity` sub-path resolves ahead of the `{requestId}` template, the same as `mine`.
    /// @return the cross-request activity feed, newest first, bounded by `limit`; `[]` when the register is empty
    @GET
    @Path("activity")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "List recent activity across onboarding requests (admin)", description = """
            Returns the newest recorded events across every onboarding request, newest
            first, bounded by `limit` — status transitions, flag/unflag, a reminder sent,
            and notes added, never values derived from a request's current status.""")
    @APIResponse(responseCode = "200", description = "The cross-request activity feed, newest first; `[]` when empty.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = RecentActivityResp.class)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    public List<RecentActivityResp> listRecentActivity(
            @Parameter(description = "The maximum number of events to return.") @QueryParam("limit") @DefaultValue("20") int limit) {
        return activity.listRecentActivity(limit);
    }

    /// Returns one onboarding request's full view. An association administrator may read any request and gets
    /// [AdminOnboardingReqResp]; a requestor may read the one they own and gets [OnboardingReqResp] — the applicant edit
    /// page's data source. This is the one read serving both audiences, so it is the one that picks the response type
    /// from [OnboardingReads.Reader#admin] rather than each reader-specific endpoint carrying it unconditionally the way
    /// [#list] and [#mine] do.
    ///
    /// @apiNote Onboarding requests carry personal data. The admin-reads-any versus owner-only decision lives behind
    ///          [OnboardingReads#findReadable].
    /// @return the onboarding request view, 404 when unknown
    @GET
    @Path("{requestId}")
    @RolesAllowed({ Roles.ASSOCIATION_ADMIN, Roles.REQUESTOR })
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Read an onboarding request by id (admin, or the owning requestor)", description = """
            Returns the full onboarding request view. An association administrator may read any
            request; a requestor may read only their own (ownership enforced in the shell), so the
            applicant edit page can load the request. Onboarding requests carry personal data.""")
    @APIResponse(responseCode = "200", description = "The onboarding request view: the admin shape for an association administrator, the applicant shape for the owning requestor.", content = @Content(schema = @Schema(oneOf = {
            OnboardingReqResp.class,
            AdminOnboardingReqResp.class }), examples = @ExampleObject(value = REQUEST_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller is neither an admin nor the request's owner.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id (RFC 9457 problem detail).")
    public Response byId(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId) {
        var reader = reader();
        var request = reads.findReadable(requestId, reader);
        var audience = audienceOf(reader);
        var evidenceDetails = evidenceService.evidenceDetailsFor(request.legalEntityIdentifiersViaJoin(), audience);
        Function<Evidence, EvidenceResp> toResp = evidence -> evidenceService.toEvidenceResp(evidence, audience);
        Object view = reader.admin()
                ? AdminOnboardingReqResp.forById(request, evidenceDetails, toResp, schemes)
                : OnboardingReqResp.forById(request, evidenceDetails, toResp, schemes);
        return Response.ok(view).build();
    }

    /// Returns the request's live [org.bdinetwork.asr.onboarding.Evaluation]: the full check checklist plus the
    /// server-derived [org.bdinetwork.asr.common.Rollup]. Authorization mirrors [#byId], serving the admin approve
    /// screen and the owning requestor's applicant checklist. As in [#byId], the same reader decides *how much* comes
    /// back: the admin's per-decision answer is their working judgement about the applicant and is not a communicated
    /// decision, so an owning requestor reading their own evaluation gets every `validationStatus` as null.
    ///
    /// @implNote The Evaluation is resolved by Intake Country and recomputed inside this transaction on every call, so
    ///           the checklist reflects the request's current data.
    /// @return the derived Evaluation view, 404 when the request is unknown or soft-deleted
    @GET
    @Path("{requestId}/evaluation")
    @RolesAllowed({ Roles.ASSOCIATION_ADMIN, Roles.REQUESTOR })
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Read an onboarding request's live evaluation (admin, or the owning requestor)", description = """
            Returns the full evaluation checklist for the request — every check with its
            outcome, country-assigned severity and human message — plus a single server-derived
            rollup stoplight. The evaluation is recomputed on demand from the request's resolved
            per-country evaluator (the Default floor when the intake country has no evaluator of its own) and is
            never persisted. An association administrator may read any request; a requestor may
            read only their own, and reads every acceptance decision's `validationStatus` as
            null — the reviewing admin's answers are their working judgement, not a decision
            communicated to the applicant. The same holds for each check's `awaitingStep`: an admin
            reads the enrichment step a PENDING or MISSING check waits for, or `not-configured`
            when no step composed for the request's country produces what it reads.""")
    @APIResponse(responseCode = "200", description = "The request's live evaluation.", content = @Content(schema = @Schema(implementation = EvaluationResp.class), examples = @ExampleObject(value = EVALUATION_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller is neither an admin nor the request's owner.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id (RFC 9457 problem detail).")
    public EvaluationResp evaluation(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId) {
        var reader = reader();
        var request = reads.findReadable(requestId, reader);
        var ceiling = enrichment.approvalOverrideCeiling(request);
        return reader.admin()
                ? EvaluationResp.forAdmin(enrichment.evaluateForReview(request), attributes.decisionAnswers(requestId),
                        ceiling)
                : EvaluationResp.forApplicant(enrichment.evaluate(request), ceiling);
    }

    /// Approves a request under admin review: NeedsReview -> Approved. The from-state, override validation and the
    /// override-aware approval gate are enforced behind [OnboardingTransitions].
    ///
    /// @param body the approve decision, a reason plus per-check overrides; null or empty for a clean approve
    /// @return 200 with the admission summary: the created participant, the identifiers it now holds, and the rival
    ///         requests the admission superseded
    @POST
    @Path("{requestId}/approve")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Approve an onboarding request under review (admin)", description = """
            Approves a request that is UnderReview. The optional JSON body carries a decision
            reason and per-check overrides; each override clears a check whose acceptObs the
            resolved country's override ceiling admits (ADR-00024) — a check at
            BLOCKS_TECHNICAL is never overridable, regardless of that ceiling. The reason
            and every applied override are written to the decision's audit record; no override
            state is persisted. A clean approve may send an empty body. Approval admits the applicant: it
            creates an Active participant holding the request's business register identifiers and
            rejects every other open request naming one of them.""")
    @APIResponse(responseCode = "200", description = "Request approved; the body is the admission summary.", content = @Content(schema = @Schema(implementation = ApproveOnboardingResp.class), examples = @ExampleObject(value = APPROVE_SUMMARY_EXAMPLE)))
    @APIResponse(responseCode = "400", description = "An override does not name a currently-overridable check, or an unanswered acceptance decision the approve fills goes against its advice and the approve carries no reason.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not NeedsReview, still blocked after overrides, or holds an attribute the promotion policy refuses; a blocked approve names each remaining check or refused attribute in `errors[]`.")
    public ApproveOnboardingResp approve(
            @PathParam("requestId") UUID requestId,
            @RequestBody(description = APPROVE_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = ApproveOnboardingReq.class), examples = @ExampleObject(value = APPROVE_EXAMPLE))) @Valid @Nullable ApproveOnboardingReq body) {
        return transitions.approve(requestId, actor(), body);
    }

    /// Rejects a request under admin review: NeedsReview -> Declined. The note is recorded as the request's latest
    /// decision note.
    ///
    /// @param body the decision note, required and non-blank
    /// @return 204 No Content on success
    @POST
    @Path("{requestId}/reject")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Reject an onboarding request under review (admin)")
    @APIResponse(responseCode = "204", description = "Request rejected.")
    @APIResponse(responseCode = "400", description = "Missing or blank note.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not NeedsReview (illegal transition).")
    public Response reject(@PathParam("requestId") UUID requestId, @Valid RejectOnboardingReq body) {
        transitions.reject(requestId, actor(), body.note());
        return Response.noContent().build();
    }

    /// Hands a request under admin review back to the requestor: NeedsReview -> SentBack. The optional note becomes the
    /// requestor's current ask.
    ///
    /// @param body the optional decision note
    /// @return 204 No Content on success
    @POST
    @Path("{requestId}/send-back")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Send an onboarding request back to the requestor (admin)")
    @APIResponse(responseCode = "204", description = "Request sent back; now SentBack.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = """
            Request is not NeedsReview (illegal transition), or one of its identifiers is rejected
            and so cannot be fixed by the applicant (send-back-blocked).""")
    public Response sendBack(
            @PathParam("requestId") UUID requestId,
            @RequestBody(required = false, content = @Content(schema = @Schema(implementation = SendBackReq.class))) @Nullable SendBackReq body) {
        transitions.sendBack(requestId, actor(), body == null ? null : body.note());
        return Response.noContent().build();
    }

    /// Runs every trigger family's enrichers against the request on admin demand and returns the onboarding checks
    /// whose outcome the run moved. Runs synchronously, for a non-deleted request in any status.
    ///
    /// @apiNote The Review enrichment `submit` fires runs asynchronously instead; here the admin waits for the delta.
    ///          `EnrichmentRun.runManual` carries the sizing this rests on.
    /// @return the run's outcome changes as a bare JSON array of `{checkId, before, after}`, `[]` when nothing moved
    @POST
    @Path("{requestId}/enrich")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Enrich an onboarding request now (admin)", description = """
            Runs a full Enrichment Run across both trigger families (Submission + Review) against the request on demand and
            returns the onboarding checks whose outcome the run moved, as a JSON array. Runs
            synchronously — the admin waits for the result. No status guard: it runs for a request in
            any status.""")
    @APIResponse(responseCode = "200", description = "The Enrichment Run's outcome changes as a JSON array; `[]` when nothing changed.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = OutcomeChange.class), examples = @ExampleObject(value = ENRICH_DELTA_EXAMPLE)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id (RFC 9457 problem detail).")
    public List<OutcomeChange> enrichNow(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId) {
        return enrichment.enrichManually(requestId).changes();
    }

    /// Returns the latest Enrichment Run report for a request: whether the run succeeded or failed with its reason, and
    /// every identifier write the verified-identifier write-guard blocked. Answers 404 while the request was never
    /// enriched, so the review screen tells that apart from an empty report.
    ///
    /// @return the latest run report
    @GET
    @Path("{requestId}/enrichment-run")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Latest Enrichment Run report (admin)", description = """
            The most recent Enrichment Run for the request: trigger, SUCCEEDED/FAILED/CONFLICT with the
            failure reason, and the identifier writes the verified-identifier write-guard blocked (each a
            discrepancy surfaced for the admin's decision). 404 while no run has happened yet.""")
    @APIResponse(responseCode = "200", description = "The latest run report.", content = @Content(schema = @Schema(implementation = EnrichmentRunResp.class)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "Unknown request, or the request was never enriched.")
    public EnrichmentRunResp latestEnrichmentRun(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId) {
        return enrichment.latestEnrichmentRun(requestId).orElseThrow(
                () -> new NotFoundException("Onboarding request " + requestId + " has no Enrichment Run yet"));
    }

    /// Submits the requestor's own completed request into the review queue: Created | InProgress -> NeedsReview. This
    /// is also the former admin `start-review` act (COMP-410): submit lands the request directly in the single review
    /// state, with no separate admin claim step. The ownership and state guards live behind [OnboardingTransitions].
    @POST
    @Path("{requestId}/submit")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "Submit an onboarding request for review (requestor)", description = """
            Moves the caller's own request into the review queue: Created | InProgress ->
            NeedsReview. Stamps the submission time, dispatches the Review Enrichment Run
            asynchronously after commit, and sends the confirmation mail. Refused when the
            request is neither Created nor InProgress (409), when the caller does not own it
            (403), or when a submit-blocking admission requirement is still unmet (409).""")
    @APIResponse(responseCode = "204", description = "Request submitted; now NeedsReview.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller lacks the requestor role, or does not own the request.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is neither Created nor InProgress (illegal transition), or a submit-blocking requirement is unmet.")
    public Response submit(@PathParam("requestId") UUID requestId) {
        transitions.submit(requestId, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/resubmit")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "Resubmit an onboarding request for review (requestor)")
    @APIResponse(responseCode = "204", description = "Request resubmitted; now NeedsReview.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller lacks the requestor role, or does not own the request.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not SentBack (illegal transition).")
    public Response resubmit(@PathParam("requestId") UUID requestId) {
        transitions.resubmit(requestId, actor());
        return Response.noContent().build();
    }

    /// Withdraws the caller's own request: Created | InProgress | SentBack | NeedsReview -> Cancelled. Deliberately
    /// `@RolesAllowed(Roles.REQUESTOR)` only — no admin route reaches Cancelled.
    @POST
    @Path("{requestId}/cancel")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "Cancel an onboarding request (requestor)", description = """
            Withdraws the caller's own request: Created | InProgress | SentBack |
            NeedsReview -> Cancelled. Cancelled is terminal; a fresh application for the
            same identifier succeeds afterwards.""")
    @APIResponse(responseCode = "204", description = "Request cancelled; now Cancelled.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller lacks the requestor role, or does not own the request.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is already Approved, Declined or Cancelled (illegal transition).")
    public Response cancel(@PathParam("requestId") UUID requestId) {
        transitions.cancel(requestId, actor());
        return Response.noContent().build();
    }

    /// Accepts a request filed against the caller's own claimed account: Created, awaiting holder confirmation
    /// -> InProgress.
    @POST
    @Path("{requestId}/confirm-holder")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "Confirm an application filed against the caller's email (requestor)", description = """
            Accepts a request that was filed against the caller's own, already-claimed account
            and is awaiting their confirmation: Created -> InProgress, and the request
            continues like any other.""")
    @APIResponse(responseCode = "204", description = "Request confirmed; now InProgress.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller lacks the requestor role, or does not own the request.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not awaiting holder confirmation.")
    public Response confirmHolder(@PathParam("requestId") UUID requestId) {
        transitions.confirmHolder(requestId, actor());
        return Response.noContent().build();
    }

    /// Refuses a request filed against the caller's own claimed account: Created, awaiting holder confirmation ->
    /// Cancelled, as a holder decline rather than an applicant withdrawal.
    @POST
    @Path("{requestId}/decline-holder")
    @RolesAllowed(Roles.REQUESTOR)
    @RunOnVirtualThread
    @Operation(summary = "Decline an application filed against the caller's email (requestor)", description = """
            Refuses a request that was filed against the caller's own, already-claimed account
            and is awaiting their confirmation: Created -> Cancelled, recorded as declined by
            the account holder. The request stays in the caller's list as Cancelled.""")
    @APIResponse(responseCode = "204", description = "Request declined; now Cancelled.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller lacks the requestor role, or does not own the request.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not awaiting holder confirmation.")
    public Response declineHolder(@PathParam("requestId") UUID requestId) {
        transitions.declineHolder(requestId, actor());
        return Response.noContent().build();
    }

    /// Soft-rejects an open request: any open state -> Archived. The counterpart of the hard reject, and an end-state —
    /// there is no unarchive endpoint (COMP-572, broadened from `NeedsReview` alone per COMP-684).
    @POST
    @Path("{requestId}/archive")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Soft-reject an open onboarding request (admin)", description = """
            Moves an open request to Archived: this applicant will not onboard now, but may
            re-apply later. The soft counterpart of reject, which says the applicant is not
            acceptable at all. Archived is an end-state, so there is no way back out of it.
            Refused on a request that is not open.""")
    @APIResponse(responseCode = "204", description = "Request archived.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not open.")
    public Response archive(@PathParam("requestId") UUID requestId) {
        transitions.archive(requestId, actor());
        return Response.noContent().build();
    }

    /// Flags a request for admin attention: sets `flaggedAt`, `flaggedBy` and `flaggedReason`, leaving `status`
    /// untouched. Legal on any status, and reversible through [#unflag].
    ///
    /// @param body the mandatory reason, required and non-blank
    @POST
    @Path("{requestId}/flag")
    @Consumes(MediaType.APPLICATION_JSON)
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Flag an onboarding request for admin attention (admin)", description = """
            Sets a flagged marker with the mandatory reason, the acting admin and the current time,
            leaving status untouched. Visible to every admin, alongside the Overdue marker. Refused
            when the request is already flagged.""")
    @APIResponse(responseCode = "204", description = "Request flagged.")
    @APIResponse(responseCode = "400", description = "Missing or blank reason.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is already flagged.")
    public Response flag(@PathParam("requestId") UUID requestId, @Valid FlagOnboardingReq body) {
        transitions.flag(requestId, actor(), body.reason());
        return Response.noContent().build();
    }

    /// Unflags a request: clears `flaggedAt`, `flaggedBy` and `flaggedReason`. `status` is untouched.
    @POST
    @Path("{requestId}/unflag")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Unflag an onboarding request (admin)", description = """
            Clears the flagged marker, leaving status untouched. Refused when the request is not
            currently flagged.""")
    @APIResponse(responseCode = "204", description = "Request unflagged.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not currently flagged.")
    public Response unflag(@PathParam("requestId") UUID requestId) {
        transitions.unflag(requestId, actor());
        return Response.noContent().build();
    }

    /// Sends the applicant a reminder about this stalled request: stamps `lastReminderAt` and `lastReminderBy`, leaving
    /// `status` untouched. Refused once the request is no longer live, meaning its status is closed.
    @POST
    @Path("{requestId}/remind")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Send the applicant a reminder about a stalled onboarding request (admin)", description = """
            Mails the applicant a reminder and stamps lastReminderAt/lastReminderBy, leaving status
            untouched. Refused once the request is no longer live, meaning its status is closed.""")
    @APIResponse(responseCode = "204", description = "Reminder sent.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request is not live (its status is closed).")
    public Response sendReminder(@PathParam("requestId") UUID requestId) {
        // COMP-649: today only the "activate your account" reminder is supported (admin manual trigger).
        transitions.sendReminder(requestId, actor(), OnboardingReminderType.ACTIVATE_ACCOUNT);
        return Response.noContent().build();
    }

    /// Permanently deletes an archived request. Irreversible, and refused on anything but a request whose status is
    /// `Archived`, so a delete is always the second of two separately confirmed admin actions.
    @DELETE
    @Path("{requestId}")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Permanently delete an archived onboarding request (admin)", description = """
            Irreversibly deletes the request, excluding it from every read from then on. Refused
            on anything but a request whose status is Archived, so this is always the second of two
            separately confirmed admin actions.""")
    @APIResponse(responseCode = "204", description = "Request deleted.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "Request status is not Archived.")
    public Response delete(@PathParam("requestId") UUID requestId) {
        transitions.delete(requestId, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/identifiers/{identifierId}/verify")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Verify a legal entity identifier (admin)")
    @APIResponse(responseCode = "204", description = "Identifier verified.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    public Response verifyIdentifier(
            @PathParam("requestId") UUID requestId,
            @PathParam("identifierId") UUID identifierId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Verifying an identifier");
        attributes.transitionIdentifier(requestId, identifierId, AttributeLifecycleAction.verify, reason, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/identifiers/{identifierId}/reject")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Reject a legal entity identifier (admin)")
    @APIResponse(responseCode = "204", description = "Identifier rejected.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    public Response rejectIdentifier(
            @PathParam("requestId") UUID requestId,
            @PathParam("identifierId") UUID identifierId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Rejecting an identifier");
        attributes.transitionIdentifier(requestId, identifierId, AttributeLifecycleAction.reject, reason, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/decisions/{decisionId}/verify")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Verify one acceptance decision (admin)", description = """
            Answers one of the request's declared acceptance decisions — e.g.
            `terms-and-conditions-accepted`, the row the applicant's Terms and Conditions signature
            is recorded on — by setting its attribute's validation status to Verified. Revisable: answering again
            overwrites the answer standing, and re-affirming it changes nothing. Every answer needs a reason. It is refused
            when a not-good backing check is not overridableAtApproval under the country's override
            ceiling; BLOCKS_TECHNICAL is never overridable.""")
    @APIResponse(responseCode = "204", description = "Decision verified.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id, or it declares no such acceptance decision.")
    @APIResponse(responseCode = "409", description = "The request is no longer open, or a not-good backing check is above the country's override ceiling; a refused override names each such check in `errors[]`.")
    public Response verifyDecision(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId,
            @Parameter(description = "The acceptance decision's stable id, e.g. `terms-and-conditions-accepted`.") @PathParam("decisionId") String decisionId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Verifying a decision");
        attributes.transitionDecision(requestId, decisionId, AttributeLifecycleAction.verify, reason, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/decisions/{decisionId}/reject")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Reject one acceptance decision (admin)", description = """
            Answers one of the request's declared acceptance decisions by setting its attribute's
            validation status to Rejected. Revisable: answering again overwrites the answer
            standing, and re-affirming it changes nothing. Every answer needs a reason.""")
    @APIResponse(responseCode = "204", description = "Decision rejected.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id, or it declares no such acceptance decision.")
    @APIResponse(responseCode = "409", description = "The request is no longer open.")
    public Response rejectDecision(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId,
            @Parameter(description = "The acceptance decision's stable id, e.g. `terms-and-conditions-accepted`.") @PathParam("decisionId") String decisionId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Rejecting a decision");
        attributes.transitionDecision(requestId, decisionId, AttributeLifecycleAction.reject, reason, actor());
        return Response.noContent().build();
    }

    /// Records an admin's judgement on one named check — the mechanism `register.manual-judgement` reads, and any other
    /// judgement-backed check may read the same way. A rationale is mandatory in both directions; at most one live
    /// judgement exists per check per request, so a second attempt without first expiring the standing one is refused
    /// with `409`.
    @POST
    @Path("{requestId}/checks/{checkId}/judgement")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Record an admin judgement on a named check (admin)", description = """
            Records the admin's approved/rejected verdict on a named check, with a mandatory
            rationale and an optional reference to the evidence examined to reach it. Refuses
            with 409 while a live judgement already stands for that check on this request.""")
    @APIResponse(responseCode = "200", description = "The persisted judgement.", content = @Content(schema = @Schema(implementation = JudgementResp.class), examples = @ExampleObject(name = "judgement", value = JUDGEMENT_EXAMPLE)))
    @APIResponse(responseCode = "400", description = "Missing verdict or blank rationale, or an examinedEvidenceId naming evidence outside this request.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    @APIResponse(responseCode = "409", description = "A live judgement already exists for that check on this request.")
    public JudgementResp recordJudgement(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId,
            @Parameter(description = "The judged check's stable id, e.g. `register.manual-judgement`.") @PathParam("checkId") String checkId,
            @RequestBody(content = @Content(schema = @Schema(implementation = RecordJudgementReq.class), examples = @ExampleObject(name = "recordJudgement", value = RECORD_JUDGEMENT_EXAMPLE))) @Valid RecordJudgementReq body) {
        return judgements.recordJudgement(requestId, checkId, actor(), body);
    }

    /// Expires the live judgement standing against a named check, freeing the slot for a new one — its own verb rather
    /// than the generic `/evidence/{evidenceId}/expire`, because that one only accepts an
    /// [org.bdinetwork.asr.attribute.entity.Evidence.Status#Approved] evidence and a judgement is rejected just as often
    /// as it is approved.
    @POST
    @Path("{requestId}/checks/{checkId}/judgement/expire")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Expire the standing admin judgement on a named check (admin)")
    @APIResponse(responseCode = "204", description = "The standing judgement was expired.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id, or it holds no live judgement for that check.")
    public Response expireJudgement(
            @Parameter(description = "The onboarding request's UUID, as returned at intake.") @PathParam("requestId") UUID requestId,
            @Parameter(description = "The judged check's stable id, e.g. `register.manual-judgement`.") @PathParam("checkId") String checkId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Expiring a judgement");
        judgements.expireJudgement(requestId, checkId, reason, actor());
        return Response.noContent().build();
    }

    @GET
    @Path("{requestId}/identifiers/{identifierId}/evidence")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "List evidence for a legal entity identifier (requestor or admin)")
    @APIResponse(responseCode = "200", description = "The list of evidence.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller is not authorized to see this evidence.")
    @APIResponse(responseCode = "404", description = "No onboarding request or identifier with that id.")
    public List<EvidenceResp> listEvidence(
            @PathParam("requestId") UUID requestId,
            @PathParam("identifierId") UUID identifierId) {
        // Ownership resolution stays here in onboarding; the evidence seam takes the already-resolved identifier. One
        // transaction around findReadable and the seam keeps the lazy evidence collection loadable.
        var reader = reader();
        var request = reads.findReadable(requestId, reader);
        var identifier = request.legalEntityIdentifiersViaJoin().stream().filter(i -> i.id.equals(identifierId))
                .findFirst().orElseThrow(
                        () -> new NotFoundException(
                                "Identifier " + identifierId + " not found in request " + request.id));
        return evidenceService.listEvidence(identifier, audienceOf(reader));
    }

    @GET
    @Path("{requestId}/compliance/evidence")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "List evidence for terms and conditions compliance (requestor or admin)")
    @APIResponse(responseCode = "200", description = "The list of evidence.")
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Caller is not authorized to see this evidence.")
    @APIResponse(responseCode = "404", description = "No onboarding request or compliance attribute with that id.")
    public List<EvidenceResp> listComplianceEvidence(@PathParam("requestId") UUID requestId) {
        var reader = reader();
        var request = reads.findReadable(requestId, reader);
        var signed = request.termsAndConditionsSigned();
        if (signed == null) {
            throw new NotFoundException("No T&C signed attribute found in request " + requestId);
        }
        return evidenceService.listEvidence(signed, audienceOf(reader));
    }

    @GET
    @Path("{requestId}/compliance/evidence/{evidenceId}/document")
    @RolesAllowed({ Roles.REQUESTOR, Roles.ASSOCIATION_ADMIN })
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Download evidence document for terms and conditions compliance (requestor or admin)")
    @APIResponse(responseCode = "200", description = "The document bytes.", content = @Content(schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "404", description = "No such request, or no such compliance evidence document in it.")
    public Response downloadComplianceEvidenceDocument(
            @PathParam("requestId") UUID requestId,
            @PathParam("evidenceId") UUID evidenceId) {
        // The read guard: an admin reads any request, anyone else only their own — and either way an unknown
        // requestId is a 404 before any document is served.
        var request = reads.findReadable(requestId, reader());
        // Scoped to the request's own T&C attribute: any other evidence is the same 404 as an unknown one.
        var signed = request.termsAndConditionsSigned();
        if (signed == null) {
            throw new NotFoundException("No T&C signed attribute found in request " + requestId);
        }

        var retrieved = evidenceService.downloadDocument(signed, evidenceId,
                new CallerContext(actor().sub(), identity.getRoles()));

        return Response.ok(retrieved.content()).type(retrieved.document().contentType())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDispositions.attachment(retrieved.document().fileName()))
                .build();
    }

    @POST
    @Path("{requestId}/evidence/{evidenceId}/approve")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Approve evidence (admin)")
    @APIResponse(responseCode = "204", description = "Evidence approved.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    @APIResponse(responseCode = "409", description = "The request is closed (Approved, Declined, Cancelled or Archived), or the evidence status does not allow this verdict (problem type `urn:asr:problem:not-editable` for a closed request).")
    public Response approveEvidence(
            @PathParam("requestId") UUID requestId,
            @PathParam("evidenceId") UUID evidenceId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Approving evidence");
        var request = reads.findWritableForUpdate(requestId);
        evidenceService.transition(request.attributesUnderEvidenceVerdicts(), evidenceId,
                EvidenceLifecycleAction.approve, reason, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/evidence/{evidenceId}/reject")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Reject evidence (admin)")
    @APIResponse(responseCode = "204", description = "Evidence rejected.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    @APIResponse(responseCode = "409", description = "The request is closed (Approved, Declined, Cancelled or Archived), or the evidence status does not allow this verdict (problem type `urn:asr:problem:not-editable` for a closed request).")
    public Response rejectEvidence(
            @PathParam("requestId") UUID requestId,
            @PathParam("evidenceId") UUID evidenceId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Rejecting evidence");
        var request = reads.findWritableForUpdate(requestId);
        evidenceService.transition(request.attributesUnderEvidenceVerdicts(), evidenceId,
                EvidenceLifecycleAction.reject, reason, actor());
        return Response.noContent().build();
    }

    @POST
    @Path("{requestId}/evidence/{evidenceId}/expire")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Expire evidence (admin)")
    @APIResponse(responseCode = "204", description = "Evidence expired.")
    @APIResponse(responseCode = "400", description = "The body carries no non-blank reason (problem type `urn:asr:problem:reason-required`).")
    @APIResponse(responseCode = "409", description = "The request is closed (Approved, Declined, Cancelled or Archived), or the evidence status does not allow this verdict (problem type `urn:asr:problem:not-editable` for a closed request).")
    public Response expireEvidence(
            @PathParam("requestId") UUID requestId,
            @PathParam("evidenceId") UUID evidenceId,
            @RequestBody(required = true, description = ASSESSMENT_BODY_DESCRIPTION, content = @Content(schema = @Schema(implementation = DecisionAnswerReq.class), examples = @ExampleObject(value = ASSESSMENT_EXAMPLE))) @Nullable DecisionAnswerReq body) {
        var reason = ReasonRequiredException.require(body, "Expiring evidence");
        var request = reads.findWritableForUpdate(requestId);
        evidenceService.transition(request.attributesUnderEvidenceVerdicts(), evidenceId,
                EvidenceLifecycleAction.expire, reason, actor());
        return Response.noContent().build();
    }

    @DELETE
    @Path("{requestId}/evidence/{evidenceId}/attestations/{attestationId}")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Transactional
    @Operation(summary = "Remove one attestation of an evidence (admin)", description = """
            Deletes one attestation, the link from the evidence to one attribute under one type.
            The evidence, its status and its other attestations stay, and the removal is audited.""")
    @APIResponse(responseCode = "204", description = "Attestation removed.")
    @APIResponse(responseCode = "404", description = "No such attestation of that evidence on this request.")
    @APIResponse(responseCode = "409", description = "The request is closed (Approved, Declined, Cancelled or Archived) (problem type `urn:asr:problem:not-editable`).")
    public Response removeAttestation(
            @PathParam("requestId") UUID requestId,
            @PathParam("evidenceId") UUID evidenceId,
            @PathParam("attestationId") UUID attestationId) {
        var request = reads.findWritableForUpdate(requestId);
        evidenceService.removeAttestation(request.attributesUnderEvidenceVerdicts(), evidenceId, attestationId,
                actor());
        return Response.noContent().build();
    }

    /// Lists a request's free-text admin notes, newest first (COMP-423) — a concept distinct from
    /// [org.bdinetwork.asr.onboarding.dto.OnboardingReqResp#lastDecisionNote], and visible to every admin, not only
    /// its author.
    @GET
    @Path("{requestId}/notes")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "List a request's admin notes (admin)", description = """
            Returns the request's free-text admin notes, newest first. Distinct from
            lastDecisionNote, and visible to every admin, not only its author.""")
    @APIResponse(responseCode = "200", description = "The request's notes, newest first; `[]` when none.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = OnboardingNoteResp.class)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    public List<OnboardingNoteResp> listNotes(@PathParam("requestId") UUID requestId) {
        return notes.listNotes(requestId);
    }

    /// Records a new free-text admin note on the request (COMP-423). Never touches `status` or `lastDecisionNote`.
    @POST
    @Path("{requestId}/notes")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Add an admin note to a request (admin)", description = """
            Records a new free-text admin note, attributed to the acting admin. Leaves status
            and lastDecisionNote untouched; visible to every admin, not only its author.""")
    @APIResponse(responseCode = "200", description = "The persisted note.", content = @Content(schema = @Schema(implementation = OnboardingNoteResp.class)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    public OnboardingNoteResp addNote(@PathParam("requestId") UUID requestId, @Valid AddOnboardingNoteReq body) {
        return notes.addNote(requestId, actor(), body.text());
    }

    /// Returns the request's activity feed, newest first (COMP-424): every recorded event — status transitions,
    /// flag/unflag, a reminder sent, and notes added — read from the audit trail and the notes table, not derived from
    /// the request's current status.
    @GET
    @Path("{requestId}/activity")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    @RunOnVirtualThread
    @Operation(summary = "Get a request's activity feed (admin)", description = """
            Returns every recorded event for the request — status transitions, flag/unflag,
            a reminder sent, and notes added — newest first, read from the audit trail and
            the notes table rather than derived from the request's current status.""")
    @APIResponse(responseCode = "200", description = "The request's activity feed, newest first; `[]` when only the intake record exists.", content = @Content(schema = @Schema(type = SchemaType.ARRAY, implementation = OnboardingActivityResp.class)))
    @APIResponse(responseCode = "401", description = "No (or invalid) bearer token.")
    @APIResponse(responseCode = "403", description = "Authenticated caller lacks the association-admin role.")
    @APIResponse(responseCode = "404", description = "No onboarding request with that id.")
    public List<OnboardingActivityResp> listActivity(@PathParam("requestId") UUID requestId) {
        return activity.listActivity(requestId);
    }

    /// Returns the acting [Actor] from the security context, through the shared [RequestorActor] this resource and the
    /// country providers both use.
    private Actor actor() {
        return RequestorActor.of(identity);
    }

    /// Returns who is reading: the acting caller plus whether they hold the association-admin role, so the
    /// admin-reads-any versus owner-only decision runs once, behind [OnboardingReads#findReadable].
    private OnboardingReads.Reader reader() {
        return new OnboardingReads.Reader(actor(), identity.hasRole(Roles.ASSOCIATION_ADMIN));
    }

    /// Returns the evidence audience for this reader: an association admin sees admin-only details, anyone else reads
    /// as the requestor.
    private static EvidenceAudience audienceOf(OnboardingReads.Reader reader) {
        return reader.admin() ? EvidenceAudience.Admin : EvidenceAudience.Requestor;
    }
}
