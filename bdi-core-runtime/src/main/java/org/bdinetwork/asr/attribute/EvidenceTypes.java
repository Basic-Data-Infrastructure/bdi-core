package org.bdinetwork.asr.attribute;

/// The evidence type constants core writes, reads, or holds for want of an owning module.
/// [org.bdinetwork.asr.attribute.entity.Evidence#type] is a free-form String precisely so a marketplace or country
/// plugin can record kinds core does not enumerate here. A marketplace or country check declares the type it writes on
/// the check itself — `GleifEnricher.EVIDENCE_TYPE`, `DocumentEvidenceTypes.EVIDENCE_TYPE` — so those plugins stay
/// isolated from one another and from this class.
///
/// @apiNote Ownership follows who writes the type, not who might read it: a type a marketplace enricher writes belongs
///          in that module's own constants class, even when a core `EvidenceDetailsSPI` implementation reads it back.
///          `TermsAndConditionsSignature` is written from a core call site, so it stays here on that basis.
///          `RegisterExtract` and `VatValidation` are written only by marketplace enrichers, but stay here because
///          core's register-extract details provider and the marketplace's register and VAT checks match on these exact
///          values.
///
///          That rule does not decide `KvkCheck`, `VatCheck`, `DnsVerification`, `EmailVerification` and
///          `OnboardingApproval`: nothing in this repository writes them, so they have no owning module to follow. They
///          are kept here as the base vocabulary the portals already carry labels for. The first module to write one
///          takes it: move the constant to that module's own class rather than leaving core declaring a type it does
///          not produce.
public final class EvidenceTypes {

    private EvidenceTypes() {
    }

    public static final String KVK_CHECK = "KvkCheck";
    public static final String VAT_CHECK = "VatCheck";
    public static final String DNS_VERIFICATION = "DnsVerification";
    public static final String EMAIL_VERIFICATION = "EmailVerification";
    public static final String ONBOARDING_APPROVAL = "OnboardingApproval";

    /// A signature of the current Terms and Conditions, recorded when the requestor signs during onboarding.
    public static final String TERMS_AND_CONDITIONS_SIGNATURE = "TermsAndConditionsSignature";

    /// Facts a review enrichment run read from a business register. This is the base row of a
    /// specialised `RegisterExtract`.
    public static final String REGISTER_EXTRACT = "RegisterExtract";

    /// The EU VIES validity verdict for a VAT number, `Approved` when VIES called it valid and `Rejected` when it
    /// called it invalid. The name and consultation number VIES returned ride along in the reason.
    public static final String VAT_VALIDATION = "VatValidation";

    /// An administrator's approved/rejected verdict on a named check, recorded against a judgement
    /// [org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute] row keyed by that check's id (see
    /// `bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0058-admin-judgement-recorded-as-evidence.md`). `validationStatus`
    /// carries the verdict itself (`Approved` or `Rejected`); `reason` carries the mandatory rationale;
    /// `Evidence#examinedEvidenceId` optionally names the artefact the admin examined.
    public static final String ADMIN_JUDGEMENT = "AdminJudgement";
}
