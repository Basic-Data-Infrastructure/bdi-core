---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0066: `LegalEntityIdentifierRepository` moves into `attribute.internal.persistence`

*Date: 2026-09-12*
*Status: Accepted*
*Deciders: Hartmut Benz*

## Context and Problem Statement

`LegalEntityIdentifier` itself already lives in `org.bdinetwork.asr.attribute.entity` (TDR-CORE-0053 Option 7, landed by
COMP-1047/COMP-1032): the attribute module owns the row, and `participant` and `onboarding` compose it through their
own join entities. Its repository, `LegalEntityIdentifierRepository`, was left behind in the `asr.repository` parking
package, so every cross-module caller (`OnboardingRequestWriter`, `OnboardingRequestServiceImpl`,
`OnboardingTransitionsImpl`, `DocumentEvidenceResource`) named a concrete persistence class directly rather than a
seam — the one piece of TDR-CORE-0053's Option 7 the entity move alone did not finish. This decision records where the
repository goes and what replaces the direct references, plus the `listByScheme` method the trial found unused.

## Considered Options

### Option A: Move the repository into `attribute.internal.persistence`, add a seam (chosen)
- **Description**: Relocate the repository next to the entity it serves, and give `attribute` a root-level
  `LegalEntityIdentifiers` seam (`findByIdentifierUri`, `existsById`, `write`, `writeAndFlush`) for the operations its
  four external callers actually use.
- **Pros**: Matches where the entity already lives (TDR-CORE-0053); `ModuleBoundaryTest.onlySeamReachableAcrossModules`
  can now enforce that no type outside `attribute` names the repository, closing the gap TDR-CORE-0053's entity-only move
  left open.
- **Cons**: A small seam to introduce and four call sites to migrate.

### Option B: Move the repository into `participant.internal.persistence`
- **Description**: Follow the identifier's *original* module (`participant`, per ADR-00031's initial design) rather
  than where the entity ended up after TDR-CORE-0053.
- **Cons**: Splits the entity and its repository across two modules — `attribute.entity.LegalEntityIdentifier`
  managed by a `participant`-owned Panache repository — which is the shape TDR-CORE-0053 dissolved on purpose. **Measured:
  it does not make the data graph acyclic either** (see below), so it buys nothing TDR-CORE-0053 didn't already settle,
  at the cost of re-splitting what TDR-CORE-0053 just unified.

### Option C: Leave it in `asr.repository`
- **Description**: Do nothing.
- **Cons**: `asr.repository` belongs to no module, so `ModuleBoundaryTest.owningModule` returns null for it and every
  cross-module reference goes uncounted — the exact blind spot TDR-CORE-0053's Phase 5 (COMP-1048) closes for the entity
  graph. Leaving the repository there keeps one class of this coupling invisible to the seam rule indefinitely.

## Decision Outcome

**Chosen option: A.** The repository follows its entity into `attribute`, exactly as TDR-CORE-0053 intended; this ticket
finishes the seam TDR-CORE-0053's entity move left as a follow-up.

### Measured finding

Neither Option A nor Option B changes whether the data graph is acyclic: the `participant <-> onboarding` cycle
TDR-CORE-0053 accepts and allow-lists (`ModuleBoundaryTest.ALLOWED_DATA_CYCLES`, COMP-1048) is carried by
`ParticipantAdmission.admit(OnboardingRequest, Actor)` and `OnboardingRequest.participant` /
`OnboardingTransitionsImpl` — none of which touch `LegalEntityIdentifier` or its repository. Moving the repository
between `attribute` and `participant` does not add or remove a single edge on that cycle; it only decides which
module's seam a caller reaches through, which is a boundary-cleanliness question, not a cycle-avoidance one.

### Consequences

- **Positive**: `ModuleBoundaryTest.onlySeamReachableAcrossModules` now covers the repository — no production type
  outside `attribute` may name it. The unused `listByScheme` method is deleted rather than carried across the move.
- **Neutral**: The `participant <-> onboarding` pair remains exactly as TDR-CORE-0053 described it; this decision does not
  touch that cycle in either direction.

## Related Documents

- [TDR-CORE-0053](TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) — moved the entity itself and accepted the
  residual `participant <-> onboarding` cycle this decision does not change.
- [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) — §2, the admission seam
  that carries the accepted cycle.
- [ADR-00011](../00011-uri-based-legal-entity-identifier-scheme.md) — the identifier kernel.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-12 | Accepted | `LegalEntityIdentifierRepository` moved to `attribute.internal.persistence`; `listByScheme` deleted (unused); `LegalEntityIdentifiers` seam added for the four external write/lookup call sites. |
