---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00004: Single Consolidated Glossary for BDI and the Association

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Approved | 2026-06-11 |
| Technical Advisory Board | Not Required | 2026-07-08 |
| Steering Committee | Not Required | 2026-07-08 |
| BDI Conformance Team | Proposed | 2026-07-08 |
| BDI Framework Team | Pending | 2026-07-08 |

## Context and Problem Statement

In the development of the Association Registry (ASR) and the broader association network it serves, we deal with concepts from multiple domains: the Basic Data Infrastructure (BDI) reference architecture, association-specific business logic, and general logistics. 

Inconsistency in terminology leads to confusion in designs, documentation, and source code (e.g., mixing "Organization" vs "Member", or "User" vs "Participant"). Some terms are a given ("Users" and "Organizations" are terms in use in Keycloak and may not mean the same. We need a stable, single source of truth for terminology that is accessible to both development teams and business stakeholders to ensure clear communication and maintainable code.

## Considered Options

### Option 1: Fragmented Glossaries
- **Description**: Maintain separate glossaries for BDI (external), the association (local), and ASR (technical docs).
- **Pros**: Local control over specific sections.
- **Cons**: High risk of drift; conflicting definitions for the same terms; harder for stakeholders to find the authoritative definition.

### Option 2: Single Consolidated Glossary (Chosen)
- **Description**: Maintain one single, comprehensive glossary at `bdi-core/docs/arc42/12-glossary/bdi-glossary.md` that consolidates BDI and association terms. This glossary also includes a dedicated chapter for the ASR bounded context to define its specific entities.
- **Pros**: 
    - Single source of truth for all stakeholders (Business and Tech).
    - Ensures alignment between BDI reference architecture and the association's implementation.
    - Explicitly defines the ASR bounded context entities, aiding developers.
    - AI-Ready: A single file is easier to provide as context to LLMs for term-consistent code generation.
    - Co-location: Stored in the repository, it evolves with the code.
- **Cons**: Requires discipline to maintain and keep updated during development.

## Decision Outcome

**Chosen option**: Option 2. We will maintain a single consolidated glossary. All naming in code, designs, and documentation MUST follow this glossary.

### Rationale
Clear and consistent naming is fundamental to a shared understanding of the architecture. By consolidating BDI and association terms into one place, we eliminate ambiguity. Adding a dedicated ASR chapter ensures that the technical entities used in the codebase are also business-aligned and documented.

### Consequences
- **Positive**: 
    - Reduced cognitive load and improved clarity for everyone involved.
    - Seamless alignment between business requirements and technical implementation.
    - Better AI assistance due to high-quality, consolidated context.
- **Negative**: 
    - Developers and architects must ensure the glossary is updated when new significant concepts are introduced.
- **Neutral**: 
    - Existing documentation and code might require refactoring to align with the consolidated terms.

## Implementation Plan

1. **Phase 1**: Consolidate existing BDI and association terms into `bdi-core/docs/arc42/12-glossary/bdi-glossary.md` (Completed).
2. **Phase 2**: Add the ASR Bounded Context chapter to the glossary (Completed).
3. **Phase 3**: Review ASR codebase and data model for alignment with the new glossary sections.
4. **Phase 4**: Enforce glossary usage in PR reviews and design sessions.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [x] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [BDI Glossary](../12-glossary/bdi-glossary.md)
- [BDI Reference Architecture Glossary](https://github.com/Basic-Data-Infrastructure/BDI-Reference-Architecture/blob/main/reference-architecture/glossary/bdi-terms.md)
- [ASR Data Model](../05-building-blocks/association-register-data-model.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-05-28 | Proposed | Initial proposal (Naming follows glossary) |
| 2026-06-11 | Proposed | Rewritten to emphasize consolidation and ASR bounded context |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

---

*ADR format based on Michael Nygard's template with project-specific enhancements*

