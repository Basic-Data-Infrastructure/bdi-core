/// HTTP boundary of the onboarding module: the JAX-RS resources. Sibling modules use the seam in
/// `org.bdinetwork.asr.onboarding` rather than injecting these. Non-null by default (JSpecify `@NullMarked`).
///
/// @apiNote The evidence sub-routes live here: they resolve request ownership first, then delegate to the evidence seam.
@NullMarked
package org.bdinetwork.asr.onboarding.rest;

import org.jspecify.annotations.NullMarked;
