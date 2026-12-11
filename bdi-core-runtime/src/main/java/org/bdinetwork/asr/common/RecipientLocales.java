package org.bdinetwork.asr.common;

import java.util.Locale;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

/// The one ladder every contact or applicant mail resolves its language through: the recipient's account locale, then
/// the locale chosen at intake (onboarding mail only), then the organisation country's language when it has a single
/// supported one, then English. Never the JVM default.
public final class RecipientLocales {

    private RecipientLocales() {
    }

    /// @param accountLocale the recipient's own account locale, empty when unknown
    /// @param intakeLocale  the locale chosen at intake; empty for a mail that has no intake
    /// @param countryCode   the organisation's ISO 3166-1 alpha-2 country, or null
    public static Locale resolve(
            Optional<Locale> accountLocale,
            Optional<Locale> intakeLocale,
            @Nullable String countryCode) {
        return accountLocale.or(() -> intakeLocale).or(() -> languageOf(countryCode)).orElse(Locale.ENGLISH);
    }

    /// The single supported language of `countryCode`, empty for a country without one.
    public static Optional<Locale> languageOf(@Nullable String countryCode) {
        if (countryCode == null) {
            return Optional.empty();
        }
        return switch (countryCode.trim().toUpperCase(Locale.ROOT)) {
        case "NL" -> Optional.of(Locale.forLanguageTag("nl"));
        case "DE", "AT" -> Optional.of(Locale.GERMAN);
        default -> Optional.empty();
        };
    }
}
