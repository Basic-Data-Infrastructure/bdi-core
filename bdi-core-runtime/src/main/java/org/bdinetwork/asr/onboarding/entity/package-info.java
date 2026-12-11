/// Published persistence types of the onboarding module: the
/// [OnboardingRequest][org.bdinetwork.asr.onboarding.entity.OnboardingRequest] JPA entity, which sibling modules such as
/// `model.LegalEntityIdentifier` hold a `@ManyToOne` association to. The repository stays in `internal.persistence`, and
/// every write and query goes through the onboarding module's per-duty seam interfaces. Non-null by default (JSpecify
/// `@NullMarked`), with genuinely optional fields marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.onboarding.entity;

import org.jspecify.annotations.NullMarked;
