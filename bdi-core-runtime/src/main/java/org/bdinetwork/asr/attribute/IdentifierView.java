package org.bdinetwork.asr.attribute;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bdinetwork.asr.attribute.entity.LegalEntityIdentifier;
import org.bdinetwork.asr.common.IdentifierUri;

/// A read-only view of one [LegalEntityIdentifier]: its URI, its stored verification status, its live attestations and
/// its attestation types (TDR-CORE-0099).
///
/// @apiNote The status is the one stored on the row. Trust inheritance is decided when a derived identifier is written,
///          so a reader needs no link to the identifier it was derived from.
/// @param id               the identifier's own id
/// @param identifierUri    the scheme and value
/// @param validationStatus the stored verification status
/// @param attestations     its live attestations, in attestation order: evidence neither soft-deleted nor superseded
/// @param attestationTypes the types of its attestations whose evidence is not soft-deleted; superseded evidence still
///                         counts, because a replacement upload does not withdraw what the old evidence attested
public record IdentifierView(
        UUID id,
        IdentifierUri identifierUri,
        AttributeWithEvidence.Status validationStatus,
        List<AttestationView> attestations,
        Set<String> attestationTypes) {

    /// Copies `attestations` and `attestationTypes` into unmodifiable collections.
    public IdentifierView {
        attestations = List.copyOf(attestations);
        attestationTypes = Set.copyOf(attestationTypes);
    }

    /// Returns the view of `identifier`.
    public static IdentifierView of(LegalEntityIdentifier identifier) {
        return new IdentifierView(identifier.id, identifier.identifierUri, identifier.validationStatus,
                AttestationView.liveOf(identifier), identifier.liveAttestationTypes());
    }
}
