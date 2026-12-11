package org.bdinetwork.asr.document.internal;

import java.util.Map;
import java.util.Set;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/// The ingest guards [org.bdinetwork.asr.document.DocumentService] enforces at store time, configurable
/// under `document.ingest`.
@ConfigMapping(prefix = "document.ingest")
public interface DocumentIngestConfig {

    /// Returns the accepted MIME types; an upload whose content type is not a member is rejected.
    @WithDefault("application/pdf,application/x-pdf,image/png,image/jpeg")
    Set<String> allowedMimeTypes();

    /// Returns the maximum stored size in bytes per MIME type. A content type absent from the map has no cap.
    Map<String, Long> maxSizeBytesByType();
}
