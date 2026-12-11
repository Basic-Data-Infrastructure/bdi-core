package org.bdinetwork.asr.onboarding;

/// What a not-good [CheckOutcome] means for a country's onboarding requirements, on one of two independent axes an
/// [OnboardingRequirement] states per check: `submitObs` (does this gate Submit) and `acceptObs` (does this gate Accept,
/// and can the admin override it). The constants are declared least severe first, so a higher ordinal is more severe and
/// `Severity` is compared with its natural ordering.
///
/// @apiNote Submit refuses unconditionally whenever some check's `submitObs` is at least [#BLOCKS] (ADR-00024) — there
///          is no admin at Submit time to exercise an override, so that axis carries no per-country ceiling. Accept
///          refuses whenever some check's `acceptObs` is above [#ADVISORY], unless the admin overrides it with a reason
///          and that check's `acceptObs` is at most the country's
///          [OnboardingEvaluator#approvalOverrideCeiling()]; [#BLOCKS_TECHNICAL] is an absolute floor no ceiling
///          ever admits.
public enum Severity {

    /// Shown to the admin; blocks nothing on either axis.
    ADVISORY,

    /// Blocks the axis it is stated on. On `acceptObs`, the admin may override it with a reason, exactly when the
    /// country's [OnboardingEvaluator#approvalOverrideCeiling()] is at least `BLOCKS`.
    BLOCKS,

    /// Blocks the axis it is stated on; no override ever clears it, regardless of the country's override ceiling. For
    /// example, an identifier already held by a participant.
    BLOCKS_TECHNICAL
}
