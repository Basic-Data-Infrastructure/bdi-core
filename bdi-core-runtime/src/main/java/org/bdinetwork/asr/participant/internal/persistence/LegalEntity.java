package org.bdinetwork.asr.participant.internal.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// The legal entity behind a participant, with its registered address.
@Entity
@Table(name = "legal_entity")
public class LegalEntity extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "legal_entity_id")
    public UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "participant_id", nullable = false)
    public Participant participant;

    @Column(name = "primary_legal_name", columnDefinition = "text")
    public @Nullable String primaryLegalName;

    @Column(name = "street", columnDefinition = "text")
    public @Nullable String street;

    @Column(name = "house_number", columnDefinition = "text")
    public @Nullable String houseNumber;

    /// Address-line addition (e.g. a suite or unit), optional even when the rest of the address is present.
    @Column(name = "addition", columnDefinition = "text")
    public @Nullable String addition;

    @Column(name = "postal_code", columnDefinition = "text")
    public @Nullable String postalCode;

    @Column(name = "city", columnDefinition = "text")
    public @Nullable String city;

    @Column(name = "country_code", columnDefinition = "text")
    public @Nullable String countryCode;

    @Column(name = "verified", nullable = false)
    public boolean verified = false;
}
