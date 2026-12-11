package org.bdinetwork.asr.attribute.entity;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;

/// Document-specific evidence data, pointing to the base [Evidence] entity and the uploaded document.
@Entity
@Table(name = "document_evidence")
public class DocumentEvidence extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "document_evidence_id")
    public UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "evidence_id", nullable = false)
    public Evidence evidence;

    @Column(name = "document_id", nullable = false)
    public UUID documentId;
}
