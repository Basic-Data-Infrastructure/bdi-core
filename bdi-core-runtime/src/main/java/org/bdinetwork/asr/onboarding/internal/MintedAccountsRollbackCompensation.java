package org.bdinetwork.asr.onboarding.internal;

import java.util.List;
import java.util.UUID;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;

import org.bdinetwork.asr.onboarding.ApplicantAccountProvisioner;
import org.jboss.logging.Logger;

/// Deletes the Keycloak accounts a bulk import minted when its transaction is rolled back, so no account is left behind
/// without its request.
///
/// @implNote Only a confirmed rollback deletes. An unknown or heuristic outcome may still have committed the requests,
///           so deleting their accounts could strand committed requests; those outcomes are logged at WARN with the subs
///           for a human to reconcile instead. A failing delete is logged at WARN with the account's `sub` and
///           swallowed: it runs after the transaction has already completed, so rethrowing would replace the failure
///           that caused the rollback with a secondary one.
final class MintedAccountsRollbackCompensation implements Synchronization {

    private static final Logger log = Logger.getLogger(MintedAccountsRollbackCompensation.class);

    private final ApplicantAccountProvisioner accountProvisioner;
    private final List<UUID> mintedSubs;

    /// @param mintedSubs only accounts the import itself minted — never a reused one, which can belong to another,
    ///                   committed request
    MintedAccountsRollbackCompensation(ApplicantAccountProvisioner accountProvisioner, List<UUID> mintedSubs) {
        this.accountProvisioner = accountProvisioner;
        this.mintedSubs = List.copyOf(mintedSubs);
    }

    @Override
    public void beforeCompletion() {
        // Nothing to do: the compensation is decided by the outcome, which is only known afterwards.
    }

    @Override
    public void afterCompletion(int status) {
        if (status == Status.STATUS_COMMITTED) {
            return;
        }
        if (status != Status.STATUS_ROLLEDBACK) {
            log.warnf("A bulk import ended with transaction status %d, neither committed nor rolled back; its Keycloak "
                    + "accounts were kept: subs=%s. Mitigation: check whether the requests exist and remove the "
                    + "accounts that have none.", status, mintedSubs);
            return;
        }
        for (var sub : mintedSubs) {
            try {
                accountProvisioner.deleteAccount(sub);
            } catch (RuntimeException compensationFailed) {
                log.warnf("Could not delete the Keycloak account of a rolled-back bulk import: sub=%s (%s). "
                        + "Mitigation: the orphan account has no request and can be removed by a realm "
                        + "administrator.", sub, compensationFailed.toString());
            }
        }
    }
}
