---
owner: CORE
status: Proposed
lastUpdate: 2026-12-08
---

# TDR-CORE-0112: Owner-namespaced TDR identifiers

*Date: 2026-12-07*<br>
*Status: Proposed*<br>
*Deciders: COMP-333 participants; formal approval pending*

## Context and Problem Statement

The repository has independently numbered TDR series in the Core, service, and infrastructure documentation trees. Their records include repeated numeric identifiers, and future repository boundaries follow ownership rather than today's module locations.

## Considered Options

### Keep a single numeric namespace

- **Description**: Allocate unique numeric identifiers across all owners.
- **Pros**: Short identifiers and no change to the format.
- **Cons**: Independent owners must coordinate every allocation and resolve existing collisions.

### Namespace identifiers by owner

- **Description**: Allocate a separate sequence for each accountable owner and prefix every identifier, including unique legacy identifiers, while preserving numeric suffixes.
- **Pros**: References remain unambiguous across owners and future repositories, and historical suffixes remain recognizable.
- **Cons**: Every existing citation and link must use the prefixed identifier; concurrent authors within an owner still need to coordinate.

## Decision Outcome

**Chosen option**: Namespace every identifier by owner, preserving existing numeric suffixes to minimize churn.

TDRs are grouped under the owning layer's `09-decisions/tdr/` directory and carry `owner: CORE`, `owner: MARKETPLACE`, or `owner: <ASSOCIATION>` (an association's own series) in YAML front matter. Every identifier uses `TDR-CORE-NNNN`, `TDR-MARKETPLACE-NNNN`, or `TDR-<ASSOCIATION>-NNNN`, including migrated historical records; each owner has one sequence across its documentation, including infrastructure owned by the association.

Every legacy identifier receives its owner prefix while retaining its numeric suffix. When same-owner records claimed the same suffix during migration, the former root `docs/ai/adrs/` TDR retained it; lower-priority service and infrastructure records, then demoted or split ADRs, received the next free number in the owner's sequence. New numbers are checked against all remote branches before allocation. Cross-layer decisions are assigned to one accountable owner; no shared fourth namespace is introduced.

## Consequences

- Equal suffixes in separate owner namespaces are unambiguous.
- Historical decisions retain their substantive content and status; a move or renumbering alone does not approve a Proposed record.
- Authors must update citations and indexes when an identifier changes and check all remote branches before adding a new TDR.

## Status History

| Date | Status | Notes |
|---|---|---|
| 2026-12-07 | Proposed | Captures the COMP-333 owner-prefix and allocation convention for review. |
| 2026-12-08 | Proposed | Requires owner prefixes on every existing TDR while preserving its numeric suffix. |
