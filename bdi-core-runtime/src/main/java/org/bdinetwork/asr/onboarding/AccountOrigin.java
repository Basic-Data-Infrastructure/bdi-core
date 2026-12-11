package org.bdinetwork.asr.onboarding;

/// Who set an applicant's account in motion.
///
/// @apiNote It decides whether intake mails an invitation at all: only an invited applicant, who never asked for the
///          register and has no browser session to claim the account in, gets one (TDR-CORE-0076). Both claim the
///          account with the same emailed access code.
public enum AccountOrigin {

    /// The applicant started the intake themselves and claims the account in the same tab, so intake mails
    /// no invitation.
    SELF_SERVICE,

    /// An administrator created or bulk-imported the request on the applicant's behalf.
    ADMIN_INVITATION
}
