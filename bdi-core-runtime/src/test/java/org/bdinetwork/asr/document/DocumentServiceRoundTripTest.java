package org.bdinetwork.asr.document;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.bdinetwork.asr.document.exceptions.DocumentAccessDeniedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;

/// The end-to-end happy path (ADR-00021): a document stored through [DocumentService] over the Postgres
/// `ObjectStorageProvider` reads back with identical bytes and intact metadata, and is addressable by the generated
/// UUID. Drives service + impl directly — no HTTP.
@QuarkusTest
@Tag("requires-database")
class DocumentServiceRoundTripTest {

    @Inject
    DocumentService service;

    @Test
    @DisplayName("store then read round-trips bytes")
    void store_thenRead_returnsIdenticalBytesAndMetadata() throws Exception {
        var uploader = new CallerContext(UUID.randomUUID(), Set.of());
        var payload = "%PDF-1.7 round-trip me".getBytes(StandardCharsets.UTF_8);
        var request = new NewDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "extract.pdf", null);

        var stored = service.store(uploader, request, new ByteArrayInputStream(payload));

        assertThat(stored.id()).as("a UUID is generated").isNotNull();
        assertThat(stored.sizeBytes()).isEqualTo(payload.length);
        assertThat(stored.createdBy()).as("uploader recorded as created_by").isEqualTo(uploader.sub());

        var retrieved = service.read(uploader, stored.id());
        try (var content = retrieved.content()) {
            assertThat(content.readAllBytes()).as("bytes round-trip identically").isEqualTo(payload);
        }
        assertThat(retrieved.document().contentType()).isEqualTo("application/pdf");
        assertThat(retrieved.document().fileName()).isEqualTo("extract.pdf");
        assertThat(retrieved.document().documentTypeCode()).isEqualTo(DocumentTypes.REGISTRY_EXTRACT);
    }

    @Test
    @DisplayName("TermsAndConditions documents are readable by anyone")
    void read_tcDocument_readableByAnyone() throws Exception {
        var uploader = new CallerContext(UUID.randomUUID(), Set.of());
        var stranger = new CallerContext(UUID.randomUUID(), Set.of());
        var payload = "%PDF-1.7 public t&c".getBytes(StandardCharsets.UTF_8);
        var request = new NewDocument(DocumentTypes.TERMS_AND_CONDITIONS, "application/pdf", "tc.pdf", null);

        var stored = service.store(uploader, request, new ByteArrayInputStream(payload));

        var retrieved = service.read(stranger, stored.id());
        try (var content = retrieved.content()) {
            assertThat(content.readAllBytes()).isEqualTo(payload);
        }
    }

    @Test
    @DisplayName("non-TermsAndConditions documents are protected")
    void read_nonTcDocument_notReadableByOthers() throws Exception {
        var uploader = new CallerContext(UUID.randomUUID(), Set.of());
        var stranger = new CallerContext(UUID.randomUUID(), Set.of());
        var payload = "private data".getBytes(StandardCharsets.UTF_8);
        var request = new NewDocument(DocumentTypes.REGISTRY_EXTRACT, "application/pdf", "private.pdf", null);

        var stored = service.store(uploader, request, new ByteArrayInputStream(payload));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.read(stranger, stored.id()))
                .isInstanceOf(DocumentAccessDeniedException.class);
    }
}
