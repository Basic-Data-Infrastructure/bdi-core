package org.bdinetwork.asr.attribute.entity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.AttributeWithEvidence.Status;
import org.bdinetwork.asr.common.IdentifierUri;
import org.bdinetwork.asr.persistence.MetaEntity;

/// An official business register identifier of a legal entity, held as one self-describing [IdentifierUri] such as
/// `urn:iso6523:0106:68750110` (a KvK number) or `urn:bdi:legal-id:vat:NL861785721B01` (a VAT number). The URI itself
/// conveys the scheme, so a new identifier scheme is data rather than code.
///
/// @apiNote Grammar validation and scheme normalisation live in [IdentifierUri]; this entity stores whatever that type
///          accepts.
/// @implNote The URI column is mapped through `IdentifierUriConverter`.
@Entity
@Table(name = "legal_entity_identifier")
public class LegalEntityIdentifier extends MetaEntity implements AttributeWithEvidence {

    @Id
    @GeneratedValue
    @Column(name = "legal_entity_identifier_id")
    public UUID id;

    /// The full, normalised identifier URI. Globally unique — one business register identifier denotes one
    /// legal entity.
    @Column(name = "identifier_uri", nullable = false, columnDefinition = "text")
    public IdentifierUri identifierUri;

    /// The validation verdict. A new identifier starts at [Status#Pending]; every later assignment is decided by the
    /// onboarding module's attribute-trust policy.
    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false, columnDefinition = "text")
    public Status validationStatus = Status.Pending;

    // orphanRemoval deletes the link row only: evidence is append-only and soft-deleted everywhere else in the domain
    // (EvidenceRepository), so a caller that retires an identifier's evidence (e.g.
    // OnboardingTransitionsImpl#replaceIdentifiers) soft-deletes it and detaches it via #removeEvidence.
    // Oldest attestation first, so getEvidences() hands back one order on every load path, batch fetches included.
    @OneToMany(mappedBy = "legalEntityIdentifier", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC, id ASC")
    private List<Attestation> attestations = new ArrayList<>();

    @Override
    public void addEvidence(Evidence evidence, Collection<String> attestationTypes) {
        for (String type : Attestation.requireTypes(attestationTypes)) {
            if (!Attestation.attests(attestations, evidence, type)) {
                attestations.add(Attestation.of(evidence, this, type));
            }
        }
    }

    @Override
    public void removeEvidence(Evidence evidence) {
        attestations.removeIf(attestation -> attestation.evidence == evidence);
    }

    @Override
    public void removeAttestation(Attestation attestation) {
        attestations.removeIf(existing -> existing.id.equals(attestation.id));
    }

    @Override
    public List<Evidence> getEvidences() {
        return Attestation.evidencesOf(attestations);
    }

    @Override
    public List<Attestation> getAttestations() {
        return List.copyOf(attestations);
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public Status getValidationStatus() {
        return validationStatus;
    }

    @Override
    public void setValidationStatus(Status status) {
        this.validationStatus = status;
    }
}
