package org.bdinetwork.asr.participant.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.audit.AuditRecords;
import org.bdinetwork.asr.audit.dto.AuditEntryResp;
import org.bdinetwork.asr.common.IdentityResolver;
import org.bdinetwork.asr.common.ResolvedName;
import org.bdinetwork.asr.participant.dto.ParticipantActivityResp;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.internal.persistence.ParticipantRepository;
import org.bdinetwork.asr.system.SystemRepository;
import org.jspecify.annotations.Nullable;

/// Builds a participant's activity feed (COMP-977) by folding [AuditRecords] for the "Participant" entity itself with
/// its connected systems' own "System" rows — the same fold-by-timestamp shape
/// [org.bdinetwork.asr.onboarding.internal.OnboardingActivityImpl] already uses for an onboarding request's feed, over
/// [org.bdinetwork.asr.audit.Action] directly rather than a re-parsed payload shape, since both writers already record
/// the specific `Suspended`/`Unsuspended` action.
///
/// @apiNote Read side only: this ticket lands no new write point, so `notice-sent` (COMP-980) is absent rather than
///          faked with a placeholder kind.
@ApplicationScoped
public class ParticipantActivityAssembler {

    private static final String PARTICIPANT_ENTITY_TYPE = "Participant";
    private static final String SYSTEM_ENTITY_TYPE = "System";

    private final ParticipantRepository participants;
    private final SystemRepository systems;
    private final AuditRecords auditRecords;
    private final IdentityResolver identities;

    ParticipantActivityAssembler(
            ParticipantRepository participants,
            SystemRepository systems,
            AuditRecords auditRecords,
            IdentityResolver identities) {
        this.participants = participants;
        this.systems = systems;
        this.auditRecords = auditRecords;
        this.identities = identities;
    }

    public List<ParticipantActivityResp> listActivity(UUID participantId) {
        Participant participant = participants.findByIdOptional(participantId).filter(p -> !p.deleted)
                .orElseThrow(() -> new NotFoundException("Participant not found: " + participantId));

        // One lookup per actor, not per entry: a failed lookup is not cached, so per-entry lookups would wait out an
        // unreachable identity provider's timeout once for every entry.
        var names = new HashMap<UUID, ResolvedName>();
        var events = new ArrayList<ParticipantActivityResp>();
        for (var entry : auditRecords.listForEntity(PARTICIPANT_ENTITY_TYPE, participantId.toString())) {
            toActivity(entry, "suspended", "reactivated", names).ifPresent(events::add);
        }

        var systemIds = systems.find("participant", participant).stream().map(system -> system.id.toString())
                .toList();
        for (var entry : auditRecords.listForEntities(SYSTEM_ENTITY_TYPE, systemIds)) {
            toActivity(entry, "system-suspended", "system-unsuspended", names).ifPresent(events::add);
        }

        events.sort(Comparator.comparing(ParticipantActivityResp::occurredAt).reversed());
        return events;
    }

    /// Maps one audit row to an activity event, when its [org.bdinetwork.asr.audit.Action] names one of the two kinds
    /// this feed shows; every other action (e.g. a system's `Added`/`Modified`/`Deleted`) is out of scope for this feed
    /// and skipped.
    private Optional<ParticipantActivityResp> toActivity(
            AuditEntryResp entry,
            String suspendedKind,
            String unsuspendedKind,
            Map<UUID, ResolvedName> names) {
        String kind = switch (entry.action()) {
        case Suspended -> suspendedKind;
        case Unsuspended -> unsuspendedKind;
        default -> null;
        };
        if (kind == null) {
            return Optional.empty();
        }
        UUID actor = entry.performedBy() != null ? UUID.fromString(entry.performedBy()) : null;
        var resolved = actor == null ? null : names.computeIfAbsent(actor, identities::resolve);
        return Optional.of(new ParticipantActivityResp(kind, actor, resolved == null ? null : resolved.name(),
                resolved == null ? null : resolved.resolution(), entry.createdAt(),
                payloadText(entry, "reason"), payloadText(entry, "motivation")));
    }

    private @Nullable String payloadText(AuditEntryResp entry, String field) {
        var payload = entry.payload();
        if (payload == null || !payload.has(field)) {
            return null;
        }
        return payload.get(field).asText();
    }
}
