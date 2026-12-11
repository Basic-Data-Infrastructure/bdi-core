package org.bdinetwork.asr.document.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A repository over [Document] metadata rows. A query through it never loads a payload: the bytes live behind the
/// `ObjectStorageProvider` seam, in [DocumentBlobRepository]'s table.
@ApplicationScoped
public class DocumentRepository implements PanacheRepositoryBase<Document, UUID> {
}
