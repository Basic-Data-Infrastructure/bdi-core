package org.bdinetwork.asr.document;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/// The rule a document type applies to a document's business-validity expiry date at store time.
public enum ExpiryPolicy {

    /// No expiry date may be supplied (e.g. a signed contract acceptance does not expire).
    FORBIDDEN,

    /// An expiry date may be supplied or omitted.
    OPTIONAL,

    /// An expiry date must be supplied.
    REQUIRED;

    /// Returns true when the presence or absence of `expiryDate` is allowed by this policy.
    ///
    /// @apiNote [DocumentService] turns a `false` into an
    ///          [org.bdinetwork.asr.document.exceptions.ExpiryPolicyViolationException].
    /// @param expiryDate the expiry date offered at store time, or null when none was supplied
    public boolean permits(@Nullable LocalDate expiryDate) {
        return switch (this) {
        case FORBIDDEN -> expiryDate == null;
        case OPTIONAL -> true;
        case REQUIRED -> expiryDate != null;
        };
    }
}
