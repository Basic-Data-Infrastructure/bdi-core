package org.bdinetwork.asr.attribute;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bdinetwork.asr.attribute.entity.Attestation;
import org.bdinetwork.asr.attribute.entity.Evidence;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

/// An attribute that carries [Evidence] and a verification [Status]. It is the subject an evidence-verification
/// provider works on, and it holds its evidence through one [Attestation] per evidence and Attestation Type.
///
/// @apiNote Implemented by evidence-carrying entities such as `LegalEntityIdentifier`; consumed by
///          [org.bdinetwork.asr.attribute.InteractiveEvidenceVerificationProvider] and
///          [org.bdinetwork.asr.attribute.BackendEvidenceVerificationProvider]. How the seam fits together:
///          `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
/// @implSpec The onboarding module's attribute lifecycle decides which status follows which. An implementor stores the
///           status it is given and applies no rules of its own.
public interface AttributeWithEvidence {

    @Schema(name = "AttributeValidationStatus")
    enum Status {
        Pending, Verified, Rejected
    }

    /// Links `evidence` to this attribute with one [Attestation] per Attestation Type in `attestationTypes`, skipping a
    /// type the evidence already attests here.
    ///
    /// @param attestationTypes [AttestationType] constants, as an [EvidenceTypeCatalogue] declares them for the evidence
    /// @throws IllegalArgumentException when `attestationTypes` is empty
    void addEvidence(Evidence evidence, Collection<String> attestationTypes);

    /// Removes every attestation `evidence` makes for this attribute; the evidence itself is kept.
    void removeEvidence(Evidence evidence);

    /// Removes `attestation` from this attribute, deleting it; its evidence and that evidence's other attestations
    /// are kept.
    void removeAttestation(Attestation attestation);

    /// Returns an immutable copy of this attribute's evidence, each listed once however many types it attests.
    List<Evidence> getEvidences();

    /// Returns an immutable copy of this attribute's attestations.
    List<Attestation> getAttestations();

    /// Returns whether some evidence that is not soft-deleted attests this attribute under `attestationType`, whatever
    /// that evidence's status.
    ///
    /// @param attestationType an [AttestationType] constant
    default boolean isAttestedAs(String attestationType) {
        return liveAttestationTypes().contains(attestationType);
    }

    /// Returns every Attestation Type that evidence which is not soft-deleted attests this attribute under, whatever
    /// that evidence's status.
    ///
    /// @apiNote The one place the rule "only evidence that is not soft-deleted counts" is written (TDR-CORE-0060):
    ///          [#isAttestedAs], [IdentifierView#attestationTypes()] and the onboarding `EnrichmentView` read it.
    /// @return an unmodifiable set of [AttestationType] constants
    default Set<String> liveAttestationTypes() {
        return getAttestations().stream().filter(attestation -> !attestation.evidence.deleted)
                .map(attestation -> attestation.attestationType).collect(Collectors.toUnmodifiableSet());
    }

    /// Returns each of this attribute's attestations with the support its evidence currently gives it, in
    /// attestation order.
    default Map<Attestation, AttestationSupport> attestationSupport() {
        var support = new LinkedHashMap<Attestation, AttestationSupport>();
        getAttestations().forEach(
                attestation -> support.put(attestation, AttestationSupport.of(attestation.evidence.validationStatus)));
        return Collections.unmodifiableMap(support);
    }

    /// Returns this attribute's id, its identity: the same attribute returns the same id for its whole lifetime.
    UUID getId();

    /// Returns the judgement made on this attribute.
    ///
    /// @return the status; a new attribute starts at [Status#Pending]
    Status getValidationStatus();

    void setValidationStatus(Status status);
}
