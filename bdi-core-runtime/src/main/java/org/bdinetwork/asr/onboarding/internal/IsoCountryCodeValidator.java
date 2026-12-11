package org.bdinetwork.asr.onboarding.internal;

import java.util.Locale;
import java.util.Set;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import org.bdinetwork.asr.onboarding.IsoCountryCode;
import org.jspecify.annotations.Nullable;

/// Accepts only ISO-3166-1 alpha-2 codes known to the JDK. `Locale.getISOCountries()` is the authoritative source;
/// codes are upper-cased before comparison so input case does not matter.
public class IsoCountryCodeValidator implements ConstraintValidator<IsoCountryCode, String> {

    private static final Set<String> ISO_COUNTRIES = Set.of(Locale.getISOCountries());

    @Override
    public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
        return value == null || value.isBlank() || ISO_COUNTRIES.contains(value.toUpperCase(Locale.ROOT));
    }
}
