---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0063: Participant Suspension Mutation Lock

*Date: 2026-09-21*  
*Status: Proposed*  
*Deciders: Junie (AI), User*

## Context and Problem Statement

When an Association Administrator suspends a Participant, all connected software systems operated by that participant are cascaded into a suspended state by disabling their corresponding Keycloak clients ([TDR-CORE-0040](TDR-CORE-0040-system-suspension.md)). However, the participant previously remained able to unsuspend those systems, update system metadata, archive them, or register brand new systems via the participant self-service portal and REST API (`SystemResource`).

A suspended participant should not be able to perform any mutating actions. All participant-initiated modifications to systems must be blocked with `403 Forbidden`, while preserving read-only access so the participant can still view their existing systems, their client IDs, and audit logs. The client secret is withheld: while the participant is suspended, the system detail read returns `clientSecret: null` to its members, and association administrators still receive it. Suspension does not revoke the secret, so a secret copied during the hold would work again the moment the system is re-enabled; withholding it hides the secret without rotating it.

## Considered Options

### Option 1: Uniform lock in REST Guard via `resolveRead` vs `resolveWrite` (Chosen)
- **Description**: Extend `OwnParticipantGuard` with explicit `resolveRead` (returns the participant for callers in the organization regardless of lifecycle status) and `resolveWrite` (enforces that `participant.status == Participant.Status.Active`, throwing `403 Forbidden` if suspended). Wire `SystemResource` reads to `checkReadOwnership` (`resolveRead`) and mutations (`POST`, `PUT`, `DELETE`, `suspend`, `unsuspend`) to `checkWriteOwnership` (`resolveWrite`). When caller has role `ASSOCIATION_ADMIN`, `checkWriteOwnership` bypasses the guard so admins can manage systems, and internal cascading operations (`ParticipantServiceImpl.cascadeSuspend`) execute uninterrupted. In the frontend, disable action buttons with explanatory tooltips when the participant is suspended.
- **Pros**: Clean semantic separation between read authorization and write authorization. Fails fast at the REST layer while preserving administrative management and internal cascade suspension. Preserves read-only visibility for suspended participants.
- **Cons**: Requires adjusting call sites in `SystemResource`.

### Option 2: Revoke or disable the caller's Keycloak Organization membership
- **Description**: Remove or disable the user's Keycloak organization membership when the participant is suspended.
- **Pros**: Completely cuts off access at the token/identity provider layer.
- **Cons**: Prevents the participant from logging in or reading their own profile, credentials, and suspension reason. Destroys read-only transparency and requires re-inviting or restoring memberships upon reactivation.

### Option 3: Block only system unsuspension and creation, allow metadata edits and archiving
- **Description**: Allow a suspended participant to rename or archive systems, but block creating new systems or re-enabling Keycloak clients.
- **Pros**: Allows participants to clean up obsolete systems while suspended.
- **Cons**: Inconsistent security posture. A suspended organization is under administrative review and should not alter any operational state or audit trails.

## Decision Outcome

**Chosen option**: Option 1. Rationale: Differentiating `resolveRead` and `resolveWrite` directly in `OwnParticipantGuard` provides a robust, explicit security seam that prevents all participant mutations during suspension while preserving read-only inspection.

### Rationale

A suspended participant is subject to an administrative hold. Allowing them to register new clients in Keycloak, unsuspend existing clients, or modify system definitions violates the suspension hold. Returning `403 Forbidden` communicates authorization refusal due to organizational status, while `resolveRead` ensures the user can still inspect their profile, audit trail, and systems.

### Consequences

- **Positive**: Complete prevention of unauthorized system mutations by suspended participants. Explicit guard API (`resolveRead` vs `resolveWrite`) clarifies intent across endpoints.
- **Negative**: Mutating endpoints must specify whether they require read or write resolution.
- **Amendment (COMP-1922)**: the administrative bypass stops short of two verbs. `SystemService.create` and `SystemService.unsuspend` refuse with `409 Conflict` (title "Participant suspended") while the owning Participant is Suspended, for every caller including an association admin: either would hand a working client to a held organization (an admin unsuspend would also be undone by nothing until reactivation). Members still get `403` first, from `resolveWrite`. Update, suspend and archive stay open to the admin. After reactivation the admin can unsuspend and register again.
- **Amendment (COMP-1935)**: the member rule is re-checked inside `SystemService`, under the Participant row lock, and not only in `OwnParticipantGuard.resolveWrite`. The guard runs in the REST layer outside any lock, so a member write that passed it before an admin suspension committed, and then queued on the lock, would otherwise run after the suspension. Every verb (`create`, `update`, `archive`, `suspend`, `unsuspend`) now takes a `SystemService.Caller` (the actor plus whether it is an association admin, the former `Lifter`), takes the lock (`update` did not before), and refuses a non-admin caller with `403` (`MemberOfSuspendedParticipantException`, title "Participant suspended") while the Participant is Suspended. The member check precedes the admin-only `409` of COMP-1922, so a member still gets `403` and an admin keeps `409` for `create`/`unsuspend` and success for `update`/`suspend`/`archive`. The REST check stays as the cheap first answer for the non-racing case.
- **Amendment (COMP-1929)**: the `409` refusal above was a check-then-act race: a `create` or `unsuspend` could read the Participant as Active, a suspension could then commit and cascade over the systems it knew of, and the `create`/`unsuspend` would still enable a client, leaving a Suspended Participant with a working one. Suspend and reactivate now take a `PESSIMISTIC_WRITE` row lock on the Participant (`ParticipantRepository.findByIdForUpdate`, which shares only its name and return type with `OnboardingRequestRepository.findByIdForUpdate`; it is deliberately not a single `findByIdOptional(id, PESSIMISTIC_WRITE)`, see the lock-then-refresh note below) before reading its status or its systems, and `create` and `unsuspend` share one private client-enabling step in `SystemServiceImpl` that takes the same lock through `ParticipantService.requireParticipantForUpdate`, re-checks the status, and only then writes or enables the client. A suspension therefore either commits first, so the blocked `create`/`unsuspend` gets the `409`, or waits for the transaction that enabled a client and cascades over it. Pessimistic locking was chosen over an optimistic version column because the loser must not enable a client at all (the Keycloak call is not rolled back with the transaction) and contention is rare and admin-driven. The lock is taken by locking first and refreshing second, because a refresh cascades to the systems and would otherwise read them before the wait. Pending changes are flushed before the lock, so the refresh cannot discard them. The direct system `suspend` and `archive` take the same lock, and `unsuspend` takes it before it reads the system's state, so every lifecycle verb on a participant's systems is serialized and `unsuspend` cannot decide on a state that an archive or a direct association suspension changes underneath it (the cascaded system suspension takes no lock of its own: it runs inside the participant's suspension, which holds it). The wait is bounded by `asr.participant.lock-timeout` (default 10 s; it must be at least 1 ms, checked at startup, because Postgres reads 0 as "no limit"), set transaction-locally with `set_config('lock_timeout', …, true)` and put back to the transaction's previous value once the lock is granted, because the holder may be calling Keycloak. A caller that times out (SQLSTATE `55P03`) gets `409` "Participant busy" and may retry. A deadlock is not mapped: it signals a lock-ordering defect, so it surfaces as an error. Proven with two threads and latches against the real database in `ParticipantSuspensionSystemRaceTest`, which asserts that the waiting call shows up in `pg_stat_activity` as waiting on a lock while running the participant locking statement.
- **Neutral**: Admin-specific system management routes will be added separately in the future and will bypass the participant mutation lock (except `create` and `unsuspend`, see the amendment above).

## Implementation Plan

1. **Backend (`asr-service`)**:
   - In `OwnParticipantGuard`:
     - Retain `resolveRead(Caller caller, UUID participantId)` for read access.
     - Add `resolveWrite(Caller caller, UUID participantId)` verifying `participant.status == Participant.Status.Active`, throwing `ForbiddenException("Participant is suspended")` when suspended.
   - In `SystemResource`:
     - Route read methods (`list`, `get`, `getAuditTrail`) through `checkReadOwnership` (`resolveRead`).
     - Route mutating methods (`create`, `update`, `archive`, `suspend`, `unsuspend`) through `checkWriteOwnership` (`resolveWrite`), with administrative bypass for `ASSOCIATION_ADMIN`.
   - Add unit and integration tests verifying `403 Forbidden` on all mutation endpoints when suspended, and `200 OK` on read endpoints.
2. **Frontend (`asr-frontend`)**:
   - In `ParticipantSystemsView.vue`:
     - Disable the "Add System" button when the active participant is suspended (`:disabled="isSuspended"`), with an informative tooltip.
   - In `SystemDetailView.vue`:
     - Disable "Edit Name", "Suspend", "Unsuspend", and "Archive" buttons when the participant is suspended, with explanatory tooltips.
   - Add frontend component specs verifying buttons are disabled when participant status is `Suspended`.

## Related Documents

- [TDR-CORE-0040](TDR-CORE-0040-system-suspension.md) — System Suspension.
- [ADR-00003](../00003-separate-users-and-participants.md) — Separate Users and Participants.
- [bdi-glossary.md](../../12-glossary/bdi-glossary.md) — Participant Suspension and System Suspension glossary definitions.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-21 | Proposed | Initial proposal from /grill-with-docs session |
