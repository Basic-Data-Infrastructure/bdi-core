package org.bdinetwork.asr.onboarding.internal;

import java.util.regex.Pattern;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import org.bdinetwork.asr.onboarding.ApplicantEmail;
import org.jspecify.annotations.Nullable;

import static org.bdinetwork.asr.error.ViolationMessages.APPLICANT_EMAIL_DOMAIN;

/// Decides an applicant email in one pass, so a single value can never report both "malformed" and "no top-level
/// domain". Well-formed means one `@` between a local part and a domain:
///
/// - the local part is dot-separated atoms of letters and digits in any script plus the RFC 5322 `atext` symbols, so
///   internationalised addresses (`naïve@bücher.de`) pass and quoted local parts do not;
/// - the domain is dot-separated labels of letters and digits in any script, with inner hyphens;
/// - the local part is at most 64 characters, the domain at most 255 and each label at most 63.
///
/// A well-formed address then needs a top-level domain of two or more ASCII letters, the rule the portals check before
/// submit, so a non-Latin top-level domain (`name@例え.テスト`) reports as missing one.
public class ApplicantEmailValidator implements ConstraintValidator<ApplicantEmail, String> {

    private static final int MAX_LOCAL_LENGTH = 64;
    private static final int MAX_DOMAIN_LENGTH = 255;

    private static final String ATOM = "[\\p{L}\\p{N}!#$%&'*+/=?^_`{|}~-]+";
    private static final String LABEL = "[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?";

    private static final Pattern LOCAL_PART = Pattern.compile(ATOM + "(?:\\." + ATOM + ")*");
    private static final Pattern DOMAIN = Pattern.compile(LABEL + "(?:\\." + LABEL + ")*");
    private static final Pattern TOP_LEVEL_DOMAIN = Pattern.compile("\\.[a-zA-Z]{2,}$");

    @Override
    public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        if (!isWellFormed(value)) {
            return false;
        }
        if (!TOP_LEVEL_DOMAIN.matcher(value).find()) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(APPLICANT_EMAIL_DOMAIN).addConstraintViolation();
            return false;
        }
        return true;
    }

    private static boolean isWellFormed(String value) {
        int at = value.indexOf('@');
        if (at < 0 || at != value.lastIndexOf('@')) {
            return false;
        }
        String local = value.substring(0, at);
        String domain = value.substring(at + 1);
        return local.length() <= MAX_LOCAL_LENGTH && domain.length() <= MAX_DOMAIN_LENGTH
                && LOCAL_PART.matcher(local).matches() && DOMAIN.matcher(domain).matches();
    }
}
