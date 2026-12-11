package org.bdinetwork.asr.onboarding.internal;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.InteractiveEvidenceVerificationProvider;
import org.bdinetwork.asr.attribute.LegalEntityIdentifiers;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.bdinetwork.asr.error.OwnershipDeniedException;
import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.governance.TermsAndConditionsService;
import org.bdinetwork.asr.governance.exceptions.TermsAndConditionsNotPublishedException;
import org.bdinetwork.asr.onboarding.CheckResult;
import org.bdinetwork.asr.onboarding.Evaluation;
import org.bdinetwork.asr.onboarding.OnboardingEditor;
import org.bdinetwork.asr.onboarding.OnboardingReminderType;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.Severity;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingResp;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingResp.SupersededRequestResp;
import org.bdinetwork.asr.onboarding.dto.CheckOverrideReq;
import org.bdinetwork.asr.onboarding.dto.EditOnboardingReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.bdinetwork.asr.onboarding.exceptions.ActiveParticipantExistsException;
import org.bdinetwork.asr.onboarding.exceptions.ApprovalBlockedException;
import org.bdinetwork.asr.onboarding.exceptions.DuplicateOnboardingRequestException;
import org.bdinetwork.asr.onboarding.exceptions.EnrichmentIncompleteException;
import org.bdinetwork.asr.onboarding.exceptions.IllegalTransitionException;
import org.bdinetwork.asr.onboarding.exceptions.InvalidOverrideException;
import org.bdinetwork.asr.onboarding.exceptions.MarkerAlreadyAppliedException;
import org.bdinetwork.asr.onboarding.exceptions.MarkerNotApplicableException;
import org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException;
import org.bdinetwork.asr.onboarding.exceptions.SendBackBlockedException;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.bdinetwork.asr.participant.ParticipantAdmission;
import org.bdinetwork.asr.participant.ParticipantService;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

/// The single hidden implementation of [OnboardingTransitions], and the only writer of
/// [OnboardingRequest#status] besides intake creation. Each verb loads the aggregate, runs its contextual guards, calls
/// [OnboardingRequest#transitionTo], stamps the acting actor and time, and persists inside one transaction.
///
/// @apiNote Intake and read duties belong to [org.bdinetwork.asr.onboarding.OnboardingIntake] and
///          [org.bdinetwork.asr.onboarding.OnboardingReads]. Topology legality lives in the pure core reached through
///          [OnboardingRequest#transitionTo].
@ApplicationScoped
@Transactional
public class OnboardingTransitionsImpl implements OnboardingTransitions, OnboardingEditor {

    private static final Logger log = Logger.getLogger(OnboardingTransitionsImpl.class);

    /// The states in which the requestor may still change their request's data through `edit` or a step-up: `Created`
    /// and `InProgress` before submission, and `SentBack` where the admin handed control back. Once submitted into
    /// `NeedsReview` or a terminal decision lands, the data is frozen.
    private static final Set<Status> EDITABLE_STATES = Set.of(Status.Created, Status.InProgress, Status.SentBack);

    /// The states `submit` may be called from: the two pre-submission ones, plus `SentBack` where the requestor answers
    /// an admin's send-back. [#resubmit] reaches the same state from `SentBack` and keeps its own audit meaning, so the
    /// two verbs coexist on that edge.
    private static final Set<Status> SUBMITTABLE_STATES = Set.of(Status.Created, Status.InProgress,
            Status.SentBack);

    /// The states `cancel` may be called from — every open state today, including `NeedsReview` where the admin's
    /// notification actually matters (COMP-411). Read from the topology instead of restated, so adding or removing a
    /// `cancel` edge moves this guard with it.
    private static final Set<Status> CANCELLABLE_STATES = OnboardingLifecycle
            .statesAllowing(OnboardingLifecycleAction.cancel);

    /// The states `archive` may be called from — every open state, per COMP-572 review feedback (COMP-684): the
    /// original scope was `NeedsReview` alone. Read from the topology instead of restated, mirroring
    /// [#CANCELLABLE_STATES].
    private static final Set<Status> ARCHIVABLE_STATES = OnboardingLifecycle
            .statesAllowing(OnboardingLifecycleAction.archive);

    /// The `guard` of a decision verb that refuses nothing beyond its from-state.
    private static final Consumer<OnboardingRequest> NO_GUARD = request -> {
    };

    private final OnboardingRequestRepository repository;

    /// The read side of the open-request duplicate guard, shared with intake: an identifier edit is refused when
    /// another open request already holds the new URI.
    private final OpenRequestDuplicates duplicates;

    /// Used solely to explicitly persist a freshly minted [LegalEntityIdentifier] before
    /// [org.bdinetwork.asr.onboarding.entity.OnboardingRequest#addIdentifier] mints its join row:
    /// [org.bdinetwork.asr.onboarding.entity.OnboardingRequestLegalEntityIdentifier#legalEntityIdentifier] carries no
    /// cascade of its own, so the identifier must already be managed by the time that join is flushed.
    private final LegalEntityIdentifiers identifiers;

    private final TermsAndConditionsService termsAndConditionsService;
    private final EvidenceService evidenceService;

    /// Resolves the request's [org.bdinetwork.asr.onboarding.OnboardingEvaluator] by Intake Country and evaluates it.
    /// The submit and approve guards judge against the Evaluation it derives.
    private final OnboardingEvaluations evaluations;

    /// The interactive providers that map a step-up to a redirect route, resolved by validation source at runtime so
    /// core stays independent of a specific marketplace implementation.
    private final Instance<InteractiveEvidenceVerificationProvider<?>> providers;

    /// Announces a lifecycle state change to the audit, email and logging listeners, which observe it after the
    /// transaction commits.
    private final Event<OnboardingStatusChangedEvent> statusChanged;

    /// Runs Submission enrichment synchronously on `submit` and `resubmit`. Review enrichment is dispatched through
    /// [#externalEnrichmentTrigger].
    private final EnrichmentRun enrichmentRun;

    /// Dispatches the Review Enrichment Run on every entry into `NeedsReview`, from the requestor's `submit` and
    /// `resubmit` alike. Fired synchronously inside the transaction and observed after commit, which re-fires it
    /// asynchronously, so a rolled-back transition spends no register call.
    private final Event<ExternalEnrichmentTriggered> externalEnrichmentTrigger;

    /// The participant module's admission verb, called by `approve` alone. The one-way dependency onboarding ->
    /// participant is what keeps sibling supersession here rather than inside admission.
    private final ParticipantAdmission admission;

    /// Announces a reminder sent to the applicant, observed by the audit and email listeners after commit.
    private final Event<OnboardingReminderSentEvent> reminderSent;

    /// Opens the request's decision rows on `submit` and `resubmit`; `approve` fills them through [#promotion], and
    /// every other verb leaves them untouched, so reviewing a request persists nothing.
    private final OnboardingDecisionAttributeWriter decisionWriter;

    /// Resolves and promotes the attribute set the association's promotion policy names, on `approve` alone.
    private final AttributePromotion promotion;

    private final AttestationTypeResolver attestationTypes;

    private final ParticipantService participants;

    OnboardingTransitionsImpl(
            OnboardingRequestRepository repository,
            OpenRequestDuplicates duplicates,
            LegalEntityIdentifiers identifiers,
            TermsAndConditionsService termsAndConditionsService,
            EvidenceService evidenceService,
            OnboardingEvaluations evaluations,
            Instance<InteractiveEvidenceVerificationProvider<?>> providers,
            Event<OnboardingStatusChangedEvent> statusChanged,
            EnrichmentRun enrichmentRun,
            Event<ExternalEnrichmentTriggered> externalEnrichmentTrigger,
            ParticipantAdmission admission,
            Event<OnboardingReminderSentEvent> reminderSent,
            OnboardingDecisionAttributeWriter decisionWriter,
            AttributePromotion promotion,
            AttestationTypeResolver attestationTypes,
            ParticipantService participants) {
        this.repository = repository;
        this.duplicates = duplicates;
        this.identifiers = identifiers;
        this.termsAndConditionsService = termsAndConditionsService;
        this.evidenceService = evidenceService;
        this.evaluations = evaluations;
        this.providers = providers;
        this.statusChanged = statusChanged;
        this.enrichmentRun = enrichmentRun;
        this.externalEnrichmentTrigger = externalEnrichmentTrigger;
        this.admission = admission;
        this.reminderSent = reminderSent;
        this.decisionWriter = decisionWriter;
        this.promotion = promotion;
        this.attestationTypes = attestationTypes;
        this.participants = participants;
    }

    /// Delegates to [#approve(UUID, Actor, ApproveOnboardingReq)] with an empty decision.
    public ApproveOnboardingResp approve(UUID requestId, Actor actor) {
        return approve(requestId, actor, new ApproveOnboardingReq(null, List.of()));
    }

    /// Accepts a request under review, applying per-check overrides: NeedsReview -> Approved.
    ///
    /// @implNote The request is loaded under a row lock, which a decision answer also takes, so an answer runs wholly
    ///           before or after this approve and the fill below never overwrites it. The guards run in a fixed order.
    ///           The from-state comes first, so a request outside `NeedsReview` fails as an
    ///           [IllegalTransitionException] before any override or approval judgement speaks. The live Evaluation is
    ///           then recomputed inside this transaction, the overrides are validated against it
    ///           ([#rejectInvalidOverrides]), and the override-aware [#guardApprovable] gate runs, clearing only checks
    ///           whose `acceptObs` the resolved country's override ceiling admits (ADR-00024). The promotion gate
    ///           ([#guardPromotable]) runs last, before anything moves: an attribute the association's
    ///           [org.bdinetwork.asr.onboarding.PromotionPolicy] promotes whose status its mode refuses blocks the
    ///           approve (TDR-CORE-0071). The `reason` and the applied overrides ride the
    ///           [OnboardingStatusChangedEvent] into the audit record; no override state is persisted. Admission and the
    ///           sibling sweep run inside this same transaction, between the persist and the event, so a failure in
    ///           either leaves the request NeedsReview with no Participant and no sibling rejected. The admitted
    ///           Participant is written to [OnboardingRequest#participant], so the approved request names what it
    ///           became. Promoting an unanswered decision whose advice is not GREEN is an override, so it needs the
    ///           approve's `reason`; without one the approve is refused and nothing moves.
    public ApproveOnboardingResp approve(UUID requestId, Actor actor, @Nullable ApproveOnboardingReq decision) {
        Objects.requireNonNull(actor, "actor must not be null");
        var body = decision == null ? new ApproveOnboardingReq(null, List.of()) : decision;
        var request = loadForUpdate(requestId);
        if (request.status() != Status.NeedsReview) {
            throw new IllegalTransitionException(request.status(), Status.Approved);
        }

        var evaluation = evaluations.evaluate(request);
        var overrides = body.overrides();
        var overriddenIds = overrides.stream().map(CheckOverrideReq::checkId).collect(Collectors.toSet());
        rejectInvalidOverrides(request, evaluation, overriddenIds);
        guardApprovable(request, evaluation, overriddenIds, evaluations.approvalOverrideCeiling(request));
        // A decision declared after the request entered review has no row yet; opened here, the promotion set judges
        // and promotes it like every other, and a refused approve rolls the opened row back.
        openDeclaredDecisions(request, actor);
        var promoted = promotion.resolve(request, evaluation);
        guardPromotable(request, promoted);

        Status from = request.status();
        request.transitionTo(Status.Approved);
        request.reviewedBy = actor.sub();
        request.reviewedAt = Instant.now();
        request.lastDecidedAt = request.reviewedAt;

        repository.persist(request);
        // Promoted before admission, inside this transaction, so the admitted Participant inherits Verified attributes
        // and a later failure rolls the promotion back too.
        promotion.promote(request, promoted, body.reason(), actor);

        var admitted = List.copyOf(request.legalEntityIdentifiersViaJoin());
        var participant = admission.admit(request, actor);
        // The request aggregate's own fields are this module's to write.
        request.participant = participant;
        var superseded = supersedeRivals(request, admitted, actor);

        statusChanged.fire(new OnboardingStatusChangedEvent(request, from, Status.Approved, actor, body.reason(),
                overrides).withOverriddenDecisions(AcceptedDecision.overriddenIn(AcceptedDecision.of(evaluation))));
        return new ApproveOnboardingResp(participant.id,
                admitted.stream().map(identifier -> identifier.identifierUri.uri()).toList(), superseded);
    }

    /// Rejects every other open request that names one of the admitted identifiers, attributing the decision to the
    /// approving admin and naming the identifier that beat it.
    ///
    /// @implNote The rivals come from the one open-request duplicate query the intake and edit guards already ask, so
    ///           there is a single definition of "another open request holds this identifier". The approved request is
    ///           excluded from its own sweep, and a rival naming two admitted identifiers is superseded once.
    private List<SupersededRequestResp> supersedeRivals(
            OnboardingRequest approved,
            List<LegalEntityIdentifier> admitted,
            Actor actor) {
        var summaries = new LinkedHashMap<UUID, SupersededRequestResp>();
        for (var identifier : admitted) {
            for (var rival : duplicates.openRequestsHolding(identifier.identifierUri, approved.id)) {
                if (summaries.containsKey(rival.id)) {
                    continue;
                }
                summaries.put(rival.id, describe(rival));
                supersede(rival.id, actor, supersessionNote(identifier.identifierUri));
            }
        }
        return List.copyOf(summaries.values());
    }

    /// The machine-set note a superseded rival carries into its Rejected event and the rejection mail.
    private static String supersessionNote(IdentifierUri identifierUri) {
        return "Business register identifier " + identifierUri.uri()
                + " was admitted to another participant, so this request can no longer be approved";
    }

    private static SupersededRequestResp describe(OnboardingRequest rival) {
        return new SupersededRequestResp(rival.id, rival.legalName == null ? "" : rival.legalName,
                rival.legalEntityIdentifiersViaJoin().stream().map(identifier -> identifier.identifierUri.uri())
                        .toList());
    }

    /// Rejects an open request that lost its identifier to an admission elsewhere. Runs the shared decision spine from
    /// whichever open state the rival sits in, so the note lands on `lastDecisionNote` and the rejection mail goes out.
    public void supersede(UUID requestId, Actor actor, String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("A supersession requires a non-blank note");
        }
        var from = load(requestId).status();
        var target = OnboardingLifecycle.transition(from, OnboardingLifecycleAction.supersede)
                .orElseThrow(() -> new IllegalTransitionException(from, Status.Declined));
        decide(requestId, actor, from, target, note);
    }

    /// Rejects the approve when an override names a check outside [Evaluation#blockingCheckIds] — an unknown id or an
    /// already-good check — aborting before the transition.
    ///
    /// @apiNote A not-good check whose `acceptObs` no ceiling admits (`BLOCKS_TECHNICAL`, or `BLOCKS` above the resolved
    ///          country's ceiling) is a valid target here and stays blocked at the gate, so that case surfaces
    ///          as [ApprovalBlockedException].
    private void rejectInvalidOverrides(OnboardingRequest request, Evaluation evaluation, Set<String> overriddenIds) {
        var blocking = evaluation.blockingCheckIds();
        var invalid = overriddenIds.stream().filter(id -> !blocking.contains(id)).sorted().toList();
        if (!invalid.isEmpty()) {
            throw new InvalidOverrideException("Onboarding request " + request.id
                    + " cannot be approved: overrides do not name a not-good check: " + invalid);
        }
    }

    /// Rejects a request under review: NeedsReview -> Declined. The required note is recorded as the request's
    /// [OnboardingRequest#lastDecisionNote].
    public void reject(UUID requestId, Actor actor, String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("A rejection requires a non-blank note");
        }
        decide(requestId, actor, Status.NeedsReview, Status.Declined, note, NO_GUARD,
                request -> AcceptedDecision.of(evaluations.evaluate(request)));
    }

    /// Hands control back to the requestor: NeedsReview -> SentBack. The optional note is recorded as the request's
    /// [OnboardingRequest#lastDecisionNote], which the requestor reads as the current ask.
    public void sendBack(UUID requestId, Actor actor, @Nullable String note) {
        decide(requestId, actor, Status.NeedsReview, Status.SentBack, note,
                OnboardingTransitionsImpl::guardNoRejectedIdentifier, request -> List.of());
    }

    /// Refuses `sendBack` when any of the request's identifiers is rejected: per TDR-CORE-0071 an identifier cannot be
    /// edited after submission, so the applicant would be asked to fix what no screen lets them change.
    private static void guardNoRejectedIdentifier(OnboardingRequest request) {
        var rejected = request.rejectedIdentifierUris();
        if (!rejected.isEmpty()) {
            throw new SendBackBlockedException("Onboarding request " + request.id
                    + " cannot be sent back: its rejected identifiers cannot be edited, decline it instead: "
                    + rejected);
        }
    }

    /// Submits the requestor's own request into the review queue: Created | InProgress | SentBack -> NeedsReview. This
    /// is the member-portal Step-3 Submit, and is also where the admin's former `startReview` act lives now (COMP-410):
    /// the applicant's submit lands the request directly in the single review state, with no separate admin claim step.
    ///
    /// @implNote Ownership is checked before the from-state, mirroring [#resubmit], so a non-owner cannot tell the
    ///           request's state apart from any other. Submission enrichment re-runs before the submit gate, so data the
    ///           wizard edited since intake is re-derived and counts toward [#guardSubmittable]; that run stays
    ///           synchronous inside this transaction. `submittedAt` is stamped here rather than at intake, so FIFO
    ///           triage orders by actual submission, and the reviewer fields stay untouched. The Review Enrichment Run
    ///           is dispatched from here now, alongside [#resubmit], strictly after this transaction commits. Once the
    ///           request is persisted, every declared decision without a row gets a `Pending` one, which the admin's
    ///           answers and the approve fill then move.
    public void submit(UUID requestId, Actor actor) {
        var request = loadOwned(requestId, actor, "submit");
        Status from = request.status();
        if (!SUBMITTABLE_STATES.contains(from) || request.awaitingHolderConfirmation) {
            throw new IllegalTransitionException(from, Status.NeedsReview);
        }
        enrichmentRun.runSubmission(request);
        guardSubmittable(request);

        request.transitionTo(Status.NeedsReview);
        request.submittedAt = Instant.now();

        repository.persist(request);
        openDeclaredDecisions(request, actor);
        callbackListeners(request, from, Status.NeedsReview, actor, null);
        // Dispatches the Review Enrichment Run, so a register poll runs on every entry into review, strictly after
        // this commit.
        externalEnrichmentTrigger.fire(new ExternalEnrichmentTriggered(requestId));
    }

    /// Returns the requestor's SentBack request to the admin queue: SentBack -> NeedsReview.
    ///
    /// @implNote Ownership is checked here in the shell, and before the from-state: a non-owner always gets the
    ///           ownership refusal (403) and never learns the lifecycle position from a 409. Like [#submit], this
    ///           dispatches the Review Enrichment Run, so a register poll runs on both entries into review, and opens a
    ///           `Pending` row for any declared decision that has none; the rows and answers already held stay.
    public void resubmit(UUID requestId, Actor actor) {
        var request = loadOwned(requestId, actor, "resubmit");
        if (request.status() != Status.SentBack) {
            throw new IllegalTransitionException(request.status(), Status.NeedsReview);
        }
        // Submission enrichment runs before the submit gate, so freshly-derived data (e.g. a minted EUID) counts
        // toward guardSubmittable.
        enrichmentRun.runSubmission(request);
        guardSubmittable(request);

        Status from = request.status();
        request.transitionTo(Status.NeedsReview);
        request.reviewedBy = actor.sub();
        request.reviewedAt = Instant.now();

        repository.persist(request);
        openDeclaredDecisions(request, actor);
        callbackListeners(request, from, Status.NeedsReview, actor, null);
        // Like submit, dispatches the Review Enrichment Run, so a register poll runs on both entries into review,
        // strictly after this commit.
        externalEnrichmentTrigger.fire(new ExternalEnrichmentTriggered(requestId));
    }

    /// Opens a `Pending` row for every decision the request's evaluator declares that has none yet, on each entry into
    /// review and again at approve.
    private void openDeclaredDecisions(OnboardingRequest request, Actor actor) {
        decisionWriter.openPendingDecisions(request, evaluations.declaredDecisionIds(request), actor);
    }

    /// Withdraws the requestor's own request: Created | InProgress | SentBack | NeedsReview -> Cancelled.
    ///
    /// @apiNote Withdrawing a request that awaits holder confirmation is the holder's refusal, so it is cancelled as
    ///          [OnboardingRequest.CancellationReason#HolderDeclined].
    ///
    /// @implNote Ownership is checked here in the shell, and before the from-state, mirroring [#resubmit]: a non-owner
    ///           always gets the ownership refusal (403) and never learns the lifecycle position from a 409. No
    ///           enrichment run, no external trigger, no participant admission — cancel only writes status. The fired
    ///           [OnboardingStatusChangedEvent] is the admin notification: [AuditingOnboardingRequestListener] writes
    ///           the audit record an admin reads, and [LoggingOnboardingRequestListener] logs it.
    public void cancel(UUID requestId, Actor actor) {
        var request = loadOwned(requestId, actor, "cancel");
        Status from = request.status();
        if (!CANCELLABLE_STATES.contains(from)) {
            throw new IllegalTransitionException(from, Status.Cancelled);
        }

        if (request.awaitingHolderConfirmation) {
            request.declineByHolder();
        } else {
            request.transitionTo(Status.Cancelled);
        }

        repository.persist(request);
        callbackListeners(request, from, Status.Cancelled, actor, null);
    }

    /// Accepts a request filed against the actor's own claimed account: Created, awaiting holder confirmation ->
    /// InProgress, clearing the marker.
    ///
    /// @implNote Ownership is checked before the marker, so a non-owner gets the same refusal whatever the request's
    ///           state. The fired [OnboardingStatusChangedEvent] is the same `Created` -> `InProgress` event the
    ///           ordinary activation fires.
    public void confirmHolder(UUID requestId, Actor actor) {
        var request = loadOwned(requestId, actor, "confirm");
        Status from = request.status();
        request.confirmByHolder();

        repository.persist(request);
        callbackListeners(request, from, Status.InProgress, actor, null);
    }

    /// Refuses a request filed against the actor's own claimed account: Created, awaiting holder confirmation ->
    /// Cancelled with [OnboardingRequest.CancellationReason#HolderDeclined], clearing the marker.
    ///
    /// @implNote Ownership is checked before the marker, like [#confirmHolder]. The fired event carries `Cancelled`, so
    ///           the audit record and the admin notification follow the same path as a withdrawal.
    public void declineHolder(UUID requestId, Actor actor) {
        var request = loadOwned(requestId, actor, "decline");
        Status from = request.status();
        request.declineByHolder();

        repository.persist(request);
        callbackListeners(request, from, Status.Cancelled, actor, null);
    }

    /// Soft-rejects an open request: any open state -> Archived (COMP-572), broadened from `NeedsReview` alone per
    /// COMP-684 review feedback.
    ///
    /// @implNote Stamps the same reviewer fields [#decide] does for [#reject] and [#sendBack], since an archive is
    ///           always the admin's own decision — but inlined rather than routed through [#decide], whose from-state
    ///           check only accepts one source state and [#ARCHIVABLE_STATES] is several. No note: an archive records no
    ///           reason the applicant is meant to answer, which is exactly what distinguishes it from a send-back.
    public void archive(UUID requestId, Actor actor) {
        Objects.requireNonNull(actor, "actor must not be null");
        var request = load(requestId);
        Status from = request.status();
        if (!ARCHIVABLE_STATES.contains(from)) {
            throw new IllegalTransitionException(from, Status.Archived);
        }

        request.transitionTo(Status.Archived);
        request.reviewedBy = actor.sub();
        request.reviewedAt = Instant.now();
        request.lastDecidedAt = request.reviewedAt;

        repository.persist(request);
        callbackListeners(request, from, Status.Archived, actor, null);
    }

    /// Permanently deletes an archived request, per [OnboardingRequest#deletePermanently].
    ///
    /// @throws MarkerNotApplicableException when the status is not `Archived`
    public void delete(UUID requestId, Actor actor) {
        Objects.requireNonNull(actor, "actor must not be null");
        var request = load(requestId);
        var status = request.status();
        request.deletePermanently();
        repository.persist(request);
        callbackListeners(request, status, actor, null, "deleted");
    }

    /// Flags a request for admin attention: sets `flaggedAt`, `flaggedBy` and `flaggedReason`, leaving `status`
    /// untouched. No ownership check — like [#archive] this is an admin verb — and the reason is validated here rather
    /// than left to Bean Validation alone, so the Java API refuses the same blank reason the REST boundary does.
    ///
    /// @throws IllegalArgumentException      when `reason` is null or blank
    /// @throws MarkerAlreadyAppliedException when the request is already flagged
    public void flag(UUID requestId, Actor actor, String reason) {
        Objects.requireNonNull(actor, "actor must not be null");
        var request = load(requestId);
        var status = request.status();
        request.flag(actor.sub(), reason);
        repository.persist(request);
        callbackListeners(request, status, actor, reason, "flagged");
    }

    /// Unflags a request: clears `flaggedAt`, `flaggedBy` and `flaggedReason`, per [OnboardingRequest#unflag]. The
    /// cleared reason still travels to the audit and activity feed, naming which flag was lifted.
    ///
    /// @throws MarkerAlreadyAppliedException when the request is not currently flagged
    public void unflag(UUID requestId, Actor actor) {
        Objects.requireNonNull(actor, "actor must not be null");
        var request = load(requestId);
        var status = request.status();
        var reason = request.flaggedReason;
        request.unflag();
        repository.persist(request);
        callbackListeners(request, status, actor, reason, "unflagged");
    }

    /// Sends the applicant a reminder about this stalled request: stamps `lastReminderAt` and `lastReminderBy`, leaving
    /// `status` untouched. Fires [OnboardingReminderSentEvent] rather than the shared
    /// [OnboardingStatusChangedEvent], since a reminder carries no `from`/`to` pair.
    ///
    /// @throws MarkerNotApplicableException when the request is not currently live
    public void sendReminder(UUID requestId, Actor actor, OnboardingReminderType reminderType) {
        Objects.requireNonNull(actor, "actor must not be null");
        Objects.requireNonNull(reminderType, "reminderType must not be null");
        var request = load(requestId);
        request.sendReminder(actor.sub());
        repository.persist(request);
        reminderSent.fire(new OnboardingReminderSentEvent(request, actor, reminderType));
    }

    /// Corrects the editable subset of the requestor's own request, writing data only and leaving `status` untouched.
    /// This serves the narrow [org.bdinetwork.asr.onboarding.OnboardingEditor] SPI the country providers inject.
    ///
    /// @implNote The guards live here in the shell so no endpoint can bypass them, and run in a fixed order. Ownership
    ///           comes first, before any state check, so a non-owner cannot tell an editable request apart from a
    ///           non-editable one. The scalar fields are then editable in `Created`, `InProgress` and `SentBack`. An
    ///           identifier edit has a narrower window: `Created` or `InProgress` alone, refused onto an identifier a
    ///           participant holds, then duplicate-guarded against other open requests. Copied scalars are legalName,
    ///           applicantName, street, houseNumber, addition, postalCode, city, countryCode, representativeRole,
    ///           representativePhone and website; fields absent from [EditOnboardingReq] stay as they are.
    /// @throws SecurityException                   when the actor does not own the request
    /// @throws OnboardingNotEditableException      when the request (or, for an identifier change, its state past
    ///                                             Created/InProgress) is not editable
    /// @throws DuplicateOnboardingRequestException when an edited identifier collides with another open request
    /// @throws ActiveParticipantExistsException    when an edited identifier is already held by a participant
    public void edit(UUID requestId, Actor actor, EditOnboardingReq edit) {
        Objects.requireNonNull(edit, "edit must not be null");
        var request = loadOwned(requestId, actor, "edit");
        requireEditable(request);

        if (edit.identifiers() != null && !edit.identifiers().isEmpty()) {
            applyIdentifierEdit(request, actor, edit.identifiers());
        }

        request.legalName = edit.legalName();
        request.applicantName = edit.applicantName();
        request.street = edit.street();
        request.houseNumber = edit.houseNumber();
        request.addition = edit.addition();
        request.postalCode = edit.postalCode();
        request.city = edit.city();
        request.countryCode = edit.countryCode();
        request.representativeRole = edit.representativeRole();
        request.representativePhone = edit.representativePhone();
        request.website = WebsiteUrls.normalise(edit.website());

        handleTermsAndConditions(request, actor, edit.signedTermsAndConditions());

        repository.persist(request);
    }

    /// Applies an identifier edit in `Created` or `InProgress` alone: refuses once the request has left those
    /// pre-submission states, refuses a new URI a participant already holds, duplicate-guards the new URIs against other
    /// open requests, then replaces the stored identifiers.
    ///
    /// @implNote An edit naming only identifiers the request already carries changes nothing, so it is skipped before
    ///           any state check or guard. Re-minting them would soft-delete their evidence for no change, and the
    ///           guards would refuse an identifier a participant came to hold after intake although the edit does not
    ///           move the request onto it. Approval still refuses such a request. The request's set can also hold
    ///           identifiers an enricher derived; an edit naming one of those changes nothing either.
    private void applyIdentifierEdit(OnboardingRequest request, Actor actor, List<IdentifierUri> newUris) {
        var current = request.legalEntityIdentifiersViaJoin().stream()
                .map(identifier -> identifier.identifierUri)
                .collect(Collectors.toSet());
        if (current.containsAll(newUris)) {
            return;
        }
        if (request.status() != Status.Created && request.status() != Status.InProgress) {
            throw OnboardingNotEditableException.identifiersFrozen(request.status());
        }
        guardNotHeldByParticipant(newUris);
        guardNoOpenDuplicate(request, newUris);
        replaceIdentifiers(request, actor, newUris);
    }

    /// Refuses an identifier edit that would collide with an identifier already held by another open request. The
    /// request's own current identifiers are excluded, so editing a request back to its own identifier still passes.
    ///
    /// @apiNote Intake surfaces the same duplicate as a warning; an edit fails hard, because it can otherwise steer a
    ///          request onto an identifier already in progress elsewhere.
    private void guardNoOpenDuplicate(OnboardingRequest request, List<IdentifierUri> newUris) {
        for (var uri : newUris) {
            if (duplicates.existsForOtherThan(uri, request.id)) {
                throw OpenRequestDuplicates.duplicate(uri);
            }
        }
    }

    /// Refuses an identifier edit onto an identifier any participant already holds, whatever its status, with the same
    /// error intake raises, so an edit cannot steer a request onto an identifier intake would have refused. It runs
    /// before [#guardNoOpenDuplicate], as intake does, so a collision with both names the participant.
    private void guardNotHeldByParticipant(List<IdentifierUri> newUris) {
        for (var uri : newUris) {
            if (participants.isIdentifierHeld(uri)) {
                throw new ActiveParticipantExistsException(
                        ActiveParticipantExistsException.messageFor(SchemeDisplay.defaults().label(uri)));
            }
        }
    }

    /// Replaces the request's business register identifiers with freshly minted `Pending` ones. The old rows are
    /// removed through the aggregate: [OnboardingRequest#removeIdentifier] drops the join row, cascading to delete the
    /// identifier row with it. The new identifiers' join rows are minted alongside them by
    /// [OnboardingRequest#addIdentifier], so the request's join accessor reflects exactly the new set with no stale rows
    /// left behind.
    ///
    /// @implNote An identifier already carries evidence as early as `Created`/`InProgress` (an automatic check can
    ///           record it before the applicant submits), and `document_evidence`/`eherkenning_evidence`/
    ///           `register_extract` all hold `NO ACTION` FKs back to `evidence`, so the evidence itself is never hard
    ///           deleted. Each identifier's evidence is soft-deleted and its attestations removed first, per the
    ///           domain's append-only evidence convention (EvidenceRepository) — leaving it as an orphaned, soft-deleted
    ///           history row which the identifier's own hard delete does not reference.
    private void replaceIdentifiers(OnboardingRequest request, Actor actor, List<IdentifierUri> newUris) {
        for (var identifier : List.copyOf(request.legalEntityIdentifiersViaJoin())) {
            for (var evidence : List.copyOf(identifier.getEvidences())) {
                evidence.deleted = true;
                evidence.updatedBy = actor.sub();
                identifier.removeEvidence(evidence);
            }
            request.removeIdentifier(identifier);
        }
        for (var uri : newUris) {
            var identifier = new LegalEntityIdentifier();
            identifier.identifierUri = uri;
            // Persisted before minting the join: the join's own association to it carries no cascade (see that
            // field's javadoc), so it needs an already-managed identifier to point at.
            identifiers.write(identifier);
            request.addIdentifier(identifier, actor.sub());
        }
    }

    private void handleTermsAndConditions(OnboardingRequest request, Actor actor, @Nullable Boolean signed) {
        if (signed == null) {
            return;
        }

        var locale = request.languageTag().orElse("en");
        var currentTc = termsAndConditionsService.findCurrentForLocale(locale).orElse(null);
        if (currentTc == null) {
            if (Boolean.TRUE.equals(signed)) {
                throw new TermsAndConditionsNotPublishedException(locale);
            }
            return;
        }

        if (Boolean.TRUE.equals(signed)) {
            var attribute = request.termsAndConditionsSigned();
            if (attribute == null) {
                attribute = new OnboardingDecisionAttribute();
                attribute.type = OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED;
                attribute.createdBy = actor.sub();
                request.addDecisionAttribute(attribute);
            }

            var signatures = attribute.getEvidences().stream()
                    .filter(e -> EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE.equals(e.type)).toList();
            boolean alreadySigned = signatures.stream()
                    .anyMatch(e -> e.termsAndConditionsSignature != null
                            && e.termsAndConditionsSignature.termsAndConditions.id.equals(currentTc.id)
                            && !e.deleted && e.supersededAt == null
                            && !EvidenceService.REPLACEABLE_STATUSES.contains(e.validationStatus));

            if (!alreadySigned) {
                // A re-signature on an existing attribute writes evidence rows only, never through the aggregate.
                request.touch();
                var signature = termsAndConditionsService.sign(currentTc, actor);

                var evidence = evidenceService.record(attribute,
                        new NewEvidence(EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE, Evidence.Source.ByParticipant,
                                Evidence.Status.Pending, actor.sub()),
                        attestationTypes.attestationTypes(EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE,
                                request.intakeCountry, attribute));

                evidenceService.linkSignature(evidence, signature);
                evidenceService.linkDocument(evidence, currentTc.documentId);
                // Every Rejected or Expired signature, of whichever version, stays on record, marked replaced by the
                // new one and audited as a Replace is. A standing signature of an older version is left alone.
                var predecessors = signatures.stream().filter(EvidenceService::isReplaceable).toList();
                if (!predecessors.isEmpty()) {
                    var fileName = termsAndConditionsService.fileName(currentTc);
                    for (var predecessor : predecessors) {
                        evidenceService.supersede(predecessor, evidence);
                        evidenceService.auditUpload(evidence, currentTc.documentId, fileName, predecessor, actor);
                    }
                }
            }
        } else {
            var join = request.termsAndConditionsSignedJoin();
            if (join != null) {
                join.onboardingDecisionAttribute.deleted = true;
                join.onboardingDecisionAttribute.updatedBy = actor.sub();
                join.live = false;
                join.deleted = true;
                join.updatedBy = actor.sub();
                request.touch();
            }
        }
    }

    /// Begins a step-up verification against the requestor's own request, on the request's first identifier. Produces
    /// data without changing `status`.
    ///
    /// @implNote The owner-first, then editable-state guards of [#edit] apply, through [#loadEditableOwned].
    /// @param validationSource the provider to start the step-up with
    /// @return the frontend-relative redirect route of the broker entry page
    /// @throws SecurityException               when the actor does not own the request
    /// @throws OnboardingNotEditableException  when the request is not editable
    /// @throws jakarta.ws.rs.NotFoundException when the request holds no identifier, or no provider matches
    @Transactional
    public String startStepUp(UUID requestId, Actor actor, String validationSource) {
        var request = loadEditableOwned(requestId, actor);
        var identifier = request.legalEntityIdentifiersViaJoin().stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Could not find any identifier in request " + request.id));

        return findProvider(validationSource).start(identifier);
    }

    private InteractiveEvidenceVerificationProvider<?> findProvider(String validationSource) {
        return providers.stream().filter(p -> p.validationSource().equals(validationSource)).findFirst().orElseThrow(
                () -> new NotFoundException("No interactive claim verification provider for " + validationSource));
    }

    /// Loads the caller's own request and asserts it is editable. Ownership is checked before the editable state, so a
    /// non-owner learns nothing about the lifecycle position.
    @Transactional
    public OnboardingRequest loadEditableOwned(UUID requestId, Actor actor) {
        var request = loadOwned(requestId, actor, "step up");
        requireEditable(request);
        return request;
    }

    /// Refuses with the reason the request is not editable: the holder wait when the status alone would allow the edit,
    /// otherwise the status.
    private static void requireEditable(OnboardingRequest request) {
        if (isEditable(request)) {
            return;
        }
        if (EDITABLE_STATES.contains(request.status())) {
            throw OnboardingNotEditableException.awaitingHolderConfirmation();
        }
        throw new OnboardingNotEditableException(request.status());
    }

    /// Whether the owner may still edit `request`: an editable state, and not waiting for the account holder's answer.
    private static boolean isEditable(OnboardingRequest request) {
        return EDITABLE_STATES.contains(request.status()) && !request.awaitingHolderConfirmation;
    }

    /// Runs the shared decision spine: load, check the from-state, transition, stamp, persist. `note`, stripped,
    /// replaces the single retained `lastDecisionNote`; an absent or blank note clears it.
    ///
    /// @param from the verb's required source state, checked here because the core's topology is keyed on the target
    ///             alone and two verbs can reach one target from different sources
    private void decide(UUID requestId, Actor actor, Status from, Status target, @Nullable String note) {
        decide(requestId, actor, from, target, note, NO_GUARD, request -> List.of());
    }

    /// Runs the decision spine of [#decide(UUID, Actor, Status, Status, String)], refusing through `guard`, and audits
    /// the overridden decisions among those `decidedAgainst` snapshots.
    ///
    /// @param guard refuses the decision by throwing, judged against the request after the from-state check, so a
    ///              request in the wrong state still fails as an [IllegalTransitionException]; [#NO_GUARD] when the verb
    ///              has none
    /// @implNote The snapshot is taken after the from-state check and BEFORE the transition. Taking it before matters
    ///           even though today's checks all read data the transition leaves alone: the admin decided against the
    ///           request as it stood, so a check keyed off status would otherwise be recorded against the outcome of the
    ///           decision rather than its input. [#approve] snapshots at the same point, because its own gates judge
    ///           against that Evaluation.
    /// @param decidedAgainst snapshots the decisions as the admin decided on them, from the request before its
    ///                       transition; empty for a transition that answers no decision
    private void decide(
            UUID requestId,
            Actor actor,
            Status from,
            Status target,
            @Nullable String note,
            Consumer<OnboardingRequest> guard,
            Function<OnboardingRequest, List<AcceptedDecision>> decidedAgainst) {
        Objects.requireNonNull(actor, "actor must not be null");
        var request = load(requestId);
        if (request.status() != from) {
            throw new IllegalTransitionException(request.status(), target);
        }
        guard.accept(request);
        var decided = decidedAgainst.apply(request);

        request.transitionTo(target);
        request.reviewedBy = actor.sub();
        request.reviewedAt = Instant.now();
        request.lastDecidedAt = request.reviewedAt;
        var normalizedNote = (note != null && !note.isBlank()) ? note.strip() : null;
        request.lastDecisionNote = normalizedNote;

        repository.persist(request);
        callbackListeners(request, from, target, actor, normalizedNote, AcceptedDecision.overriddenIn(decided));
    }

    /// Announces a completed transition by firing an [OnboardingStatusChangedEvent], which the audit, email and logging
    /// observers consume after the transaction commits. Persists nothing.
    private void callbackListeners(
            OnboardingRequest request,
            @Nullable Status from,
            Status to,
            @Nullable Actor actor,
            @Nullable String note) {
        callbackListeners(request, from, to, actor, note, List.of());
    }

    /// Announces a completed decision act, naming the decisions the admin answered against the backend's suggestion so
    /// the audit observer records them (COMP-681). Persists nothing itself.
    private void callbackListeners(
            OnboardingRequest request,
            @Nullable Status from,
            Status to,
            @Nullable Actor actor,
            @Nullable String note,
            List<AcceptedDecision> overriddenDecisions) {
        statusChanged.fire(new OnboardingStatusChangedEvent(request, from, to, actor, note)
                .withOverriddenDecisions(overriddenDecisions));
    }

    /// Same-status marker/lifecycle verbs (delete, flag, unflag) fire through here instead: the `marker` is what a
    /// reader of the audit/activity feed uses to tell same-status acts apart (COMP-424).
    private void callbackListeners(
            OnboardingRequest request,
            Status status,
            Actor actor,
            @Nullable String note,
            String marker) {
        statusChanged.fire(new OnboardingStatusChangedEvent(request, status, actor, note, marker));
    }

    /// Refuses `submit` and `resubmit` when the request's live [Evaluation] holds a not-good check whose `submitObs` is
    /// at least [org.bdinetwork.asr.onboarding.Severity#BLOCKS].
    ///
    /// Every blocking check travels out as its own [ViolationError], surfaced unchanged and never recomputed, so the
    /// caller learns what is missing rather than reading a generic sentence. The request id is logged instead of put in
    /// the detail, where it would tell the caller nothing.
    private void guardSubmittable(OnboardingRequest request) {
        var blockers = evaluations.evaluate(request).submitBlockers();
        if (blockers.isEmpty()) {
            return;
        }
        log.debugf("Submit refused for onboarding request %s: %d unmet submit-blocking requirement(s)", request.id,
                blockers.size());
        throw new EnrichmentIncompleteException("Submit is blocked by unmet onboarding requirements",
                violationsOf(blockers));
    }

    /// Refuses `approve` when the live [Evaluation] holds a not-good check above
    /// [org.bdinetwork.asr.onboarding.Severity#ADVISORY] that the admin's overrides leave standing.
    ///
    /// Like [#guardSubmittable], every remaining blocker travels out as its own [ViolationError], and its check id is
    /// named in the message as well, so the admin reads which checks refused rather than a generic sentence.
    ///
    /// @param overriddenIds           the check ids this approval overrides, already validated against the Evaluation
    /// @param approvalOverrideCeiling the resolved country's
    ///                                [org.bdinetwork.asr.onboarding.OnboardingEvaluator#approvalOverrideCeiling()]
    private void guardApprovable(
            OnboardingRequest request,
            Evaluation evaluation,
            Set<String> overriddenIds,
            Severity approvalOverrideCeiling) {
        var blockers = evaluation.approvalBlockers(overriddenIds, approvalOverrideCeiling);
        if (blockers.isEmpty()) {
            return;
        }
        log.debugf("Approve refused for onboarding request %s: %d failing check(s) above ADVISORY that no override"
                + " clears", request.id, blockers.size());
        var descriptions = blockers.stream()
                .map(blocker -> blocker.checkId() + ": " + blocker.defaultMessage())
                .collect(Collectors.joining(", "));
        throw new ApprovalBlockedException(
                "Approve is blocked by failing onboarding checks that no override clears: " + descriptions,
                violationsOf(blockers));
    }

    /// Refuses `approve` when the promotion policy's mode refuses an attribute in the set it promotes, naming each such
    /// attribute and its status as its own [ViolationError].
    private void guardPromotable(OnboardingRequest request, PromotionSet promoted) {
        var refusals = promoted.refusals();
        if (refusals.isEmpty()) {
            return;
        }
        log.debugf("Approve refused for onboarding request %s: %d promoted attribute(s) the promotion policy refuses",
                request.id, refusals.size());
        var descriptions = refusals.stream().map(ViolationError::message).collect(Collectors.joining(", "));
        throw new ApprovalBlockedException("Approve is blocked by attributes it would promote: " + descriptions,
                refusals);
    }

    /// Maps failing checks onto the problem detail's `errors[]` entries: checkId as `field`, the check's own default
    /// message as `message`, its i18n key as `key`.
    private static List<ViolationError> violationsOf(List<CheckResult> blockers) {
        return blockers.stream()
                .map(blocker -> new ViolationError(blocker.checkId(), blocker.defaultMessage(), blocker.messageKey()))
                .toList();
    }

    /// Loads a request on behalf of the owning requestor, which the applicant edit page reads. The ownership guard
    /// lives here in the shell, as for the write verbs, so the resource layer cannot widen the read.
    ///
    /// @throws OwnershipDeniedException        when the actor does not own the request
    /// @throws jakarta.ws.rs.NotFoundException when no such request exists
    @Transactional
    public OnboardingRequest findOwned(UUID requestId, Actor actor) {
        return loadOwned(requestId, actor, "read");
    }

    private OnboardingRequest load(UUID requestId) {
        return notDeleted(requestId, repository.findByIdOptional(requestId));
    }

    /// Loads the request like [#load], under the row lock [OnboardingRequestRepository#findByIdForUpdate] takes.
    private OnboardingRequest loadForUpdate(UUID requestId) {
        return notDeleted(requestId, repository.findByIdForUpdate(requestId));
    }

    /// Returns the `found` request unless it is absent or soft-deleted.
    ///
    /// @throws NotFoundException when no live onboarding request with `requestId` exists
    private static OnboardingRequest notDeleted(UUID requestId, Optional<OnboardingRequest> found) {
        return found.filter(request -> !request.deleted)
                .orElseThrow(() -> new NotFoundException("No onboarding request with id " + requestId));
    }

    /// Loads the request and asserts the acting actor's sub equals the request's applicantUserId. Every requestor verb
    /// calls this before its state guard, so a non-owner gets the ownership refusal and learns no lifecycle position.
    ///
    /// @param action names the verb in the refusal message: "submit", "resubmit", "edit", "step up" or "read"
    private OnboardingRequest loadOwned(UUID requestId, Actor actor, String action) {
        Objects.requireNonNull(actor, "actor must not be null");
        var request = load(requestId);
        if (!actor.sub().equals(request.applicantUserId)) {
            throw new OwnershipDeniedException("Actor may only " + action + " an onboarding request they own");
        }
        return request;
    }
}
