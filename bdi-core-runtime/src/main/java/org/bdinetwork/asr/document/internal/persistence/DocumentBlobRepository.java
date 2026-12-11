package org.bdinetwork.asr.document.internal.persistence;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.hibernate.orm.panache.PanacheRepositoryBase;

/// A repository over the [DocumentBlob] payload rows, used by the Postgres `ObjectStorageProvider` implementation.
@ApplicationScoped
public class DocumentBlobRepository implements PanacheRepositoryBase<DocumentBlob, UUID> {
}
