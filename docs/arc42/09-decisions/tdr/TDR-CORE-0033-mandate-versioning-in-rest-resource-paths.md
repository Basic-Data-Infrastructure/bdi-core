---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0033: Mandate versioning in REST resource paths

*Date: 2026-07-27*  
*Status: Accepted*
*Deciders: Development Team*

## Context and Problem Statement

As the Association Register (ASR) evolves, we need to maintain backward compatibility for API consumers. Without versioning in the resource paths, any breaking change requires a new deployment or breaking existing clients. Some existing resources lack versioning (e.g., `/greeting`), making it difficult to evolve the API without impact.

## Considered Options

### Option 1: Path-based versioning (e.g., `/v1/resource`)
- **Description**: The API version is part of the URL path segment.
- **Pros**: 
    - Highly visible and explicit.
    - Easy to implement and test.
    - Standard practice in RESTful APIs.
    - Supports multiple versions concurrently on the same server.
- **Cons**: 
    - Versions technically "break" the URI stability (though this is desired for breaking API changes).

### Option 2: Header-based versioning
- **Description**: The version is specified in a custom header or via the `Accept` header.
- **Pros**: 
    - Keeps URLs clean and "version-less".
- **Cons**: 
    - Harder to debug (requires inspecting headers).
    - Complex to implement with standard JAX-RS tooling compared to path mapping.

## Decision Outcome

**Chosen option**: Option 1: Path-based versioning.

### Rationale
Path-based versioning aligns with our current partial implementation and is widely understood by external integrators. It allows for the cleanest separation of versioned logic within our JAX-RS resources.

### Consequences
- **Positive**: Automated enforcement via ArchUnit ensures no new unversioned endpoints are introduced. Improved API lifecycle management.
- **Negative**: Existing unversioned endpoints must be migrated or explicitly exempted.
- **Neutral**: All new resources must follow the `/v[N]/...` pattern.

## Implementation Plan

1. **Define the versioning regex**: `v[0-9]+` (e.g., `v1`, `v2`, `v10`).
2. **Implement ArchUnit Rule**: Add a rule to `RestArchitectureTest.java` that:
    - Target classes annotated with `@Path` that are NOT `@RegisterRestClient`.
    - Excludes classes ending in `TestResource`.
    - Verifies that the effective path (class-level + method-level) contains a version segment matching the regex.
3. **Handle Legacy Paths**: Temporarily exempt existing non-versioned paths like `/greeting` and `/enterprise` to allow the build to pass, while marking them for future migration.

## Compliance and Validation

- [x] Security review completed (Versioning doesn't impact security directly)
- [ ] Performance impact assessed (Negligible)
- [ ] Integration impact evaluated (Positive)
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- Archived requirement: `REQ-20260727-COMP-179-path-versioning` (preserved in Git history)
- [TDR-CORE-0031: Enforce Explicit Endpoint Security via ArchUnit](TDR-CORE-0031-enforce-explicit-endpoint-security-via-archunit.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-27 | Proposed | Initial proposal for COMP-179 |
| 2026-07-27 | Accepted | Implemented and verified via ArchUnit |

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
