package org.bdinetwork.asr.onboarding.internal;

import jakarta.inject.Singleton;

import org.bdinetwork.asr.attribute.AttestationTypeResolver;
import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.EvidenceService;
import org.bdinetwork.asr.attribute.NewEvidence;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.onboarding.EvidenceWriter;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// An [EvidenceWriter] that appends evidence onto the [AttributeWithEvidence] a step hands it. A step injects this
/// writer as a member and writes its guarded survivors through it.
///
/// @apiNote Collisions are decided before a step writes, by [VerifiedIdentifierWriteGuardStep], so this writer sees only
///          facts a guard admitted and appends them as they come. A discrepancy a register snapshot or VAT verdict
///          carries surfaces through the `register.*` checks.
@Singleton
class PlainEvidenceWriter implements EvidenceWriter {

    private final EvidenceService evidenceService;
    private final AttestationTypeResolver attestationTypes;

    PlainEvidenceWriter(EvidenceService evidenceService, AttestationTypeResolver attestationTypes) {
        this.evidenceService = evidenceService;
        this.attestationTypes = attestationTypes;
    }

    @Override
    public Evidence appendEvidence(OnboardingRequest request, AttributeWithEvidence on, NewEvidence evidence) {
        // EvidenceService.record is typed to the concrete attribute, and enrichment appends to identifiers only, so any
        // other attribute reaching here is a programming error.
        if (on instanceof LegalEntityIdentifier identifier) {
            return evidenceService.record(identifier, evidence,
                    attestationTypes.attestationTypes(evidence.type(), request.intakeCountry, identifier));
        }
        throw new IllegalArgumentException(
                "PlainEvidenceWriter can only append evidence to a LegalEntityIdentifier, got: " + on.getClass());
    }
}
