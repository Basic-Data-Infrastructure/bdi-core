/// Cross-cutting REST error handling: the single `@ServerExceptionMapper` that renders every failure as an RFC 9457
/// problem detail. Non-null by default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.error;

import org.jspecify.annotations.NullMarked;
