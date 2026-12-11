package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.dto.AdminOnboardingReqResp;
import org.bdinetwork.asr.onboarding.dto.OnboardingReqResp;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;

/// The onboarding module's read seam: the association back office's queue, the requestor's own list, and the single
/// aggregate loads. Access policy lives behind this seam — an association admin reads any request, any other reader only
/// their own.
///
/// @apiNote Callers inject this interface rather than the implementation hidden in `onboarding.internal`.
public interface OnboardingReads {

    /// Who is reading a request: the acting identity plus whether it holds the association-admin role. The REST
    /// boundary extracts the role once; the admin-reads-any versus owner-only decision runs behind [#findReadable].
    record Reader(Actor actor, boolean admin) {
    }

    /// Returns every non-deleted request, across all statuses, oldest submission first, as the association back
    /// office's own view.
    ///
    /// @return the requests in FIFO triage order, unbounded
    List<AdminOnboardingReqResp> list();

    /// Returns the non-deleted requests owned by `applicantUserId`, open ones first and then newest first.
    ///
    /// @param applicantUserId the owner's Keycloak `sub`
    List<OnboardingReqResp> listOwnedBy(UUID applicantUserId);

    /// Loads an onboarding request by id.
    ///
    /// @throws jakarta.ws.rs.NotFoundException when no onboarding request with that id exists
    OnboardingRequest findById(UUID requestId);

    /// Loads an onboarding request whose data an admin may still write, under a row lock held until the caller's
    /// transaction ends, so the open-state check reads the status committed when the lock was granted. Use it when the
    /// write must not land on a request that a concurrent close commits in the meantime. An unknown id is a not-found,
    /// as for [#findById].
    ///
    /// @throws org.bdinetwork.asr.onboarding.exceptions.OnboardingNotEditableException when the request is closed
    OnboardingRequest findWritableForUpdate(UUID requestId);

    /// Loads an onboarding request on the reader's behalf: an association admin reads any request, any other reader
    /// only the one they own.
    ///
    /// @implNote Not a pure read for a non-admin reader: while the owner's request is still unsubmitted and its
    ///           `applicantName` is the email guess, the read replaces and persists it with the account's full name.
    ///           [#listOwnedBy] does the same. An admin read never writes.
    ///
    /// @throws SecurityException               when a non-admin reader does not own the request
    /// @throws jakarta.ws.rs.NotFoundException when no onboarding request with that id exists
    OnboardingRequest findReadable(UUID requestId, Reader reader);
}
