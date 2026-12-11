package org.bdinetwork.asr.onboarding;

import java.util.List;

import org.jspecify.annotations.Nullable;

/// What one [OnboardingCheck] found about a request: its [CheckOutcome] together with the attestations it read to reach
/// it. It is the one value a check returns, so what a check declares is by construction what it read.
///
/// @param outcome      what the check found
/// @param attestations the attestations the check read: `null` for a check that reads none at all, empty for one that
///                     looked for attestations and found none, non-empty — in a stable order — for one that found some
public record CheckFinding(CheckOutcome outcome, @Nullable List<AttestationRead> attestations) {

    public CheckFinding {
        attestations = attestations == null ? null : List.copyOf(attestations);
    }

    /// Returns the finding of a check that reads no attestations: `outcome` alone.
    public static CheckFinding of(CheckOutcome outcome) {
        return new CheckFinding(outcome, null);
    }

    /// Returns the finding of a check that read `attestations` to reach `outcome`.
    public static CheckFinding of(CheckOutcome outcome, List<AttestationRead> attestations) {
        return new CheckFinding(outcome, attestations);
    }
}
