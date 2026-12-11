---
owner: CORE
status: Proposed
lastUpdate: 2026-12-08
---

# TDR-CORE-0114: Generic Admin-Judgement Evidence Mechanism

*Date: 2026-12-08*<br>
*Status: Proposed*<br>
*Deciders: Proposed for BDI Core maintainer review; accountable decider to be confirmed*

## Context and Problem Statement

Accepted [TDR-CORE-0058](TDR-CORE-0058-admin-judgement-recorded-as-evidence.md) records the generic mechanism for persisting an administrator's judgement, but its implementation plan names specific check classes as required consumers. Those checks are supplied by downstream modules. A Core-owned technical contract must describe the mechanism independently of any one plugin, so Core can operate without Marketplace implementations and associations can choose which checks use the mechanism.

## Considered Options

### Option 1: Keep named check implementations in the Core contract

- **Description**: Treat the current check classes as required consumers of the Core mechanism.
- **Pros**: Makes the current implementation path concrete.
- **Cons**: Makes a downstream implementation a Core requirement and prevents Core consumers from using the mechanism independently.

### Option 2: Specify a generic judgement mechanism; consumers are owner-supplied (chosen)

- **Description**: Core provides a generic, check-identifier-keyed judgement/evidence contract. An association or plugin owner decides which checks produce or consume judgements; concrete consumers are examples only.
- **Pros**: Preserves a reusable Core mechanism without a dependency on downstream modules.
- **Cons**: The contract does not prescribe which business checks require administrator judgement; each consumer owner must document and test that policy.

### Option 3: Move the mechanism to a downstream module

- **Description**: Make administrator judgement persistence an implementation detail of a particular plugin owner.
- **Pros**: Places the mechanism beside one current consumer.
- **Cons**: Loses the generic evidence contract and makes reuse by other Core or association consumers harder.

## Decision Outcome

**Chosen option**: Option 2 is proposed for Core maintainer review.

- Core owns the generic judgement persistence contract, including check/policy identifier, verdict, reason, lifecycle, audit, and optional evidence reference.
- Core does not require any specific Marketplace or association check to exist, wire a check, or define which checks require judgement.
- Owners of checks decide whether their check uses this mechanism. Any named downstream check is an illustrative consumer, not a Core dependency.
- The proposal retains the accepted storage mechanism in TDR-CORE-0058 as implementation history and proposes to supersede only its named-consumer requirements.

### Rationale

The mechanism is useful independently of the checks that consume it. A stable generic contract lets Core own persistence and audit guarantees while leaving policy composition to each check's accountable owner. This preserves the one-way layer boundary without requiring a second persistence mechanism.

## Consequences

- **Positive**: Core can provide judgement storage without importing or depending on any specific downstream check.
- **Negative**: Consumer owners must decide and test whether a given check needs judgement persistence.
- **Neutral**: This proposal does not change the existing schema or runtime behavior; approval may require a separate implementation change if the current API does not satisfy the generic contract.

## Implementation Plan

1. **Review the contract**: confirm with Core maintainers that the existing evidence model exposes the generic fields and lifecycle listed above.
2. **Remove owner-specific requirements from Core guidance**: describe downstream consumers only as examples, and keep each consumer's policy with its owner.
3. **Implement only if needed**: make a separate code change if Core's current mechanism does not satisfy the approved contract.

## Related Documents

- [TDR-CORE-0058](TDR-CORE-0058-admin-judgement-recorded-as-evidence.md) — accepted predecessor and implementation history; proposed supersession of its named-consumer requirements.
- [ADR-00041](../00041-shared-onboarding-evidence-model-with-association-owned-policy.md) — proposed Core/association ownership boundary.
- [ADR-00024](../00024-onboarding-evaluator-seam.md) — generic onboarding evaluation contract.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-12-08 | Proposed | Initial proposal to make Core's admin-judgement contract independent of specific downstream checks. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its status changes to `Superseded by TDR-OWNER-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level decisions.*