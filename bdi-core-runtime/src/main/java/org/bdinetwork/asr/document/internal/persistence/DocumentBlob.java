package org.bdinetwork.asr.document.internal.persistence;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/// The raw bytes of a [Document], in a table of their own so a metadata fetch never joins the payload. The backing
/// store of the Postgres `ObjectStorageProvider` implementation. The id is the owning document's id (PK = FK), and the
/// bytes are write-once.
@Entity
@Table(name = "document_blob")
public class DocumentBlob {

    @Id
    @Column(name = "document_id")
    public UUID id;

    @Column(name = "bytes", nullable = false, updatable = false)
    public byte[] bytes;
}
