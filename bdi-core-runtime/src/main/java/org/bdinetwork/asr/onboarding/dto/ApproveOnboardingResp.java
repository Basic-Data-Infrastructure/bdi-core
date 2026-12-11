package org.bdinetwork.asr.onboarding.dto;

import java.util.List;
import java.util.UUID;

/// The admission summary an approve answers with: which Participant the applicant was admitted as, which business
/// register identifiers that Participant now holds, and which rival open requests the admission superseded.
///
/// @apiNote No Keycloak organization id appears here. Promotion deliberately leaves the admitted Participant without an
///          organization; granting one is a separate step.
/// @param participantId the admitted Participant
/// @param identifiers   the business register identifier URIs the Participant now holds
/// @param superseded    the other open requests the admission rejected, named rather than merely numbered
public record ApproveOnboardingResp(
        UUID participantId,
        List<String> identifiers,
        List<SupersededRequestResp> superseded) {

    /// A rival request the admission rejected, carried with enough of its own data for an admin to recognise it on
    /// screen without a second lookup.
    ///
    /// @param requestId   the superseded onboarding request
    /// @param legalName   the name that request registered under, absent as an empty string when it carried none
    /// @param identifiers the contested business register identifier URIs it named
    public record SupersededRequestResp(UUID requestId, String legalName, List<String> identifiers) {
    }
}
