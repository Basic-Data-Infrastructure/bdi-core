package org.bdinetwork.asr.document;

import java.io.InputStream;
import java.util.UUID;

/// A store for document bytes, keyed by the owning Document's UUID. The bytes belong to this store rather than to the
/// Document metadata entity, and they move across the seam as streams.
///
/// @apiNote Document access stays API-mediated: the contract carries no presigned or direct-URL operation. The seam and
///          its implementors: `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`.
public interface ObjectStorageProvider {

    /// Stores the bytes for a document, once, at document creation.
    ///
    /// @param documentId the owning Document's id
    /// @param content    the document bytes; the provider reads this stream to exhaustion
    void put(UUID documentId, InputStream content);

    /// Opens the stored bytes of a document for reading.
    ///
    /// @return a stream over the stored bytes, closed by the caller
    InputStream get(UUID documentId);
}
