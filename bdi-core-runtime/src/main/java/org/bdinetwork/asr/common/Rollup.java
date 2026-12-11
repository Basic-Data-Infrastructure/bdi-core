package org.bdinetwork.asr.common;

/// The single stoplight value an [org.bdinetwork.asr.onboarding.Evaluation] collapses to for the admin onboarding
/// overview: who must act next on this request. Derived on the server from the live Evaluation and never persisted.
///
/// @apiNote Who acts next follows from the check results alone because
///          [org.bdinetwork.asr.onboarding.CheckOutcome] splits its undetermined values by resolver:
///          [org.bdinetwork.asr.onboarding.CheckOutcome#PENDING] for a machine,
///          [org.bdinetwork.asr.onboarding.CheckOutcome#AWAITING_JUDGEMENT] for the admin.
public enum Rollup {

    /// Nothing blocks approval; the admin may approve now.
    GREEN,

    /// The admin must judge: every `acceptObs`-[org.bdinetwork.asr.onboarding.Severity#BLOCKS] block is
    /// [org.bdinetwork.asr.onboarding.CheckOutcome#AWAITING_JUDGEMENT], and nothing harder blocks.
    ATTENTION,

    /// A machine or the applicant must act first: some
    /// `acceptObs`-[org.bdinetwork.asr.onboarding.Severity#BLOCKS] block is
    /// [org.bdinetwork.asr.onboarding.CheckOutcome#PENDING], [org.bdinetwork.asr.onboarding.CheckOutcome#MISSING] or
    /// [org.bdinetwork.asr.onboarding.CheckOutcome#FAILED], and nothing harder blocks. WAITING wins over
    /// [#ATTENTION] when both kinds of block sit at `acceptObs`-[org.bdinetwork.asr.onboarding.Severity#BLOCKS].
    WAITING,

    /// A block no override clears: submit itself is blocked (`submitObs`), or a check is not good at
    /// `acceptObs`-[org.bdinetwork.asr.onboarding.Severity#BLOCKS_TECHNICAL].
    RED
}
