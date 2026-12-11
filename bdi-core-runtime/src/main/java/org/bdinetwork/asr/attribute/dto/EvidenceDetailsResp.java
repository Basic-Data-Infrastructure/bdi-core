package org.bdinetwork.asr.attribute.dto;

import java.time.Instant;
import java.util.Map;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/// The summary of an evidence's details on an onboarding request, read by the back-office review screen. Distilled from
/// an [Evidence] and the specialised details its `EvidenceDetailsSPI` provider supplies. A request with no control
/// evidence yet carries no `EvidenceDetailsResp` at all — the enclosing response's `evidenceDetails` field is omitted or
/// null — rather than an instance of this record standing in for absence.
///
/// @param type           the type of evidence
/// @param matched        whether the evidence matched the request's identifiers
/// @param flagged        whether the evidence is a mismatch failure needing admin attention
/// @param status         the evidence's own review status; unlike `matched` and `flagged`, it tells an Expired evidence
///                       from a Pending one
/// @param assuranceLevel the attested assurance (LOW, SUBSTANTIAL, HIGH); null when the provider has none to report
/// @param verifiedAt     when the evidence was recorded
/// @param details        the specialised details for the evidence; empty when the provider has none
@Schema(requiredProperties = { "type", "matched", "flagged", "status", "verifiedAt", "details" })
public record EvidenceDetailsResp(
        String type,
        boolean matched,
        boolean flagged,
        Evidence.Status status,
        @Nullable String assuranceLevel,
        Instant verifiedAt,
        Map<String, Object> details) {

    /// Summarises a persisted evidence and its specialised details. An `Approved` status reads as matched, a `Rejected`
    /// one as flagged.
    public static EvidenceDetailsResp of(
            Evidence evidence,
            @Nullable String assuranceLevel,
            Map<String, Object> details) {
        return new EvidenceDetailsResp(evidence.type, evidence.validationStatus == Evidence.Status.Approved,
                evidence.validationStatus == Evidence.Status.Rejected, evidence.validationStatus, assuranceLevel,
                evidence.createdAt, details);
    }
}
