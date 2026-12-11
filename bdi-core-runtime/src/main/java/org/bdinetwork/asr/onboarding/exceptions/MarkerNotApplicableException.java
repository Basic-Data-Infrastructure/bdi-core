package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;

/**
 * Thrown when an onboarding-request marker verb ({@code deletePermanently}/{@code sendReminder}) is called on a request
 * whose current state does not meet the verb's precondition.
 */
public class MarkerNotApplicableException extends ConflictProblemException {
    public MarkerNotApplicableException(String message) {
        super(message);
    }

    @Override
    public String getTitle() {
        return "Marker not applicable";
    }
}
