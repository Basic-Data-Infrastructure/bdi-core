/// Published persistence types of the attribute module: [Evidence], [LegalEntityIdentifier] and
/// [OnboardingDecisionAttribute] — JPA entities that sibling modules (`participant`, `onboarding`, and the marketplace
/// evidence satellites) may hold `@OneToOne` or `@ManyToOne` associations to. The repositories stay in
/// `internal.persistence` or in the consuming module's own persistence zone; every write and query goes through the
/// [org.bdinetwork.asr.attribute.EvidenceService], [org.bdinetwork.asr.attribute.AttributeLifecycle] or
/// [org.bdinetwork.asr.attribute.DerivedIdentifierPolicy] seam. Non-null by default (JSpecify `@NullMarked`).
@NullMarked
package org.bdinetwork.asr.attribute.entity;

import org.jspecify.annotations.NullMarked;
