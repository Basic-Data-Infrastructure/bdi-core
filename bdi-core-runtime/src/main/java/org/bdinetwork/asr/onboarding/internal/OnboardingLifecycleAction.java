package org.bdinetwork.asr.onboarding.internal;

/// The lifecycle verbs of an onboarding request. Each verb names a move a human or system actor may make, and the legal
/// `(from, verb) -> to` topology lives in [OnboardingLifecycle].
///
/// @apiNote Creation into `Created` happens through Intake, which is not a verb and so has no constant here.
public enum OnboardingLifecycleAction {

    /// The applicant's first authenticated read promotes the request past account activation: `Created -> InProgress`.
    activate,

    /// The requestor submits into the review queue: `Created | InProgress | SentBack -> NeedsReview`.
    ///
    /// @apiNote From `SentBack` this reaches the same state as [#resubmit] and runs the same gate. The two stay separate
    ///          verbs because they carry different audit meaning: a first submission and an answer to an
    ///          admin's send-back.
    submit,

    /// An admin hands control back to the requestor: `NeedsReview -> SentBack`.
    sendBack,

    /// The requestor returns the request to the queue: `SentBack -> NeedsReview`.
    resubmit,

    /// An admin accepts the request: `NeedsReview -> Approved`.
    approve,

    /// An admin hard-rejects the request: `NeedsReview -> Declined`. The applicant is not acceptable, and a later
    /// re-application is meant to raise an evaluator warning.
    ///
    /// @apiNote The hard half of the pair [#reject]/[#archive]. Both are the same admin deciding the same request out of
    ///          the same state; they differ only in what a re-application should meet.
    reject,

    /// An admin soft-rejects the request: `NeedsReview -> Archived`. This applicant will not onboard now, for whatever
    /// reason, but may re-apply later with a clean slate.
    ///
    /// @apiNote The soft half of [#reject], and the same shape as [#cancel] — a closing that carries no judgement about
    ///          the applicant — but by the admin rather than the applicant. `Archived` is an end-state: no verb here
    ///          leaves it, so there is deliberately no `unarchive` (COMP-572).
    archive,

    /// A system sweep auto-declines an abandoned request: `Created | InProgress | SentBack -> Declined`.
    expire,

    /// An admission elsewhere takes a rival request's business register identifier, so that request loses: `Created |
    /// InProgress | SentBack | NeedsReview -> Declined`.
    ///
    /// @apiNote Distinct from [#expire] on purpose — abandonment and losing a contested identifier are different
    ///          reasons, and each keeps its own audit trail.
    supersede,

    /// The applicant withdraws their own request from their dashboard: `Created | InProgress | SentBack | NeedsReview
    /// -> Cancelled`.
    ///
    /// @apiNote Reachable only by the request's own applicant, never by an admin. `Cancelled` is terminal, so a fresh
    ///          intake for the same identifier succeeds once a rival request is cancelled.
    cancel
}
