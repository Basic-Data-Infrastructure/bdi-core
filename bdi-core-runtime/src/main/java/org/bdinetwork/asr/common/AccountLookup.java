package org.bdinetwork.asr.common;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/// A read-only port onto the account backend: the locale a person chose for their own account, found by e-mail, and the
/// name, e-mail and locale of an account found by its `sub`.
///
/// @apiNote Mail to a free contact, which carries no `sub`, needs the e-mail lookup; an account-backed contact
///          (TDR-CORE-0084) is resolved by `sub`. It must never create, invite or modify an account.
public interface AccountLookup {

    /// Looks up the locale of the account whose e-mail matches `email` exactly.
    ///
    /// @return the account's locale, or empty when there is no such account, it has no locale, or the backend
    ///         is unreachable
    Optional<Locale> localeForEmail(String email);

    /// Reads the account with the given `sub` as it is now.
    ///
    /// @return the account's name, e-mail and locale, or empty when there is no such account
    /// @throws AccountLookupFailedException when the backend cannot be read; its message names the account and
    ///                                      the reason
    Optional<AccountDetails> accountDetails(UUID sub);
}
