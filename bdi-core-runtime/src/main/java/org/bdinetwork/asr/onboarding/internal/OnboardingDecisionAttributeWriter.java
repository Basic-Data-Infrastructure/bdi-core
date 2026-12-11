package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.Set;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.jspecify.annotations.Nullable;

/// The lifecycle writes on a request's decision rows, visible to this package alone: [OnboardingTransitionsImpl] opens
/// them at submit and fills them at approve through these verbs, and knows nothing else about how they are stored.
///
/// @apiNote Package-private on purpose: no caller outside this package can open or fill a decision row. The admin's own
///          per-decision answer moves the same rows through
///          [org.bdinetwork.asr.onboarding.AttributeTransitions#transitionDecision].
interface OnboardingDecisionAttributeWriter {

    /// Opens one `Pending` decision row, live on `request`, for every one of `declaredDecisionIds` the request does not
    /// hold a row for yet, attributed to `actor`. A decision that already has one — answered or not — keeps it, so a
    /// request submitted again after a send-back keeps the rows and answers it has.
    ///
    /// @apiNote Joins the caller's transaction rather than opening one; called from `submit` and `resubmit`. Their
    ///          from-state guard is an in-memory status check under no lock or version, so two concurrent submits of the
    ///          same request can both pass it and both insert. The partial unique index
    ///          `uq_onboarding_decision_attribute_live` is what turns that double submit into a failure instead of a
    ///          duplicate: the loser's transaction dies at flush or commit, unmapped and not retried.
    void openPendingDecisions(OnboardingRequest request, Set<String> declaredDecisionIds, Actor actor);

    /// Moves every decision in `declared` whose row is still `Pending` to `Verified`, attributed to `actor`: "no
    /// explicit answer reads as Yes on Accept". A decision already answered, Yes or No, is left untouched, and no row is
    /// created — a decision without one stays without one. A filled decision whose advice is not
    /// [org.bdinetwork.asr.common.Rollup#GREEN] is an override, audited with `reason` and its not-good checks.
    ///
    /// @apiNote Joins the caller's transaction rather than opening one; called only from `approve`, which has locked the
    ///          request before this runs. The admin's answer takes the same lock, so an answer either commits before the
    ///          fill reads its row, which then stays as answered, or waits and is refused once the approve commits.
    ///          Moves only decision rows — never an identifier's or a signed T&C's `validationStatus`.
    /// @param declared the advice of every decision the approve promotes, read inside the approve
    /// @param reason   the approve's own reason, or null when the admin gave none
    /// @throws org.bdinetwork.asr.onboarding.exceptions.OverrideReasonRequiredException when a decision to fill is an
    ///                                                                                  override and `reason` is null or
    ///                                                                                  blank, naming every such
    ///                                                                                  decision; nothing is filled
    void fillUnansweredDecisions(
            OnboardingRequest request,
            List<DecisionAdvice> declared,
            @Nullable String reason,
            Actor actor);
}
