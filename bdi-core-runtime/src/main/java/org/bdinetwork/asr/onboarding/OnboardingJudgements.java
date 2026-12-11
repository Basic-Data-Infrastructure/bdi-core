package org.bdinetwork.asr.onboarding;

import java.util.UUID;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.dto.JudgementResp;
import org.bdinetwork.asr.onboarding.dto.RecordJudgementReq;

/// The admin-judgement mechanism: an administrator's approved/rejected verdict on a named check, recorded as evidence
/// and keyed by check id.
///
/// @apiNote Keying by check id is what makes this general: every [org.bdinetwork.asr.onboarding.OnboardingCheck] whose
///          outcome an admin must judge is backed by the same recording, without a change here.
public interface OnboardingJudgements {

    /// Records a judgement against `checkId` on the request, attributed to `actor`.
    ///
    /// @throws NotFoundException       when no non-deleted request with that id exists
    /// @throws WebApplicationException with a `400` response when `req.rationale()` is null or blank
    /// @throws WebApplicationException with a `400` response when `req.examinedEvidenceId()` names evidence outside that
    ///                                 request
    /// @throws WebApplicationException with a `409` response when a live (not expired, not superseded) judgement already
    ///                                 exists for that check on that request — expire it first
    /// @return the persisted judgement
    JudgementResp recordJudgement(UUID requestId, String checkId, Actor actor, RecordJudgementReq req);

    /// Expires the live judgement standing against `checkId` on the request, freeing the slot for a new one, and
    /// records `reason` on the audit trail.
    ///
    /// @apiNote Deliberately its own verb rather than the generic evidence-lifecycle `expire` action: that action is
    ///          only legal from [org.bdinetwork.asr.attribute.entity.Evidence.Status#Approved], but a judgement's live
    ///          evidence is just as often [org.bdinetwork.asr.attribute.entity.Evidence.Status#Rejected] — a status the
    ///          lifecycle table has no `expire` edge from. This verb expires either directly, without going through that
    ///          table.
    /// @throws NotFoundException when no non-deleted request with that id exists, or it holds no live judgement
    ///                           for `checkId`
    void expireJudgement(UUID requestId, String checkId, String reason, Actor actor);
}
