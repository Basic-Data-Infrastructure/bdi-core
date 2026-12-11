package org.bdinetwork.asr.onboarding.dto;

import java.util.List;

import jakarta.validation.Valid;

import org.jspecify.annotations.Nullable;

/// Body of the admin `approve` verb: the decision `reason` plus the per-check `overrides` the admin applies. Both the
/// overall `reason` and `overrides` itself are optional, so an approve of a request with nothing failing above
/// `ADVISORY` succeeds on an empty or absent body; but each override present must carry its own non-blank reason
/// ([CheckOverrideReq#reason]). The reason and every applied override are written into the Approved transition's audit
/// record.
///
/// @param reason    the admin's overall reason for approving, absent when the caller sends none
/// @param overrides the per-check overrides to apply, judged against the live Evaluation; empty when the caller
///                  sends none
public record ApproveOnboardingReq(@Nullable String reason, @Valid List<CheckOverrideReq> overrides) {

    /// Defaults absent `overrides` to an empty list, so callers read [#overrides] without a null check.
    public ApproveOnboardingReq {
        overrides = overrides == null ? List.of() : overrides;
    }
}
