package org.bdinetwork.asr.onboarding;

import java.util.UUID;

/// The outcome of ensuring an applicant's Keycloak account exists. The durable account link is the Keycloak `sub`
/// rather than the mutable email.
///
/// @apiNote Only an unclaimed account of an [AccountOrigin#ADMIN_INVITATION] is mailed an invitation; `created` decides
///          the unclaimed part. Only a `minted` account may be deleted to compensate a failed intake: a reused unclaimed
///          account is also `created`, but it can belong to another, committed request.
/// @param sub     the Keycloak user id, stored as
///                [org.bdinetwork.asr.onboarding.entity.OnboardingRequest#applicantUserId]
/// @param created true when the account is unclaimed — this call created it, or it was reused but never given a password
///                nor linked to an identity provider (ADR-00025); false when the account is already claimed
/// @param minted  true only when this call created the account; implies `created`
public record ProvisionedAccount(UUID sub, boolean created, boolean minted) {

    public ProvisionedAccount {
        if (sub == null) {
            throw new IllegalArgumentException("ProvisionedAccount sub must not be null");
        }
        if (minted && !created) {
            throw new IllegalArgumentException("A minted ProvisionedAccount is always created (unclaimed)");
        }
    }
}
