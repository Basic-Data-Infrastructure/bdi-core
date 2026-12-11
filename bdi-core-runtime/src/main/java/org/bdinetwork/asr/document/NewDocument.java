package org.bdinetwork.asr.document;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/// The upload metadata handed to [DocumentService#store] alongside the byte stream. The stored size is derived from
/// that stream, so it is not a field here.
///
/// @param documentTypeCode the kind of document code, or null when uncategorised
/// @param contentType      the MIME type, validated against the ingest allow-list
/// @param fileName         the original file name
/// @param expiryDate       the business-validity expiry, or null when none is offered; governed by the type's policy
public record NewDocument(
        @Nullable String documentTypeCode,
        String contentType,
        String fileName,
        @Nullable LocalDate expiryDate) {
}
