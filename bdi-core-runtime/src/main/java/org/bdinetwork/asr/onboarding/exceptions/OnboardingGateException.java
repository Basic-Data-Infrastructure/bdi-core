package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ConflictProblemException;
import org.bdinetwork.asr.error.ViolationError;

/// A refusal by an onboarding gate that names what refused. [#violations] holds one [ViolationError] per not-good
/// [org.bdinetwork.asr.onboarding.CheckResult] the gate judged on — checkId as `field`, messageKey as `key`, the check's
/// own default message as `message` — or, from the approval gate, per refused promoted attribute.
///
/// @apiNote The submit gate ([EnrichmentIncompleteException]) and the approval gate ([ApprovalBlockedException]) both
///          render as a 409 whose `errors[]` is these violations, so the caller reads which checks refused. The entries
///          come from the [org.bdinetwork.asr.onboarding.Evaluation] that triggered the refusal and are not recomputed.
///          The request id belongs in the log rather than the `detail`, which is why the message is UUID-free.
public abstract class OnboardingGateException extends ConflictProblemException {

    private final List<ViolationError> violations;

    /// @param message a short summary sentence, without the request id (RFC 9457 `detail`)
    /// @param violations one entry per failing check, in requirement order; empty when the gate names none
    protected OnboardingGateException(String message, List<ViolationError> violations) {
        super(message);
        this.violations = List.copyOf(violations);
    }

    @Override
    public List<ViolationError> getErrors() {
        return violations;
    }

    /// Returns the named check failures behind this refusal, in requirement order; empty when the gate names none.
    public List<ViolationError> violations() {
        return violations;
    }
}
