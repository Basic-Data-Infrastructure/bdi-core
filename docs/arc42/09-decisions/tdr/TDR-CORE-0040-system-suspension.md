---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0040: System Suspension

*Date: 2026-08-13*  
*Status: Proposed*  
*Deciders: Junie (AI), User*

## Context and Problem Statement

For software systems operated by participants, there is a need for a 'suspended' state. This state should allow an administrator or the participant itself to temporarily disable a system's ability to obtain tokens without permanently deleting (archiving) the system.

Currently, a system correlates with exactly one client in Keycloak. Archiving a system already performs a hard-delete of the Keycloak client. Suspension should map to the Keycloak client's `enabled` property.

## Considered Options

### Option 1: Store suspension state in the ASR database
- **Description**: Add a `status` or `suspended` column to the `system` table.
- **Pros**: Easy to query and list without calling Keycloak.
- **Cons**: Risks inconsistency if the Keycloak client is manually disabled/enabled via the Keycloak UI. Requires synchronization.

### Option 2: Derive suspension state from Keycloak (Chosen)
- **Description**: Use the Keycloak client's `enabled` property as the source of truth.
- **Pros**: Single source of truth. No data synchronization issues. Direct mapping to OIDC behavior (disabled clients can't get tokens).
- **Cons**: Performance overhead for list views (requires calling Keycloak for each system if not handled carefully).

## Decision Outcome

**Chosen option**: Option 2. Rationale: The Keycloak client's `enabled` property is the most direct and reliable way to implement suspension, as it is natively supported by the identity provider and immediately impacts the system's ability to authenticate.

### Rationale
Deriving the state from Keycloak ensures that any administrative action taken directly in Keycloak is reflected in the ASR Participant Portal. Since the number of systems per participant is typically small, the performance impact of fetching client status is manageable.

### Consequences
- **Positive**: Reliable, source-of-truth based suspension.
- **Negative**: Requires Keycloak API calls when fetching system details or lists.
- **Neutral**: Audit trail will record the suspension actions performed via ASR.

## Implementation Plan

1.  **Backend**:
    *   Update `SystemProvisioner` interface with `suspendClient(UUID keycloakClientId)` and `unsuspendClient(UUID keycloakClientId)`.
    *   Implement these in `KeycloakSystemProvisioner` using `ClientRepresentation.setEnabled(false/true)`.
    *   Add `isSuspended(UUID systemId)` to `SystemService`.
    *   Add `suspend` and `unsuspend` methods to `SystemService`.
    *   Expose these via new REST endpoints in `SystemResource`.
    *   Include `suspended` boolean in `SystemResp` and `SystemDetailsResp`.
2.  **Frontend**:
    *   Update DTOs and API client.
    *   Add status badge to system lists.
    *   Add "Suspend" and "Unsuspend" buttons to `SystemDetailView.vue`.

## Amendment: who may lift a suspension (2026-10-27)

A suspension an association admin imposes on a system **directly** can only be lifted by an association admin. A
member of the owning organisation who asks to unsuspend such a system is refused with `403`: the Keycloak client stays
disabled and no `Unsuspended` audit record is written.

Members may still lift:

- a suspension **cascaded** from the participant's own suspension, once the participant is active again;
- a suspension their own organisation imposed.

**Participant reactivation does not lift system suspensions** (PO decision in COMP-30, Refinement). On reactivation the
systems stay suspended, and the participant re-enables them by hand, one by one. After reactivation a cascaded
suspension behaves as if the participant had suspended the system itself.

**Who imposed the current suspension is derived, not stored**, in line with this TDR and
[TDR-CORE-0052](TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md). It is read from the system's audit trail,
newest first: a direct association-admin suspension is in force when a `Suspended` record whose recorded actor role is
`association-admin` (see [TDR-CORE-0080](TDR-CORE-0080-audit-record-carries-reason-role-and-standard-diff.md)) and whose payload
carries no `cascadedFrom` comes after the system's latest `Unsuspended` record. It follows that:

- A cascaded `Suspended` record never makes a suspension direct, even though an association admin wrote it.
- The participant's suspension cascades only to systems that are still active, so it skips a system an admin had
  already suspended directly. That earlier direct suspension alone keeps the system admin-only after reactivation.
- A suspension recorded without an actor role, as on rows written before the role was recorded, does not count as the
  association's.

`SystemResp` and `SystemDetailsResp` carry `suspendedByAssociation`: true only while the system is suspended and such a
direct suspension is in force. The participant portal disables its Unsuspend button on that flag, with a tooltip saying
that only the association can lift the suspension.

## Related Documents

- [ADR-00002](../00002-define-a-preferred-stack.md) — Preferred stack (Keycloak).
- [ADR-00003](../00003-separate-users-and-participants.md) — Users and Participants.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-13 | Proposed | Initial proposal (COMP-578) |
| 2026-10-27 | Proposed | Amended: only an association admin lifts a direct association-admin suspension; reactivation does not lift system suspensions |
