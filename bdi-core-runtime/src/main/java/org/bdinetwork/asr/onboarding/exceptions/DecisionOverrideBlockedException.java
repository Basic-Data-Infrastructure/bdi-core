package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ViolationError;

/// Thrown when an admin verifies an acceptance decision over a not-good backing check that the country's override
/// ceiling does not admit, which approve would refuse too.
///
/// @apiNote The mapper renders this as a 409, and the inherited [OnboardingGateException#violations] carry one
///          [ViolationError] per check the ceiling does not admit.
public class DecisionOverrideBlockedException extends OnboardingGateException {

    /// @param message a short summary sentence, without the request id (RFC 9457 `detail`)
    /// @param violations one entry per not-good check the ceiling does not admit
    public DecisionOverrideBlockedException(String message, List<ViolationError> violations) {
        super(message, violations);
    }

    @Override
    public String getTitle() {
        return "Decision override blocked";
    }
}
