package org.bdinetwork.asr.onboarding.internal;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import org.bdinetwork.asr.onboarding.WebsiteUrl;
import org.jspecify.annotations.Nullable;

import static org.bdinetwork.asr.error.ViolationMessages.WEBSITE_SIZE;

/// Accepts a website [WebsiteUrls#normalise] can store — empty, a scheme-less value it completes with `https://`, or an
/// absolute `http`/`https` URL with a host — and whose stored form is no longer than [WebsiteUrl#max()].
public class WebsiteUrlValidator implements ConstraintValidator<WebsiteUrl, String> {

    private int max;

    @Override
    public void initialize(WebsiteUrl constraint) {
        max = constraint.max();
    }

    @Override
    public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
        String stored;
        try {
            stored = WebsiteUrls.normalise(value);
        } catch (IllegalArgumentException notAWebsite) {
            return false;
        }
        if (value != null && value.length() <= max && stored != null && stored.length() > max) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(WEBSITE_SIZE).addConstraintViolation();
            return false;
        }
        return true;
    }
}
