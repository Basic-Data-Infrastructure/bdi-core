package org.bdinetwork.asr.onboarding;

/// An admin's decision on a judged check: approved or rejected. Shared by
/// [org.bdinetwork.asr.onboarding.dto.RecordJudgementReq] and [org.bdinetwork.asr.onboarding.dto.JudgementResp] — a
/// plain value the admin-judgement mechanism carries, not a DTO itself, so it lives outside the `dto` package the same
/// way [org.bdinetwork.asr.common.Rollup] lives outside it.
public enum Verdict {
    Approved, Rejected
}
