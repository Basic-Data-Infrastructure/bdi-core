package org.bdinetwork.asr.document.internal.persistence;

import java.util.ArrayList;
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
import jakarta.persistence.Table;

import org.bdinetwork.asr.document.ExpiryPolicy;
import org.bdinetwork.asr.persistence.MetaEntity;

/// A configured document type in the database-driven taxonomy (TDR-CORE-0102).
@Entity
@Table(name = "document_type")
public class DocumentType extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "document_type_id")
    public UUID id;

    @Column(name = "code", nullable = false, unique = true, length = 64)
    public String code;

    @Column(name = "name", nullable = false, columnDefinition = "text")
    public String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "expiry_policy", nullable = false, columnDefinition = "text")
    public ExpiryPolicy expiryPolicy;

    @Column(name = "active", nullable = false)
    public boolean active = true;

    @Column(name = "sort_order", nullable = false)
    public int sortOrder = 0;

    @OneToMany(mappedBy = "documentType", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    public List<DocumentTypeAttestation> attestations = new ArrayList<>();
}
