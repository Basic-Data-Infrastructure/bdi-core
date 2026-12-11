package org.bdinetwork.asr.document.internal;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.document.CallerContext;
import org.bdinetwork.asr.document.DocumentService;
import org.bdinetwork.asr.document.DocumentTypes;
import org.bdinetwork.asr.document.ExpiryPolicy;
import org.bdinetwork.asr.document.NewDocument;
import org.bdinetwork.asr.document.exceptions.ExpiryPolicyViolationException;
import org.bdinetwork.asr.document.internal.persistence.DocumentType;
import org.bdinetwork.asr.document.internal.persistence.DocumentTypeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// A deactivated or soft-deleted document type stops new categorisations, but must not lock existing documents of that
/// type: an admin can still correct their expiry date while keeping the type.
@QuarkusTest
@Tag("requires-database")
class DocumentCorrectionInactiveTypeTest {

    @Inject
    DocumentService service;

    @Inject
    DocumentTypeRepository documentTypes;

    private final CallerContext uploader = new CallerContext(UUID.randomUUID(), Set.of());
    private final CallerContext admin = new CallerContext(UUID.randomUUID(), Set.of(Roles.ASSOCIATION_ADMIN));

    private String retiredCode;
    private UUID documentId;

    @BeforeEach
    void storeDocumentThenDeactivateItsType() {
        retiredCode = "Retired" + UUID.randomUUID().toString().substring(0, 8);
        QuarkusTransaction.requiringNew().run(() -> {
            var type = new DocumentType();
            type.code = retiredCode;
            type.name = "Retired type";
            type.expiryPolicy = ExpiryPolicy.OPTIONAL;
            type.active = true;
            documentTypes.persist(type);
        });
        var request = new NewDocument(retiredCode, "application/pdf", "old.pdf", null);
        documentId = service.store(uploader, request,
                new ByteArrayInputStream("%PDF-1.7 old".getBytes(StandardCharsets.UTF_8))).id();
        QuarkusTransaction.requiringNew().run(() -> documentTypes.findByCode(retiredCode).orElseThrow().active = false);
    }

    @Test
    @DisplayName("expiry correctable on inactive type")
    void correct_keepingInactiveType_allowed() {
        var expiry = LocalDate.of(2030, 1, 1);

        var corrected = service.correct(admin, documentId, retiredCode, expiry);

        assertThat(corrected.documentTypeCode()).isEqualTo(retiredCode);
        assertThat(corrected.expiryDate()).isEqualTo(expiry);
    }

    @Test
    @DisplayName("expiry correctable on soft-deleted type")
    void correct_keepingSoftDeletedType_allowed() {
        QuarkusTransaction.requiringNew()
                .run(() -> documentTypes.findByCodeIncludingRetired(retiredCode).orElseThrow().deleted = true);
        var expiry = LocalDate.of(2030, 1, 1);

        var corrected = service.correct(admin, documentId, retiredCode, expiry);

        assertThat(corrected.documentTypeCode()).isEqualTo(retiredCode);
        assertThat(corrected.expiryDate()).isEqualTo(expiry);
    }

    @Test
    @DisplayName("re-typing to inactive type rejected")
    void correct_toInactiveTypeFromAnother_rejected() {
        var other = service.store(uploader,
                new NewDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "extract.pdf", null),
                new ByteArrayInputStream("%PDF-1.7 other".getBytes(StandardCharsets.UTF_8))).id();

        assertThatExceptionOfType(ExpiryPolicyViolationException.class)
                .isThrownBy(() -> service.correct(admin, other, retiredCode, null));
    }

    @Test
    @DisplayName("storing under inactive type rejected")
    void store_underInactiveType_rejected() {
        var request = new NewDocument(retiredCode, "application/pdf", "new.pdf", null);

        assertThatExceptionOfType(ExpiryPolicyViolationException.class)
                .isThrownBy(() -> service.store(uploader, request,
                        new ByteArrayInputStream("%PDF-1.7 new".getBytes(StandardCharsets.UTF_8))));
    }
}
