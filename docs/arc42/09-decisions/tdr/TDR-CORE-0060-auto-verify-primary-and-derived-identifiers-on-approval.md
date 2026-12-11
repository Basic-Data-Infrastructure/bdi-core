---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by TDR-CORE-0071
---

# TDR-CORE-0060: Automated Verification of Primary and Derived Identifiers on Onboarding Approval

*Date: 2026-09-21*  
*Status: Superseded by [TDR-CORE-0071](TDR-CORE-0071-promotion-policy-per-association.md)*<br>
*Deciders: Arjan Lobbezoo*

## Context and Problem Statement

When an administrator approves an onboarding request, [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) promotes the applicant into an Active `Participant` and provisions the corresponding Keycloak organization per [TDR-CORE-0054](TDR-CORE-0054-stable-organization-mapping.md). As part of this provisioning, `grantOrganization` populates Keycloak's `legal_identifiers` attribute with the participant's verified legal entity identifiers ([TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md)).

The earlier implementation coupled acceptance judgements (`valid-registered-company`) to the monolithic `identifier.verified` action. That coupling was later removed: Marketplace's [TDR-MARKETPLACE-0056](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0056-per-scheme-identifier-verification-checks.md) is a downstream example of decomposed per-scheme checks, not the authority for Core's approval behavior. The remaining operational failure mode was:

If an administrator accepts an applicant by clicking "Approve" without having clicked "Verify" on each individual identifier card in the review portal, all of the applicant's `LegalEntityIdentifier` rows remain in `Pending` validation status. Consequently:
1. `grantOrganization` filters strictly for `validationStatus == AttributeWithEvidence.Status.Verified` and maps an empty list of identifiers to Keycloak.
2. The newly admitted participant's Keycloak organization receives an empty `legal_identifiers` attribute, preventing issued access tokens from carrying legal entity identifier claims.
3. Network federation fails for the participant, creating severe operational friction and requiring manual database or API intervention to correct.

Because the administrator has explicitly accepted the applicant into the network, leaving the applicant's primary business register identifier and its machine-derived identifiers in `Pending` contradicts the intent of the approval and severely degrades system utility.

## Considered Options

### Option 1: Auto-verify primary and derived identifiers on approval (Chosen)
- **Description**: Upon executing `OnboardingTransitions.approve`, the system automatically transitions the request's primary business register identifier (as designated by `OrganizationAliasSchemes` / [TDR-CORE-0055](TDR-CORE-0055-primary-business-register-identifier-precedence.md)) and all machine-derived identifiers (identified by an attestation of the `derived` Attestation Type, which the evidence type catalogue declares only for the minting evidence types) from `Pending` to `Verified`.
- **Pros**:
  - Guarantees that admitted participants immediately receive full Keycloak organization claims for their canonical business register identifier and derived identifiers (e.g. EUID, VAT, LEI).
  - Eliminates administrative friction by removing the need for redundant manual clicks on individual identifiers during review.
  - Safely restricts automated transition to trusted identifiers, leaving unverified secondary intake inputs in `Pending`.
  - Preserves explicit negative administrative findings: identifiers marked `Rejected` are never overridden.
- **Cons**: Requires additional transition and audit recording logic within the approval transaction.

### Option 2: Auto-verify all non-rejected identifiers on approval
- **Description**: Automatically transition every identifier present on the request that is not `Rejected` to `Verified` upon approval.
- **Pros**: Maximum claim completeness in Keycloak.
- **Cons**: Risks elevating unvetted secondary identifiers submitted at intake (which lacked automatic register verification) to `Verified` status without review.

### Option 3: Primary identifier only
- **Description**: Automatically verify only the primary business register identifier upon approval, leaving all derived identifiers in `Pending` unless individually verified.
- **Pros**: Narrowest scope of automated mutation.
- **Cons**: Leaves derived identifiers (EUID, VAT, LEI) absent from Keycloak token claims unless manually verified one-by-one by the administrator.

## Decision Outcome

**Chosen option**: **Option 1: Auto-verify primary and derived identifiers on approval**.

### Detailed Specification

1. **Execution Point**:
   - The transition runs inside `OnboardingTransitions.approve` within the existing approval database transaction, after recording acceptances and before delegating to `ParticipantAdmission.admit`.
   - Running prior to admission ensures that when `ParticipantAdmission.admit` calls `grantOrganization`, the identifiers transferred to the `Participant` already hold `validationStatus = Verified`, allowing Keycloak organization provisioning to capture them immediately.

2. **Target Identifiers**:
   - **Primary Identifier**: The identifier whose scheme matches the intake country's designated alias scheme via `IdentifierRanking.forCountry(schemes, request.countryCode).isPrimary(identifier)`.
   - **Derived Identifiers**: Any identifier that at least one `Evidence` row attests under the `derived` Attestation Type (such as EUID derived via `NlEuidEnricher` / `BeEuidEnricher`, VAT derived via `BeVatEnricher`, or LEI derived via `GleifEnricher`). Automatic check evidence — a register extract, a VAT validation, an eHerkenning login — attests `present`, `active` or `identity` and does not make an identifier derived.
   - Secondary intake identifiers not attested `derived` and not matching the primary scheme remain untouched in `Pending`, whether or not a check confirmed them.
   - Only evidence that is not soft-deleted counts: an identifier whose only `derived` attestation hangs on soft-deleted evidence is not derived. `AttributeWithEvidence.liveAttestationTypes` holds that rule once: `AttributeWithEvidence.isAttestedAs` reads it for approval and for the enrichment overwrite lock (`DerivedIdentifierPolicy.isOverwritable`), and `EnrichmentView` reads it for the mint steps' idempotence check (`EnrichmentView.hasDerivedIdentifierUnder`).

3. **Status Guard**:
   - Only identifiers currently in `AttributeWithEvidence.Status.Pending` are transitioned to `Verified`.
   - If an identifier was explicitly marked `Rejected` by an administrator during review, its `Rejected` status is strictly preserved.
   - If an identifier is already `Verified`, no duplicate transition occurs.

4. **Audit Trail**:
   - For every identifier transitioned from `Pending` to `Verified`, an audit event is recorded via `AuditRecorder.record` under entity type `"LegalEntityIdentifier"`, action `Modified`, referencing the approving administrator's subject (`actor.sub()`), with a payload representing the status transition (`Pending -> Verified`).
   - No synthetic or redundant `Evidence` rows are generated; the approval action itself is documented through the audit trail.

### Consequences

- **Positive**:
  - Keycloak organizations are reliably provisioned with verified legal identifiers upon admission, ensuring valid token claims across the BDI network.
  - Streamlines back-office review workflows, allowing administrators to focus on substantive validation without repetitive clicks.
  - Preserves integrity by respecting explicit `Rejected` decisions.
- **Negative**:
  - Adds status update queries and audit trail writes to the approval transaction.
- **Neutral**:
  - Manual verification actions in `RequestDetailsView.vue` remain functional and can still be used prior to approval if desired.

## Implementation Plan

1. **Core Domain Logic**:
   - In `OnboardingTransitionsImpl.approve`, resolve the primary scheme via `OrganizationAliasSchemes` and identify qualifying primary and derived identifiers on the `OnboardingRequest`.
   - Transition eligible `Pending` identifiers to `Verified` and record the transition on the audit log.
2. **Admission Integration**:
   - Ensure `ParticipantAdmissionImpl.admit` passes all newly verified identifiers through to Keycloak via `grantOrganization`.
3. **Automated Testing**:
   - Add integration tests verifying that approving an onboarding request with pending primary and derived identifiers transitions them to `Verified`, records audit events, preserves `Rejected` identifiers, and provisions them into the Keycloak organization.

## Related Documents

- [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) — Onboarding approval promotes the applicant to a Participant
- [TDR-CORE-0039](TDR-CORE-0039-keycloak-legal-identifiers-claim.md) — Keycloak Client and Organization Attributes for legal_identifiers Claim
- [TDR-CORE-0054](TDR-CORE-0054-stable-organization-mapping.md) — Stable Mapping of Participants to Keycloak 26 Organizations
- [TDR-CORE-0055](TDR-CORE-0055-primary-business-register-identifier-precedence.md) — Primary Business Register Identifier Precedence and Wire Exposure
- [TDR-MARKETPLACE-0056](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0056-per-scheme-identifier-verification-checks.md) — downstream historical context: Per-Scheme Legal Entity Identifier Verification Checks

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-21 | Proposed | Initial specification from grilling session |
| 2026-09-25 | Proposed | Soft-deleted evidence does not make an identifier derived (COMP-1266) |
| 2026-09-28 | Superseded by TDR-CORE-0071 | Promotion verifies the association's configured attribute set, and a Rejected primary or derived identifier refuses approve (COMP-1240) |
| 2026-12-07 | Superseded by TDR-CORE-0071 | Factual correction (COMP-333): clarified that Marketplace TDR-MARKETPLACE-0056 is a downstream example, not authority for Core approval behavior; decision unchanged. |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
