package org.bdinetwork.asr.attribute;

/// The Attestation Type vocabulary an [EvidenceTypeCatalogue] declaration names (ADR-00032 §3, TDR-CORE-0067). An
/// Attestation carries exactly one of these against one [AttestationTarget]; the evidence backing it decides whether the
/// claim currently holds.
///
/// @apiNote This is a closed vocabulary, unlike [EvidenceTypes] and a marketplace's own `EVIDENCE_TYPE` constants, which
///          are open — a new evidence type needs no change here, but a genuinely new kind of claim does, and
///          TDR-CORE-0067 records why each entry earned its place.
public final class AttestationType {

    private AttestationType() {
    }

    /// The evidence identifies a natural person, e.g. the contact person or a signatory.
    public static final String IDENTITY = "identity";

    /// The evidence establishes that a natural person is entitled to bind the organization.
    public static final String SIGNATORY = "signatory";

    /// The evidence records that a party accepted the thing it evidences, e.g. a Terms and Conditions signature.
    public static final String ACCEPTED = "accepted";

    /// The evidence establishes that a register entry exists.
    public static final String PRESENT = "present";

    /// The evidence establishes that a register entry is not dissolved, struck off, or otherwise inactive.
    public static final String ACTIVE = "active";

    /// The evidence is itself the output of an enrichment run that minted or verified the target from another,
    /// already-attested identifier, rather than something the applicant supplied directly.
    public static final String DERIVED = "derived";

    /// An administrator judged the target directly, recorded as [EvidenceTypes#ADMIN_JUDGEMENT].
    public static final String JUDGED = "judged";
}
