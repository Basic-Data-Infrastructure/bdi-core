package org.bdinetwork.asr.onboarding;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import org.bdinetwork.asr.onboarding.internal.WebsiteUrlValidator;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.bdinetwork.asr.error.ViolationMessages.WEBSITE_MAX_LENGTH;
import static org.bdinetwork.asr.error.ViolationMessages.WEBSITE_URL;

/// The annotated string must be empty, an absolute `http`/`https` URL with a host, or a scheme-less website such as
/// `www.example.nl` that is stored completed with `https://`. Any other scheme — `javascript:`, `data:`, `vbscript:`,
/// `ftp:` — is rejected, so a stored website can be rendered as a link without becoming a script link. Null passes.
///
/// The value as typed is capped by `@Size`; this constraint caps the value as stored. A scheme-less website no longer
/// than [#max()] whose completed form is longer is refused with
/// [org.bdinetwork.asr.error.ViolationMessages#WEBSITE_SIZE], the key `@Size` reports, so each over-long website carries
/// one length violation.
@Documented
@Constraint(validatedBy = WebsiteUrlValidator.class)
@Target({ FIELD, PARAMETER, RECORD_COMPONENT })
@Retention(RUNTIME)
public @interface WebsiteUrl {
    String message() default WEBSITE_URL;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /// The longest website, as stored, that is accepted.
    int max() default WEBSITE_MAX_LENGTH;
}
