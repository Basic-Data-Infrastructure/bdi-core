/// Hidden persistence of the audit module: the `AuditRecord` JPA entity and its Panache repository. The trail leaves
/// the module as `rest.dto` records over HTTP. Non-null by default (JSpecify `@NullMarked`); genuinely optional values
/// are marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.audit.internal.persistence;

import org.jspecify.annotations.NullMarked;
