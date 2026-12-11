package org.bdinetwork.asr.attribute.internal;

import java.util.Map;
import java.util.Set;

import jakarta.inject.Singleton;

import org.bdinetwork.asr.attribute.AttestationTarget;
import org.bdinetwork.asr.attribute.AttestationType;
import org.bdinetwork.asr.attribute.EvidenceTypeCatalogue;
import org.bdinetwork.asr.attribute.EvidenceTypes;
import org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute;
import org.bdinetwork.asr.common.SchemeUri;

/// The evidence types every association and country shares, declared once here rather than repeated in every country
/// catalogue (ADR-00032 §7, TDR-CORE-0067): the two core evidence types core itself writes or holds
/// ([EvidenceTypes#ADMIN_JUDGEMENT], [EvidenceTypes#TERMS_AND_CONDITIONS_SIGNATURE]), the GLEIF LEI derivation and the
/// VIES VAT validation and derivation, the two evidence types every country admits identically — an eHerkenning step-up
/// and an uploaded mandate — and [EvidenceTypes]' five unwritten legacy constants, given a plausible declaration here so
/// a country never falls back to none while no module has yet claimed one (TDR-CORE-0067). Only a Register Extract's own
/// attestation target differs by country (which identifier scheme the extract is read against), so that one stays in
/// each country's own catalogue.
///
/// [#supports(String)] always returns `true`, so [EvidenceTypeCatalogues] unions this catalogue's declarations with the
/// resolved country catalogue's own for every Intake Country.
@Singleton
public class DefaultEvidenceTypeCatalogue implements EvidenceTypeCatalogue {

    private static final SchemeUri LEI_SCHEME = new SchemeUri("urn:iso6523:0199");
    private static final SchemeUri VAT_SCHEME = new SchemeUri("urn:bdi:legal-id:vat");
    private static final SchemeUri EUID_SCHEME = new SchemeUri("urn:bdi:legal-id:euid");
    private static final SchemeUri KVK_SCHEME = new SchemeUri("urn:iso6523:0106");

    /// The id of the [org.bdinetwork.asr.onboarding.OnboardingEvaluator] decision every country declares for the human
    /// applicant's own identity (ADR-00032 §1). Not yet a compile-time constant any evaluator publishes outside its own
    /// package, so it is repeated here as the same literal until one is.
    private static final String CONTACT_PERSON_IDENTITY = "contact-person-identity";

    /// Constants rather than a compile-time dependency on the marketplace classes that write these types, matching how
    /// [EvidenceTypes] documents the ownership split between a type's writer and its readers.
    private static final String LEI_CHECK_EVIDENCE_TYPE = "LeiCheck";
    private static final String VAT_DERIVATION_EVIDENCE_TYPE = "VatDerivation";
    private static final String EUID_DERIVATION_EVIDENCE_TYPE = "EuidDerivation";
    private static final String EHERKENNING_EVIDENCE_TYPE = "EHerkenning";
    private static final String MANDATE_EVIDENCE_TYPE = "Mandate";

    private static final Map<String, Set<AttestationDeclaration>> DECLARATIONS = Map.ofEntries(
            Map.entry(EvidenceTypes.ADMIN_JUDGEMENT,
                    Set.of(new AttestationDeclaration(AttestationTarget.anyDecisionAttribute(),
                            AttestationType.JUDGED))),
            Map.entry(EvidenceTypes.TERMS_AND_CONDITIONS_SIGNATURE,
                    Set.of(new AttestationDeclaration(
                            AttestationTarget
                                    .decisionAttribute(OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED),
                            AttestationType.ACCEPTED))),
            Map.entry(LEI_CHECK_EVIDENCE_TYPE,
                    Set.of(new AttestationDeclaration(AttestationTarget.identifierScheme(LEI_SCHEME),
                            AttestationType.DERIVED))),
            Map.entry(EvidenceTypes.VAT_VALIDATION,
                    Set.of(new AttestationDeclaration(AttestationTarget.identifierScheme(VAT_SCHEME),
                            AttestationType.ACTIVE))),
            Map.entry(VAT_DERIVATION_EVIDENCE_TYPE,
                    Set.of(new AttestationDeclaration(AttestationTarget.identifierScheme(VAT_SCHEME),
                            AttestationType.DERIVED))),
            Map.entry(EUID_DERIVATION_EVIDENCE_TYPE,
                    Set.of(new AttestationDeclaration(AttestationTarget.identifierScheme(EUID_SCHEME),
                            AttestationType.DERIVED))),
            // Both are recorded on a Legal Entity Identifier of any scheme: a mandate on whichever of the request's
            // identifiers the upload names, and an eHerkenning step-up on the identifier it matched — or, on a
            // mismatch, the request's KvK number, else its first identifier. So each declares any identifier next to
            // the decision attributes it serves.
            Map.entry(EHERKENNING_EVIDENCE_TYPE, signatoryEvidenceDeclarations()),
            Map.entry(MANDATE_EVIDENCE_TYPE, signatoryEvidenceDeclarations()),
            // The five entries below are EvidenceTypes' own unwritten legacy constants (see that class's Javadoc):
            // nothing in this repository records them today, so this declaration is provisional — the first module
            // to write one takes over its declaration too, same as it takes over the constant itself.
            Map.entry(EvidenceTypes.KVK_CHECK,
                    Set.of(new AttestationDeclaration(AttestationTarget.identifierScheme(KVK_SCHEME),
                            AttestationType.PRESENT))),
            Map.entry(EvidenceTypes.VAT_CHECK,
                    Set.of(new AttestationDeclaration(AttestationTarget.identifierScheme(VAT_SCHEME),
                            AttestationType.PRESENT))),
            Map.entry(EvidenceTypes.DNS_VERIFICATION,
                    Set.of(new AttestationDeclaration(AttestationTarget.decisionAttribute(CONTACT_PERSON_IDENTITY),
                            AttestationType.IDENTITY))),
            Map.entry(EvidenceTypes.EMAIL_VERIFICATION,
                    Set.of(new AttestationDeclaration(AttestationTarget.decisionAttribute(CONTACT_PERSON_IDENTITY),
                            AttestationType.IDENTITY))),
            Map.entry(EvidenceTypes.ONBOARDING_APPROVAL,
                    Set.of(new AttestationDeclaration(AttestationTarget.anyDecisionAttribute(),
                            AttestationType.JUDGED))));

    /// Returns the declarations of an evidence type that proves who signs for the Legal Entity: `signatory` on the
    /// signed Terms and Conditions and on any identifier it is recorded on. It declares no `identity` (ADR-00032 §3).
    private static Set<AttestationDeclaration> signatoryEvidenceDeclarations() {
        return Set.of(
                new AttestationDeclaration(
                        AttestationTarget.decisionAttribute(OnboardingDecisionAttribute.TERMS_AND_CONDITIONS_ACCEPTED),
                        AttestationType.SIGNATORY),
                new AttestationDeclaration(AttestationTarget.anyIdentifierScheme(), AttestationType.SIGNATORY));
    }

    @Override
    public boolean supports(String intakeCountry) {
        return true;
    }

    @Override
    public Set<AttestationDeclaration> declarationsFor(String evidenceType) {
        return DECLARATIONS.getOrDefault(evidenceType, Set.of());
    }
}
