package org.bdinetwork.asr.onboarding.exceptions;

import java.util.List;

import org.bdinetwork.asr.error.ViolationError;

/// Thrown when a requestor tries to `submit` or `resubmit` before their Intake Country's systematic onboarding
/// requirements are met.
///
/// @apiNote The mapper renders this as a 409: the request's current data forbids the transition. The inherited
///          [OnboardingGateException#violations] carry one [ViolationError] per failing submit-blocking check.
public class EnrichmentIncompleteException extends OnboardingGateException {

    /// A refusal with no named violations (kept for callers that only need the generic guard message), so
    /// [OnboardingGateException#violations] is empty.
    public EnrichmentIncompleteException(String message) {
        this(message, List.of());
    }

    /// @param message a short summary sentence, without the request id (RFC 9457 `detail`)
    /// @param violations one entry per failing submit-blocking check
    public EnrichmentIncompleteException(String message, List<ViolationError> violations) {
        super(message, violations);
    }

    @Override
    public String getTitle() {
        return "Enrichment incomplete";
    }
}
