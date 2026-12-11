package org.bdinetwork.asr.onboarding;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.bdinetwork.asr.common.AccountLookup;

/// A port that provisions the applicant's authenticated identity as a side effect of an otherwise anonymous intake. The
/// core depends on this abstraction; the live Keycloak Admin API adapter is the only place Keycloak types appear, and a
/// fake stands in for tests.
public interface ApplicantAccountProvisioner extends AccountLookup {

    /// Ensures an account exists for `email`, creating one when none matches and otherwise reusing the account found.
    /// The returned `sub` is the stable link between request and account, unlike the mutable email.
    ///
    /// @implSpec Report `created` as true for a reused account that carries no password credential: it has never been
    ///           claimed, so its owner may still need an invitation. A reused account that already has a password is
    ///           reported as not created.
    /// @param email         the applicant's email, configured in Keycloak as a login alias
    /// @param locale        the applicant's preferred locale as an ISO 639-1 code, such as "en" or "nl"; ignored on a
    ///                      claimed account, whose owner's locale is not the filer's to change
    /// @param applicantName the name entered for the applicant; a created account is named from it. Null, blank, or
    ///                      equal to the email falls back to a guess from the email; a reused account keeps the name it
    ///                      has
    /// @return the account's `sub`, and whether this call created it or reused an unclaimed one
    default ProvisionedAccount ensureAccount(
            String email,
            @org.jspecify.annotations.Nullable String locale,
            @org.jspecify.annotations.Nullable String applicantName) {
        return ensureAccount(email, locale, applicantName, null, null);
    }

    /// As [#ensureAccount(String, String, String)], with the applicant's name already separated.
    ///
    /// @param firstName the applicant's first name as given separately (a bulk-import row's first-name column); used
    ///                  verbatim, together with `lastName`, to name a created account. Null when only a single name was
    ///                  entered
    /// @param lastName  the applicant's last name as given separately; see `firstName`. When either is null the account
    ///                  is named from `applicantName` as before
    ProvisionedAccount ensureAccount(
            String email,
            @org.jspecify.annotations.Nullable String locale,
            @org.jspecify.annotations.Nullable String applicantName,
            @org.jspecify.annotations.Nullable String firstName,
            @org.jspecify.annotations.Nullable String lastName);

    /// Looks up the preferred locale for the account with the given `sub`.
    ///
    /// @return the account's locale, or empty when none is set or the backend is unreachable
    Optional<Locale> getLocale(UUID sub);

    /// Probes the account backend and fails when it is unreachable.
    ///
    /// @apiNote A bulk import calls this once before opening its transaction. Reuse-or-create makes a per-row pre-check
    ///          both pointless and subject to a race; the in-transaction account saga is the real guarantee.
    /// @throws jakarta.ws.rs.ServiceUnavailableException when the account backend is unreachable
    void assertLive();

    /// Deletes the account with the given `sub`, best-effort.
    ///
    /// @apiNote This is the bulk-import saga's compensation: the accounts a failed batch created are deleted so the
    ///          rolled-back transaction leaves no orphans. The caller logs a failed delete at WARN and continues, so an
    ///          undeletable orphan cannot mask the original provisioning failure.
    void deleteAccount(UUID sub);
}
