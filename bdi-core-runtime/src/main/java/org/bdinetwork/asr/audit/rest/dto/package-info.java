/// Wire DTOs of the audit module's HTTP boundary: the JSON shapes the `rest` resource serializes. They sit beside the
/// resource because the HTTP client is their only consumer. Non-null by default (JSpecify `@NullMarked`); genuinely
/// optional values are marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.audit.rest.dto;

import org.jspecify.annotations.NullMarked;
