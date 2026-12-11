---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0057: Onboarding Wizard Step Progression, Validation Lifecycle, and Persistence

*Date: 2026-09-18*  
*Status: Proposed*  
*Deciders: Arjan Lamers, Junie*

## Context and Problem Statement

In the Association Register (ASR) applicant portal, the onboarding wizard (`ApplicationWizardView`) guides applicants through three steps after email activation:
1. **Your details** (`StepYourDetails`): Organization legal name, registered address (five discrete fields), representative contact info, and optional draft identifier editing.
2. **Verification** (`StepVerification`): Proof of identity via eHerkenning step-up (for NL) or verification document upload.
3. **Complete your application** (`StepComplete`): Review summary, Terms & Conditions acceptance, and final submission into the review queue.

Under the previous design (COMP-260, D6), navigation across all three steps was unrestricted: applicants could jump directly to Step 2 or Step 3 via the step rail tabs even when Step 1 was untouched or incomplete. Validation was deferred entirely to final Submit via backend blocker evaluation ([ADR-00024](../00024-onboarding-evaluator-seam.md)).

This unconstrained interaction created three significant usability and state management defects:
1. **Confusing premature navigation**: Applicants could advance to Step 2 or Step 3 without completing mandatory organization and representative details in Step 1.
2. **State loss across step transitions**: Advancing from Step 1 to Step 2 via "Next" or the step rail tabs did not persist form changes to the backend (`saveForLater`). When applicants subsequently initiated eHerkenning verification in Step 2—which performs a full-page external navigation to the Keycloak IdP link flow ([ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md))—or reloaded the browser, in-memory edits from Step 1 were permanently lost.
3. **Sticky and untimely error feedback**: Field validation in `StepYourDetails` was evaluated strictly on `@blur`. When an invalid field displayed an error message, correcting the value in the input did not clear the error message until the applicant shifted focus away again (`@blur`). Additionally, premature interaction could flash error summaries unexpectedly.

We need a deterministic step progression model, robust error feedback lifecycle, and reliable state persistence across wizard steps.

## Considered Options

### Option 1: Unrestricted Navigation with Submit-Only Gating (Status Quo)
- **Description**: Keep the three steps freely clickable at all times. Validate only on final submit in Step 3.
- **Pros**: Minimal frontend code; maximum browsing freedom.
- **Cons**: Applicants encounter disjointed workflows; in-memory data loss on Step 2 eHerkenning redirect remains unresolved; submits fail late with loud blocker lists for omissions that should have been caught upfront.

### Option 2: Client-Side Gating Without Auto-Save on Advance
- **Description**: Enforce step validity before unlocking forward navigation, but keep data persistence strictly manual via the "Save for later" button.
- **Pros**: Straightforward validation guards on tab buttons.
- **Cons**: Does not solve data loss: applicants entering valid data and clicking "Next" to Step 2 will still lose their inputs if they execute the eHerkenning redirect or refresh the page.

### Option 3: Progressive Step Gating, Blur-Then-Input Error Lifecycle, and Forward Auto-Save
- **Description**:
  - Gated step progression: Step 1 must be fully completed and valid to unlock Step 2. Step 2 requires verified evidence on file (eHerkenning match or unflagged uploaded document) to unlock Step 3. Backwards navigation to unlocked steps is always permitted.
  - Refined error lifecycle: No errors on initial form presentation. Pristine fields show errors on `@blur` if invalid. Once a field has an error, revalidate on `@input`/`@change` and clear the error immediately upon correction. Blocked "Next" clicks on Step 1 mark all invalid fields, focus the first error, and display the missing fields summary.
  - Forward auto-save: Transitioning forward from Step 1 to Step 2 (via "Next" or the Step 2 tab) automatically persists the form to the backend via `saveForLater`. If save fails, the wizard stays on Step 1 and displays the error.
- **Pros**: Intuitive progressive disclosure; eliminates data loss on external redirect; immediate and natural error clearing without sticky messages.
- **Cons**: Forward transition from Step 1 involves an asynchronous API round-trip.

## Decision Outcome

**Chosen option**: Option 3 — Progressive Step Gating, Blur-Then-Input Error Lifecycle, and Forward Auto-Save.

> **Core boundary.** Core owns the reusable progression, validation-feedback, persistence-before-transition, and unlocked-step state contract. Field sets, country validation, verification evidence, eHerkenning flows, and the named Vue components below describe the reference association's current implementation; an association supplies its own form fields, evidence policy, and UI composition.

### Rationale

Progressive step gating provides clear user expectations and prevents empty submissions. Auto-saving on forward progression bridges the gap between client-side edit buffers and external browser redirects (such as eHerkenning OIDC flows). Revalidating touched fields on input eliminates the jarring "sticky error" UX where valid inputs continue displaying error messages until blurred.

### Detailed Specification

#### 1. Step Progression Rules
- **Step 1 ("Your details")**:
  - Always unlocked.
  - Valid when the owner-configured required fields are non-empty after trimming and conform to their length and format rules. The reference association's example uses legal name, address, representative, and country-specific identifier fields.
- **Step 2 ("Verification")**:
  - Unlocked only when Step 1 is valid.
  - Valid when Step 1 is valid and the evidence configured by the owning association's policy is on file. The reference association's example accepts a matched verification result or an unflagged uploaded `Document`.
  - Next button is disabled with explanatory helper text when verification is not on file.
- **Step 3 ("Complete your application")**:
  - Unlocked only when both Step 1 and Step 2 are valid.
  - Displays a read-only review summary of all data entered in Step 1 and Step 2. "Edit" links allow applicants to jump directly back to Step 1 or Step 2 if changes are needed. Terms & Conditions acceptance is the sole interactive input on Step 3 before final Submit.
  - Once unlocked, progress is latched via `maxUnlockedStep` which only ratchets upward: applicants can freely navigate between Steps 1, 2, and 3 without edits on earlier steps retroactively re-locking later steps or demoting the user back to Step 1.
- **Step Rail Tabs & Controls**:
  - Inaccessible future steps render as disabled buttons (`disabled` attribute, muted styling, `aria-disabled="true"`).
  - Unlocked steps remain freely clickable for navigation.
  - Submit-blocker jump buttons targeting locked steps are disabled (`disabled` attribute, `aria-disabled="true"`).
  - Deep-link route parameters (`?step=N`) clamp to the highest unlocked step.

#### 2. Form Error Lifecycle
- **Initial Presentation**: No field errors or summary banners are rendered on first load.
- **Field Blur**: When focus leaves an invalid field, set its inline error message.
- **Field Input**: When an invalid field receives input, revalidate immediately. Clear the error as soon as the input satisfies validation rules.
- **Step 1 "Next" Click**:
  - If Step 1 is valid: initiate auto-save and advance to Step 2 on success.
  - If Step 1 is invalid: mark all invalid fields and display inline error messages. If any required fields are empty, display the required fields summary banner (`required-summary`). Focus the first invalid input in visual DOM order. Navigation is halted.

#### 3. State Management & Auto-Save
- Forward navigation from Step 1 to Step 2 (via "Next" or tab click) triggers `store.saveForLater(id, toEditRequest(form, country))`.
- If the save succeeds, `current` is reloaded and the wizard moves to Step 2.
- If the save fails (e.g. 400 validation error, 409 conflict, network failure), navigation is aborted, remaining on Step 1 with `currentError` / `currentBlockers` displayed.
- Step 3 review displays read-only data bound to the shared `form` buffer and persisted request facts; final Submit saves any pending changes and transitions the request to Submitted.

## Consequences

- **Positive**:
  - Applicants cannot get stranded on later steps with incomplete prerequisite data.
  - Form edits on Step 1 are reliably persisted before leaving for eHerkenning step-up or page reload.
  - Errors clear in real time as applicants fix invalid inputs, preventing confusion.
  - Latched unlocking ensures applicants navigating back to earlier steps to edit fields are never yanked back or locked out of Step 3.
- **Negative**:
  - Advancing from Step 1 incurs a brief network latency for the auto-save PUT request.
- **Neutral**:
  - Applicants can still save incomplete drafts explicitly at any time via "Save for later".

## Implementation Plan

1. **Phase 1 (Documentation)**: Record `TDR-CORE-0057` in the Core decision tree and update the repository-wide TDR index.
2. **Phase 2 (Validation & Error Lifecycle)**: Each portal owner implements blur/input revalidation, pristine state handling, and focus on the first invalid input. The named Vue components below are the reference association's example.
3. **Phase 3 (Step Gating & Auto-Save)**: Each portal owner applies the progression and persistence contract to its wizard. The reference association's `ApplicationWizardView.vue` and `StepVerification.vue` implement the example with disabled controls, latched unlocking, auto-save, and route clamping.
4. **Phase 4 (Automated Tests)**: Each owner tests its UI behavior at the frontend tier. `ApplicationWizard.spec.ts` and `wizardVerification.spec.ts` are the reference association's test examples.

## Related Documents

- [ADR-00024: Onboarding evaluator seam](../00024-onboarding-evaluator-seam.md)
- [ADR-00027: Frontend authentication via BFF](../00027-frontend-auth-bff-via-quarkus-oidc.md)
- [ADR-00028: ASR portal frontend stack](../00028-asr-portal-frontend-stack.md)
- [TDR-CORE-0010: Frontend builds screens against contract-typed mock seam](TDR-CORE-0010-frontend-contract-typed-mock-seam.md)
- [TDR-CORE-0048: Frontend responsive layout policy](TDR-CORE-0048-frontend-responsive-layout-policy.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-18 | Proposed | Initial proposal defining progressive step gating, validation lifecycle, and auto-save on advance |
| 2026-09-25 | Proposed | Step 2 eHerkenning path narrowed from NL/BE to NL only — the broker federation exists only for NL (COMP-1226) |
| 2026-12-08 | Proposed | Clarified the generic progression contract and marked the reference association's field, evidence, eHerkenning, and Vue implementation details as examples. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
