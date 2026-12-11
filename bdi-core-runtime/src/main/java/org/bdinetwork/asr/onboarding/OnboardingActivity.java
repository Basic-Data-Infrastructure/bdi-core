package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.NotFoundException;

import org.bdinetwork.asr.onboarding.dto.OnboardingActivityResp;
import org.bdinetwork.asr.onboarding.dto.RecentActivityResp;

/// A request's activity feed (COMP-424): every recorded event — status transitions, flag/unflag, a reminder sent, and
/// notes added — read from the audit trail and the notes table, replacing the request-detail screen's former
/// values-derived-from-current-status timeline.
public interface OnboardingActivity {

    /// Returns the request's activity feed, newest first.
    ///
    /// @throws NotFoundException when no non-deleted request with that id exists
    List<OnboardingActivityResp> listActivity(UUID requestId);

    /// Returns the newest `limit` recorded events across every request (COMP-431: the admin dashboard's recent-activity
    /// panel) — the same recorded-event vocabulary as {@link #listActivity}, never values derived from a request's
    /// current status.
    ///
    /// @return the cross-request activity feed, newest first, bounded by `limit`; `[]` when the register is empty
    List<RecentActivityResp> listRecentActivity(int limit);
}
