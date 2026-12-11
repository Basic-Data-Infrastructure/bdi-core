---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by TDR-CORE-0070
---

# TDR-CORE-0059: A Check Declares Its Own Evidence

*Date: 2026-09-18*
*Status: Superseded by [TDR-CORE-0070](TDR-CORE-0070-check-declares-the-attestations-it-read.md)*
*Deciders: Hartmut Benz*

## Context and Problem Statement

The admin review modal needs to render, per onboarding check, the evidence behind that check's outcome — e.g. which
`RegisterExtract` a `identifier.kvk.verified` outcome read, or which `TermsAndConditionsSignature` a `terms.signed`
outcome read. Before this decision, nothing in the SPI carried that relation: `OnboardingCheck` declared a stranded
default `evaluatedEvidences()` (no parameters, so it could never read the request; zero implementors called or
overrode it), and `CheckResult`/`CheckResultResp` carried no evidence field at all. A consumer wanting the check→
evidence relation had no seam to read it from except reconstructing it itself.

## Considered Options

### Option 1: The evaluator composes the check→evidence relation (rejected)
- **Description**: Have each country `OnboardingEvaluator` state, alongside its `AttributeRequirement` groups, which
  evidence each `OnboardingCheck` it composes reads.
- **Pros**: Keeps `OnboardingCheck` unchanged.
- **Cons**: The evaluator does not read evidence today and has no reason to start — `evaluate(OnboardingRequest)`
  already lives on the check, which is the one place that knows what it inspected to reach its outcome. Making the
  evaluator restate that relation duplicates knowledge the check already has and risks the two drifting apart (a
  check changing what it reads without its evaluator entry changing to match). TDR-CORE-0016 is precedent for the
  evaluator owning the check→**decision** grouping, because that grouping is genuinely a per-country policy choice —
  which decision a check counts as evidence for varies by country. The check→**evidence** relation is not: what a
  check reads to decide SATISFIED/MISSING/FAILED is a property of the check's own implementation, identical in every
  country that composes it. TDR-CORE-0016's precedent does not extend to this axis.

### Option 2: The check declares its own evidence (chosen)
- **Description**: `OnboardingCheck` gains a default method, `evaluatedEvidence(OnboardingRequest)`, returning the
  stable identities ([`EvidenceIdentity`], not evidence bodies) of the `Evidence` rows the check read to reach its
  last `evaluate` outcome. `OnboardingRequirement.evaluate` — the single call site that runs a check — calls both
  `evaluate` and `evaluatedEvidence` and carries the result on `CheckResult`, which `EvaluationResp` projects onto
  `CheckResultResp` unchanged in shape (identities, not bodies).
- **Pros**: The check is the one place that already knows what it read; no second party can drift out of sync with
  it. `evaluate` stays pure — evidence declaration is read-only over the same request, and persists nothing new.
  Backward compatible: the default returns `null` (no expectation), so every existing check compiles and behaves
  unchanged until it opts in.
- **Cons**: A check that reads evidence conditionally on its own outcome has to keep the two methods pointed at the
  same read; nothing enforces that the two agree beyond code review. Accepted: the alternative (Option 1) has the
  same risk in a place further from the source of truth.

## Decision Outcome

**Chosen option**: Option 2. `OnboardingCheck.evaluatedEvidence(OnboardingRequest)` is the seam. Three states are
representable, and none is an error:
- `null` — the check expects no evidence at all (the default; almost every check today).
- an empty `List<EvidenceIdentity>` — the check expected evidence and found none.
- a non-empty `List<EvidenceIdentity>`, in a stable order — the check found evidence.

`CheckResult` and `EvaluationResp.CheckResultResp` both gain a `@Nullable List<EvidenceIdentity> evidence` field
carrying that same tri-state through to the wire, so a client (the admin review modal) reads it directly without
recomputing the check→evidence relation itself.

### Rationale
The stranded default is replaced rather than merely reimplemented in place, because its old signature —
`evaluatedEvidences()`, no request parameter — could never have served a real caller: an evidence set that does not
vary with the request it is evaluating is not evidence. The replacement signature takes the request, matching
`evaluate(OnboardingRequest)`.

`EvidenceIdentity(UUID id, String type)` carries no evidence body. A consumer that needs the details (validation
status, reason, timestamps) fetches them separately by `id` through the existing evidence read model — this ticket
does not change how evidence is created, validated, superseded, or read in full.

### Consequences
- **Positive**: The admin review modal can render per-check evidence directly off the evaluation response, with no
  new join or evaluator change. `TermsSignedCheck` and the per-scheme identifier verification checks
  (`IdentifierSchemeVerifiedCheck`, COMP-1163) both implement the same seam.
- **Negative**: Every check that reads evidence-backed state now carries two methods (`evaluate`,
  `evaluatedEvidence`) that must agree by convention, not by the type system.
- **Neutral**: `OnboardingEvaluator` gains no new responsibility and no new knowledge of evidence — it keeps
  composing decisions from checks and assigning severities exactly as before.

## Implementation Plan

1. Replace `OnboardingCheck#evaluatedEvidences()` with `evaluatedEvidence(OnboardingRequest)`, defaulting to `null`.
2. Add `EvidenceIdentity(UUID id, String type)`.
3. Thread it through `CheckResult` and `OnboardingRequirement.evaluate`.
4. Project it onto `EvaluationResp.CheckResultResp` and re-splice the OpenAPI snapshot.
5. Implement it on `TermsSignedCheck` (COMP-1146) and the per-scheme identifier verification checks (COMP-1163).

## Related Documents

- TDR-CORE-0016 — per-country admin acceptance grouping; the precedent examined and distinguished above.
- [TDR-MARKETPLACE-0056](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0056-per-scheme-identifier-verification-checks.md) — downstream implementation example: the per-scheme identifier verification checks
  that implement this seam next (COMP-1163).

## Status History

| Date       | Status   | Notes                          |
|------------|----------|---------------------------------|
| 2026-09-18 | Accepted | COMP-1146 implementation record |
| 2026-09-26 | Superseded by TDR-CORE-0070 | COMP-1236: `evaluate` returns the attestations it read |
| 2026-12-07 | Superseded by TDR-CORE-0070 | Factual correction (COMP-333): labeled the related Marketplace record as a downstream implementation example; decision unchanged. |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
