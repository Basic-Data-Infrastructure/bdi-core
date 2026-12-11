package org.bdinetwork.asr.onboarding.dto;

/// The response of completing an eHerkenning step-up, carrying one of two outcomes:
///
/// - a match (`matched=true`, `flagged=false`) persisted a positive control evidence;
/// - a mismatch (`matched=false`, `flagged=true`) persisted a flagged failure evidence for admin attention, because the
///   proven KvK differed from each of the request's identifiers.
///
/// @apiNote A step-up leaves the request's status as it was; it is not a lifecycle transition. A round that proved no
///          KvK number is not a response: it is refused with a 400 problem of type `urn:asr:problem:missing-kvk-number`.
/// @param matched whether the proven KvK matched any of the request's identifiers
/// @param flagged whether a flagged mismatch failure evidence was recorded
public record StepUpResultResp(boolean matched, boolean flagged) {

    /// Returns the response for a round that persisted a positive control evidence.
    public static StepUpResultResp ofMatch() {
        return new StepUpResultResp(true, false);
    }

    /// Returns the response for a round that persisted a flagged mismatch failure evidence.
    public static StepUpResultResp ofMismatch() {
        return new StepUpResultResp(false, true);
    }
}
