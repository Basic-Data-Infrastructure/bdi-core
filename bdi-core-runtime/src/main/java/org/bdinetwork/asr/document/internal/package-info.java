/// Hidden implementation of the document module: the service implementation, the ingest configuration and the Postgres
/// object-storage provider. Sibling modules use the seam in `org.bdinetwork.asr.document` instead of reaching here.
/// Non-null by default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.document.internal;

import org.jspecify.annotations.NullMarked;
