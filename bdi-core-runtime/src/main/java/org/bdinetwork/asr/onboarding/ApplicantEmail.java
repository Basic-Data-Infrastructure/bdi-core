package org.bdinetwork.asr.onboarding;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotBlank;

import org.bdinetwork.asr.onboarding.internal.ApplicantEmailValidator;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.bdinetwork.asr.error.ViolationMessages.APPLICANT_EMAIL_MALFORMED;
import static org.bdinetwork.asr.error.ViolationMessages.APPLICANT_EMAIL_NOT_BLANK;

/// The annotated string must be a present, well-formed email address whose domain carries a real top-level domain. One
/// value yields at most one violation: `APPLICANT_EMAIL_NOT_BLANK` for null or blank, `APPLICANT_EMAIL_MALFORMED` for a
/// malformed address, `APPLICANT_EMAIL_DOMAIN` for a well-formed one without a top-level domain (`name@organisation`).
@Documented
@NotBlank(message = APPLICANT_EMAIL_NOT_BLANK)
@Constraint(validatedBy = ApplicantEmailValidator.class)
@Target({ FIELD, PARAMETER, RECORD_COMPONENT })
@Retention(RUNTIME)
public @interface ApplicantEmail {
    /// The message for a malformed address. A well-formed address without a top-level domain always
    /// reports `APPLICANT_EMAIL_DOMAIN`.
    String message() default APPLICANT_EMAIL_MALFORMED;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
