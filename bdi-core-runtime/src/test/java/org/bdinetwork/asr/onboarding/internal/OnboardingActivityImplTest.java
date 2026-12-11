package org.bdinetwork.asr.onboarding.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.common.NameResolution;
import org.bdinetwork.asr.common.SchemeUri;
import org.bdinetwork.asr.onboarding.FakeIdentityResolver;
import org.bdinetwork.asr.onboarding.OnboardingActivity;
import org.bdinetwork.asr.onboarding.OnboardingFixtures;
import org.bdinetwork.asr.onboarding.OnboardingReminderType;
import org.bdinetwork.asr.onboarding.OnboardingTransitions;
import org.bdinetwork.asr.onboarding.dto.OnboardingActivityResp;
import org.bdinetwork.asr.onboarding.dto.RecentActivityResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@Tag("requires-database")
class OnboardingActivityImplTest {

    @Inject
    OnboardingActivity activity;

    @Inject
    OnboardingTransitions transitions;

    @Inject
    FakeIdentityResolver identities;

    @Inject
    OnboardingFixtures fixtures;

    @Inject
    AuditRecorder auditRecorder;

    private final Actor admin = new Actor(UUID.randomUUID());

    @Test
    void listActivity_resolvesActorNamesAndExtractsReminderType() {
        identities.set(admin.sub(), "John Doe");

        var request = fixtures.aRequest().in(Status.NeedsReview);
        transitions.sendReminder(request.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        var history = activity.listActivity(request.id);

        // The newest event is the reminder
        var reminder = history.stream()
                .filter(a -> a.kind().equals("reminder-sent"))
                .findFirst()
                .orElseThrow();

        assertThat(reminder.actorName()).isEqualTo("John Doe");
        assertThat(reminder.actorResolution()).isEqualTo(NameResolution.Known);
        assertThat(reminder.reason()).isEqualTo("activate-account");
    }

    /// A former user has no name to show and a failing identity provider says nothing about whether the actor exists:
    /// the feed carries the resolution and a null name in both, never the raw sub.
    @Test
    void listActivity_ofAnActorThatDoesNotResolve_carriesTheResolutionAndNoName() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        transitions.sendReminder(request.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        var former = reminderOf(request.id);
        assertThat(former.actor()).isEqualTo(admin.sub());
        assertThat(former.actorName()).isNull();
        assertThat(former.actorResolution()).isEqualTo(NameResolution.FormerUser);

        identities.setUnavailable(admin.sub());
        var unavailable = reminderOf(request.id);
        assertThat(unavailable.actorName()).isNull();
        assertThat(unavailable.actorResolution()).isEqualTo(NameResolution.Unavailable);
    }

    @Test
    void listRecentActivity_carriesTheActorsResolution() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        transitions.sendReminder(request.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        identities.set(admin.sub(), "John Doe");
        assertThat(recentReminderOf(request.id).actorName()).isEqualTo("John Doe");
        assertThat(recentReminderOf(request.id).actorResolution()).isEqualTo(NameResolution.Known);

        identities.clear();
        assertThat(recentReminderOf(request.id).actorName()).isNull();
        assertThat(recentReminderOf(request.id).actorResolution()).isEqualTo(NameResolution.FormerUser);

        identities.setUnavailable(admin.sub());
        assertThat(recentReminderOf(request.id).actorName()).isNull();
        assertThat(recentReminderOf(request.id).actorResolution()).isEqualTo(NameResolution.Unavailable);
    }

    /// A failed lookup is not cached, so naming per event would wait out an unreachable identity provider once
    /// per event.
    @Test
    void listActivity_namesEachActorOnce() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        transitions.sendReminder(request.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);
        transitions.sendReminder(request.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);
        identities.setUnavailable(admin.sub());

        var lookupsBefore = identities.resolveCount(admin.sub());
        var history = activity.listActivity(request.id);

        assertThat(history).filteredOn(a -> a.kind().equals("reminder-sent")).hasSize(2)
                .allSatisfy(a -> assertThat(a.actorResolution()).isEqualTo(NameResolution.Unavailable));
        assertThat(identities.resolveCount(admin.sub()) - lookupsBefore)
                .as("two events by one admin cost one lookup").isEqualTo(1);
    }

    /// The feed is trimmed before it is named, so an event that is not shown costs no lookup.
    @Test
    void listRecentActivity_namesOnlyTheEventsItShows() {
        var older = new Actor(UUID.randomUUID());
        var first = fixtures.aRequest().in(Status.NeedsReview);
        var second = fixtures.aRequest().in(Status.NeedsReview);
        transitions.sendReminder(first.id, older, OnboardingReminderType.ACTIVATE_ACCOUNT);
        transitions.sendReminder(second.id, admin, OnboardingReminderType.ACTIVATE_ACCOUNT);

        var recent = activity.listRecentActivity(1);

        assertThat(recent).singleElement().satisfies(row -> {
            assertThat(row.requestId()).isEqualTo(second.id);
            assertThat(row.actor()).isEqualTo(admin.sub());
        });
        assertThat(identities.resolveCount(older.sub())).as("the trimmed event's actor is never looked up").isZero();
    }

    private OnboardingActivityResp reminderOf(UUID requestId) {
        return activity.listActivity(requestId).stream().filter(a -> a.kind().equals("reminder-sent")).findFirst()
                .orElseThrow();
    }

    private RecentActivityResp recentReminderOf(UUID requestId) {
        return activity.listRecentActivity(100).stream()
                .filter(a -> a.requestId().equals(requestId) && a.kind().equals("reminder-sent")).findFirst()
                .orElseThrow();
    }

    /// A seeded request is written as `Added` with its own snapshot (`status`, no `to`). A decided snapshot reads as
    /// the request's creation by the entry's own actor, never as the snapshot's status: that would show an approval,
    /// decline or send-back nobody performed.
    @Test
    void listActivity_ofASeededDecidedSnapshot_isCreatedWithTheEntrysActor() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Added, Map.of("legalName", "X", "status", "Approved"));

        var history = activity.listActivity(request.id);
        var seeded = history.stream().filter(a -> admin.sub().equals(a.actor())).toList();

        assertThat(seeded).singleElement().satisfies(event -> {
            assertThat(event.kind()).isEqualTo("created");
            assertThat(event.reason()).isNull();
        });
        assertThat(history).noneMatch(a -> a.kind().equals("approved"));
    }

    /// The dev seed writes a decline's reason under `reason` rather than the listener's `note`; the feed must still
    /// show it instead of a bare "Declined".
    @Test
    void listActivity_ofAStatusChangeWithAReasonInsteadOfANote_carriesThatReason() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified,
                Map.of("field", "status", "from", "NeedsReview", "to", "Declined", "reason", "Sanction List"));

        var declined = activity.listActivity(request.id).stream()
                .filter(a -> a.kind().equals("declined")).findFirst().orElseThrow();

        assertThat(declined.reason()).isEqualTo("Sanction List");
    }

    @Test
    void listActivity_ofAStatusChangeWithBothNoteAndReason_prefersTheNote() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified,
                Map.of("from", "NeedsReview", "to", "Declined", "note", "From the listener", "reason", "Other"));

        var declined = activity.listActivity(request.id).stream()
                .filter(a -> a.kind().equals("declined")).findFirst().orElseThrow();

        assertThat(declined.reason()).isEqualTo("From the listener");
    }

    /// A status change whose reason was written only to the audit row's own `reason` column still shows it.
    @Test
    void listActivity_ofAStatusChangeWithOnlyTheReasonColumn_carriesThatReason() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, "From the column",
                Map.of("from", "NeedsReview", "to", "Declined"));

        var declined = activity.listActivity(request.id).stream()
                .filter(a -> a.kind().equals("declined")).findFirst().orElseThrow();

        assertThat(declined.reason()).isEqualTo("From the column");
    }

    /// The column outranks the payload's `reason`: it is the audit row's own record of why, the payload field a seed's.
    @Test
    void listActivity_ofAStatusChangeWithTheReasonColumnAndAPayloadReason_prefersTheColumn() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, "From the column",
                Map.of("from", "NeedsReview", "to", "Declined", "reason", "From the payload"));

        var declined = activity.listActivity(request.id).stream()
                .filter(a -> a.kind().equals("declined")).findFirst().orElseThrow();

        assertThat(declined.reason()).isEqualTo("From the column");
    }

    /// A seeded snapshot in an intake status reads as that intake, the same kind a real intake's `to` yields.
    @Test
    void listActivity_ofASeededIntakeSnapshot_isThatIntake() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Added, Map.of("legalName", "X", "status", "NeedsReview"));

        var seeded = activity.listActivity(request.id).stream().filter(a -> admin.sub().equals(a.actor())).toList();

        assertThat(seeded).singleElement().satisfies(event -> assertThat(event.kind()).isEqualTo("needs-review"));
    }

    @Test
    void listRecentActivity_ofASeededSnapshotPayload_isCreated() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Added, Map.of("legalName", "X", "status", "Approved"));

        var kinds = activity.listRecentActivity(500).stream()
                .filter(a -> a.requestId().equals(request.id)).map(a -> a.kind()).toList();

        assertThat(kinds).contains("created").doesNotContain("approved");
    }

    /// Reminders are only ever written as `Modified`, so an `Added` row is never read as one.
    @Test
    void listActivity_ofAnAddedEmptyPayload_isUnknownNotReminderSent() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Added, Map.of());

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown").doesNotContain("reminder-sent");
    }

    @Test
    void listActivity_ofAnAddedReminderTypePayload_isUnknownNotReminderSent() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Added, Map.of("reminderType", "activate-account"));

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown").doesNotContain("reminder-sent");
    }

    /// A null or non-text `to` would make `kebabCase`/`convertValue` throw and fail the whole feed; it must
    /// fall through.
    @Test
    void listActivity_ofANullTo_isUnknownAndDoesNotFailTheFeed() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        var payload = new HashMap<String, Object>();
        payload.put("to", null);
        recordRequestEntry(request.id, Action.Modified, payload);

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown");
    }

    @Test
    void listActivity_ofANonTextTo_isUnknownAndDoesNotFailTheFeed() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, Map.of("to", 5));

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown");
    }

    @Test
    void listActivity_ofAModifiedStatusPayload_isUnknown() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, Map.of("status", "Approved"));

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown").doesNotContain("approved");
    }

    @Test
    void listActivity_ofANullReminderType_isUnknownNotReminderSent() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        var payload = new HashMap<String, Object>();
        payload.put("reminderType", null);
        recordRequestEntry(request.id, Action.Modified, payload);

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown").doesNotContain("reminder-sent");
    }

    /// A non-text `reminderType` would make `convertValue` throw and fail the whole feed; it must fall through.
    @Test
    void listActivity_ofANonTextReminderType_isUnknownAndDoesNotFailTheFeed() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, Map.of("reminderType", Map.of("nested", 1)));

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown").doesNotContain("reminder-sent");
    }

    @Test
    void listActivity_ofAReminderTypePayload_isReminderSentWithItsReason() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, Map.of("reminderType", "activate-account"));

        var reminder = activity.listActivity(request.id).stream()
                .filter(a -> a.kind().equals("reminder-sent")).findFirst().orElseThrow();

        assertThat(reminder.reason()).isEqualTo("activate-account");
    }

    @Test
    void listActivity_ofAnEmptyPayload_isReminderSentWithoutAReason() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, Map.of());

        var reminder = activity.listActivity(request.id).stream()
                .filter(a -> a.kind().equals("reminder-sent")).findFirst().orElseThrow();

        assertThat(reminder.reason()).isNull();
    }

    @Test
    void listActivity_ofAnUnrecognisedPayload_isUnknownNotReminderSent() {
        var request = fixtures.aRequest().in(Status.NeedsReview);
        recordRequestEntry(request.id, Action.Modified, Map.of("foo", 1));

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind()).toList();

        assertThat(kinds).contains("unknown").doesNotContain("reminder-sent");
    }

    private void recordRequestEntry(UUID requestId, Action action, Object payload) {
        recordRequestEntry(requestId, action, null, payload);
    }

    private void recordRequestEntry(UUID requestId, Action action, @Nullable String reason, Object payload) {
        QuarkusTransaction.requiringNew().run(() -> auditRecorder.record("OnboardingRequest",
                requestId.toString(), action, admin.sub().toString(), reason, payload));
    }

    @Test
    void listActivity_mapsIdentifierPayloadToKindAndOmitsUnknownTargets() {
        var number = "0644998352";
        var request = fixtures.aRequest().country("BE")
                .identifier(new SchemeUri("urn:iso6523:0208"), number, AttributeWithEvidence.Status.Pending)
                .withoutRegisterExtract().in(Status.NeedsReview);
        var identifierId = request.legalEntityIdentifiersViaJoin().iterator().next().id.toString();
        for (var to : new String[] { "Verified", "Rejected", "Expired" }) {
            QuarkusTransaction.requiringNew().run(() -> auditRecorder.record("LegalEntityIdentifier", identifierId,
                    Action.Modified, admin.sub().toString(), null,
                    new EvidenceService.StatusChange("validationStatus", "Pending", to)));
        }

        var kinds = activity.listActivity(request.id).stream().map(a -> a.kind())
                .filter(kind -> kind.startsWith("identifier-")).toList();

        assertThat(kinds).containsExactlyInAnyOrder("identifier-verified", "identifier-rejected");
    }

    @Test
    void listActivity_omitsAnIdentifierEntryThatIsNotAModification() {
        var request = fixtures.aRequest().in(Status.NeedsReview);

        recordIdentifierEntry(Action.Added, verdict(request.id, "Verified"));

        assertThat(identifierEvents(request.id)).isEmpty();
    }

    @Test
    void listActivity_omitsAnIdentifierEntryWithoutATargetStatus() {
        var request = fixtures.aRequest().in(Status.NeedsReview);

        recordIdentifierEntry(Action.Modified, Map.of("requestId", request.id, "label", "KBO 0644998352"));

        assertThat(identifierEvents(request.id)).isEmpty();
    }

    @Test
    void listActivity_omitsAnIdentifierEntryTargetingAnotherStatus() {
        var request = fixtures.aRequest().in(Status.NeedsReview);

        recordIdentifierEntry(Action.Modified, verdict(request.id, "Expired"));

        assertThat(identifierEvents(request.id)).isEmpty();
    }

    @Test
    void listActivity_omitsAnIdentifierVerdictThatCarriesNoLabel() {
        var request = fixtures.aRequest().in(Status.NeedsReview);

        recordIdentifierEntry(Action.Modified,
                Map.of("field", "validationStatus", "from", "Pending", "to", "Verified", "requestId", request.id));

        assertThat(identifierEvents(request.id)).isEmpty();
    }

    @Test
    void listActivity_readsAVerdictOfAnIdentifierTheRequestNoLongerHolds() {
        var request = fixtures.aRequest().in(Status.NeedsReview);

        recordIdentifierEntry(Action.Modified, verdict(request.id, "Verified"));

        assertThat(identifierEvents(request.id)).containsExactly("identifier-verified");
    }

    private static Map<String, Object> verdict(UUID requestId, String to) {
        return Map.of("field", "validationStatus", "from", "Pending", "to", to, "requestId", requestId, "label",
                "KBO 0644998352");
    }

    /// Writes an identifier audit entry under an identifier id the request does not hold, so only its own payload can
    /// make it reachable.
    private void recordIdentifierEntry(Action action, Object payload) {
        QuarkusTransaction.requiringNew().run(() -> auditRecorder.record("LegalEntityIdentifier",
                UUID.randomUUID().toString(), action, admin.sub().toString(), null, payload));
    }

    private List<String> identifierEvents(UUID requestId) {
        return activity.listActivity(requestId).stream().map(a -> a.kind())
                .filter(kind -> kind.startsWith("identifier-"))
                .toList();
    }
}
