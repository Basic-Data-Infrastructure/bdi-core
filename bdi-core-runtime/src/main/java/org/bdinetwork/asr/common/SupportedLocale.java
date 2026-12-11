package org.bdinetwork.asr.common;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.bdinetwork.asr.error.ViolationMessages.LOCALE_SUPPORTED;

/// The annotated string must be one of [SupportedLocales#tags()]. Null passes, so an absent locale stays allowed; an
/// empty or blank one does not.
@Documented
@Constraint(validatedBy = SupportedLocaleValidator.class)
@Target({ FIELD, PARAMETER, RECORD_COMPONENT })
@Retention(RUNTIME)
public @interface SupportedLocale {
    String message() default LOCALE_SUPPORTED;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
