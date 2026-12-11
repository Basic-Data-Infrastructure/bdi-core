package org.bdinetwork.asr.onboarding;

import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;

/// A bulk-intake row that pairs an intake request with its applicant email and its sheet row.
///
/// @param sheetRow       the 1-based sheet row, header at row 1; the intake gate addresses this row's errors
///                       `row[sheetRow].<field>`
/// @param applicantEmail the email the row's Keycloak account is provisioned for
public record IntakeRow(int sheetRow, CreateOnboardingReq request, String applicantEmail) {
}
