/// Data-transfer types of the onboarding module's seam: the request and response records crossing the per-duty
/// service-interface boundary
/// ([org.bdinetwork.asr.onboarding.OnboardingIntake], [org.bdinetwork.asr.onboarding.OnboardingReads], [org.bdinetwork.asr.onboarding.OnboardingTransitions] and
/// their siblings). Other modules and the HTTP layer may reference this sub-package, which holds data only. Non-null by
/// default (JSpecify `@NullMarked`), with genuinely optional fields marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.onboarding.dto;

import org.jspecify.annotations.NullMarked;
