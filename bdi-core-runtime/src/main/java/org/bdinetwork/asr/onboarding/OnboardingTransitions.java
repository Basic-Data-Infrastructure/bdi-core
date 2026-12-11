package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.ApproveOnboardingResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.exceptions.ApprovalBlockedException;
import org.bdinetwork.asr.onboarding.exceptions.IllegalTransitionException;
import org.bdinetwork.asr.onboarding.exceptions.InvalidOverrideException;
import org.bdinetwork.asr.onboarding.exceptions.MarkerAlreadyAppliedException;
import org.bdinetwork.asr.onboarding.exceptions.MarkerNotApplicableException;
import org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException;
import org.bdinetwork.asr.onboarding.exceptions.SendBackBlockedException;
import org.bdinetwork.asr.participant.exceptions.IdentifierAlreadyHeldException;
import org.jspecify.annotations.Nullable;

/// The onboarding lifecycle seam: the only writer of an onboarding request's status besides intake, plus the guarded
/// step-up surface. Every owner-guarded verb checks ownership before lifecycle state, so a non-owner gets the same
/// failure whichever state the request is in and learns nothing about it.
///
/// @apiNote Callers inject this interface, so the ownership and editable-state guards behind it cannot be bypassed. The
///          requestor's data edit lives only on [org.bdinetwork.asr.onboarding.OnboardingEditor], the narrow surface the
///          country providers get. How the seam is split and who may write
///          `status`: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface OnboardingTransitions {

    /// Accepts a request under review with no overrides: NeedsReview -> Approved.
    ///
    /// @apiNote Equivalent to [#approve(UUID, Actor, ApproveOnboardingReq)] with an empty decision.
    /// @return the admission summary: the Participant created, the identifiers it now holds, and the superseded rivals
    /// @throws IllegalTransitionException     when the request is not NeedsReview
    /// @throws ApprovalBlockedException       when the live Evaluation blocks approval, or the promotion policy refuses
    ///                                        an attribute it promotes
    /// @throws IdentifierAlreadyHeldException when a Participant already holds one of the request's identifiers
    ApproveOnboardingResp approve(UUID requestId, Actor actor);

    /// Accepts a request under review, applying per-check overrides: UnderReview -> Approved. The decision's `reason`
    /// and every applied override are written to the Approved transition's audit record, and no override state is
    /// persisted.
    ///
    /// @implSpec Check the from-state first, so a wrong-state request fails as an illegal transition and reveals nothing
    ///           about overrides or approval. Then recompute the live Evaluation inside this transaction, validate the
    ///           overrides, run the override-aware approval gate, then the promotion gate.
    /// @param decision the approve reason plus per-check overrides, null or empty for a clean approve
    /// @return the admission summary: the Participant created, the identifiers it now holds, and the superseded rivals
    /// @throws IllegalTransitionException     when the request is not NeedsReview
    /// @throws InvalidOverrideException       when an override names a check that is unknown, or already good in the
    ///                                        live Evaluation
    /// @throws ApprovalBlockedException       when the live Evaluation still blocks approval after eligible overrides,
    ///                                        or the promotion policy refuses an attribute it promotes
    /// @throws IdentifierAlreadyHeldException when a Participant already holds one of the request's identifiers
    ApproveOnboardingResp approve(UUID requestId, Actor actor, @Nullable ApproveOnboardingReq decision);

    /// Rejects an open request whose business register identifier an admission elsewhere just took: Created,
    /// InProgress, SentBack or NeedsReview -> Declined.
    ///
    /// @apiNote Called by the approve transition's sibling sweep, so the losing applicant learns why through the same
    ///          rejection mail any other rejection sends.
    /// @param note why the request lost, required — normally naming the admitted identifier
    /// @throws IllegalArgumentException   when the note is null or blank
    /// @throws IllegalTransitionException when the request is already Approved or Declined
    void supersede(UUID requestId, Actor actor, String note);

    /// Rejects a request under review: NeedsReview -> Declined.
    ///
    /// @param note the admin's reason, required
    /// @throws IllegalArgumentException   when the note is null or blank
    /// @throws IllegalTransitionException when the request is not NeedsReview
    void reject(UUID requestId, Actor actor, String note);

    /// Hands control of a request under review back to the requestor: NeedsReview -> SentBack.
    ///
    /// @param note the admin's optional reason
    /// @throws IllegalTransitionException when the request is not NeedsReview
    /// @throws SendBackBlockedException   when any of the request's identifiers is rejected, which the applicant cannot
    ///                                    fix because identifiers are not editable after submission (TDR-CORE-0071)
    void sendBack(UUID requestId, Actor actor, @Nullable String note);

    /// Submits the owner's completed request into the review queue: Created | InProgress -> NeedsReview. Stamps
    /// `submittedAt`, runs the Submission Enrichment Run and the submit gate before the transition, and dispatches the
    /// Review Enrichment Run asynchronously once the transition commits.
    ///
    /// @throws SecurityException                                                      when the actor does not own the
    ///                                                                                request
    /// @throws IllegalTransitionException                                             when the owner's request is
    ///                                                                                neither Created nor InProgress, or
    ///                                                                                is awaiting holder confirmation
    /// @throws org.bdinetwork.asr.onboarding.exceptions.EnrichmentIncompleteException when a submit-blocking requirement
    ///                                                                                is unmet
    void submit(UUID requestId, Actor actor);

    /// Returns the owner's SentBack request to the admin queue: SentBack -> NeedsReview.
    ///
    /// @throws SecurityException          when the actor does not own the request
    /// @throws IllegalTransitionException when the owner's request is not SentBack
    void resubmit(UUID requestId, Actor actor);

    /// Withdraws the owner's own request: Created | InProgress | SentBack | NeedsReview -> Cancelled. Reachable only
    /// through this seam and never from an admin-facing endpoint, so no shell surface can drive a request into Cancelled
    /// on an admin's behalf. Cancelled is terminal, so a fresh intake for the same identifier succeeds once this
    /// transition lands.
    ///
    /// @throws SecurityException          when the actor does not own the request
    /// @throws IllegalTransitionException when the owner's request is already Approved, Declined or Cancelled
    void cancel(UUID requestId, Actor actor);

    /// Accepts a request filed against the actor's own claimed account: Created, awaiting holder confirmation ->
    /// InProgress, clearing the marker.
    ///
    /// @throws SecurityException            when the actor does not own the request
    /// @throws MarkerNotApplicableException when the request is not awaiting holder confirmation
    void confirmHolder(UUID requestId, Actor actor);

    /// Refuses a request filed against the actor's own claimed account: Created, awaiting holder confirmation ->
    /// Cancelled with a holder-declined reason that tells it apart from the applicant's own withdrawal, clearing the
    /// marker. The request stays in the owner's listing.
    ///
    /// @throws SecurityException            when the actor does not own the request
    /// @throws MarkerNotApplicableException when the request is not awaiting holder confirmation
    void declineHolder(UUID requestId, Actor actor);

    /// Soft-rejects a request under review: NeedsReview -> Archived. Admin-only, and the exact counterpart of
    /// [#reject]: same actor, same from-state, a different closing. `Archived` says this applicant will not onboard now
    /// but may re-apply later; `Declined` says the applicant is not acceptable. `Archived` is an end-state, so there is
    /// no verb back out of it (COMP-572).
    ///
    /// @throws IllegalTransitionException when the request is not NeedsReview
    void archive(UUID requestId, Actor actor);

    /// Permanently deletes an archived request: sets `deleted`, which every read excludes from then on. Irreversible,
    /// and refused on anything but a request whose `status` is `Archived`, so a delete is always the second of two
    /// separately confirmed admin actions.
    ///
    /// @throws MarkerNotApplicableException when the status is not `Archived`
    void delete(UUID requestId, Actor actor);

    /// Flags a request for admin attention: sets `flaggedAt`, `flaggedBy` and `flaggedReason`, leaving `status`
    /// untouched. Admin-only, and legal on any status per
    /// [org.bdinetwork.asr.onboarding.internal.OnboardingLifecycle#isFlaggable].
    ///
    /// @param reason the mandatory reason, required and non-blank
    /// @throws IllegalArgumentException      when `reason` is null or blank
    /// @throws MarkerAlreadyAppliedException when the request is already flagged
    void flag(UUID requestId, Actor actor, String reason);

    /// Unflags a request: clears `flaggedAt`, `flaggedBy` and `flaggedReason`. `status` is untouched. Admin-only, like
    /// [#flag].
    ///
    /// @throws MarkerAlreadyAppliedException when the request is not currently flagged
    void unflag(UUID requestId, Actor actor);

    /// Sends the applicant a reminder about this stalled request: stamps `lastReminderAt` and `lastReminderBy`, leaving
    /// `status` untouched. Admin-only, and legal only on a request that is still
    /// [org.bdinetwork.asr.onboarding.entity.OnboardingRequest#isLive] — a terminal or archived request has nothing left
    /// for the applicant to act on.
    ///
    /// @param reminderType the type of reminder to send
    /// @throws MarkerNotApplicableException when the request is not currently live
    void sendReminder(UUID requestId, Actor actor, OnboardingReminderType reminderType);

    /// Begins a step-up verification (such as eHerkenning) against the owner's own request. Produces data without
    /// changing `status`.
    ///
    /// @return the broker entry page's redirect route, relative to the frontend's base URL
    /// @throws SecurityException              when the actor does not own the request
    /// @throws OnboardingNotEditableException when the request is not editable
    String startStepUp(UUID requestId, Actor actor, String validationSource);

    /// Loads the caller's own request and asserts it is editable.
    ///
    /// @throws SecurityException              when the actor does not own the request
    /// @throws OnboardingNotEditableException when the request is not editable
    OnboardingRequest loadEditableOwned(UUID requestId, Actor actor);

    /// Loads the caller's own request for reading.
    ///
    /// @throws SecurityException               when the actor does not own the request
    /// @throws jakarta.ws.rs.NotFoundException when no such request exists
    OnboardingRequest findOwned(UUID requestId, Actor actor);
}
