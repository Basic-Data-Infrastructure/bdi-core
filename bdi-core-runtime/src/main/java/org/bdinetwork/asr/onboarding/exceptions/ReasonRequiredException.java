package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ValidationProblemException;
import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.onboarding.dto.DecisionAnswerReq;
import org.jspecify.annotations.Nullable;

/// Thrown when an admin's assessment of an identifier, an evidence, a judgement or an acceptance decision arrives
/// without a reason: no body, no `reason` field, or a blank one.
///
/// @apiNote The mapper renders this as a 400 of type `urn:asr:problem:reason-required` whose one `errors[]` entry names
///          the `reason` field. It is raised before anything is read or written, so a refused call changes nothing.
public class ReasonRequiredException extends ValidationProblemException {

    private static final ViolationError REASON_NOT_BLANK = new ViolationError("reason", "must not be blank",
            "onboarding.validation.reason.notBlank");

    /// @param message a short summary sentence naming the action that needs a reason (RFC 9457 `detail`)
    public ReasonRequiredException(String message) {
        super(message, List.of(REASON_NOT_BLANK));
    }

    /// Returns the trimmed reason of `body`.
    ///
    /// @param action the action the reason justifies, as the refusal's `detail` names it, e.g. `Rejecting evidence`
    /// @throws ReasonRequiredException when `body` is absent or carries no non-blank reason
    public static String require(@Nullable DecisionAnswerReq body, String action) {
        var reason = body == null ? null : body.reason();
        if (reason == null || reason.isBlank()) {
            throw new ReasonRequiredException(action + " needs a reason");
        }
        return reason.strip();
    }
}
