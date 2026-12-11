package org.bdinetwork.asr.attribute;

import java.time.Instant;
import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.jspecify.annotations.Nullable;

/// A read-only view of one [Evidence] row as an onboarding check reads it: what kind of evidence it is, the verdict it
/// carries and when it was recorded (TDR-CORE-0099).
///
/// @param id               the evidence's own id, by which a store answers further questions about it
/// @param type             the evidence type, an [EvidenceTypes] or plugin constant
/// @param validationStatus the verdict on the evidence
/// @param createdAt        when the evidence was recorded, or null while it is not yet flushed
/// @param reason           the free-text reason the evidence was recorded with, which some steps use to carry their
///                         answer (the VIES step writes the trader name there), or null when none
public record EvidenceView(
        UUID id,
        String type,
        Evidence.Status validationStatus,
        @Nullable Instant createdAt,
        @Nullable String reason) {

    /// Returns the view of `evidence`.
    public static EvidenceView of(Evidence evidence) {
        return new EvidenceView(evidence.id, evidence.type, evidence.validationStatus, evidence.createdAt,
                evidence.reason);
    }
}
