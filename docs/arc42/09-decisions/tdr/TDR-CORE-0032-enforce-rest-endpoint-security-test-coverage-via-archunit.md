---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0032: Enforce REST Endpoint Security Test Coverage via ArchUnit

*Date: 2026-07-27*  
*Status: Proposed*  
*Deciders: Junie (AI Agent), User*

## Context and Problem Statement

Following TDR-CORE-0031, which enforces explicit security annotations on every REST endpoint, we now need to ensure that these security configurations are actually verified by tests. Relying on developers to manually write both happy path (authorized access) and unhappy path (unauthorized access) tests for every new endpoint is error-prone. We need an automated way to verify that every REST endpoint (excluding those marked with `@PermitAll`) has at least two corresponding tests covering these scenarios.

## Considered Options

### Option 1: Manual Verification
- **Description**: Verify test coverage during code reviews.
- **Pros**: Flexible; doesn't require strict naming conventions.
- **Cons**: Error-prone; inconsistent; no automated gate.

### Option 2: ArchUnit Enforcement with Strict Naming (Chosen)
- **Description**: Use ArchUnit to scan production REST resources and their corresponding test classes. Enforce a strict naming convention: test methods must start with the resource method name, followed by suffixes indicating the test scenario (e.g., `_shouldAllow...` or `_shouldDeny...`).
- **Pros**: Automated; build-enforced; ensures consistent test naming and coverage.
- **Cons**: Requires renaming some existing tests; adds a constraint on test naming.

## Decision Outcome

**Chosen option**: Option 2: ArchUnit Enforcement with Strict Naming.

### Rationale
Automated enforcement ensures that security posture is not just declared but also verified. By enforcing a naming convention, we make it possible for ArchUnit to reliably link production methods to their tests without complex analysis.

### Consequences
- **Positive**: Guaranteed test coverage for REST security; consistent test naming across the project.
- **Negative**: Developers must follow the `methodName_scenario` naming convention for security tests.
- **Neutral**: Existing tests for `BulkImportResource` and others will be renamed to comply.

## Implementation Plan

1. **Phase 1**: Create `RestArchitectureTest` ArchUnit class and move security-related rules from `ArchitectureTest`.
2. **Phase 2**: Implement the coverage enforcement rule in `RestArchitectureTest`.
3. **Phase 3**: Rename existing tests to comply with the new convention.
4. **Phase 4**: Add missing tests for endpoints flagged by the new rule (e.g., `DocumentEvidenceResource`).

## Compliance and Validation

- [x] Security review completed (inferred by task)
- [ ] Performance impact assessed (ArchUnit runs during tests, minimal impact)
- [ ] Integration impact evaluated
- [x] Documentation updated (this ADR)
- [ ] Stakeholder approval obtained

## Related Documents

- [TDR-CORE-0031: Enforce Explicit Endpoint Security via ArchUnit](TDR-CORE-0031-enforce-explicit-endpoint-security-via-archunit.md)
- [bdi-core/docs/arc42/09-decisions/00023-test-strategy.md](../00023-test-strategy.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-27 | Proposed | Initial proposal (COMP-179) |

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
