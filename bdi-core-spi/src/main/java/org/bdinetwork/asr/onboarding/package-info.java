/// Onboarding module. The root holds the seam, which is three things rather than one.
///
/// - The per-duty service interfaces sibling modules inject —
///   [OnboardingRoutes], [OnboardingIntake], [OnboardingReads], [OnboardingEnrichment], [AttributeTransitions], [OnboardingTransitions] —
///   and the value types they exchange, such as [ProvisionedAccount] and [IsoCountryCode].
/// - The extension points a marketplace module implements, one per duty: [OnboardingProvider] supplies a jurisdiction,
///   [OnboardingCheck] and [OnboardingEvaluator] judge a request, the `*Enricher` family fills it in, and
///   [OnboardingEditor], [GuardEvaluator], [OnboardingCallback] and [EvidenceWriter] cover the rest.
/// - The evaluation vocabulary those extension points speak back in — [Evaluation] and its
///   [CheckResult], [CheckFinding], [AttestationRead], [CheckOutcome] and [Severity] parts, the requirement and
///   enrichment records, and the scalar value types.
///
/// The second and third groups are published here, and not in a `spi` sub-package, because under ADR-00022 a module's
/// seam is its root plus `dto`, `exceptions` and `entity` — anything deeper is unreachable across a module boundary by
/// construction. [org.bdinetwork.asr.common] hosts the two types both this module and `attribute` name, which is what
/// keeps that pair out of the behaviour and data graphs.
///
/// Sibling modules reach only the seam: this root together with `dto`, `exceptions` and the published
/// [org.bdinetwork.asr.onboarding.entity.OnboardingRequest] entity. Non-null by default (JSpecify `@NullMarked`), with
/// genuinely optional fields marked `@Nullable`.
@NullMarked
package org.bdinetwork.asr.onboarding;

import org.jspecify.annotations.NullMarked;
