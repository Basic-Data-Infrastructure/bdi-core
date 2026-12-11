/// Cross-cutting value types and stateless helpers shared by several modules, such as
/// [Actor][org.bdinetwork.asr.common.Actor], the authenticated principal,
/// [Failures][org.bdinetwork.asr.common.Failures], and the ADR-00011 identifier kernel
/// ([IdentifierUri][org.bdinetwork.asr.common.IdentifierUri] and its supporting types), alongside the association
/// identity SPI [AssociationProvider]. Non-null by default (JSpecify `@NullMarked`).
///
/// @apiNote This package is not a module and has no `rest` or `internal` zones. Its plain value types, side-effect-free
///          utilities, and association identity SPI are shared across module boundaries.
@NullMarked
package org.bdinetwork.asr.common;

import org.jspecify.annotations.NullMarked;
