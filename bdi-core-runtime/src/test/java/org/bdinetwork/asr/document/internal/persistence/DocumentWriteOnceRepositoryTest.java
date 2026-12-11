package org.bdinetwork.asr.document.internal.persistence;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.document.DocumentTypes;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// Proves a [Document] is **write-once** for its intrinsic upload facts (ADR-00021): once persisted, an in-place edit
/// of `content_type` / `file_name` / `size_bytes` does not survive a reload (`updatable = false`), while the mutable
/// layer — `document_type_code`, `expiry_date` and the soft-delete flag — does.
/// Mirrors VerificationWriteOnceRepositoryTest.
@QuarkusTest
@Tag("requires-database")
class DocumentWriteOnceRepositoryTest {

    @Inject
    DocumentRepository repository;

    private UUID persistDocument(@Nullable String typeCode, String contentType, String fileName, long sizeBytes) {
        var document = new Document();
        document.documentTypeCode = typeCode;
        document.contentType = contentType;
        document.fileName = fileName;
        document.sizeBytes = sizeBytes;
        QuarkusTransaction.requiringNew().run(() -> repository.persist(document));
        return document.id;
    }

    @Test
    @DisplayName("persist makes id")
    void persisted_hasGeneratedId() {
        var id = persistDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "extract.pdf", 1234L);
        assertThat(id).as("document_id is generated on persist").isNotNull();
    }

    @Test
    @DisplayName("intrinsic metadata write-once")
    void intrinsicMetadata_cannotBeEditedInPlaceAfterInsert() {
        var id = persistDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "extract.pdf", 1234L);

        QuarkusTransaction.requiringNew().run(() -> {
            var managed = repository.findById(id);
            managed.contentType = "image/png";
            managed.fileName = "tampered.png";
            managed.sizeBytes = 9999L;
        });

        var reloaded = QuarkusTransaction.requiringNew().call(() -> repository.findById(id));
        assertThat(reloaded.contentType).as("content_type is write-once").isEqualTo("application/pdf");
        assertThat(reloaded.fileName).as("file_name is write-once").isEqualTo("extract.pdf");
        assertThat(reloaded.sizeBytes).as("size_bytes is write-once").isEqualTo(1234L);
    }

    @Test
    @DisplayName("type/expiry/delete mutable")
    void documentType_expiryDate_softDelete_areMutable() {
        var id = persistDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "extract.pdf", 1234L);
        var expiry = LocalDate.of(2030, 1, 1);

        QuarkusTransaction.requiringNew().run(() -> {
            var managed = repository.findById(id);
            managed.documentTypeCode = DocumentTypes.TERMS_AND_CONDITIONS;
            managed.expiryDate = expiry;
            managed.deleted = true;
        });

        var reloaded = QuarkusTransaction.requiringNew().call(() -> repository.findById(id));
        assertThat(reloaded.documentTypeCode).as("document_type_code is mutable (admin correction)")
                .isEqualTo(DocumentTypes.TERMS_AND_CONDITIONS);
        assertThat(reloaded.expiryDate).as("expiry_date is mutable (admin correction)").isEqualTo(expiry);
        assertThat(reloaded.deleted).as("is_deleted is mutable (soft delete)").isTrue();
    }

    @Test
    @DisplayName("uncategorised document is permitted with null documentTypeCode")
    void uncategorisedDocument_hasNullDocumentTypeCode() {
        var id = persistDocument(null, "application/pdf", "requested.pdf", 5678L);

        var reloaded = QuarkusTransaction.requiringNew().call(() -> repository.findById(id));
        assertThat(reloaded.documentTypeCode).isNull();
    }
}
