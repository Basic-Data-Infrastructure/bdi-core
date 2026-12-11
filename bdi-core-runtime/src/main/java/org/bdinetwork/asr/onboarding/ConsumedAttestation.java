package org.bdinetwork.asr.onboarding;

import java.util.Optional;

import org.bdinetwork.asr.attribute.AttestationTarget;
import org.bdinetwork.asr.attribute.EvidenceTypeCatalogue.AttestationDeclaration;
import org.bdinetwork.asr.common.SchemeUri;

/// One (target scheme, Attestation Type) pair an [OnboardingCheck] reads from an enrichment step's output, e.g. the KvK
/// scheme attested `present` by a register extract.
///
/// @param scheme          the Legal Entity Identifier scheme the attestation is about
/// @param attestationType one of the [org.bdinetwork.asr.attribute.AttestationType] constants
public record ConsumedAttestation(SchemeUri scheme, String attestationType) {

    /// Returns the pair a catalogue declaration names, empty when it targets anything other than one identifier scheme.
    public static Optional<ConsumedAttestation> from(AttestationDeclaration declaration) {
        return declaration.target() instanceof AttestationTarget.IdentifierScheme(var scheme)
                ? Optional.of(new ConsumedAttestation(scheme, declaration.attestationType()))
                : Optional.empty();
    }
}
