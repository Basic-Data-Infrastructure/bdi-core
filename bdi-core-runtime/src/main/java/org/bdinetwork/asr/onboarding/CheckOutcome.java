package org.bdinetwork.asr.onboarding;

/// What an [OnboardingCheck] found about an onboarding request. [#SATISFIED] and [#NOT_APPLICABLE] are the good
/// outcomes; every other value blocks at whatever [Severity] the [OnboardingEvaluator] assigned that check.
///
/// @apiNote The two undetermined values split by who resolves them, a machine for [#PENDING] and the admin for
///          [#AWAITING_JUDGEMENT]. That split is what lets a [org.bdinetwork.asr.common.Rollup] tell WAITING
///          from ATTENTION.
public enum CheckOutcome {

    /// Data present, check positive.
    SATISFIED,

    /// Required data absent.
    MISSING,

    /// Data present, check negative.
    FAILED,

    /// Undetermined, with a verification in flight to resolve it. A check whose resolution path is automated
    /// verification reports PENDING whether or not a verifier is deployed.
    PENDING,

    /// Undetermined, with the admin to resolve it. A check whose resolution path is human judgement reports
    /// AWAITING_JUDGEMENT, and nothing automatic will settle it.
    AWAITING_JUDGEMENT,

    /// The check does not apply to this request.
    NOT_APPLICABLE;

    /// Returns whether this outcome satisfies its check: true for [#SATISFIED] and [#NOT_APPLICABLE].
    public boolean isGood() {
        return this == SATISFIED || this == NOT_APPLICABLE;
    }
}
