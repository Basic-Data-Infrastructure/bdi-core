---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00001: Record decisions by layer owner

## Current Status

This rewritten ADR is **Proposed**. The approvals below apply to the previous version's decision-recording principles and do not approve the owner-based locations, namespaces, or boundary rules proposed here.

## Historical Approval Status of the Previous Version

| Governance body | Previous version status | Last update |
|---|---|---|
| Project Team | Approved | 2026-05-29 |
| Technical Advisory Board | Approved | 2026-07-08 |
| Steering Committee | Not Required | 2026-07-08 |
| BDI Conformance Team | Approved | 2026-07-08 |
| BDI Framework Team | Not Required | 2026-07-08 |

## Context and Problem Statement

The repository contains decisions and maintained documentation owned by three architectural layers: BDI Core, Marketplace, and the association layer (one per association application). Their current documentation trees reflect historical module paths rather than the intended ownership boundaries. The documentation must be relocatable with those owners when the repository is split, while references remain unambiguous and Core remains independent of downstream implementations.

## Considered Options

### One repository-wide documentation tree

Keep all documentation and decision records under the repository root. This is easy to discover today but makes ownership unclear and would require another large move when the repositories split.

### Owner-specific arc42 trees

Place each owner's maintained documentation and decisions under that owner's future repository home. This makes ownership explicit now and preserves a direct move path later.

### Current module-local trees

Keep the independent module documentation trees. This preserves current locations but ties durable decisions to implementation directories and leaves same-numbered TDR series ambiguous.

## Decision Outcome

**Chosen option**: owner-specific arc42 trees, with explicit record ownership and a one-way layer dependency.

### Ownership and dependency direction

- **CORE** owns generic BDI contracts, runtime behavior, and shared portal infrastructure. Core may acknowledge Marketplace and association layers as downstream layers and may link to their artifacts only as illustrative examples. Core must not depend on their code or documentation, and no Core rule may require a downstream artifact.
- **MARKETPLACE** owns reusable optional plugins and extensions. It may depend on Core contracts, but not on association-specific behavior.
- **The association layer** (owner `<ASSOCIATION>`, one per association) owns the association-specific assembly, its portals and configuration, and the infrastructure estate that serves that association. It may depend on Core and Marketplace.
- A decision that spans layers is assigned to one accountable owner case by case. There is no shared fourth namespace; other layers may link to the owner record as a consumer.

### Documentation homes

All maintained documentation belongs under the owning repository's arc42 tree:

- Core: `bdi-core/docs/arc42/`
- Marketplace: `bdi-marketplace/docs/arc42/`
- Association: the association's own repository, `docs/arc42/`

ADRs live in each owner's `09-decisions/`; TDRs live in that owner's `09-decisions/tdr/`. Each ADR and TDR carries an `owner` field in its YAML front matter. A cross-layer document has one canonical home. Core may link to downstream documentation only for a clearly illustrative example, never as a normative source or dependency; downstream owners may link to the upstream contracts they consume.

### Record identifiers

ADR identifiers remain one repository-wide, monotonically increasing `ADR-NNNNN` sequence; existing ADR numbers are not changed by this reorganization.

Every TDR identifier, including identifiers for migrated historical records, uses an owner namespace: `TDR-CORE-NNNN`, `TDR-MARKETPLACE-NNNN`, or `TDR-<ASSOCIATION>-NNNN`. Each owner has one sequence across all of its documentation locations, including infrastructure documentation. Before allocating a new identifier, check all remote branches for an existing number in that owner's sequence.

Add the owner prefix to every legacy TDR identifier while preserving its numeric suffix. If more than one record in one owner claims the same suffix, the root `docs/ai/adrs/` series retains it; lower-priority service, infrastructure, demoted, and split records receive the next free number in the owner's sequence. Update citations to the identifiers of the records they mean; do not rely on a path or directory to silently choose between collisions.

### Rationale

Owner-specific homes align documentation with the intended repository split without making present-day module layout permanent. Owner-prefixed TDRs distinguish independently maintained sequences, while preserving numeric suffixes limits unnecessary renumbering. The one-way dependency keeps reusable Core contracts independent from association and plugin implementations.

### Consequences

- **Positive**: Ownership and future repository homes are explicit; TDR identifiers can be allocated independently by owner; Core remains downstream-agnostic.
- **Negative**: Moving documents requires updating paths, citations, indexes, tests, and publishing consumers. Authors must inspect remote branches before allocating new numbers.
- **Neutral**: Historical records retain their contents and statuses unless an explicitly agreed rewrite, demotion, or supersession changes them. A move alone does not approve a Proposed record.

## Implementation Plan

1. Establish the three owner-specific arc42 trees and move each maintained document and decision record to its accountable owner's home.
2. Add owner metadata, apply the identifier and collision rules, and update citations, links, indexes, tooling, and publishing paths.
3. Keep the approved historical decision and status trail visible; request governance approval for this proposed revision.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated, including links, indexes, and publishing
- [ ] Documentation updated
- [ ] Stakeholder approval obtained for the revised decision

## Related Documents

- [ADR-00009: Layered Source Code Structure](00009-layered-source-code-structure.md) — retained as historical context and superseded by this revision
- [ADR template](ADR-TEMPLATE.md)
- [TDR template](tdr/TDR-TEMPLATE.md)

## Status History

| Date | Status | Notes |
|---|---|---|
| 2026-05-28 | Proposed | Initial proposal |
| 2026-05-29 | Approved | Previous version approved by the Project Team |
| 2026-07-08 | Approved | Previous version approved by the Technical Advisory Board and BDI Conformance Team |
| 2026-12-07 | Proposed | Rewritten for owner-based documentation, layer boundaries, and TDR namespaces; prior approvals apply only to the previous version |
| 2026-12-08 | Proposed | Extended the TDR namespace rule to require owner prefixes on every existing TDR while preserving numeric suffixes |
