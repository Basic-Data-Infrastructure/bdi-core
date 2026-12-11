---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0041: Reliable Audit for External Service Actions

*Date: 2026-08-17*  
*Status: Proposed*  
*Deciders: Junie (AI), User*

## Context and Problem Statement

Several methods in `SystemServiceImpl` (specifically `suspend`, `unsuspend`, `archive`, and `create`) coordinate changes between the ASR database and an external identity provider (Keycloak). Currently, these methods are marked `@Transactional` and perform the external call before recording the audit trail in the database.

If the database transaction fails to commit (e.g., due to a constraint violation during audit recording or a connection failure), the external side effect in Keycloak remains, but the audit trail is lost. For actions like suspension and archival, this results in a "ghost state" where a system is disabled or deleted without any record in the audit trail, which is a violation of the system's integrity requirements (COMP-578).

## Considered Options

### Option 1: Transactional Outbox Pattern
- **Description**: Instead of calling Keycloak directly, write a "task" to a database table in the same transaction as the audit record. A background worker then processes these tasks.
- **Pros**: Strongest consistency. Guaranteed audit trail before external action.
- **Cons**: High complexity. Requires new infrastructure (worker, task table, error handling, retries). Deemed "too much complexity" for the current project phase.

### Option 2: Swap Order and Flush (Chosen)
- **Description**: 
    1. Perform all database operations (business logic + audit recording).
    2. Explicitly `flush()` the database session to catch potential constraint/validation errors.
    3. Perform the external service call.
    4. Commit the transaction.
- **Pros**: Low complexity. Addresses the most common cause of transaction failures (DB-level errors) by catching them before triggering the external side effect.
- **Cons**: Still leaves a small window for failure if the final `commit()` fails after the external call (e.g., DB connection loss).

### Option 3: Use `Propagation.REQUIRES_NEW` for Audit
- **Description**: Record the audit entry in a separate, independent transaction that commits immediately.
- **Pros**: Audit trail is guaranteed even if the main transaction fails.
- **Cons**: Can lead to "false positive" audit records if the external call or the main transaction subsequently fails. Disconnects the audit from the business transaction.

## Decision Outcome

**Chosen option**: Option 2 (Swap Order and Flush). 

### Rationale
This pattern provides a significant improvement in reliability by ensuring that the database state (including the audit trail) is "ready to commit" before pulling the trigger on an external side effect. While it doesn't provide 100% atomic consistency across distributed systems, it eliminates the "audit-insert failure rolls back trail but leaves client disabled" scenario specifically identified in COMP-578. It maintains low complexity and fits well with the existing Quarkus/Panache architecture.

### Consequences
- **Positive**: Prevents "suspension with no trail" caused by database validation or constraint errors.
- **Negative**: There remains a minute risk of inconsistency during infrastructure failures at the moment of commit.
- **Neutral**: Requires developer awareness to follow this pattern consistently for all external service integrations.

## Implementation Plan

1.  **Refactor `SystemServiceImpl`**: Apply the "Swap and Flush" pattern to `suspend`, `unsuspend`, `archive`, and `create`.
2.  **Verification**: Update existing tests or add new ones to verify the order of operations if possible (e.g., using mocks to simulate DB failure).

## Related Documents

- [TDR-CORE-0040](TDR-CORE-0040-system-suspension.md) — System Suspension.
- [ADR-00023](../00023-test-strategy.md) — Test Strategy.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-17 | Proposed | Initial proposal (COMP-578) |
