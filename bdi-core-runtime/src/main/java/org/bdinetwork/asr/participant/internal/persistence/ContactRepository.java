package org.bdinetwork.asr.participant.internal.persistence;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A Panache repository for [Contact] rows, keyed by UUID.
@ApplicationScoped
public class ContactRepository implements PanacheRepositoryBase<Contact, UUID> {

    /// Returns the live contacts of a legal entity, skipping soft-deleted rows.
    public List<Contact> findByLegalEntity(UUID legalEntityId) {
        return list("legalEntity.id = ?1 and deleted = false", legalEntityId);
    }
}
