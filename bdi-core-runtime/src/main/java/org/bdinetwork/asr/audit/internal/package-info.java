/// Hidden implementation of the audit module: the recorder implementation, the read-side query service and the payload
/// serialization, with persistence one level down in `internal.persistence`. Imports from outside
/// `org.bdinetwork.asr.audit` are rejected by `ModuleBoundaryTest`. Non-null by default (JSpecify `@NullMarked`);
/// genuinely optional values are marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.audit.internal;

import org.jspecify.annotations.NullMarked;
