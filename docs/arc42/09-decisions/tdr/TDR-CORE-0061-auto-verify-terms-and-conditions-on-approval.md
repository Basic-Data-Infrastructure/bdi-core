---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by TDR-CORE-0071
---

# TDR-CORE-0061: Automated Verification of Terms and Conditions Signature on Onboarding Approval

*Date: 2026-09-21*  
*Status: Superseded by [TDR-CORE-0071](TDR-CORE-0071-promotion-policy-per-association.md)*<br>
*Deciders: Arjan Lobbezoo*

## Context and Problem Statement

When an administrator approves an onboarding request, [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) promotes the applicant into an Active `Participant`. During this approval transition, the applicant's attributes are transferred to the participant record via `giveAttributesTo`.

Under [TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md), the applicant's primary business register identifier and machine-derived identifiers are automatically transitioned from `Pending` to `Verified` upon approval. However, the applicant's signed Terms and Conditions attribute (`terms-and-conditions-signed`, stored as an `OnboardingDecisionAttribute`) remains in `Pending` validation status unless the administrator manually invoked the compliance verification endpoint prior to clicking "Approve".

Consequently:
1. Admitted participants inherit an unverified Terms and Conditions signature (`participant.termsAndConditionsSigned.validationStatus == Pending`), misrepresenting the compliance status of an admitted participant.
2. Administrators who have reviewed and approved an applicant are burdened with an unnecessary manual click on the compliance review screen purely to toggle the validation status of the signed terms.
3. If an administrator forgets the manual verification step before approving, the participant is created in the active registry with pending terms.

Because approving an applicant into the network represents an explicit administrative acceptance of the applicant's onboarding submission—including their signed Terms and Conditions—leaving a signed agreement in `Pending` contradicts the approval verdict.

## Considered Options

### Option 1: Auto-verify pending Terms and Conditions attribute on approval (Chosen)
- **Description**: Upon executing `OnboardingTransitions.approve`, the system inspects `request.termsAndConditionsSigned()`. If present and in `AttributeWithEvidence.Status.Pending`, it automatically transitions the attribute to `AttributeWithEvidence.Status.Verified`, records an audit entry under entity type `"TermsAndConditionsSigned"` (`Pending -> Verified`), and sets `updatedBy` to the approving administrator before delegating to `ParticipantAdmission.admit`. Explicitly `Rejected` signatures are preserved, and absent signatures are treated as a no-op.
- **Pros**:
  - Eliminates administrative friction by removing the need for a redundant manual verification step.
  - Guarantees that admitted participants hold a verified Terms and Conditions attribute upon admission.
  - Aligns with the transition and audit patterns of manual compliance verification (`transitionTermsAndConditionsSigned`) and identifier auto-verification ([TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md)).
  - Preserves administrative authority by refusing to override explicit `Rejected` verdicts.
  - Safely tolerates requests without terms (no-op).
- **Cons**: Adds an attribute mutation and audit record write to the approval transaction.

### Option 2: Auto-verify both attribute and underlying evidence row
- **Description**: In addition to transitioning `OnboardingDecisionAttribute.validationStatus` to `Verified`, also find any associated `Evidence` rows of type `TermsAndConditionsSignature` and transition their status to `Approved`.
- **Pros**: Updates all evidence entities in tandem.
- **Cons**: Violates the architectural boundary established across the evidence and attribute modules (e.g. manual compliance verification only updates the attribute validation status, not evidence rows). Blurs the line between attribute trust and evidence provenance.

### Option 3: Strictly require manual verification before approval
- **Description**: Block approval if `termsAndConditionsSigned` is in `Pending` status, forcing administrators to click "Verify" manually on the compliance panel.
- **Pros**: Requires explicit confirmation for each screen element.
- **Cons**: Adds pointless administrative friction when the admin's approval already certifies acceptance of the applicant.

## Decision Outcome

**Chosen option**: **Option 1: Auto-verify pending Terms and Conditions attribute on approval**.

### Detailed Specification

1. **Execution Point**:
   - The transition executes inside `OnboardingTransitions.approve` within the existing database transaction (`@Transactional`), after filling unanswered decisions and identifier auto-verification ([TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md)), and immediately before invoking `ParticipantAdmission.admit`.
   - Running prior to admission ensures that when `ParticipantAdmission.admit` copies attributes via `giveAttributesTo`, the `participant.termsAndConditionsSigned` attribute is created with `validationStatus = Verified`.

2. **Target Attribute**:
   - Resolved via `request.termsAndConditionsSigned()`.
   - If `termsAndConditionsSigned == null`, approval proceeds without action (graceful no-op).

3. **Status Guard**:
   - Only attributes with `validationStatus == AttributeWithEvidence.Status.Pending` are transitioned to `Verified`.
   - If the attribute is `AttributeWithEvidence.Status.Rejected` (explicitly rejected by an administrator during review), its `Rejected` status is preserved.
   - If the attribute is already `AttributeWithEvidence.Status.Verified`, no duplicate mutation or audit entry occurs.

4. **Audit Trail**:
   - For any transition from `Pending` to `Verified`, an audit record is recorded via `AuditRecorder.record`:
     - `entityType`: `"TermsAndConditionsSigned"`
     - `entityKey`: `signed.id.toString()`
     - `action`: `Action.Modified`
     - `performedBy`: `actor.sub().toString()`
     - `payload`: `new EvidenceService.StatusChange("validationStatus", "Pending", "Verified")`
   - Underlying `Evidence` rows remain unchanged, mirroring the behavior of manual compliance verification.

### Consequences

- **Positive**:
  - Admitted participants consistently hold verified Terms and Conditions attributes.
  - Simplifies administrator workflow by eliminating manual verification clicks for accepted applicants.
  - Emits clear audit records attributing the transition to the approving administrator.
  - Preserves explicit `Rejected` administrative decisions.
- **Negative**:
  - Adds a status update query and audit record to the approval transaction.
- **Neutral**:
  - Manual verification before approval is the admin's revisable answer on the decision route (`/decisions/terms-and-conditions-accepted/verify|reject`, `AttributeTransitions.transitionDecision`).

## Current Implementation

The signed Terms and Conditions are the `terms-and-conditions-accepted` Onboarding Decision Attribute ([ADR-00032](../00032-attributes-evidence-attestations.md)), declared by every evaluator of the reference association. The promotion this record decides is therefore performed by the approve fill, `OnboardingDecisionAttributeWriter.fillUnansweredDecisions`, which moves every still-Pending declared decision to `Verified` and audits it as an `OnboardingDecisionAnswer`. A `Rejected` or already `Verified` answer is left as it stands. There is no dedicated auto-verify step and no compliance verify/reject route; the admin answers the row on `/decisions/terms-and-conditions-accepted/verify|reject`. The Implementation Plan below records the original design.

## Implementation Plan

1. **Core Domain Logic**:
   - In `OnboardingTransitionsImpl.approve`, check `request.termsAndConditionsSigned()`.
   - If `Pending`, set `validationStatus = Verified`, `updatedBy = actor.sub()`, and emit an audit record via `AuditRecorder.record`.
2. **Admission Integration**:
   - Confirm that `ParticipantAdmissionImpl.giveAttributesTo` copies the verified attribute to `participant.termsAndConditionsSigned`.
3. **Automated Testing**:
   - Add integration tests verifying auto-verification of `Pending` terms, audit logging, preservation of `Rejected` terms, idempotency on already `Verified` terms, and graceful handling of absent terms.

## Related Documents

- [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) — Onboarding approval promotes the applicant to a Participant
- [TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md) — Automated Verification of Primary and Derived Identifiers on Onboarding Approval

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-21 | Proposed | Initial specification from grilling session |
| 2026-09-28 | Proposed | The promotion is carried by the approve fill of the folded `terms-and-conditions-accepted` decision (COMP-1249) |
| 2026-09-28 | Superseded by TDR-CORE-0071 | Promotion verifies the association's configured attribute set, and a Rejected terms decision refuses approve (COMP-1240) |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
