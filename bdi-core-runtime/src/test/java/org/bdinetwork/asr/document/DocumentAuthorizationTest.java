package org.bdinetwork.asr.document;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.audit.Action;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecord;
import org.bdinetwork.asr.audit.internal.persistence.AuditRecordRepository;
import org.bdinetwork.asr.config.Roles;
import org.bdinetwork.asr.document.exceptions.DocumentAccessDeniedException;
import org.bdinetwork.asr.document.exceptions.ExpiryPolicyViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNoException;

import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;

/// The document-store access rules (ADR-00021): a document is readable by its uploader (`created_by`) and by an
/// association admin, but not by an unrelated caller; an admin correction of type/expiry is restricted to association
/// admins and audited. Drives [DocumentService] directly — no HTTP.
@QuarkusTest
@Tag("requires-database")
class DocumentAuthorizationTest {

    @Inject
    DocumentService service;

    @Inject
    AuditRecordRepository auditRecords;

    private final CallerContext uploader = new CallerContext(UUID.randomUUID(), Set.of());
    private final CallerContext admin = new CallerContext(UUID.randomUUID(), Set.of(Roles.ASSOCIATION_ADMIN));
    private final CallerContext stranger = new CallerContext(UUID.randomUUID(), Set.of());

    private UUID storeAsUploader() {
        var request = new NewDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "extract.pdf", null);
        var payload = "%PDF-1.7 owned".getBytes(StandardCharsets.UTF_8);
        return service.store(uploader, request, new ByteArrayInputStream(payload)).id();
    }

    @Test
    @DisplayName("uploader may read")
    void read_byUploader_allowed() {
        var id = storeAsUploader();
        assertThatNoException().isThrownBy(() -> service.read(uploader, id).content().close());
    }

    @Test
    @DisplayName("admin may read")
    void read_byAssociationAdmin_allowed() {
        var id = storeAsUploader();
        assertThatNoException().isThrownBy(() -> service.read(admin, id).content().close());
    }

    @Test
    @DisplayName("stranger denied read")
    void read_byUnrelatedCaller_denied() {
        var id = storeAsUploader();
        assertThatExceptionOfType(DocumentAccessDeniedException.class).isThrownBy(() -> service.read(stranger, id));
    }

    @Test
    @DisplayName("admin correction updates + audits")
    void correct_byAdmin_updatesTypeAndExpiryAndAudits() {
        var id = storeAsUploader();

        var corrected = service.correct(admin, id, DocumentTypes.TERMS_AND_CONDITIONS, null);

        assertThat(corrected.documentTypeCode()).isEqualTo(DocumentTypes.TERMS_AND_CONDITIONS);
        assertThat(corrected.updatedBy()).as("admin recorded as updated_by").isEqualTo(admin.sub());
        AuditRecord audit = QuarkusTransaction.requiringNew()
                .call(() -> auditRecords.find("entityKey", id.toString()).firstResult());
        assertThat(audit).as("a correction audit record is written").isNotNull();
        assertThat(audit.entityType).isEqualTo("Document");
        assertThat(audit.action).isEqualTo(Action.Modified);
        assertThat(audit.performedBy).isEqualTo(admin.sub().toString());
        var payload = Objects.requireNonNull(audit.payload);
        assertThat(payload.path("documentType").path("from").asText()).isEqualTo("RegistryExtract");
        assertThat(payload.path("documentType").path("to").asText()).isEqualTo("TermsAndConditions");
        assertThat(payload.has("expiryDate")).as("an unchanged expiry is not recorded as a change (TDR-CORE-0080)")
                .isFalse();
    }

    @Test
    @DisplayName("admin correction with violating expiry rejected")
    void correct_byAdmin_violatingExpiryPolicy_rejected() {
        var id = storeAsUploader();
        assertThatExceptionOfType(ExpiryPolicyViolationException.class)
                .isThrownBy(
                        () -> service.correct(admin, id, DocumentTypes.CONTRACT_ACCEPTANCE, LocalDate.of(2030, 1, 1)));
    }

    @Test
    @DisplayName("admin correction to uncategorised permits expiry date")
    void correct_byAdmin_uncategorisedAllowsExpiry() {
        var id = storeAsUploader();
        var expiry = LocalDate.of(2030, 1, 1);
        var corrected = service.correct(admin, id, null, expiry);

        assertThat(corrected.documentTypeCode()).isNull();
        assertThat(corrected.expiryDate()).isEqualTo(expiry);
    }

    @Test
    @DisplayName("non-admin denied correction")
    void correct_byNonAdmin_denied() {
        var id = storeAsUploader();
        assertThatExceptionOfType(DocumentAccessDeniedException.class)
                .isThrownBy(() -> service.correct(uploader, id, DocumentTypes.TERMS_AND_CONDITIONS, null));
    }
}
