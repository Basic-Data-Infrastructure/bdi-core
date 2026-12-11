package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.AccountOrigin;
import org.bdinetwork.asr.onboarding.dto.CheckOverrideReq;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.jspecify.annotations.Nullable;

/// An event fired whenever an onboarding request changes its lifecycle state — and, with a same `from`/`to` and a
/// [#marker], for the marker/lifecycle verbs (delete, flag, unflag) that leave `status` untouched but still belong on
/// the audit and activity feeds (COMP-424).
///
/// @apiNote An `AFTER_SUCCESS` observer reads `newlyCreatedAccountSub` and `accountOrigin` and sends the invited
///          applicant's invitation mail after the commit, outside the transaction (TDR-CORE-0076).
/// @param from                   the previous status; null for the initial intake
/// @param actor                  the identity performing the transition; null for intake and scheduled tasks
/// @param note                   the decision note, such as a rejection reason or a send-back instruction; null when the
///                               transition carries none
/// @param appliedOverrides       the per-check overrides applied with an `approve` decision, empty for every other
///                               transition; recorded for audit rather than kept as standing state
/// @param newlyCreatedAccountSub the Keycloak `sub` of an account this intake created or re-invited; null when the
///                               account was reused or the transition is not an intake
/// @param accountOrigin          who set the intake in motion, an administrator or the applicant themselves; null when
///                               the transition is not an intake
/// @param overriddenDecisions    the top-level onboarding decisions the admin answered against the backend's own
///                               suggestion (COMP-681), empty for every transition that is not an Accept or a Reject
/// @param marker                 which marker/lifecycle verb fired this event — `"deleted"`, `"flagged"` or
///                               `"unflagged"` — when `from == to` carries no other way to tell the acts apart; null for
///                               a real status transition, which archiving became in COMP-572
public record OnboardingStatusChangedEvent(
        OnboardingRequest request,
        @Nullable Status from,
        Status to,
        @Nullable Actor actor,
        @Nullable String note,
        List<CheckOverrideReq> appliedOverrides,
        @Nullable UUID newlyCreatedAccountSub,
        @Nullable AccountOrigin accountOrigin,
        @Nullable String marker,
        List<AcceptedDecision> overriddenDecisions) {

    /// Creates an event for a transition that answers no top-level decision — every verb but Accept and Reject.
    public OnboardingStatusChangedEvent(
            OnboardingRequest request,
            @Nullable Status from,
            Status to,
            @Nullable Actor actor,
            @Nullable String note,
            List<CheckOverrideReq> appliedOverrides,
            @Nullable UUID newlyCreatedAccountSub,
            @Nullable AccountOrigin accountOrigin,
            @Nullable String marker) {
        this(request, from, to, actor, note, appliedOverrides, newlyCreatedAccountSub, accountOrigin, marker,
                List.of());
    }

    /// Creates an event for a transition that carries overrides but no freshly created account.
    public OnboardingStatusChangedEvent(
            OnboardingRequest request,
            @Nullable Status from,
            Status to,
            @Nullable Actor actor,
            @Nullable String note,
            List<CheckOverrideReq> appliedOverrides) {
        this(request, from, to, actor, note, appliedOverrides, null, null, null);
    }

    /// Creates an event for a transition that carries neither overrides nor a freshly created account.
    public OnboardingStatusChangedEvent(
            OnboardingRequest request,
            @Nullable Status from,
            Status to,
            @Nullable Actor actor,
            @Nullable String note) {
        this(request, from, to, actor, note, List.of(), null, null, null);
    }

    /// Creates an event for a marker/lifecycle verb (COMP-424): `status` never moves, and `marker` is what tells this
    /// act apart from every other same-status act on the audit and activity feeds.
    public OnboardingStatusChangedEvent(
            OnboardingRequest request,
            Status status,
            @Nullable Actor actor,
            @Nullable String note,
            String marker) {
        this(request, status, status, actor, note, List.of(), null, null, marker);
    }

    /// This same event, additionally naming the top-level decisions the admin answered against the backend's
    /// suggestion. Every other component is carried over unchanged.
    ///
    /// @apiNote A decision act builds its event through the shorter constructor that states its own intent and then
    ///          derives here, rather than spelling out all ten components and communicating "nothing to say" by a
    ///          literal `null` in a position a reader has to count out.
    public OnboardingStatusChangedEvent withOverriddenDecisions(List<AcceptedDecision> overriddenDecisions) {
        return new OnboardingStatusChangedEvent(request, from, to, actor, note, appliedOverrides,
                newlyCreatedAccountSub, accountOrigin, marker, overriddenDecisions);
    }
}
