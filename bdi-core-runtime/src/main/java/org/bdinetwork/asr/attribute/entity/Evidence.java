package org.bdinetwork.asr.attribute.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.governance.entity.TermsAndConditionsSignature;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/// A typed piece of evidence with its own lifecycle. It backs the attributes it attests — [LegalEntityIdentifier] and
/// [OnboardingDecisionAttribute] rows — through its [Attestation]s; a [TermsAndConditionsSignature] is its payload.
///
/// @implNote [#type] is a free-form String, not a closed enum: a marketplace or country plugin records evidence kinds
///           core does not enumerate. Core's own type constants live at `org.bdinetwork.asr.attribute.EvidenceTypes`; a
///           marketplace check declares the type it writes on itself, as its own `EVIDENCE_TYPE`. It is stored as text,
///           so adding a constant takes no schema migration.
@Entity
@Table(name = "evidence")
public class Evidence extends MetaEntity {

    /// An evidence's review status. Published under its own schema name: the generator numbers same-named enums by the
    /// order it meets them, so an anonymous `Status` would shift every other `Status` schema whenever a response gained
    /// a use of this one.
    @Schema(name = "EvidenceStatus")
    public enum Status {
        Pending, Approved, Rejected, Expired
    }

    public enum Source {
        Automatic, ByParticipant, ByAdmin
    }

    @Id
    @GeneratedValue
    @Column(name = "evidence_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "terms_and_conditions_signature_id")
    public @Nullable TermsAndConditionsSignature termsAndConditionsSignature;

    @Column(name = "type", updatable = false, columnDefinition = "text")
    public String type;

    @Column(name = "reason", columnDefinition = "text")
    public @Nullable String reason;

    /// A stable, machine-readable code for [#reason], for a portal to translate; null when the reason has none.
    ///
    /// @implNote Free-form text for the same reason as [#type]: whoever records the evidence owns its codes, so a
    ///           marketplace or country plugin adds one without a core enum or a schema migration. [#reason] stays the
    ///           readable text every other reader (API client, export, audit) falls back to.
    @Column(name = "reason_code", columnDefinition = "text")
    public @Nullable String reasonCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false, columnDefinition = "text")
    public Status validationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, columnDefinition = "text")
    public Source source;

    /// When a replacement upload superseded this evidence — null while it is still the current one for its requirement.
    ///
    /// @apiNote Superseding never deletes the row: the admin still needs to see what a replace overwrote, so this and
    ///          [#supersededByEvidenceId] are recorded instead (COMP-528).
    @Column(name = "superseded_at")
    public @Nullable Instant supersededAt;

    /// The id of the [Evidence] that replaced this one, set together with [#supersededAt].
    @Column(name = "superseded_by_evidence_id")
    public @Nullable UUID supersededByEvidenceId;

    /// The id of another [Evidence] row this one was recorded while examining — e.g. an admin judgement recorded
    /// against the document evidence the admin reviewed to reach it. Self-referencing by plain id rather than a JPA
    /// relation, mirroring [#supersededByEvidenceId]; null when this evidence was not recorded against a
    /// specific artefact.
    @Column(name = "examined_evidence_id")
    public @Nullable UUID examinedEvidenceId;
}
