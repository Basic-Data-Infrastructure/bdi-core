package org.bdinetwork.asr.governance.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when an applicant's terms-and-conditions acceptance cannot be recorded because the register has no current
 * published Terms and Conditions version for the request's locale.
 * <p>
 * Before this exception existed, {@code OnboardingTransitionsImpl#handleTermsAndConditions} silently discarded a
 * {@code signedTermsAndConditions=true} edit in this situation: no signature was recorded and no error was
 * returned, so an applicant could believe they had accepted the terms while the request carried no record of it.
 */
public class TermsAndConditionsNotPublishedException extends ConflictProblemException {

    public TermsAndConditionsNotPublishedException(String locale) {
        super("No current Terms and Conditions version is published for locale '%s'".formatted(locale));
    }
}
