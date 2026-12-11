package org.bdinetwork.asr.onboarding;

import java.util.List;
import java.util.UUID;

import org.bdinetwork.asr.error.ViolationError;
import org.bdinetwork.asr.onboarding.dto.CreateOnboardingReq;
import org.bdinetwork.asr.onboarding.dto.OnboardingReqResp;
import org.bdinetwork.asr.onboarding.exceptions.ActiveParticipantExistsException;
import org.bdinetwork.asr.onboarding.exceptions.BulkImportValidationException;

/// The onboarding module's intake seam: the surface that persists new onboarding requests, one at a time or as a bulk
/// import. A duplicate open business-register identifier is allowed and surfaced as a warning; only an existing active
/// participant fails intake.
///
/// @apiNote Callers inject this interface rather than the implementation hidden in `onboarding.internal`. The country
///          providers reach the same intake through [org.bdinetwork.asr.onboarding.OnboardingCallback].
public interface OnboardingIntake {

    /// Persists a new onboarding request in `Created` state.
    ///
    /// @apiNote The caller names the applicant only by email, never by a `createdBy`/`origin` pair: `save` provisions
    ///          the Keycloak account for that email as `AccountOrigin.SELF_SERVICE` — minting one, or reusing an
    ///          existing account of the same email. `AccountOrigin.ADMIN_INVITATION` is never reachable through this
    ///          seam — only [#importAll]'s own provisioning states it.
    /// @param applicantEmail the anonymous applicant's email, as the intake form supplied it
    /// @throws ActiveParticipantExistsException when a participant already exists for any of the identifiers
    OnboardingReqResp save(CreateOnboardingReq request, String applicantEmail);

    /// Creates every request of a bulk import in one transaction, all-or-nothing against the intake-grade gate: Bean
    /// Validation on each [CreateOnboardingReq] and each row's own applicant email, plus the participant-exists rule.
    /// The Onboarding Evaluator is not consulted, and a duplicate open request for an identifier stays a warning rather
    /// than an error.
    ///
    /// A failing row leaves nothing persisted and raises one [BulkImportValidationException] carrying every row's
    /// failures, addressed as `row[N].<field>` with `N` the row's [IntakeRow#sheetRow]. A participant-exists conflict is
    /// one such row error.
    ///
    /// Once all rows are persisted, every Keycloak account is provisioned inside the same transaction with no mail sent,
    /// and each request is stamped with its `applicantUserId`. A provisioning failure mid-batch deletes only the
    /// accounts this batch created and rolls the transaction back, leaving zero requests and zero mails. Confirmation
    /// and invitation mails fire after commit; a row whose account is already claimed is held for its holder and gets
    /// the confirm-application mail instead of an invitation. One Keycloak liveness probe runs before the work and fails
    /// with 503 when Keycloak is down.
    ///
    /// @apiNote Every bulk-import row is always `AccountOrigin.ADMIN_INVITATION`, provisioned eagerly and
    ///          unconditionally, so it never goes through [#save].
    /// @param rows      the rows to persist, in sheet order
    /// @param createdBy the importing admin's Keycloak `sub`, stamped as `createdBy` on every row
    /// @return the created requests in row order, each carrying its `requestId` and a nullable duplicate warning
    /// @throws BulkImportValidationException                                               when any row fails the
    ///                                                                                     intake-grade gate
    /// @throws org.bdinetwork.asr.onboarding.exceptions.AccountProvisioningFailedException when an account could not be
    ///                                                                                     provisioned
    /// @throws jakarta.ws.rs.ServiceUnavailableException                                   when Keycloak is unreachable
    List<OnboardingReqResp> importAll(List<IntakeRow> rows, UUID createdBy);

    /// Returns every failure of [#importAll]'s intake-grade gate for the given rows, persisting nothing.
    ///
    /// @apiNote For a caller that must merge the gate's errors with failures of its own into one report. It skips the
    ///          Keycloak liveness probe, and [#importAll] gates again inside its own transaction.
    /// @return the failures in the order of `rows`, each row's sorted by field, then message
    List<ViolationError> validateRows(List<IntakeRow> rows);
}
