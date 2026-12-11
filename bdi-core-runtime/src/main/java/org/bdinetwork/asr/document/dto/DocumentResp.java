package org.bdinetwork.asr.document.dto;

import java.time.LocalDate;
import java.util.UUID;

import org.bdinetwork.asr.document.internal.persistence.Document;
import org.jspecify.annotations.Nullable;

/// A stored document's metadata as the [org.bdinetwork.asr.document.DocumentService] seam publishes it: the read model
/// of the module-internal [Document] entity, so a caller consumes metadata without holding the JPA aggregate.
///
/// @param id               the stable id the bytes are addressed by
/// @param documentTypeCode the kind of document code, or null when uncategorised
/// @param contentType      the upload's MIME type; write-once
/// @param fileName         the original file name; write-once
/// @param sizeBytes        the stored payload size; write-once
/// @param expiryDate       the business-validity expiry, or null when none applies
/// @param createdBy        the uploader's Keycloak `sub`, or null when the system seeded the document
/// @param updatedBy        the last correcting admin's `sub`, or null when never corrected
public record DocumentResp(
        UUID id,
        @Nullable String documentTypeCode,
        String contentType,
        String fileName,
        long sizeBytes,
        @Nullable LocalDate expiryDate,
        @Nullable UUID createdBy,
        @Nullable UUID updatedBy) {

    /// Maps a module-internal [Document] entity to its published read model.
    public static DocumentResp from(Document document) {
        return new DocumentResp(document.id, document.documentTypeCode, document.contentType,
                document.fileName, document.sizeBytes, document.expiryDate, document.createdBy, document.updatedBy);
    }
}
