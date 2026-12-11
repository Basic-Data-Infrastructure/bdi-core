---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0034: Mandate 'id' as Primary Key Name and Type

*Date: 2026-07-27*  
*Status: Accepted*
*Deciders: Junie, Development Team*

## Context and Problem Statement

The Association Register (ASR) service uses JPA entities with UUIDs as primary keys. However, the naming of these primary key fields is inconsistent, often using descriptive names like `evidenceId`, `legalEntityId`, or `requestId`. This inconsistency increases cognitive load for developers and complicates the implementation of generic patterns (e.g., generic repositories, common DTO mapping).

We need a consistent convention for primary keys to improve maintainability and predictability of the codebase.

## Considered Options

### Option 1: Mandate 'id' name and UUID type for all primary keys
- **Description**: Every `@Entity` must have an `@Id` field named `id` of type `java.util.UUID`.
- **Pros**: 
    - High consistency.
    - Simplifies generic logic and tooling.
    - Follows industry best practices for UUID-based identifiers.
- **Cons**: 
    - Requires refactoring existing entities and their usages.

### Option 2: Maintain descriptive names but mandate UUID type
- **Description**: Keep names like `legalEntityId` but ensure they are all `UUID`.
- **Pros**:
    - Less refactoring of existing code.
    - Field names are self-documenting in isolation.
- **Cons**:
    - Inconsistent across entities.
    - Makes generic programming harder.

## Decision Outcome

**Chosen option**: Option 1: Mandate 'id' name and UUID type for all primary keys.

### Rationale

This choice aligns with our goal of a clean, consistent, and maintainable architecture ([ADR-00009](../00009-layered-source-code-structure.md)). Uniformity in primary key naming allows us to leverage generic patterns more effectively and reduces the friction when moving between different parts of the domain model. By enforcing this via ArchUnit, we ensure that new entities will automatically follow this standard.

### Consequences

- **Positive**:
    - Predictable entity structure.
    - Easier implementation of generic repositories or base classes.
    - Consistent API mapping patterns.
- **Negative**:
    - Significant one-time refactoring effort.
    - Potential for schema mismatch if `@Column(name = "...")` is not carefully maintained.

## Implementation Plan

1. **Phase 1**: Introduce an ArchUnit rule in `PersistenceArchitectureTest` to enforce the new convention.
2. **Phase 2**: Refactor existing entities in `asr-service` to rename their primary key fields to `id`.
3. **Phase 3**: Update all call sites and repository methods to use the new field name.

## Compliance and Validation

- [x] ArchUnit rule implemented and failing for non-compliant entities.
- [x] All entities refactored and ArchUnit rule passing.
- [x] Full test suite passing.

## Related Documents

- [ADR-00009: Layered source code structure](../00009-layered-source-code-structure.md)
- [TDR-CORE-0031: Enforce Explicit Endpoint Security via ArchUnit](TDR-CORE-0031-enforce-explicit-endpoint-security-via-archunit.md)
- Archived requirement: `REQ-20260727-COMP-336-id-primary-key` (preserved in Git history)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-27 | Proposed | Initial proposal for COMP-336 |
