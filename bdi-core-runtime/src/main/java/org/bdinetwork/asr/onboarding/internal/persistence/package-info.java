/// Hidden persistence of the onboarding module: the onboarding request and enrichment run repositories. Sibling modules
/// use the seam in `org.bdinetwork.asr.onboarding` instead of reaching here. Non-null by default (JSpecify
/// `@NullMarked`).
///
/// @apiNote Marking is safe here because [io.quarkus.hibernate.orm.panache.PanacheRepositoryBase] generates no field
///          accessors to shield.
@NullMarked
package org.bdinetwork.asr.onboarding.internal.persistence;

import org.jspecify.annotations.NullMarked;
