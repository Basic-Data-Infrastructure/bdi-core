---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0077: Asynchronous Applicant Invite Dispatch via Bounded Execution Queue

*Date: 2026-10-12*  
*Status: Proposed*  
*Deciders: Development Team*

## Context and Problem Statement

Bulk import of onboarding requests (configured up to 500 rows via `bulkimport.max-rows`) creates Keycloak accounts and persists requests atomically within a single database transaction. Following transaction commit, `ApplicantInvitationListener` observes `OnboardingStatusChangedEvent` during `TransactionPhase.AFTER_SUCCESS` and synchronously sends each invited applicant ASR's own invitation mail through `EmailProvider` ([TDR-CORE-0076](TDR-CORE-0076-invited-applicant-claims-account-via-email-otp-from-asr-sent-invitation.md); this TDR was first written against its predecessor, `ApplicantSetPasswordListener`, which triggered Keycloak's set-password mail instead).

Because each invitation dispatch — a mail render and SMTP send, previously a Keycloak action-token round trip — takes approximately 30–50 ms, sending 500 invitations sequentially consumes 15–25 seconds of wall-clock time on the intake HTTP worker thread. Combined with database persistence and account provisioning, the end-to-end import duration exceeds the admin portal proxy's 30-second timeout (`ApiProxyResource.REQUEST_TIMEOUT`). The proxy responds with HTTP 502 ("asr-service is unreachable") despite the import having succeeded, misinforming administrators and prompting harmful retries that trigger duplicate warnings and waste administrative effort.

## Considered Options

### Option 1: Retain Synchronous Post-Commit Dispatch
- **Description**: Keep dispatching invitation emails sequentially on the HTTP intake thread and simply raise HTTP proxy and Quarkus transaction timeouts.
- **Pros**: Minimal code changes; failures immediately surface to the caller thread.
- **Cons**: Poor scalability; high response latency degrades admin experience; vulnerable to network latency variations; holds HTTP worker threads for tens of seconds.

### Option 2: Unbounded Asynchronous Dispatch
- **Description**: Fire asynchronous dispatch tasks immediately upon commit using unthrottled virtual threads or an unbounded thread pool for each imported row.
- **Pros**: Immediate HTTP response return (sub-second post-commit latency).
- **Cons**: A 500-row batch creates an instantaneous burst of 500 concurrent outbound HTTP requests to Keycloak and SMTP/Mailpit, risking connection pool exhaustion, rate limiting, memory pressure, and noisy downstream service degradation.

### Option 3: Bounded Asynchronous Queue with Explicit Domain Event Dispatch (Chosen)
- **Description**: Post-commit domain events place invite tasks onto a dedicated, controlled executor with bounded concurrency and queue capacity. The HTTP intake request returns immediately after the database commit, while the background queue drains invite dispatches at a sustainable rate.
- **Pros**: Eliminates HTTP timeouts; guarantees immediate feedback for portal administrators; protects Keycloak and mail infrastructure against concurrency spikes; provides predictable throughput.
- **Cons**: Invitation dispatch failures occur out-of-band and cannot be reported in the immediate HTTP response body.

## Decision Outcome

**Chosen option**: Option 3 (Bounded Asynchronous Queue with Explicit Domain Event Dispatch).

### Rationale
Maximizing system utility requires delivering reliable, low-latency responsiveness to administrators while safeguarding shared infrastructure (Keycloak, SMTP) against sudden bursts. Moving invite dispatch out of the HTTP transaction path eliminates proxy timeouts and false failure reports, while a bounded executor prevents cascading failures from resource exhaustion.

Key design specifics:
1. **Concurrency Control**: Invitation email dispatches are processed asynchronously via a managed executor whose *concurrency* is bounded (10 workers) to control load against Keycloak and SMTP services. Its *queue* is deliberately unbounded: a queued invite is a few small references, and a full queue would reject — and so drop — invites the import already reported as created (two concurrent 500-row imports would overflow a 500-slot queue).
2. **Account Provisioning Scope**: User account provisioning in Keycloak (`provisionAll`) remains synchronous within the intake transaction for now, preserving current rollback/compensation semantics. Comprehensive asynchronous provisioning and error handling will be addressed under COMP-1597.
3. **Observability & Error Handling**: Every invitation leaves an `ApplicantInvitation` audit trail keyed by the request id. A `QUEUED` entry is written *inside* the intake transaction, so it commits or rolls back with the account; a terminal `SENT` or `FAILED` entry follows once the dispatch ran or could not be scheduled. Because the queue lives in memory, a restart drops invites still waiting in it — such an invite is recognisable as a `QUEUED` entry with no terminal one. Retrying it automatically would need a transactional outbox, which TDR-CORE-0041 deferred as too complex; until then the trail makes the loss findable. Failures are logged with the request id and account `sub`, never the applicant's email. User-facing re-invite actions from the admin portal queue are deferred to upcoming admin interaction refactorings.
4. **Test Determinism**: Test suites (unit, integration, and E2E) will be updated with explicit polling assertions (`awaitility`) to reliably await asynchronous invite completion without flaky timing assumptions.

### Consequences
- **Positive**: Bulk import HTTP responses return consistently well within the 30-second proxy threshold; eliminated false 502 error messages and redundant retries.
- **Negative**: Email dispatch errors occur asynchronously after the 200 OK response has been returned to the client. Invites queued at the moment of a restart are not retried; they remain visible as `QUEUED` without a terminal audit entry.
- **Neutral**: Integration tests observing email side-effects must use asynchronous assertion patterns rather than immediate post-invocation assertions.

## Implementation Plan

1. **Phase 1 (Executor & Event Handling)**: Configure a managed bounded worker queue in `asr-service` and update `ApplicantInvitationListener` to dispatch invite generation tasks asynchronously.
2. **Phase 2 (Logging & Audit)**: Implement structured error logging and audit event emission for background invite successes and failures.
3. **Phase 3 (Test Suite Updates)**: Update `OnboardingRequestServiceTest`, `FakeApplicantAccountProvisioner`, and browser E2E test verifications to use deterministic polling for asynchronous email dispatches.

## Related Documents

- An association application's own decision that its spreadsheet bulk import maps each row to one Onboarding Request — historical bulk-import context
- [TDR-CORE-0076: Invited Applicant Claims the Account via Email OTP, From an ASR-Sent Invitation](TDR-CORE-0076-invited-applicant-claims-account-via-email-otp-from-asr-sent-invitation.md)
- [TDR-CORE-0041: Reliable Audit for External Service Actions](TDR-CORE-0041-reliable-audit-for-external-actions.md)
- [ADR-00023: Test Strategy](../00023-test-strategy.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-12 | Proposed | Initial proposal drafted following bulk import timeout resolution design |
| 2026-10-13 | Proposed | Unbounded queue (no dropped invites); in-transaction `QUEUED` audit entry makes a restart-lost invite findable; no email in logs (PR #829 review) |
| 2026-10-14 | Proposed | Renumbered from TDR-CORE-0076, taken on main by COMP-1523; the asynchronous dispatch now applies to `ApplicantInvitationListener`, which replaced `ApplicantSetPasswordListener` |
