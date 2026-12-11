/// Hidden implementation of the onboarding module: the service implementations, the lifecycle topology, the per-country
/// evaluator resolution and the account-provisioner fallback. Sibling modules use the seam in
/// `org.bdinetwork.asr.onboarding` instead of reaching here. Non-null by default (JSpecify `@NullMarked`).
///
/// @apiNote [OnboardingEvaluations] fails open to an empty evaluation when no evaluator supports the country, since the
///          core supplies no floor of its own.
@NullMarked
package org.bdinetwork.asr.onboarding.internal;

import org.jspecify.annotations.NullMarked;
