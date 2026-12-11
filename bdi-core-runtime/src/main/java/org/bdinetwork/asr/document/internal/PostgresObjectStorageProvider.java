package org.bdinetwork.asr.document.internal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import org.bdinetwork.asr.document.ObjectStorageProvider;
import org.bdinetwork.asr.document.internal.persistence.DocumentBlob;
import org.bdinetwork.asr.document.internal.persistence.DocumentBlobRepository;

/// An [ObjectStorageProvider] that keeps document bytes in the `document_blob` table.
///
/// @implNote [#put] materialises the whole stream into a `bytea` and [#get] wraps the stored bytes in a
///           [ByteArrayInputStream], so a document is held in memory in full. The ingest size cap bounds that.
@ApplicationScoped
public class PostgresObjectStorageProvider implements ObjectStorageProvider {

    private final DocumentBlobRepository blobs;

    PostgresObjectStorageProvider(DocumentBlobRepository blobs) {
        this.blobs = blobs;
    }

    @Override
    public void put(UUID documentId, InputStream content) {
        var blob = new DocumentBlob();
        blob.id = documentId;
        blob.bytes = readAll(content);
        blobs.persist(blob);
    }

    @Override
    public InputStream get(UUID documentId) {
        var blob = blobs.findById(documentId);
        if (blob == null) {
            // A Document exists without its bytes: a broken storage invariant.
            throw new IllegalStateException("No stored bytes for document " + documentId);
        }
        return new ByteArrayInputStream(blob.bytes);
    }

    private static byte[] readAll(InputStream content) {
        try (content) {
            return content.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed reading document bytes for storage", e);
        }
    }
}
