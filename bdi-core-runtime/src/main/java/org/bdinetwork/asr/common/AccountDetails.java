package org.bdinetwork.asr.common;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

/// What the account backend holds about one person, read live: their display name, e-mail and chosen locale. Each part
/// is null when the account does not set it.
///
/// @param fullName the account's first and last name joined, or null when it has neither
/// @param email    the account's e-mail address
/// @param locale   the locale the person chose for their own account
public record AccountDetails(@Nullable String fullName, @Nullable String email, @Nullable Locale locale) {
}
