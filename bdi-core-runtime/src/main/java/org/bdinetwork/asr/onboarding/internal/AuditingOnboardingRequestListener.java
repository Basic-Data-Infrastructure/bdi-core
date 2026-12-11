package org.bdinetwork.asr.onboarding.internal;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.jspecify.annotations.Nullable;

/// An observer that records every onboarding request state change to the append-only audit trail. It runs after the
/// transition commits, in a new transaction of its own.
@ApplicationScoped
public class AuditingOnboardingRequestListener {

    private static final String ENTITY_TYPE = "OnboardingRequest";

    private final AuditRecorder auditRecorder;

    @Inject
    public AuditingOnboardingRequestListener(AuditRecorder auditRecorder) {
        this.auditRecorder = auditRecorder;
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void onStatusChanged(@Observes(during = TransactionPhase.AFTER_SUCCESS) OnboardingStatusChangedEvent event) {
        var request = event.request();
        var from = event.from();
        var to = event.to();
        var actor = event.actor();
        var note = event.note();

        Action action = (from == null) ? Action.Added : Action.Modified;
        String actorSub = (actor != null) ? actor.sub().toString() : null;
        var overrides = event.appliedOverrides().stream()
                .map(override -> new Override(override.checkId(), override.reason())).toList();
        var overriddenDecisions = event.overriddenDecisions().stream()
                .map(AuditingOnboardingRequestListener::describe).toList();

        auditRecorder.record(ENTITY_TYPE, request.id.toString(), action, actorSub, note,
                new StatusChange(from != null ? from.name() : null, to.name(), note, overrides, event.marker(),
                        overriddenDecisions));
    }

    /// Records a reminder sent to the applicant, with the acting admin and the current time (the audit record's
    /// own timestamp).
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void onReminderSent(@Observes(during = TransactionPhase.AFTER_SUCCESS) OnboardingReminderSentEvent event) {
        var request = event.request();
        var actorSub = event.actor().sub().toString();
        auditRecorder.record(ENTITY_TYPE, request.id.toString(), Action.Modified, actorSub, null,
                new ReminderSent(event.reminderType().kebab()));
    }

    /// The audit payload of a reminder sent to the applicant.
    ///
    /// @param reminderType the type of reminder sent (e.g. "activate-account")
    public record ReminderSent(String reminderType) {
    }

    /// The audit payload of one onboarding status change — or, when `marker` is set, a same-status marker/lifecycle act
    /// (delete/flag/unflag, COMP-424) that a reader tells apart from a real transition, and from one another, by
    /// `marker` alone: `from == to` (as strings) for every one of them.
    ///
    /// @param from                the previous status, null for intake
    /// @param note                a reject or send-back note, the admin's approve reason, or a flag/unflag reason
    /// @param overrides           the per-check overrides an `approve` decision applied; empty for every other
    ///                            transition
    /// @param marker              `"deleted"`, `"flagged"`, `"unflagged"`, or null for a real status transition.
    ///                            Historical rows also carry `"archived"` and `"unarchived"`: COMP-572 turned archiving
    ///                            into a real transition, so nothing emits those two any more, but the audit trail is
    ///                            append-only and keeps them.
    /// @param overriddenDecisions the top-level decisions the admin answered against the backend's suggestion; empty for
    ///                            every transition that is not an Accept or a Reject. Historical rows predating COMP-681
    ///                            carry no such field at all, so a reader deserializes it as empty.
    public record StatusChange(
            @Nullable String from,
            String to,
            @Nullable String note,
            List<Override> overrides,
            @Nullable String marker,
            List<OverriddenDecision> overriddenDecisions) {

        /// Defaults an absent `overriddenDecisions` to empty.
        ///
        /// This is a deserialization path, not dead defensiveness: the audit trail is append-only, and
        /// [OnboardingActivityImpl] reads every historical row back through this record — including the ones written
        /// before the field existed, which carry no such key. Nothing that constructs a StatusChange in code
        /// passes null.
        public StatusChange {
            overriddenDecisions = overriddenDecisions == null ? List.of() : overriddenDecisions;
        }
    }

    /// One top-level onboarding decision the admin accepted despite a negative suggestion: the decision, what the
    /// backend suggested, and which of its checks were not good at that moment (COMP-681).
    public record OverriddenDecision(
            String decisionId,
            @Nullable String suggestedRollup,
            List<String> notGoodCheckIds) {
    }

    private static OverriddenDecision describe(AcceptedDecision accepted) {
        var suggested = accepted.suggestedRollup();
        return new OverriddenDecision(accepted.decisionId(), suggested == null ? null : suggested.name(),
                accepted.notGoodCheckIds());
    }

    /// One applied approve override in the audit trail: the overridden check id and the admin's reason.
    public record Override(String checkId, @Nullable String reason) {
    }
}
