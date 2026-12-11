package org.bdinetwork.asr.participant;

import org.bdinetwork.asr.common.Actor;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest;
import org.bdinetwork.asr.participant.entity.Participant;
import org.bdinetwork.asr.participant.exceptions.IdentifierAlreadyHeldException;

/// The participant module's admission seam: turning an approved onboarding request into an Active Participant. One
/// verb, [#admit], which the onboarding approve transition is the only caller of.
///
/// @apiNote The verb joins the caller's transaction, so a failed admission rolls the approve back with it — including
///          the participant's Keycloak organization, which the verb mints inside that same transaction and deletes again
///          on rollback (see `bdi-core/docs/arc42/09-decisions/00031-onboarding-approval-promotes-to-participant.md`).
public interface ParticipantAdmission {

    /// Admits the approved request's applicant as a Participant. Creates an Active Participant owned by the applicant,
    /// a Legal Entity carrying the request's registered name and address, and its own Keycloak organization with the
    /// applicant seated in it, and gives it the request's identifiers plus any signed Terms and Conditions to hold.
    ///
    /// An attribute keeps its reference to the request as well, so one row is held by the Participant and still read
    /// through the request it was applied for.
    ///
    /// @param request the approved request; its approval time becomes the Participant's admission time
    /// @param actor   the admitting administrator, stamped as the created rows' author
    /// @return the newly admitted Participant
    /// @throws IdentifierAlreadyHeldException when a Participant already holds one of the request's identifiers
    Participant admit(OnboardingRequest request, Actor actor);
}
