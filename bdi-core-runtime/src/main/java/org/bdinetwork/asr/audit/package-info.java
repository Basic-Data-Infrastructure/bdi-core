/// Audit module: an append-only trail of domain changes. The root is the seam — the [AuditRecorder] interface sibling
/// modules inject and the [Action] vocabulary; the HTTP surface lives in `rest`, while the service implementations,
/// payload serialization and persistence stay hidden in `internal`. Non-null by default (JSpecify `@NullMarked`);
/// genuinely optional values are marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.audit;

import org.jspecify.annotations.NullMarked;
