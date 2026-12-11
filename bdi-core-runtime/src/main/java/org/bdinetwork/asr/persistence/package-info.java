/// Persistence-layer shared kernel: [MetaEntity][org.bdinetwork.asr.persistence.MetaEntity], the meta-field convention
/// shared by every ASR-owned entity, and
/// [IdentifierUriConverter][org.bdinetwork.asr.persistence.IdentifierUriConverter], the auto-applied JPA converter for
/// [org.bdinetwork.asr.common.IdentifierUri]. Non-null by default (JSpecify `@NullMarked`).
///
/// @apiNote This package is not a module and has no seam, no `rest` or `internal` zones, and no SPI. It holds only the
///          JPA-facing plumbing that every module's entities depend on, which would otherwise force a dependency cycle
///          between the modules sharing it.
@NullMarked
package org.bdinetwork.asr.persistence;

import org.jspecify.annotations.NullMarked;
