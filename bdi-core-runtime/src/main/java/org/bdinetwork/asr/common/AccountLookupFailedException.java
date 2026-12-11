package org.bdinetwork.asr.common;

import java.util.UUID;

/// Thrown by [AccountLookup#accountDetails] when the account backend cannot be read. Distinct from an empty result,
/// which means the account does not exist.
public class AccountLookupFailedException extends RuntimeException {

    /// @param sub the account that could not be read
    /// @param cause the backend failure
    public AccountLookupFailedException(UUID sub, Throwable cause) {
        super("The account backend could not be read for account " + sub + ": " + Failures.reasonOf(cause), cause);
    }
}
