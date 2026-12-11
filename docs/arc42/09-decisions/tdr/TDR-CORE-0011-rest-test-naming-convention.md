---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0011: REST Security Test Naming Convention

*Date: 2026-07-27*  
*Status: Proposed*  
*Deciders: Junie (AI Agent)*

## Context and Problem Statement

TDR-CORE-0032 enforces REST endpoint security test coverage via ArchUnit. To make this enforcement possible, test methods must follow a strict naming convention: `methodName_...`.

Initial implementation used generic names like `happyPath` and `unhappyPath` (e.g., `byId_happyPath_returns200`). These names satisfy the technical requirement of containing specific keywords (`200`, `forbidden`, etc.) but lack functional clarity. They do not describe *who* is accessing the resource or *why* it should be allowed or denied.

We need a convention that is both ArchUnit-compliant and human-readable/helpful.

## Considered Options

### Option 1: Generic Path Names (Current)
- **Description**: `methodName_happyPath_returns[Code]` and `methodName_unhappyPath_returns[Code]`.
- **Pros**: Simple to implement; always satisfies ArchUnit keywords.
- **Cons**: Poor documentation value; hard to distinguish multiple tests for the same method.

### Option 2: Descriptive Functional Names (Chosen)
- **Description**: `methodName_as[Role]_[Scenario]_returns[Code]_[Keyword]`.
- **Pros**: High documentation value; clearly states the actor and scenario; supports multiple variations.
- **Cons**: Longer method names; requires care to include mandatory ArchUnit keywords.

## Decision Outcome

**Chosen option**: Option 2: Descriptive Functional Names.

### Rationale
Restoring functional descriptions makes the tests self-documenting. A future developer can understand the security posture of an endpoint by reading the test names. ArchUnit's requirement for keywords can be easily satisfied by appending them (e.g., `_ok`, `_forbidden`) or incorporating them into the status description (e.g., `_returns200`).

### Naming Convention Pattern
`[resourceMethod]_[actorScenario]_[resultKeywords]`

Examples:
- `byId_asAssociationAdmin_existingRequest_returns200_ok`
- `edit_asRequestorOwner_returns204_ok`
- `edit_asStranger_returns403_forbidden`

Mandatory Keywords (per `RestArchitectureTest`):
- **Happy**: `allow`, `happy`, `success`, `200`, `201`, `204`, `ok`
- **Unhappy**: `deny`, `forbidden`, `unauthorized`, `401`, `403`, `fail`

## Implementation Plan

1. **Phase 1**: Update `TDR-CORE-0011` (this document) and the README index.
2. **Phase 2**: Refactor all REST resource tests to use the new convention, starting with those using generic `happyPath`/`unhappyPath`.
3. **Phase 3**: Verify compliance via `RestArchitectureTest`.

## Related Documents

- [TDR-CORE-0032](TDR-CORE-0032-enforce-rest-endpoint-security-test-coverage-via-archunit.md)
- [RestArchitectureTest.java](../../../../../asr-service/src/test/java/org/bdinetwork/asr/RestArchitectureTest.java)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-27 | Proposed | Initial proposal (COMP-179) |
