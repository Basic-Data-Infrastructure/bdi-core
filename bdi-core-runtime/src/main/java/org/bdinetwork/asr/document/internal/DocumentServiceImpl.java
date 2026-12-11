package org.bdinetwork.asr.document.internal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.AuditRecorder;
import org.bdinetwork.asr.audit.FieldChanges;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentService;
import org.bdinetwork.asr.document.DocumentTypes;
import org.bdinetwork.asr.document.ExpiryPolicy;
import org.bdinetwork.asr.document.NewDocument;
import org.bdinetwork.asr.document.ObjectStorageProvider;
import org.bdinetwork.asr.document.RetrievedDocument;
import org.bdinetwork.asr.document.dto.DocumentResp;
import org.bdinetwork.asr.document.exceptions.DisallowedMimeTypeException;
import org.bdinetwork.asr.document.exceptions.DocumentAccessDeniedException;
import org.bdinetwork.asr.document.exceptions.DocumentNotFoundException;
import org.bdinetwork.asr.document.exceptions.DocumentTooLargeException;
import org.bdinetwork.asr.document.exceptions.ExpiryPolicyViolationException;
import org.bdinetwork.asr.document.internal.persistence.Document;
import org.bdinetwork.asr.document.internal.persistence.DocumentRepository;
import org.bdinetwork.asr.document.internal.persistence.DocumentType;
import org.bdinetwork.asr.document.internal.persistence.DocumentTypeRepository;
import org.jboss.logging.Logger;
import org.jspecify.annotations.Nullable;

/// The [DocumentService] implementation: it enforces the ingest guards, the per-type expiry policy, the write-once
/// rules and authorization. Metadata is persisted as a [Document]; bytes go through the [ObjectStorageProvider] seam.
///
/// @implNote Every write is transactional, so a document's metadata row and its bytes are written all-or-nothing.
@ApplicationScoped
public class DocumentServiceImpl implements DocumentService {

    private static final Logger log = Logger.getLogger(DocumentServiceImpl.class);

    private final DocumentRepository documents;
    private final DocumentTypeRepository documentTypes;
    private final ObjectStorageProvider objectStorage;
    private final AuditRecorder auditRecorder;
    private final DocumentIngestConfig ingestConfig;

    DocumentServiceImpl(
            DocumentRepository documents,
            DocumentTypeRepository documentTypes,
            ObjectStorageProvider objectStorage,
            AuditRecorder auditRecorder,
            DocumentIngestConfig ingestConfig) {
        this.documents = documents;
        this.documentTypes = documentTypes;
        this.objectStorage = objectStorage;
        this.auditRecorder = auditRecorder;
        this.ingestConfig = ingestConfig;
    }

    /// Checks the ingest guards cheapest-first: content type and expiry policy before the stream is read, the size
    /// cap after.
    @Override
    @Transactional
    public DocumentResp store(CallerContext caller, NewDocument request, InputStream content) {
        var contentType = normalize(request.contentType());
        if (!ingestConfig.allowedMimeTypes().contains(contentType)) {
            throw new DisallowedMimeTypeException(
                    "Content type '%s' (normalized: '%s') not allowed. Allowed types are: %s"
                            .formatted(request.contentType(), contentType, ingestConfig.allowedMimeTypes()));
        }
        validateExpiry(activeTypeOrThrow(request.documentTypeCode()), request.documentTypeCode(), request.expiryDate());

        var bytes = readAll(content);
        var cap = ingestConfig.maxSizeBytesByType().get(contentType);
        if (cap != null && bytes.length > cap) {
            throw new DocumentTooLargeException(
                    "Document of %d bytes exceeds the %d-byte cap for %s".formatted(bytes.length, cap, contentType));
        }

        var document = new Document();
        document.documentTypeCode = request.documentTypeCode();
        document.contentType = contentType;
        document.fileName = request.fileName();
        document.sizeBytes = bytes.length;
        document.expiryDate = request.expiryDate();
        document.createdBy = caller.sub();
        documents.persist(document);

        objectStorage.put(document.id, new ByteArrayInputStream(bytes));
        return DocumentResp.from(document);
    }

    private static String normalize(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semi = contentType.indexOf(';');
        return (semi == -1 ? contentType : contentType.substring(0, semi)).trim().toLowerCase();
    }

    @Override
    @Transactional
    public RetrievedDocument read(CallerContext caller, UUID documentId) {
        var document = require(documentId);
        if (!mayRead(caller, document)) {
            throw new DocumentAccessDeniedException("Caller " + caller.sub() + " may not read document " + documentId);
        }
        recordView(caller, document, null);
        return new RetrievedDocument(DocumentResp.from(document), objectStorage.get(documentId));
    }

    @Override
    @Transactional
    public RetrievedDocument readTrusted(CallerContext caller, UUID documentId, @Nullable UUID evidenceId) {
        var document = require(documentId);
        recordView(caller, document, evidenceId);
        return new RetrievedDocument(DocumentResp.from(document), objectStorage.get(documentId));
    }

    @Override
    @Transactional
    public DocumentResp correct(
            CallerContext caller,
            UUID documentId,
            @Nullable String newDocumentTypeCode,
            @Nullable LocalDate newExpiry) {
        if (!caller.hasRole(Roles.ASSOCIATION_ADMIN)) {
            throw new DocumentAccessDeniedException(
                    "Caller " + caller.sub() + " may not correct documents (requires " + Roles.ASSOCIATION_ADMIN + ")");
        }
        var document = require(documentId);
        var fromTypeCode = document.documentTypeCode;
        validateExpiry(correctionTypeOrThrow(fromTypeCode, newDocumentTypeCode), newDocumentTypeCode, newExpiry);

        var fromExpiry = document.expiryDate;
        document.documentTypeCode = newDocumentTypeCode;
        document.expiryDate = newExpiry;
        document.updatedBy = caller.sub();
        documents.persist(document);
        auditRecorder.record("Document", document.id.toString(), Action.Modified, caller.sub().toString(), null,
                new FieldChanges().field("documentType", fromTypeCode, newDocumentTypeCode)
                        .field("expiryDate", asText(fromExpiry), asText(newExpiry)));
        return DocumentResp.from(document);
    }

    @Override
    public Optional<DocumentResp> find(UUID documentId) {
        return Optional.ofNullable(documents.findById(documentId)).map(DocumentResp::from);
    }

    /// The type a new document may be stored under: only an active one, since deactivating a type stops new uploads.
    private @Nullable DocumentType activeTypeOrThrow(@Nullable String typeCode) {
        if (typeCode == null) {
            return null;
        }
        return documentTypes.findActiveByCode(typeCode)
                .orElseThrow(
                        () -> new ExpiryPolicyViolationException("Unknown or inactive document type: " + typeCode));
    }

    /// The type a correction may leave a document under. Keeping the document's current type is allowed even after that
    /// type was deactivated or soft-deleted, so an admin can still fix the expiry date of an older document; moving a
    /// document to a different type requires that type to be active.
    private @Nullable DocumentType correctionTypeOrThrow(
            @Nullable String currentTypeCode,
            @Nullable String newTypeCode) {
        if (newTypeCode == null || !newTypeCode.equals(currentTypeCode)) {
            return activeTypeOrThrow(newTypeCode);
        }
        return documentTypes.findByCodeIncludingRetired(newTypeCode)
                .orElseThrow(() -> new ExpiryPolicyViolationException("Unknown document type: " + newTypeCode));
    }

    private static void validateExpiry(
            @Nullable DocumentType type,
            @Nullable String typeCode,
            @Nullable LocalDate expiryDate) {
        var expiryPolicy = type == null ? ExpiryPolicy.OPTIONAL : type.expiryPolicy;
        if (!expiryPolicy.permits(expiryDate)) {
            throw new ExpiryPolicyViolationException("Expiry date %s violates %s policy for document type %s"
                    .formatted(expiryDate, expiryPolicy, typeCode));
        }
    }

    /// Writes the read's audit record in the read's transaction, so a failing audit write fails the read and the route
    /// returns an error instead of the bytes.
    private void recordView(CallerContext caller, Document document, @Nullable UUID evidenceId) {
        auditRecorder.record("Document", document.id.toString(), Action.Viewed, caller.sub().toString(),
                null,
                new View(document.fileName, evidenceId));
    }

    private boolean mayRead(CallerContext caller, Document document) {
        if (DocumentTypes.TERMS_AND_CONDITIONS.equals(document.documentTypeCode)) {
            return true;
        }
        return caller.sub().equals(document.createdBy) || caller.hasRole(Roles.ASSOCIATION_ADMIN);
    }

    private Document require(UUID documentId) {
        var document = documents.findById(documentId);
        if (document == null) {
            throw new DocumentNotFoundException("No document with id " + documentId);
        }
        return document;
    }

    /// The audit payload of a read: the file name, and the evidence the document was read through when there is one.
    private record View(String fileName, @Nullable UUID evidenceId) {
    }

    private static @Nullable String asText(@Nullable LocalDate date) {
        return date == null ? null : date.toString();
    }

    private static byte[] readAll(InputStream content) {
        try (content) {
            return content.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading document bytes", e);
        }
    }
}
