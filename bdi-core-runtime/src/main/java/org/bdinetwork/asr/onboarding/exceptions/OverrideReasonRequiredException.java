package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ValidationProblemException;
import org.bdinetwork.asr.error.ViolationError;

/// Thrown when an acceptance decision is answered against its advice without a reason, by the admin's own answer or by
/// the approve that fills it.
///
/// @apiNote The mapper renders this as a 400 whose one `errors[]` entry names the `reason` field.
public class OverrideReasonRequiredException extends ValidationProblemException {

    private static final ViolationError REASON_NOT_BLANK = new ViolationError("reason", "must not be blank",
            "onboarding.validation.overrideReason.notBlank");

    /// @param message a short summary sentence naming the decisions, without the request id (RFC 9457 `detail`)
    public OverrideReasonRequiredException(String message) {
        super(message, List.of(REASON_NOT_BLANK));
    }
}
