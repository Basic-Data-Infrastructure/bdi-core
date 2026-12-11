package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ViolationError;

/// Thrown when an admin tries to `approve` a request whose live Evaluation still holds a not-good check above
/// `ADVISORY`, or whose promoted attribute set holds an attribute the promotion policy's mode refuses.
///
/// @apiNote The mapper renders this as a 409: the request's admission state forbids approval. The inherited
///          [OnboardingGateException#violations] carry one [ViolationError] per check no eligible override clears, or
///          per refused attribute: its identifier URI or decision id as `field`, its status in `message`.
public class ApprovalBlockedException extends OnboardingGateException {

    /// @param message a short summary sentence, without the request id (RFC 9457 `detail`)
    /// @param violations one entry per check that no override clears, or per refused attribute
    public ApprovalBlockedException(String message, List<ViolationError> violations) {
        super(message, violations);
    }

    @Override
    public String getTitle() {
        return "Approval blocked";
    }
}
