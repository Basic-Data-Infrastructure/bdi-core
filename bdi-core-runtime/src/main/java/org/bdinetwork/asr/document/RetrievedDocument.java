package org.bdinetwork.asr.document;

import java.io.InputStream;

import org.bdinetwork.asr.document.dto.DocumentResp;

/// A document's metadata plus an open stream over its bytes, as [DocumentService#read] returns it. The caller closes
/// the stream.
public record RetrievedDocument(DocumentResp document, InputStream content) {
}
