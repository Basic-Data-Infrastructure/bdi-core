---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0062: Participant Profile Attention Count Derived from Attribute Validation Status

*Date: 2026-09-21*  
*Status: Proposed*  
*Deciders: Arjan Lamers*

## Context and Problem Statement

When an applicant is approved into the Association Register (ASR) as an active participant, all primary and machine-derived identifiers are auto-verified ([TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md)) and the signed Terms and Conditions attribute is auto-verified ([TDR-CORE-0061](TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md)). In both decisions, underlying `Evidence` entities (such as `TermsAndConditionsSignature` or applicant document uploads) are intentionally preserved in their submission state (e.g. `validationStatus = Pending`) to protect audit provenance and avoid fabricating evidence check approvals.

In COMP-954 (2026-08-31), the participant self-service profile tab structure was redesigned:
1. The standalone read-only **Verification** tab, which previously displayed the flattened list of raw evidence rows, was removed and replaced by a document-centric **Documents** tab.
2. The summary strip's attention tile arrow link was redirected to the **Identifiers** tab (`Identifiers →`).
3. However, `attentionCount` in `profileRows.ts` was left unchanged from its initial implementation (COMP-383 / COMP-397), where it counted raw evidence rows whose status was not `Approved` (`rows.filter(row => row.status !== 'Approved').length`).

As a result:
- Newly approved participants logging into their self-service profile are greeted by an alarming warning tile:
  ```text
  2 items need your attention
  Oldest verification: 21 Sept 2026
  Identifiers →
  ```
- Clicking **Identifiers →** navigates to the Identifiers tab, where every identifier (and Terms & Conditions) is displayed with a green `Verified` badge.
- The participant is directed to act on items that do not exist on the linked tab, cannot be modified or cleared by them, and are already legally verified in the register.

The attention count must accurately reflect what requires attention on the target tab.

## Considered Options

### Option 1: Derive attention count from participant attribute validation statuses (Chosen)
- **Description**: Calculate `attentionCount` from the participant's displayed attributes—specifically `profile.identifiers` and `profile.termsAndConditions`. An item requires attention if its `validationStatus` is not `Verified` (i.e. `Pending` or `Rejected`).
- **Pros**:
  - Restores 1:1 alignment between the warning tile ("N items need your attention", linking to `Identifiers →`) and the status chips displayed on the Identifiers tab.
  - Newly approved participants whose identifiers and terms are verified see the green confirmation tile ("Everything the register holds is current") with zero false alarms.
  - If an identifier or term actually requires attention (e.g. a rejected identifier or pending manual vetting), the count precisely matches the non-verified badges on the screen.
  - Leaves the backend domain model and evidence provenance completely untouched.
- **Cons**: Requires updating the signature and callers of `attentionCount` in `asr-frontend`.

### Option 2: Mutate backend Evidence entities to Approved on approval
- **Description**: In `OnboardingTransitionsImpl.approve`, mutate all underlying `Evidence` entities to `validationStatus = Approved`.
- **Pros**: Makes raw evidence status match attribute status.
- **Cons**: Explicitly violates the architectural boundaries defined in [TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md) and [TDR-CORE-0061](TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md). Falsifies provenance records of what checks actually occurred during submission.

### Option 3: Restore the Verification tab
- **Description**: Revert the COMP-954 tab restructuring and bring back the raw evidence table.
- **Pros**: Matches the original COMP-383 design.
- **Cons**: Regresses UX decisions made in COMP-954; participants do not need low-level evidence graphs for self-service maintenance.

## Decision Outcome

**Chosen option**: **Option 1: Derive attention count from participant attribute validation statuses**.

### Rationale
The summary tile is a UI navigational guide pointing to the `Identifiers` tab. Reporting an attention count derived from internal evidence entities that are neither visible nor actionable on that tab is confusing and erroneous. Deriving the count from `profile.identifiers` and `profile.termsAndConditions` ensures semantic consistency with what the user sees and acts upon.

Meanwhile, `oldestEvidenceDate` remains derived from the recorded timestamps of underlying evidence rows, providing a truthful indicator of how fresh the register's verification data is.

### Consequences
- **Positive**:
  - Approved participants with verified identifiers and terms see the green "All current" summary tile.
  - Participants with unverified attributes receive accurate warning counts that correspond directly to the chips on the Identifiers tab.
  - Zero backend changes or database migrations required; preserves evidence immutability.
- **Negative**:
  - None.
- **Neutral**:
  - Frontend unit and component tests must be updated to pass `ParticipantProfile` (or its attributes) to `attentionCount`.

## Implementation Plan

1. **Frontend Row Helper (`profileRows.ts`)**:
   - Update `attentionCount` to accept `ParticipantProfile` and count unverified identifiers (`validationStatus !== 'Verified'`) plus unverified `termsAndConditions`.
2. **Profile View (`ParticipantProfileView.vue`)**:
   - Pass `profile.value` directly to `attentionCount`.
   - Preserve `oldestEvidenceDate(evidence.value)` for the tile subline.
3. **Automated Testing**:
   - Update unit tests in `profileRows.spec.ts` and component tests in `ParticipantProfileView.spec.ts`.

## Related Documents

- [TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md) — Automated Verification of Primary and Derived Identifiers on Onboarding Approval
- [TDR-CORE-0061](TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md) — Automated Verification of Terms and Conditions Signature on Onboarding Approval
- [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) — Onboarding approval promotes the applicant to a Participant

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-21 | Proposed | Initial specification aligning attention count with COMP-954 tab restructuring |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
