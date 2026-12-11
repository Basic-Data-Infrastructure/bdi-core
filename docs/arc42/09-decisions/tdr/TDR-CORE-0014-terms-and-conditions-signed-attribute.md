---
owner: CORE
status: Accepted
lastUpdate: 2026-12-07
---

# TDR-CORE-0014: Terms and Conditions Signed Attribute

## Status

Accepted

## Context

The system needs to record when a user accepts the Terms and Conditions (T&C). Initially, we considered the signature
itself as the attribute. However, to better reflect the domain, we recognize that "being signed" (legal compliance) is
the attribute, while the "signature" (the act of signing a specific version) is a piece of evidence supporting that
attribute. This allows for multiple signatures (re-signing) and for compliance to be decoupled from specific versioning
logic.

## Decision

We repurpose `TermsAndConditionsSignature` as evidence, and record "being signed" as a plain row in the same table
that already carries the admin's per-decision acceptances, rather than a dedicated `TermsAndConditionsSigned` entity
(revised under COMP-712: the two started as separate tables and a standalone entity, and merging them removed one
table and one Java type with no change to the read/write API).

1. **`OnboardingDecisionAttribute` carries both concerns**:
    - Implements `AttributeWithEvidence`.
    - One row per declared governance decision per decision act (`type` = the decision id, e.g. `authorised-to-sign`)
      **and** one row per signed Terms and Conditions (`type` = `terms-and-conditions-signed`) — the same table
      (`onboarding_decision_acceptance`), told apart by `type`.
    - Linked via `@OneToOne` to `Participant` and `@ManyToOne` to `OnboardingRequest`; holds `validationStatus` and the
      list of `Evidence` for the terms-and-conditions-signed row, and `resolution`/`suggestedRollup`/`overridden` for a
      governance-decision row — each row set leaves the other's fields null.

2. **Repurpose `TermsAndConditionsSignature`**:
    - Serves strictly as a record of a specific signature event (user, version, timestamp).
    - Acts as the evidence payload for the terms-and-conditions-signed `OnboardingDecisionAttribute` row.
    - No longer implements `AttributeWithEvidence` directly.

3. **Update `Evidence` Entity**:
    - Added `onboardingDecisionAttribute` field to link evidence to the new attribute.
    - Maintained `termsAndConditionsSignature` field to point to the signature record (the proof).
    - Added `TermsAndConditionsSignature` to the `Evidence.Type` enum.

4. **Update `Participant` and `OnboardingRequest`**:
    - Added `@OneToOne` (Participant) / `@OneToMany` (OnboardingRequest, since the mapped table now also holds every
      governance-decision row) to `OnboardingDecisionAttribute`.
    - Removed the direct `List<TermsAndConditionsSignature>` from `OnboardingRequest`.
    - `OnboardingRequest#termsAndConditionsSigned()` resolves the one live terms-and-conditions-signed row out of the
      mixed set, so callers that want only that row never filter it by hand.

## Consequences

- Compliance status is decoupled from individual signature records.
- The system supports multiple signatures as evidence for a single compliance state.
- The model aligns with the generic pattern used for other participant attributes.
- One fewer table and Java entity than the original design, at the cost of a mixed-purpose row: a reader of
  `OnboardingDecisionAttribute` has to know which fields apply to which `type`.
