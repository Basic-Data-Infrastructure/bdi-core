package org.bdinetwork.asr.onboarding.internal;

import org.jspecify.annotations.Nullable;

/// One identifier write a guard refused: an enricher derived `attemptedValue` under `scheme`, but it conflicts with
/// `existingValue`, a value the request keeps. Recorded as JSON on [EnrichmentRunRecord] and shown to the admin as a
/// discrepancy item on the review screen.
///
/// @apiNote The conflict is one of three [Reason]s. The admin resolves the discrepancy; the request's status is
///          untouched.
/// @param scheme         the identifier scheme URI the refused value falls under
/// @param attemptedValue the value the enricher derived
/// @param existingValue  the request value it conflicts with: the protected identifier, the Intake Country, or the legal
///                       name, per [#reason]
/// @param reason         why the write was refused; null on a row recorded before reasons existed, which
///                       [#reasonOrCollision] reads as [Reason#COLLISION]
public record BlockedIdentifierWrite(
        String scheme,
        String attemptedValue,
        String existingValue,
        @Nullable Reason reason) {

    /// Creates a block for a value that collides with a protected identifier under the same scheme.
    public BlockedIdentifierWrite(String scheme, String attemptedValue, String existingValue) {
        this(scheme, attemptedValue, existingValue, Reason.COLLISION);
    }

    /// Returns [#reason], reading a row recorded before reasons existed as [Reason#COLLISION].
    public Reason reasonOrCollision() {
        return reason == null ? Reason.COLLISION : reason;
    }

    /// Why a guard refused an identifier write.
    public enum Reason {

        /// The request already carries a protected, differing value under the scheme: a verified or admin-accepted
        /// identifier, or one the requestor submitted at intake.
        COLLISION,

        /// The source places the identifier's company in another country than the request's Intake Country.
        FOREIGN_COUNTRY,

        /// None of the names the source reports for the identifier's company matches the request's legal name.
        NAME_MISMATCH
    }
}
