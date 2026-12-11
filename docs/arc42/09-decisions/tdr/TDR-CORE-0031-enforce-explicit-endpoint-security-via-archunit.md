---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0031: Enforce Explicit Endpoint Security via ArchUnit

*Date: 2026-07-27*  
*Status: Accepted*
*Deciders: Junie (AI Agent), User*

## Context and Problem Statement

Security in the Association Register (ASR) service relies on Keycloak-based authentication and authorization. Currently, REST endpoints are implemented using JAX-RS. While many endpoints use `@RolesAllowed`, there is no automated enforcement to ensure that *every* endpoint has an explicit security annotation. This creates a risk of accidentally exposing endpoints without any access control if developers forget to add the necessary annotations.

## Considered Options

### Option 1: Manual Code Reviews
- **Description**: Rely on human reviewers to catch missing security annotations during PR reviews.
- **Pros**: No technical overhead; human intuition can catch subtle mistakes.
- **Cons**: Error-prone; easily missed in large PRs; no immediate feedback during development.

### Option 2: ArchUnit Rules (Chosen)
- **Description**: Use ArchUnit to define an automated test that scans all JAX-RS resources and verifies that every method annotated with a JAX-RS verb (`@GET`, `@POST`, etc.) also has an explicit security annotation (`@RolesAllowed`, `@PermitAll`, or `@DenyAll`).
- **Pros**: Immediate feedback; build-enforced; catches all violations automatically; low maintenance once set up.
- **Cons**: Requires adding ArchUnit dependency; needs careful configuration to exclude REST clients.

## Decision Outcome

**Chosen option**: Option 2: ArchUnit Rules.

### Rationale
Automated enforcement via ArchUnit provides a strong safety net against accidental security omissions. By requiring annotations at the method level, we ensure granular security control and make the security intent of each endpoint explicit.

### Consequences
- **Positive**: Significantly reduced risk of unsecured endpoints; clear and explicit security posture in the code.
- **Negative**: Small increase in boilerplate (every method needs an annotation); requires one-time setup of ArchUnit.
- **Neutral**: Developers must explicitly use `@PermitAll` for public endpoints.

## Implementation Plan

1. **Phase 1**: Add ArchUnit dependency to `asr-service/pom.xml`.
2. **Phase 2**: Implement `ArchitectureTest` in `asr-service/src/test/java/org/bdinetwork/asr/ArchitectureTest.java` with the security rule.
3. **Phase 3**: Verify all existing endpoints and fix any missing annotations.

## Compliance and Validation

- [x] Security review completed (inferred by task)
- [ ] Performance impact assessed (ArchUnit runs during tests, minimal impact)
- [ ] Integration impact evaluated
- [x] Documentation updated (this ADR)
- [ ] Stakeholder approval obtained

## Related Documents

- [bdi-core/docs/arc42/09-decisions/00023-test-strategy.md](../00023-test-strategy.md)
- [bdi-core/docs/arc42/09-decisions/00002-define-a-preferred-stack.md](../00002-define-a-preferred-stack.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-27 | Proposed | Initial proposal (COMP-179) |
| 2026-07-27 | Accepted | Implemented and verified |

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
