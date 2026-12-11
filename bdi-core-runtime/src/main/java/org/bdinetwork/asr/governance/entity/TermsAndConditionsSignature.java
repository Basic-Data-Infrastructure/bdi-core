package org.bdinetwork.asr.governance.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;

/// A record of a Keycloak user accepting one version of the [TermsAndConditions]. It is the evidence behind the
/// `terms-and-conditions-accepted` [org.bdinetwork.asr.attribute.entity.OnboardingDecisionAttribute] row.
@Entity
@Table(name = "terms_and_conditions_signature")
public class TermsAndConditionsSignature extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "terms_and_conditions_signature_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "terms_and_conditions_id", nullable = false)
    public TermsAndConditions termsAndConditions;

    @Column(name = "signer_user_id", nullable = false)
    public UUID signerUserId;
}
