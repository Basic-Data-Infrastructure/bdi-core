package org.bdinetwork.asr.onboarding;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import org.bdinetwork.asr.onboarding.internal.IsoCountryCodeValidator;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.bdinetwork.asr.error.ViolationMessages.COUNTRY_CODE_NOT_ISO;

/// The annotated string must be a valid ISO-3166-1 alpha-2 country code (case-insensitive), as known to the running
/// JDK. Null/blank passes (let `@NotNull`/`@NotBlank` own presence).
@Documented
@Constraint(validatedBy = IsoCountryCodeValidator.class)
@Target({ FIELD, PARAMETER, RECORD_COMPONENT })
@Retention(RUNTIME)
public @interface IsoCountryCode {
    String message() default COUNTRY_CODE_NOT_ISO;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
