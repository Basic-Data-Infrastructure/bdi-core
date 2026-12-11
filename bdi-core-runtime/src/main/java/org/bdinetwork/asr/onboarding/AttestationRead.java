package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import org.bdinetwork.asr.attribute.AttestationSupport;
import org.bdinetwork.asr.attribute.AttestationView;
import org.bdinetwork.asr.attribute.entity.Attestation;

/// One [Attestation] an [OnboardingCheck] read while it evaluated a request, with the support its evidence gave it at
/// that read. Names the attestation and its evidence by id; a consumer that needs the evidence details fetches them by
/// `evidenceId`.
///
/// @param attestationId   the attestation's own id
/// @param evidenceId      the id of the [org.bdinetwork.asr.attribute.entity.Evidence] behind the attestation
/// @param evidenceType    that evidence's [org.bdinetwork.asr.attribute.entity.Evidence#type]
/// @param attestationType the claim the evidence makes, an [org.bdinetwork.asr.attribute.AttestationType] constant
/// @param support         whether the attestation supported its attribute when the check read it
public record AttestationRead(
        UUID attestationId,
        UUID evidenceId,
        String evidenceType,
        String attestationType,
        AttestationSupport support) {

    /// Returns the read of `attestation` at `support`.
    public static AttestationRead of(Attestation attestation, AttestationSupport support) {
        return new AttestationRead(attestation.id, attestation.evidence.id, attestation.evidence.type,
                attestation.attestationType, support);
    }

    /// Returns the read of `attestation` at the support it carries.
    public static AttestationRead of(AttestationView attestation) {
        return new AttestationRead(attestation.id(), attestation.evidence().id(), attestation.evidence().type(),
                attestation.attestationType(), attestation.support());
    }
}
