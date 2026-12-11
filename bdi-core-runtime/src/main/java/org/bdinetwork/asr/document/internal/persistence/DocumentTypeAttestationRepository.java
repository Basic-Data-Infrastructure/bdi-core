package org.bdinetwork.asr.document.internal.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// Repository over [DocumentTypeAttestation] mapping records.
@ApplicationScoped
public class DocumentTypeAttestationRepository implements PanacheRepositoryBase<DocumentTypeAttestation, UUID> {

    /// Lists all attestation rules configured for the given document type code.
    public List<DocumentTypeAttestation> listByDocumentTypeCode(String documentTypeCode) {
        return list("documentType.code = ?1 and deleted = false", documentTypeCode);
    }
}
