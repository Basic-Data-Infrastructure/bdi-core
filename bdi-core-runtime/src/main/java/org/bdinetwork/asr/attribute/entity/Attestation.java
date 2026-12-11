package org.bdinetwork.asr.attribute.entity;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.attribute.AttributeWithEvidence;
import org.bdinetwork.asr.attribute.ReachedAttributes;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// The link from one [Evidence] to one attribute it attests, under one Attestation Type (ADR-00032 §3). The attribute
/// is either a [LegalEntityIdentifier] or an [OnboardingDecisionAttribute], never both, and an attestation has no status
/// of its own: it counts as its evidence's.
///
/// @apiNote Created through an attribute's `addEvidence`; the shape of the table is recorded in TDR-CORE-0069.
/// @implNote [#attestationType] holds one of the `org.bdinetwork.asr.attribute.AttestationType` constants, checked by
///           `attestation_type_check`. The database holds the rest of the invariant: exactly one attribute column is
///           set, and the row is unique per (evidence, attribute, type).
@Entity
@Table(name = "attestation")
public class Attestation extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "attestation_id")
    public UUID id;

    // Eager: an attribute's getEvidences() hands its evidence to readers that map it after the session closes.
    @ManyToOne(fetch = FetchType.EAGER, optional = false, cascade = { CascadeType.PERSIST, CascadeType.MERGE })
    @JoinColumn(name = "evidence_id", nullable = false, updatable = false)
    public Evidence evidence;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "legal_entity_identifier_id", updatable = false)
    public @Nullable LegalEntityIdentifier legalEntityIdentifier;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "onboarding_decision_attribute_id", updatable = false)
    public @Nullable OnboardingDecisionAttribute onboardingDecisionAttribute;

    @Column(name = "attestation_type", nullable = false, updatable = false, columnDefinition = "text")
    public String attestationType;

    Attestation() {
    }

    /// Creates an attestation of `attestationType` by `evidence` for `identifier`.
    static Attestation of(Evidence evidence, LegalEntityIdentifier identifier, String attestationType) {
        var attestation = new Attestation();
        attestation.evidence = evidence;
        attestation.legalEntityIdentifier = identifier;
        attestation.attestationType = attestationType;
        return attestation;
    }

    /// Creates an attestation of `attestationType` by `evidence` for `attribute`.
    static Attestation of(Evidence evidence, OnboardingDecisionAttribute attribute, String attestationType) {
        var attestation = new Attestation();
        attestation.evidence = evidence;
        attestation.onboardingDecisionAttribute = attribute;
        attestation.attestationType = attestationType;
        return attestation;
    }

    /// Returns `attestationTypes` unchanged when it names at least one type.
    ///
    /// @throws IllegalArgumentException when it is empty, since evidence that attests nothing is linked to nothing
    static Collection<String> requireTypes(Collection<String> attestationTypes) {
        if (attestationTypes.isEmpty()) {
            throw new IllegalArgumentException("Evidence must attest at least one Attestation Type to its attribute");
        }
        return attestationTypes;
    }

    /// Returns the attribute this attestation attests.
    public AttributeWithEvidence attribute() {
        return legalEntityIdentifier != null ? legalEntityIdentifier
                : Objects.requireNonNull(onboardingDecisionAttribute);
    }

    /// Returns the id of the attribute this attestation attests.
    public UUID attributeId() {
        return attribute().getId();
    }

    /// Returns whether the attribute this attestation attests is one of the `reached` attributes.
    public boolean attestsAnyOf(ReachedAttributes reached) {
        var attributeId = attributeId();
        return reached.identifiers().stream().anyMatch(identifier -> identifier.id.equals(attributeId))
                || reached.decisionAttributes().stream().anyMatch(attribute -> attribute.id.equals(attributeId));
    }

    /// Returns whether `attestations` already holds one of `attestationType` by `evidence`.
    static boolean attests(List<Attestation> attestations, Evidence evidence, String attestationType) {
        return attestations.stream()
                .anyMatch(
                        existing -> existing.evidence == evidence && existing.attestationType.equals(attestationType));
    }

    /// Returns the distinct evidence behind `attestations`, in order of first appearance.
    ///
    /// @apiNote Both owning collections load their attestations oldest first (`createdAt`, then `id`).
    static List<Evidence> evidencesOf(List<Attestation> attestations) {
        var evidences = new LinkedHashSet<Evidence>();
        attestations.forEach(attestation -> evidences.add(attestation.evidence));
        return List.copyOf(evidences);
    }
}
