---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by 00001
---

# ADR-00009: Layered Source Code Structure for BDI and Associations

> Superseded by [ADR-00001](00001-record-architecture-decisions.md) on 2026-12-07. This record is retained as historical rationale; the current owner boundary and repository arrangement are described in its successor.

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Approved | 2026-06-08 |
| Technical Advisory Board | Approved | — |
| Steering Committee | Not Required | — |
| BDI Conformance Team | Proposed | — |
| BDI Framework Team | Proposed | — |

## Context and Problem Statement

The BDI (Basic Data Infrastructure) network requires a clear separation between core infrastructure, reusable extensions (marketplace), and specific implementations (such as an association application). This separation is necessary to ensure that core components remain generic, while allowing for a vibrant ecosystem of plugins and themes without cluttering the core repository or forcing specific requirements onto all participants.

Currently, development is focused on the first association's specific functionality, but there is a clear intent to generalize reusable parts later.

## Considered Options

### Option 1: Monolithic package structure
All code resides under a single package (e.g., `org.bdinetwork.*`). Reusable and specific code are mixed.

### Option 2: Three-layered package and repository structure
Divide code into three distinct layers based on their purpose and reusability:
1. **BDI Core**: Fundamental protocol and API definitions.
2. **Marketplace**: Generic plugins and extensions.
3. **Association Specific**: Specific themes and plugins for a particular network instance.

## Decision Outcome

**Chosen option**: Option 2: Three-layered package and repository structure.

### Rationale

This approach provides a clear path for code evolution:
- **BDI Core (`org.bdinetwork.*`)**: Contains core components, protocol/API definitions, and Service Provider Interfaces (SPIs). This is the foundation that everyone uses.
- **Marketplace Layer (`org.bdinetwork.marketplace.*`)**: Contains general-purpose plugins that extend the core. These are optional but reusable across different network instances.
- **Association Specific (`<association>.*`)**: Contains themes and plugins specific to one association's network. Starting with a separate namespace (`<association>`) prevents accidental coupling with core BDI components.

The strategy is to "start out by building mostly association-specific stuff" and later move code to Core (by defining SPIs) or Marketplace as its general utility becomes clear.

**Key Driver: the First Association as the Leading Implementation** Currently, the first association is the only concrete implementation of the BDI concepts. As such, it provides the only source of testable requirements. By focusing on that association first within its own layer, we can discover and validate the necessary abstractions for the BDI Core and Marketplace based on real-world needs rather than theoretical design.

- **Business alignment**: Protects the BDI core as a generic standard while allowing the association to move fast.
- **Technical considerations**: Encourages the use of SPIs for extensibility, which is a standard Java pattern for plugin architectures.
- **Risk assessment**: Reduces the risk of association-specific requirements "polluting" the BDI standard.

### Consequences

- **Positive**:
    - Clear boundaries for developers.
    - Explicit path for generalizing code (Association -> Marketplace -> Core).
    - Prevents vendor/tenant lock-in at the core level.
- **Negative**:
    - Requires discipline to maintain package boundaries.
    - Potential overhead in managing multiple repositories or modules.
- **Neutral**:
    - Developers need to be aware of the `<association>` package name even if a final URL is not yet established.

## Implementation Plan

1. **Phase 1**: Establish the `<association>` package for current association-specific development in the association's ASR service and related repositories.
2. **Phase 2**: Identify reusable patterns in association code and define SPIs in `org.bdinetwork` to allow for generalization.
3. **Phase 3**: Migrate generic plugins from `<association>` to `org.bdinetwork.marketplace` as they mature.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [X] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00002: Define a preferred stack](00002-define-a-preferred-stack.md)
- [ADR-00004: Naming follows glossary](00004-naming-follows-glossary.md)
- [TDR-CORE-0109: Evolving from Package-based Plugins to Quarkus Extensions](tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-06-08 | Proposed | Initial proposal |
| 2026-07-23 | In Progress | Moving EmailProvider implementations to Marketplace (Phase 3) |
| 2026-12-07 | Superseded by 00001 | The owner-based layer boundary and documentation homes are now proposed in ADR-00001 |
