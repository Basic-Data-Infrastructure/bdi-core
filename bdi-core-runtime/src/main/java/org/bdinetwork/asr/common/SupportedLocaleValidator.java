package org.bdinetwork.asr.common;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import org.jspecify.annotations.Nullable;

/// Accepts null or a tag [SupportedLocales] holds.
public class SupportedLocaleValidator implements ConstraintValidator<SupportedLocale, String> {

    @Override
    public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
        return value == null || SupportedLocales.isSupported(value);
    }
}
