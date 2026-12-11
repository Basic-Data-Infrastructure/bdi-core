package org.bdinetwork.asr.error;

import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;

import org.bdinetwork.asr.onboarding.CheckResult;

/**
 * Standardized creation of domain failures, URNs, and violations.
 */
public final class Failures {

    private static final Pattern CAMEL_CASE = Pattern.compile("([a-z])([A-Z]+)");
    private static final String URN_PREFIX = "urn:asr:problem:";

    private Failures() {
    }

    /**
     * Creates an RFC 9457 'type' URI from a slug.
     */
    public static URI urn(String slug) {
        return URI.create(URN_PREFIX + slug);
    }

    /**
     * Derives an RFC 9457 'type' URI from an exception class name.
     * <p>
     * Example: {@code DuplicateOnboardingRequestException} becomes {@code urn:asr:problem:duplicate-onboarding-request}.
     */
    public static URI urnFromClass(Class<?> exceptionClass) {
        String name = exceptionClass.getSimpleName();
        if (name.endsWith("Exception")) {
            name = name.substring(0, name.length() - 9);
        }
        String slug = CAMEL_CASE.matcher(name).replaceAll("$1-$2").toLowerCase();
        return urn(slug);
    }

    /**
     * Maps a {@link CheckResult} to a {@link ViolationError}.
     */
    public static ViolationError from(CheckResult result) {
        return new ViolationError(result.checkId(), result.defaultMessage(), result.messageKey());
    }

    /**
     * Maps a list of {@link CheckResult}s to a list of {@link ViolationError}s.
     */
    public static List<ViolationError> from(List<CheckResult> results) {
        return results.stream().map(Failures::from).toList();
    }

    /**
     * Creates a {@link ViolationError} from a field, message, and a template key.
     *
     * @param template the message template (e.g. {@code {onboarding.validation.legalName.notBlank}})
     */
    public static ViolationError violation(String field, String message, String template) {
        return new ViolationError(field, message, extractKey(template));
    }

    private static String extractKey(String template) {
        if (template.startsWith("{") && template.endsWith("}")) {
            return template.substring(1, template.length() - 1);
        }
        return template;
    }
}
