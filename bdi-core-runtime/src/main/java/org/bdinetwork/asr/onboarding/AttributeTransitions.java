package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bdinetwork.asr.attribute.AttributeLifecycleAction;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.exceptions.DecisionOverrideBlockedException;
import org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException;
import org.bdinetwork.asr.onboarding.exceptions.OverrideReasonRequiredException;
import org.jspecify.annotations.Nullable;

/// The onboarding module's attribute-lifecycle seam: the manual verify/reject transitions of an attribute's validation
/// status, judged by the AttributeLifecycle policy and recorded on the audit trail. Both verbs require the request to
/// still be open.
///
/// @apiNote Callers inject this interface rather than the implementation hidden in `onboarding.internal`.
///          Evidence-status transitions live behind the evidence seam instead. An approved request's attributes are a
///          Participant's, and this surface stops writing them once the decision lands (ADR-00031).
public interface AttributeTransitions {

    /// Transitions an identifier's validation status according to the attribute lifecycle, recording `reason` on the
    /// audit trail.
    ///
    /// @throws jakarta.ws.rs.NotFoundException when the identifier is not found in the given request
    /// @throws OnboardingNotEditableException  when the request has reached a terminal state
    void transitionIdentifier(
            UUID requestId,
            UUID identifierId,
            AttributeLifecycleAction action,
            String reason,
            Actor actor);

    /// Records the reviewing admin's answer to one of the request's declared acceptance decisions — the four
    /// [org.bdinetwork.asr.onboarding.BooleanAttributeId] entries a country's evaluator declares. The answer is the
    /// decision attribute's own validation status, so there is no second store: verifying a decision is verifying its
    /// attribute.
    ///
    /// Revisable, unlike every other attribute this seam writes: an admin reviewing a request over several sittings may
    /// change her mind, and the later answer replaces the earlier one on the same row (COMP-896). The table keeps no
    /// answer history — the activity trail does. Re-affirming the answer already standing is accepted and changes
    /// nothing, so it leaves no second entry on the trail.
    ///
    /// Every answer carries a `reason`, which the audit record keeps. An answer against the decision's advice
    /// ([Evaluation#rollupOf]) is an override, which also records the checks it overrode: a verify while the advice is
    /// not [org.bdinetwork.asr.common.Rollup#GREEN], or a reject while it is. A verify is also bounded like approve:
    /// each not-good backing check must be one the country's override ceiling admits
    /// ([Evaluation#overridableAtApproval]). A decision with no backing check has no advice, so no answer overrides it.
    ///
    /// @apiNote An identifier's verification stays one-way; only the admin's own working judgement is revisable — the
    ///          signed Terms and Conditions included, which is answered here as `terms-and-conditions-accepted`. See
    ///          [org.bdinetwork.asr.attribute.AttributeLifecycle]. The ceiling does not bound a reject.
    /// @param reason the admin's reason for the answer; the audit trail records it on every answer
    /// @throws jakarta.ws.rs.NotFoundException  when the request is unknown, or its resolved evaluator declares no
    ///                                          decision with that id
    /// @throws OnboardingNotEditableException   when the request has reached a terminal state
    /// @throws DecisionOverrideBlockedException when a verify meets a not-good check the override ceiling does not admit
    /// @throws OverrideReasonRequiredException  when the answer overrides the advice and `reason` is null or blank
    void transitionDecision(
            UUID requestId,
            String decisionId,
            AttributeLifecycleAction action,
            @Nullable String reason,
            Actor actor);

    /// Returns the request's acceptance decisions by decision id, for a reader rendering the decision panel. From
    /// submit on every declared decision holds a row, so an unanswered one reads `Pending`; before submit only the row a
    /// signature wrote exists, a decision without a row is absent, and the caller decides how that reads.
    ///
    /// @apiNote A read on a transitions seam, because a decision's answer *is* the validation status this seam writes —
    ///          splitting it onto a second interface would only hide that.
    /// @throws jakarta.ws.rs.NotFoundException when no live request with that id exists
    Map<String, AttributeWithEvidence.Status> decisionAnswers(UUID requestId);

    /// The audit trail's entity type for a decision answer, keyed by the owning request's id — so a request's activity
    /// feed reads its answer history with one query, without the request's own entity type carrying a second
    /// payload shape.
    String DECISION_AUDIT_ENTITY_TYPE = "OnboardingDecisionAnswer";

    /// One audited decision answer: which decision was answered, the validation status it moved between, and — for an
    /// answer against the decision's advice — the reason and the checks it overrode.
    ///
    /// @param reason             the admin's reason for an answer against the advice; null for every other answer
    /// @param overriddenCheckIds the not-good backing checks a verify against the advice overrode, in the decision's own
    ///                           order; empty for every other answer
    /// @param verdictReason      the reason the admin gave for the answer, override or not; null on an answer that
    ///                           carries none, such as one an approve filled in
    record DecisionAnswer(
            String decisionId,
            String from,
            String to,
            @Nullable String reason,
            List<String> overriddenCheckIds,
            @Nullable String verdictReason) {

        /// An answer whose only reason is the override's own, as an approve records when it fills a decision in.
        public DecisionAnswer(
                String decisionId,
                String from,
                String to,
                @Nullable String reason,
                List<String> overriddenCheckIds) {
            this(decisionId, from, to, reason, overriddenCheckIds, reason);
        }

        /// Defaults an absent `overriddenCheckIds` to empty.
        ///
        /// @implNote A deserialization path: the audit trail is append-only, and rows written before the field existed
        ///           carry no such key. Nothing that constructs a DecisionAnswer in code passes null.
        public DecisionAnswer {
            overriddenCheckIds = overriddenCheckIds == null ? List.of() : List.copyOf(overriddenCheckIds);
        }

        /// The activity feed's `kind` for this answer: `decision-verified` or `decision-rejected`.
        public String kind() {
            return "decision-" + to.toLowerCase(Locale.ROOT);
        }
    }
}
