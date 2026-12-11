package org.bdinetwork.asr.onboarding.exceptions;

import java.net.URI;

import org.bdinetwork.asr.error.ConflictProblemException;
import org.bdinetwork.asr.error.Failures;

/**
 * Thrown when an onboarding request already exists for the same KvK number in an open state ({@code Draft},
 * {@code Submitted}, {@code UnderReview} or {@code ChangesRequested}).
 */
public class DuplicateOnboardingRequestException extends ConflictProblemException {

    /// The translation key a client words the duplicate warning by.
    public static final String KEY = "onboarding.request.duplicateInProgress";

    public DuplicateOnboardingRequestException(String message) {
        super(message);
    }

    /// Returns the duplicate message for an identifier as a person reads it, `KvK 68750110` or `München HRB 12345`.
    public static String messageFor(String identifierLabel) {
        return "An onboarding request for " + identifierLabel + " is already in progress";
    }

    @Override
    public URI getType() {
        return Failures.urn("duplicate-request");
    }

    @Override
    public String getTitle() {
        return "Duplicate request";
    }
}
