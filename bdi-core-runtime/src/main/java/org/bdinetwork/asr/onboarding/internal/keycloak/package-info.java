/// Hidden Keycloak adapter of the onboarding module: the live
/// [org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner] implementation over the Keycloak Admin API. Sibling
/// modules use the seam in `org.bdinetwork.asr.onboarding` instead of reaching here. Non-null by default
/// (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.onboarding.internal.keycloak;

import org.jspecify.annotations.NullMarked;
