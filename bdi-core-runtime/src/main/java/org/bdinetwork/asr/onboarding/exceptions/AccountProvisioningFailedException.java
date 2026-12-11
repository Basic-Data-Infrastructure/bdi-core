package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ProblemException;

/// Thrown when an import could not provision an applicant's account, after the accounts the batch created were deleted.
/// The cause is the account backend's own failure; it stays out of the problem detail, which names no applicant.
public class AccountProvisioningFailedException extends ProblemException {

    public AccountProvisioningFailedException(RuntimeException cause) {
        super("Applicant account provisioning failed", cause);
    }

    /// 502: the account backend, not this service or the request, failed.
    @Override
    public int getStatus() {
        return 502;
    }
}
