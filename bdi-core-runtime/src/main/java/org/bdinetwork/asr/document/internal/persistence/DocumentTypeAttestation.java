package org.bdinetwork.asr.document.internal.persistence;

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

/// A mapping rule defining what attestation type and target attribute a document type satisfies (TDR-CORE-0102).
@Entity
@Table(name = "document_type_attestation")
public class DocumentTypeAttestation extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "rule_id")
    public UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_type_code", referencedColumnName = "code", nullable = false)
    public DocumentType documentType;

    @Column(name = "attestation_type", nullable = false, columnDefinition = "text")
    public String attestationType;

    @Column(name = "target_attribute", nullable = false, columnDefinition = "text")
    public String targetAttribute;
}
