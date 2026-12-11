package org.bdinetwork.asr.document.internal.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// Repository over [DocumentType] configuration records.
@ApplicationScoped
public class DocumentTypeRepository implements PanacheRepositoryBase<DocumentType, UUID> {

    /// Finds any document type (active or inactive) by its code.
    public Optional<DocumentType> findByCode(String code) {
        return find("code = ?1 and deleted = false", code).firstResultOptional();
    }

    /// Finds a document type by its code, including a deactivated or soft-deleted one. For documents already stored
    /// under a type that has since been retired; the foreign key on `document.document_type_code` keeps that row.
    public Optional<DocumentType> findByCodeIncludingRetired(String code) {
        return find("code", code).firstResultOptional();
    }

    /// Finds an active document type by its code.
    public Optional<DocumentType> findActiveByCode(String code) {
        return find("code = ?1 and active = true and deleted = false", code).firstResultOptional();
    }

    /// Lists all active document types ordered by sort order.
    public List<DocumentType> listActive() {
        return list("active = true and deleted = false order by sortOrder asc, code asc");
    }
}
