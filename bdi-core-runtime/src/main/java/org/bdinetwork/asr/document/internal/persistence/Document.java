package org.bdinetwork.asr.document.internal.persistence;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.bdinetwork.asr.persistence.MetaEntity;
import org.jspecify.annotations.Nullable;

/// A stored document's metadata: a MIME-typed payload addressable by a stable UUID, with provenance from
/// [MetaEntity] and a business-validity [#expiryDate]. The bytes live separately in [DocumentBlob], behind the
/// `ObjectStorageProvider` seam, so loading this metadata never loads the payload. A referrer holds this document's id.
///
/// @apiNote [#contentType], [#fileName] and [#sizeBytes] are write-once (`updatable = false`). The mutations a stored
///          document accepts are an admin correction of [#documentTypeCode] and [#expiryDate] — audited through
///          [MetaEntity] `updatedBy`/`updatedAt` — and the [MetaEntity] soft-delete flag.
@Entity
@Table(name = "document")
public class Document extends MetaEntity {

    @Id
    @GeneratedValue
    @Column(name = "document_id")
    public UUID id;

    /// The kind of document code, carrying its expiry policy. Nullable when uncategorised.
    @Column(name = "document_type_code")
    public @Nullable String documentTypeCode;

    /// The upload's MIME type, validated against the ingest allow-list at store. Write-once.
    @Column(name = "content_type", nullable = false, updatable = false)
    public String contentType;

    /// The original file name as supplied at upload. Write-once.
    @Column(name = "file_name", nullable = false, updatable = false)
    public String fileName;

    /// The stored payload size in bytes, validated against the per-type size cap at store. Write-once.
    @Column(name = "size_bytes", nullable = false, updatable = false)
    public long sizeBytes;

    /// Business-validity expiry, null when none applies. Its presence or absence is governed by the type's expiry
    /// policy. Mutable: an admin may correct it.
    @Column(name = "expiry_date")
    public @Nullable LocalDate expiryDate;

    /// Returns true when this document has an expiry date that falls before `asOf`. A document without an expiry date
    /// is never expired.
    public boolean isExpired(LocalDate asOf) {
        return expiryDate != null && expiryDate.isBefore(asOf);
    }
}
