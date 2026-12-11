package org.bdinetwork.asr.common;

/// Turns caught exceptions into short human-readable reasons for records, problem details and operator logs.
public final class Failures {

    private Failures() {
    }

    /// Returns the failure's message, or its class name when the message is null.
    ///
    /// @apiNote Prefer this over `Throwable#getMessage()` for any reason a human reads: a bare `NullPointerException`
    ///          from a third-party client otherwise renders as the literal text "null". This is the short label beside
    ///          the stack trace, not a replacement for it.
    public static String reasonOf(Throwable failure) {
        return failure.getMessage() != null ? failure.getMessage() : failure.getClass().getSimpleName();
    }
}
