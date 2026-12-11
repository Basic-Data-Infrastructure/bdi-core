package org.bdinetwork.asr.onboarding.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecords;
import org.bdinetwork.asr.audit.dto.AuditEntryResp;
import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.common.NameResolution;
import org.bdinetwork.asr.common.ResolvedName;
import org.bdinetwork.asr.common.SchemeDisplay;
import org.bdinetwork.asr.onboarding.AttributeTransitions;
import org.bdinetwork.asr.onboarding.OnboardingActivity;
import org.bdinetwork.asr.onboarding.dto.OnboardingActivityResp;
import org.bdinetwork.asr.onboarding.dto.RecentActivityResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingNoteRepository;
import org.bdinetwork.asr.onboarding.internal.persistence.OnboardingRequestRepository;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.narayana.jta.QuarkusTransaction;

/// Default [OnboardingActivity]: reads [AuditRecords] for the "OnboardingRequest" entity and
/// [OnboardingNoteRepository] for the request's notes, mapping each onto one [OnboardingActivityResp] and merging the
/// two by timestamp, newest first.
///
/// @implNote Each "OnboardingRequest" payload shape is classified by positive evidence, in this order:
///           [AuditingOnboardingRequestListener.StatusChange] (carries a textual `to`);
///           [AuditingOnboardingRequestListener.ReminderSent] (action `Modified`, carries a textual `reminderType`, or
///           is `{}` on legacy rows); a seeded creation (action `Added`, carries a textual `status`, no `to`) -> the
///           kebab-cased status when it is an intake status (`Created`, `InProgress`, `NeedsReview`), else `created`,
///           because no decision into that status was ever performed; anything else is logged at WARN (once per audit
///           row, for a bounded number of rows) and reported as `unknown`, never guessed to be a reminder.
@ApplicationScoped
public class OnboardingActivityImpl implements OnboardingActivity {

    /// The outcomes of a completed eHerkenning step-up the feed has a kind for; the producer's payload
    /// is `EHerkenningStepUpOutcomes.StepUpAudit`.
    private static final Set<String> EHERKENNING_OUTCOMES = Set.of("verified", "mismatch");

    private static final Logger LOG = Logger.getLogger(OnboardingActivityImpl.class);

    /// How many unrecognised audit rows [#warnedUnknownEntries] remembers before it forgets the oldest.
    private static final int WARNED_UNKNOWN_ENTRIES_CAP = 1024;

    /// The statuses a seeded snapshot can hold that an intake itself reaches, so the seed's row reads as that intake. A
    /// seeded snapshot in any other (decided) status reads as `created`.
    private static final Set<String> SEEDED_INTAKE_STATUSES = Set.of("Created", "InProgress", "NeedsReview");

    /// The ids of the unrecognised "OnboardingRequest" audit rows already logged, so each is warned about once rather
    /// than on every feed read that includes it. Capped, oldest forgotten first, so a bad backfill cannot grow it for
    /// the life of the process; a forgotten row is merely warned about again.
    private final Set<UUID> warnedUnknownEntries = Collections.synchronizedSet(Collections.newSetFromMap(
            new LinkedHashMap<UUID, Boolean>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > WARNED_UNKNOWN_ENTRIES_CAP;
                }
            }));

    private static final String ENTITY_TYPE = "OnboardingRequest";

    /// [org.bdinetwork.asr.attribute.internal.EvidenceServiceImpl]'s own audit entity type — distinct from
    /// [#ENTITY_TYPE], so an evidence verdict (approve/reject/expire) and an applicant upload are written against the
    /// evidence's own id, never the owning request's. {@link #listActivity} folds both in by timestamp so a verdict is
    /// visible on the request's own feed without the request's entity type changing.
    private static final String EVIDENCE_ENTITY_TYPE = "Evidence";

    /// The audit entity type a decision answer is recorded under, keyed by the owning request's id rather than the
    /// answer row's — so {@link #listActivity} folds the request's answer history in with one query, and
    /// [#ENTITY_TYPE] keeps only the request's own payload shapes (status change, reminder, seeded snapshot).
    private static final String DECISION_ENTITY_TYPE = AttributeTransitions.DECISION_AUDIT_ENTITY_TYPE;

    /// The audit entity type of a stored document, keyed by the document's id; a read is recorded as `Viewed`.
    private static final String DOCUMENT_ENTITY_TYPE = "Document";

    /// The audit entity type of an identifier, keyed by the identifier's id; a verify or reject is a `Modified` entry
    /// carrying an [IdentifierVerdict] on `validationStatus`.
    private static final String IDENTIFIER_ENTITY_TYPE = IdentifierVerdict.ENTITY_TYPE;

    private static final SchemeDisplay SCHEME_DISPLAY = SchemeDisplay.defaults();

    /// The zone whose calendar day separates one `document-viewed` entry from the next.
    private static final ZoneId READ_DAY_ZONE = ZoneId.of("Europe/Amsterdam");

    private final OnboardingRequestRepository requests;
    private final AuditRecords auditRecords;
    private final EvidenceService evidences;
    private final OnboardingNoteRepository notes;
    private final ObjectMapper objectMapper;
    private final IdentityResolver identities;

    OnboardingActivityImpl(
            OnboardingRequestRepository requests,
            AuditRecords auditRecords,
            EvidenceService evidences,
            OnboardingNoteRepository notes,
            ObjectMapper objectMapper,
            IdentityResolver identities) {
        this.requests = requests;
        this.auditRecords = auditRecords;
        this.evidences = evidences;
        this.notes = notes;
        this.objectMapper = objectMapper;
        this.identities = identities;
    }

    @Override
    public List<OnboardingActivityResp> listActivity(UUID requestId) {
        var events = QuarkusTransaction.joiningExisting().call(() -> eventsOf(requestId));
        var names = namesOf(events);
        return events.stream().sorted(Comparator.comparing(EventCore::occurredAt).reversed())
                .map(event -> event.toResp(nameIn(names, event.actor()))).toList();
    }

    /// Every event of the request, its actors not yet named.
    private List<EventCore> eventsOf(UUID requestId) {
        var request = load(requestId);

        var events = new ArrayList<EventCore>();
        for (var entry : auditRecords.listForEntity(ENTITY_TYPE, requestId.toString())) {
            toActivity(entry).ifPresent(events::add);
        }
        for (var entry : auditRecords.listForEntities(EVIDENCE_ENTITY_TYPE, evidenceIdsOf(request))) {
            toEvidenceActivity(entry).ifPresent(events::add);
        }
        events.addAll(documentViews(request));
        var identifierLabels = new HashMap<String, String>();
        for (var identifier : request.legalEntityIdentifiersViaJoin()) {
            identifierLabels.put(identifier.id.toString(), SCHEME_DISPLAY.label(identifier.identifierUri));
        }
        for (var entry : auditRecords.listForEntityTypeByPayloadRequestId(IDENTIFIER_ENTITY_TYPE, requestId)) {
            toIdentifierActivity(entry, null).ifPresent(events::add);
        }
        for (var entry : auditRecords.listForEntities(IDENTIFIER_ENTITY_TYPE, List.copyOf(identifierLabels.keySet()))) {
            if (!hasRequestId(entry)) {
                toIdentifierActivity(entry, identifierLabels.get(entry.entityKey())).ifPresent(events::add);
            }
        }
        for (var entry : auditRecords.listForEntity(DECISION_ENTITY_TYPE, requestId.toString())) {
            toDecisionActivity(entry).ifPresent(events::add);
        }
        for (var note : notes.listByRequestNewestFirst(requestId)) {
            events.add(new EventCore("note-added", note.createdBy, note.createdAt, note.text));
        }
        return events;
    }

    /// Every evidence id this request carries — across its identifiers, its signed Terms and Conditions, if any, and
    /// its judgement attributes — as strings, matching how `AuditRecord.entityKey` stores an evidence id.
    private static List<String> evidenceIdsOf(OnboardingRequest request) {
        var ids = new ArrayList<String>();
        for (var identifier : request.legalEntityIdentifiersViaJoin()) {
            for (var evidence : identifier.getEvidences()) {
                ids.add(evidence.id.toString());
            }
        }
        var signed = request.termsAndConditionsSigned();
        if (signed != null) {
            for (var evidence : signed.getEvidences()) {
                ids.add(evidence.id.toString());
            }
        }
        var judgements = request.decisionAttributes == null ? List.<OnboardingDecisionAttribute>of()
                : request.decisionAttributes.stream().map(join -> join.onboardingDecisionAttribute)
                        .filter(attribute -> attribute.judgement && !attribute.deleted).toList();
        for (var judgement : judgements) {
            for (var evidence : judgement.getEvidences()) {
                ids.add(evidence.id.toString());
            }
        }
        return ids;
    }

    /// The reads that belong to this request, one entry per reader, document and Europe/Amsterdam calendar day, stamped
    /// with the latest read of that group.
    private List<EventCore> documentViews(OnboardingRequest request) {
        var evidenceIds = evidenceIdsOf(request).stream().map(UUID::fromString).collect(Collectors.toSet());
        var linkedEvidence = evidences.evidenceIdsByDocument(evidenceIds);
        var documentIds = linkedEvidence.keySet().stream().map(UUID::toString).toList();
        var groups = new LinkedHashMap<ReadGroup, List<AuditEntryResp>>();
        for (var entry : auditRecords.listForEntities(DOCUMENT_ENTITY_TYPE, documentIds)) {
            if (entry.action() != Action.Viewed || !belongsTo(entry, evidenceIds, linkedEvidence)) {
                continue;
            }
            var day = entry.createdAt().atZone(READ_DAY_ZONE).toLocalDate();
            groups.computeIfAbsent(new ReadGroup(entry.performedBy(), entry.entityKey(), day), key -> new ArrayList<>())
                    .add(entry);
        }
        var views = new ArrayList<EventCore>();
        for (var reads : groups.values()) {
            var latest = reads.stream().max(Comparator.comparing(AuditEntryResp::createdAt)).orElseThrow();
            var actor = latest.performedBy() != null ? UUID.fromString(latest.performedBy()) : null;
            var fileName = latest.payload() != null && latest.payload().hasNonNull("fileName")
                    ? latest.payload().get("fileName").asText()
                    : null;
            views.add(new EventCore("document-viewed", actor, latest.createdAt(), null,
                    null, null, fileName, reads.size(), null));
        }
        return views;
    }

    /// Whether a read belongs to the request holding `evidenceIds`: it names one of that evidence, or it names none and
    /// no other request links the document.
    private static boolean belongsTo(
            AuditEntryResp read,
            Set<UUID> evidenceIds,
            Map<UUID, Set<UUID>> linkedEvidence) {
        var payload = read.payload();
        if (payload != null && payload.hasNonNull("evidenceId")) {
            return evidenceIds.contains(UUID.fromString(payload.get("evidenceId").asText()));
        }
        return evidenceIds.containsAll(linkedEvidence.getOrDefault(UUID.fromString(read.entityKey()), Set.of()));
    }

    /// What one `document-viewed` entry groups reads by.
    private record ReadGroup(@Nullable String reader, String documentId, LocalDate day) {
    }

    @Override
    public List<RecentActivityResp> listRecentActivity(int limit) {
        var recent = QuarkusTransaction.joiningExisting().call(() -> recentEvents(limit));
        // Trimmed before naming, so only the events that are shown cost a lookup.
        var shown = recent.stream()
                .sorted(Comparator.comparing((RecentEvent row) -> row.event().occurredAt()).reversed())
                .limit(limit).toList();
        var names = namesOf(shown.stream().map(RecentEvent::event).toList());
        return shown.stream().map(row -> {
            var event = row.event();
            var actorName = nameIn(names, event.actor());
            return new RecentActivityResp(row.requestId(), row.legalName(), event.kind(), event.actor(),
                    nameOf(actorName), resolutionOf(actorName), event.occurredAt(), event.reason());
        }).toList();
    }

    /// One recent event and the request it belongs to.
    private record RecentEvent(UUID requestId, String legalName, EventCore event) {
    }

    /// The recent audit events and notes across all requests, untrimmed and with their actors not yet named.
    private List<RecentEvent> recentEvents(int limit) {
        var events = new ArrayList<RecentEvent>();
        var auditEntries = auditRecords.listRecentForEntityType(ENTITY_TYPE, limit);
        var recentNotes = notes.listRecentAcrossRequests(limit);

        var requestIds = new HashSet<UUID>();
        for (var entry : auditEntries) {
            requestIds.add(UUID.fromString(entry.entityKey()));
        }
        for (var note : recentNotes) {
            requestIds.add(note.onboardingRequest.id);
        }
        var legalNames = legalNamesOf(requestIds);

        for (var entry : auditEntries) {
            var requestId = UUID.fromString(entry.entityKey());
            var legalName = legalNames.get(requestId);
            if (legalName == null) {
                // The request was hard-deleted after the audit row was written; skip rather than show a nameless row.
                continue;
            }
            toActivity(entry).ifPresent(event -> events.add(new RecentEvent(requestId, legalName, event)));
        }
        for (var note : recentNotes) {
            var legalName = legalNames.get(note.onboardingRequest.id);
            if (legalName == null) {
                continue;
            }
            events.add(new RecentEvent(note.onboardingRequest.id, legalName,
                    new EventCore("note-added", note.createdBy, note.createdAt, note.text)));
        }
        return events;
    }

    /// Each distinct actor of `events` named once. A failed lookup is not cached, so naming per event would wait out an
    /// unreachable identity provider's timeout once for every event. Called after the read transaction has ended, so
    /// that wait holds no transaction open. It is not database-free: when the identity provider fails or knows no
    /// display name, the resolver falls back to a short query for the applicant's own name.
    private Map<UUID, ResolvedName> namesOf(List<EventCore> events) {
        var names = new HashMap<UUID, ResolvedName>();
        for (var event : events) {
            var actor = event.actor();
            if (actor != null) {
                names.computeIfAbsent(actor, identities::resolve);
            }
        }
        return names;
    }

    /// How far the actor could be named; null when no actor is recorded (an anonymous intake).
    private static @Nullable ResolvedName nameIn(Map<UUID, ResolvedName> names, @Nullable UUID actor) {
        return actor == null ? null : names.get(actor);
    }

    private static @Nullable String nameOf(@Nullable ResolvedName resolved) {
        return resolved == null ? null : resolved.name();
    }

    private static @Nullable NameResolution resolutionOf(@Nullable ResolvedName resolved) {
        return resolved == null ? null : resolved.resolution();
    }

    private Map<UUID, String> legalNamesOf(Set<UUID> requestIds) {
        if (requestIds.isEmpty()) {
            return Map.of();
        }
        var map = new HashMap<UUID, String>();
        for (var request : requests.list("id in ?1", List.copyOf(requestIds))) {
            map.put(request.id, request.legalName);
        }
        return map;
    }

    /// One activity event's kind/actor/reason, before the caller decides whether to attach it to a single request
    /// ({@link OnboardingActivityResp}) or a cross-request row ({@link RecentActivityResp}).
    ///
    /// @param overrideReason     the reason of a decision answered against its advice, else null
    /// @param overriddenCheckIds the checks a decision verified against its advice overrode, else null
    /// @param verdictReason      the reason the admin gave for an assessment, else null
    private record EventCore(
            String kind,
            @Nullable UUID actor,
            Instant occurredAt,
            @Nullable String reason,
            @Nullable String overrideReason,
            @Nullable List<String> overriddenCheckIds,
            @Nullable String fileName,
            @Nullable Integer readCount,
            @Nullable String verdictReason) {

        EventCore(
                String kind,
                @Nullable UUID actor,
                Instant occurredAt,
                @Nullable String reason) {
            this(kind, actor, occurredAt, reason, null, null, null, null, null);
        }

        /// @param actorName how far [#actor] could be named; null when no actor is recorded
        OnboardingActivityResp toResp(@Nullable ResolvedName actorName) {
            return new OnboardingActivityResp(kind, actor, nameOf(actorName), resolutionOf(actorName), occurredAt,
                    reason, overrideReason,
                    overriddenCheckIds, fileName, readCount, verdictReason);
        }
    }

    private Optional<EventCore> toActivity(AuditEntryResp entry) {
        if (entry.payload() == null) {
            return Optional.empty();
        }
        var actor = entry.performedBy() != null ? UUID.fromString(entry.performedBy()) : null;
        var payload = entry.payload();
        if (isText(payload, "to")) {
            var change = objectMapper.convertValue(payload, AuditingOnboardingRequestListener.StatusChange.class);
            var kind = change.marker() != null ? change.marker() : kebabCase(change.to());
            return Optional.of(new EventCore(kind, actor, entry.createdAt(), statusChangeReason(entry, change)));
        }
        // A reminder is only ever written as `Modified`: it carries a textual `reminderType`, or (legacy rows) nothing.
        if (entry.action() == Action.Modified && isText(payload, "reminderType")) {
            return Optional.of(new EventCore("reminder-sent", actor, entry.createdAt(),
                    payload.get("reminderType").asText()));
        }
        if (entry.action() == Action.Modified && payload.isObject() && payload.isEmpty()) {
            return Optional.of(new EventCore("reminder-sent", actor, entry.createdAt(), null));
        }
        // A seeded request is recorded as `Added` with its own snapshot (a `status`, never a `to`). A snapshot in an
        // intake status reads as that intake, as a real intake's `to` does; one already decided reads as `created`,
        // since showing its status would credit an approval, decline or send-back nobody performed. A textual `to`
        // has already returned above; the `to` check here keeps a row with a null or non-text `to` (a malformed
        // status change, not a seed) out of this branch, so it is reported as unknown.
        if (entry.action() == Action.Added && isText(payload, "status") && !payload.has("to")) {
            var status = payload.get("status").asText();
            var kind = SEEDED_INTAKE_STATUSES.contains(status) ? kebabCase(status) : "created";
            return Optional.of(new EventCore(kind, actor, entry.createdAt(), null));
        }
        if (warnedUnknownEntries.add(entry.id())) {
            LOG.warnf("Unrecognised OnboardingRequest audit payload (audit record %s, action %s, entity %s, at %s);"
                    + " reporting it as unknown", entry.id(), entry.action(), entry.entityKey(), entry.createdAt());
        }
        return Optional.of(new EventCore("unknown", actor, entry.createdAt(), null));
    }

    /// Reads one "Evidence" audit entry into the same [EventCore] shape `toActivity` produces for the request's own
    /// events, so the merged feed treats both uniformly. Three payload shapes are recognised: a verdict
    /// ([EvidenceService.StatusChange], `Modified`, carries `to`) becomes `evidence-<to>` (e.g. `evidence-approved`),
    /// prefixed so it can never collide with a request-status kind of the same name; an upload
    /// ([EvidenceService.Upload], `Added`, carries `fileName`) becomes `evidence-uploaded`, or `evidence-replaced` when
    /// it names a superseded evidence; a completed eHerkenning step-up (`Added`, `source` `eherkenning`, `outcome`
    /// `verified` or `mismatch`) becomes `eherkenning-verified` or `eherkenning-mismatch`. Any other shape is omitted.
    private Optional<EventCore> toEvidenceActivity(AuditEntryResp entry) {
        var payload = entry.payload();
        if (payload == null) {
            return Optional.empty();
        }
        var event = evidenceEventOf(entry, payload);
        if (event.isEmpty()) {
            return Optional.empty();
        }
        var actor = entry.performedBy() != null ? UUID.fromString(entry.performedBy()) : null;
        return Optional.of(new EventCore(event.get().kind(), actor, entry.createdAt(),
                null, null, null, event.get().fileName(), null, event.get().reason()));
    }

    /// The feed `kind` of an Evidence audit entry, told apart by action and payload shape — a verdict (Modified,
    /// carries `to`), an upload or its replacement (Added, carries `fileName`), an eHerkenning step-up (Added, carries
    /// `outcome`) — with the uploaded file's name on an upload.
    private Optional<EvidenceEvent> evidenceEventOf(AuditEntryResp entry, JsonNode payload) {
        if (entry.action() == Action.Modified && payload.hasNonNull("to")) {
            var change = objectMapper.convertValue(payload, EvidenceService.StatusChange.class);
            return Optional.of(
                    new EvidenceEvent("evidence-" + change.to().toLowerCase(Locale.ROOT), null, change.reason()));
        }
        if (entry.action() == Action.Added && payload.hasNonNull("fileName")) {
            var upload = objectMapper.convertValue(payload, EvidenceService.Upload.class);
            var kind = upload.supersededEvidenceId() != null ? "evidence-replaced" : "evidence-uploaded";
            return Optional.of(new EvidenceEvent(kind, upload.fileName(), null));
        }
        if (entry.action() == Action.Added && isEHerkenningSource(payload)
                && payload.hasNonNull("outcome")
                && EHERKENNING_OUTCOMES.contains(payload.get("outcome").asText())) {
            return Optional.of(new EvidenceEvent("eherkenning-" + payload.get("outcome").asText(), null, null));
        }
        return Optional.empty();
    }

    private static boolean isEHerkenningSource(JsonNode payload) {
        return payload.hasNonNull("source") && "eherkenning".equals(payload.get("source").asText());
    }

    /// One Evidence audit entry's feed kind, the uploaded file's name when it is an upload, and the admin's reason when
    /// it is a verdict.
    private record EvidenceEvent(String kind, @Nullable String fileName, @Nullable String reason) {
    }

    /// Reads one "LegalEntityIdentifier" audit entry into an `identifier-verified` or `identifier-rejected` event whose
    /// `reason` is the identifier's display label (scheme and value, e.g. `KvK 68750110`). Any other shape — another
    /// target status, another action, a payload without `to` — is omitted.
    ///
    /// @implNote An [IdentifierVerdict] payload carries its own `label` and `requestId`, so its verdict is read by
    ///           request id and outlives the identifier an edit hard-deleted. An entry written without them has no label
    ///           of its own and takes `heldLabel`, the label of an identifier the request holds now; with neither it
    ///           is omitted.
    private Optional<EventCore> toIdentifierActivity(AuditEntryResp entry, @Nullable String heldLabel) {
        var payload = entry.payload();
        if (entry.action() != Action.Modified || payload == null || !payload.hasNonNull("to")) {
            return Optional.empty();
        }
        var label = payload.hasNonNull("label") ? payload.get("label").asText() : heldLabel;
        if (label == null) {
            return Optional.empty();
        }
        var change = objectMapper.convertValue(payload, EvidenceService.StatusChange.class);
        return identifierKindOf(change.to()).map(kind -> {
            var actor = entry.performedBy() != null ? UUID.fromString(entry.performedBy()) : null;
            return new EventCore(kind, actor, entry.createdAt(), label, null, null,
                    null, null, change.reason());
        });
    }

    private static boolean hasRequestId(AuditEntryResp entry) {
        return entry.payload() != null && entry.payload().hasNonNull("requestId");
    }

    private static Optional<String> identifierKindOf(String to) {
        return switch (to) {
        case "Verified" -> Optional.of("identifier-verified");
        case "Rejected" -> Optional.of("identifier-rejected");
        default -> Optional.empty();
        };
    }

    /// Reads one [AttributeTransitions.DecisionAnswer] audit entry into the same [EventCore] shape, so the merged feed
    /// treats an acceptance decision being answered like every other recorded act. The answered decision's id is the
    /// `reason`, which is where this feed already carries an event's one free-text detail; an override's own reason and
    /// overridden checks ride alongside, null when the answer recorded none.
    private Optional<EventCore> toDecisionActivity(AuditEntryResp entry) {
        if (entry.payload() == null) {
            return Optional.empty();
        }
        var actor = entry.performedBy() != null ? UUID.fromString(entry.performedBy()) : null;
        var answer = objectMapper.convertValue(entry.payload(), AttributeTransitions.DecisionAnswer.class);
        var overriddenCheckIds = answer.overriddenCheckIds().isEmpty() ? null : answer.overriddenCheckIds();
        return Optional.of(new EventCore(answer.kind(), actor, entry.createdAt(), answer.decisionId(),
                answer.reason(), overriddenCheckIds, null, null, answer.verdictReason()));
    }

    /// A status change's stated reason, from the first place it was written: the listener's payload `note`, the audit
    /// row's own `reason` column, or a textual payload `reason` (the dev seed's field); null when none holds one.
    private static @Nullable String statusChangeReason(
            AuditEntryResp entry,
            AuditingOnboardingRequestListener.StatusChange change) {
        if (change.note() != null) {
            return change.note();
        }
        if (entry.reason() != null) {
            return entry.reason();
        }
        var payload = entry.payload();
        return payload != null && isText(payload, "reason") ? payload.get("reason").asText() : null;
    }

    /// Whether `payload` carries `field` as a JSON string, so reading it as text can neither throw nor turn a number or
    /// object into a made-up value.
    private static boolean isText(JsonNode payload, String field) {
        return payload.hasNonNull(field) && payload.get(field).isTextual();
    }

    /// Renders a persisted CamelCase [OnboardingRequest.Status] name (e.g. `NeedsReview`) as kebab-case
    /// (`needs-review`), the wire shape this activity feed's `kind` has always used.
    private static String kebabCase(String statusName) {
        return statusName.replaceAll("(?<!^)(?=[A-Z])", "-").toLowerCase(Locale.ROOT);
    }

    private OnboardingRequest load(UUID requestId) {
        return requests.findByIdOptional(requestId).filter(request -> !request.deleted)
                .orElseThrow(() -> new NotFoundException("No onboarding request with id " + requestId));
    }
}
