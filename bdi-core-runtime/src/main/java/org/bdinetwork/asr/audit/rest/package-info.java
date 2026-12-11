/// HTTP boundary of the audit module: the JAX-RS resource that exposes the append-only trail to the association back
/// office, with its wire DTOs in `rest.dto`. Sibling modules go through the
/// [org.bdinetwork.asr.audit.AuditRecorder] seam rather than injecting the resource. Non-null by default (JSpecify
/// `@NullMarked`); genuinely optional values are marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.audit.rest;

import org.jspecify.annotations.NullMarked;
