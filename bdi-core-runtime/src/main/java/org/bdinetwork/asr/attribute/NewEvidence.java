package org.bdinetwork.asr.attribute;

import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.Evidence;
import org.jspecify.annotations.Nullable;

/// The caller-supplied fields of a new piece of evidence, passed to [EvidenceService#record].
///
/// @apiNote A seam value type lives at the module root; the `dto` package holds the `*Req` and `*Resp` records.
/// @param validationStatus   the status the evidence starts in
/// @param createdBy          the acting principal's `sub`, or null when the write is unattributed
/// @param reason             an admin-readable annotation, e.g. the GLEIF registration status of a derived LEI, or null
/// @param examinedEvidenceId the id of another [Evidence] examined while recording this one, or null when there was none
/// @param reasonCode         a stable code for `reason` a portal translates, or null when the reason has none
public record NewEvidence(
        String type,
        Evidence.Source source,
        Evidence.Status validationStatus,
        @Nullable UUID createdBy,
        @Nullable String reason,
        @Nullable UUID examinedEvidenceId,
        @Nullable String reasonCode) {

    /// Creates evidence with a reason, but no reason code.
    public NewEvidence(
            String type,
            Evidence.Source source,
            Evidence.Status validationStatus,
            @Nullable UUID createdBy,
            @Nullable String reason,
            @Nullable UUID examinedEvidenceId) {
        this(type, source, validationStatus, createdBy, reason, examinedEvidenceId, null);
    }

    /// Creates evidence with a reason but no examined artefact.
    public NewEvidence(
            String type,
            Evidence.Source source,
            Evidence.Status validationStatus,
            @Nullable UUID createdBy,
            @Nullable String reason) {
        this(type, source, validationStatus, createdBy, reason, null, null);
    }

    /// Creates evidence without a reason or an examined artefact.
    public NewEvidence(
            String type,
            Evidence.Source source,
            Evidence.Status validationStatus,
            @Nullable UUID createdBy) {
        this(type, source, validationStatus, createdBy, null, null, null);
    }
}
