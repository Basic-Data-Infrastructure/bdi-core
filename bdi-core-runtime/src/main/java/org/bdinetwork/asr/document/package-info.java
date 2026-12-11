/// Document module: the standalone document store over the `document` and `document_blob` tables, with ingest guards, a
/// per-type expiry policy, write-once metadata rules and authorization. The root is the seam — the
/// [DocumentService] interface, its value records ([CallerContext], [NewDocument], [RetrievedDocument]), constants
/// ([DocumentTypes]) and enums ([ExpiryPolicy]); read models live in `dto`, seam failures in `exceptions`, and the JPA
/// entities stay hidden in `internal.persistence` behind the [org.bdinetwork.asr.document.dto.DocumentResp] read model.
/// Non-null by default (JSpecify `@NullMarked`); genuinely optional fields and references are marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.document;

import org.jspecify.annotations.NullMarked;
