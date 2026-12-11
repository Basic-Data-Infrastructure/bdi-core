package org.bdinetwork.asr.document;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.document.dto.DocumentResp;
import org.bdinetwork.asr.document.exceptions.DisallowedMimeTypeException;
import org.bdinetwork.asr.document.exceptions.DocumentAccessDeniedException;
import org.bdinetwork.asr.document.exceptions.DocumentTooLargeException;
import org.bdinetwork.asr.document.exceptions.ExpiryPolicyViolationException;
import org.jspecify.annotations.Nullable;

/// The document store boundary: the one place ingest guards, the per-type expiry policy, write-once rules and
/// authorization are enforced. Every call carries an explicit [CallerContext] rather than reading an ambient security
/// context. Metadata is published as the [DocumentResp] read model.
///
/// @apiNote Where this boundary sits among the service's
///          seams: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface DocumentService {

    /// Stores a document's metadata and bytes, recording `caller` as the uploader. Guards run cheapest-first before the
    /// stream is read, and the metadata row and the bytes are written all-or-nothing.
    ///
    /// @param caller  the uploader; its `sub` is recorded as `created_by`
    /// @param content the document bytes, consumed by this call
    /// @return the persisted metadata, carrying the generated id and the validated size
    /// @throws DisallowedMimeTypeException    when the content type is not on the ingest allow-list
    /// @throws ExpiryPolicyViolationException when the expiry date violates the type's policy
    /// @throws DocumentTooLargeException      when the payload exceeds the type's configured size cap
    DocumentResp store(CallerContext caller, NewDocument request, InputStream content);

    /// Reads a document's metadata and opens a stream over its bytes, recording one `Document`/`Viewed` audit record
    /// for `caller` in the same transaction: when the record cannot be written, the read fails and no bytes reach the
    /// caller.
    ///
    /// @return the metadata plus a byte stream the caller must close
    /// @throws NotFoundException             when no such document exists
    /// @throws DocumentAccessDeniedException when the caller is neither the uploader nor an association admin
    RetrievedDocument read(CallerContext caller, UUID documentId);

    /// Returns a document's metadata without reading its bytes and without an authorization check.
    ///
    /// @apiNote For in-process composition by a module that already holds a document reference it may resolve, such as
    ///          an evidence details provider labelling its `document_id`. Reading bytes stays behind [#read].
    /// @return the metadata, or empty when no such document exists
    Optional<DocumentResp> find(UUID documentId);

    /// Reads a document's metadata and bytes without the uploader/admin gate that [#read] applies. The caller must have
    /// authorized the access through its own model first.
    ///
    /// @apiNote An evidence download is gated by onboarding-request ownership, and the request owner is generally not
    ///          the document's uploader, so the uploader/admin rule cannot express it. Like [#read], it records one
    ///          `Document`/`Viewed` audit record for `caller`, failing the read when the record cannot be written.
    ///
    /// @param evidenceId the evidence the document is read through, recorded on the audit record; null when the read is
    ///                   not through an evidence
    /// @return the metadata plus a byte stream the caller must close
    /// @throws NotFoundException when no such document exists
    RetrievedDocument readTrusted(CallerContext caller, UUID documentId, @Nullable UUID evidenceId);

    /// Applies an admin correction to a document's type and expiry date. The corrected type's expiry policy is
    /// re-enforced. Moving a document to another type requires that type to be active; keeping its current type is
    /// allowed even after that type was deactivated or soft-deleted.
    ///
    /// @apiNote Type and expiry are the only metadata a stored document accepts, besides soft-delete.
    /// @implSpec Record the acting principal in `updated_by`/`updated_at` and write an audit record.
    /// @param newDocumentTypeCode the corrected document type code, or null when uncategorised
    /// @param newExpiry           the corrected expiry date, or null to leave the document without one
    /// @throws DocumentAccessDeniedException  when the caller is not an association admin
    /// @throws NotFoundException              when no such document exists
    /// @throws ExpiryPolicyViolationException when the new expiry date violates the new type's policy
    DocumentResp correct(
            CallerContext caller,
            UUID documentId,
            @Nullable String newDocumentTypeCode,
            @Nullable LocalDate newExpiry);
}
