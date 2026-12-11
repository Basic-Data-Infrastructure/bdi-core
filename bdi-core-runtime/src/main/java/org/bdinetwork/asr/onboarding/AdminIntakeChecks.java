package org.bdinetwork.asr.onboarding;

/// Bean Validation group for the checks only an admin-keyed or bulk-imported
/// [org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq] must pass, on top of the `Default` group.
///
/// @apiNote A self-service intake hands the core no applicant name, so the name is required only under this group.
public interface AdminIntakeChecks {
}
