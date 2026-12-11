package org.bdinetwork.asr.onboarding.exceptions;

import org.bdinetwork.asr.error.ConflictProblemException;
import org.bdinetwork.asr.onboarding.entity.OnboardingRequest.Status;

/**
 * Thrown when an illegal onboarding lifecycle move is attempted.
 */
public class IllegalTransitionException extends ConflictProblemException {

    public IllegalTransitionException(Status from, Status to) {
        super("Illegal onboarding-request transition: " + from + " -> " + to);
    }

    @Override
    public String getTitle() {
        return "Illegal transition";
    }
}
