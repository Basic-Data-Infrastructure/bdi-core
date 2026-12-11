---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0052: Keycloak is Ground Truth for System Archived State

*Date: 2026-09-10*  
*Status: Accepted*  
*Deciders: Hartmut Benz*

## Context and Problem Statement

Archiving a system hard-deletes its Keycloak client (COMP-39). The absence of that client is therefore what actually
makes a system archived: no client, no tokens. `SystemService#isArchived` and the participant profile's
`linkedSystems.m2mClients` both need to answer "is this system archived?".

Reading it from Keycloak costs one admin-API round-trip per system, so a participant profile with N systems makes N
calls. COMP-482 removed that fan-out by mirroring the state onto the `system` row as an `archived_at`/`archived_by`
pair written by `archive()`. That made reads cheap, but created a second place where the answer lives.

The same question was already decided for the neighbouring *suspended* state in
[TDR-CORE-0040](TDR-CORE-0040-system-suspension.md), which chose Keycloak as the single source of truth for exactly this reason.

## Considered Options

### Option 1: Persist `archived_at` on the system row
- **Description**: `archive()` stamps the column; every reader answers from the database.
- **Pros**: No Keycloak round-trip per read; removes the N+1 on the participant profile; records *who* archived and
  *when* without consulting the audit trail.
- **Cons**: Two sources for one fact. They drift whenever the client is deleted outside ASR (Keycloak admin console,
  realm re-import, restore from an older dump), and then the portal shows "active" for a system that can no longer
  obtain a token — the worse of the two failure directions. Reconciliation would have to be built and run.

### Option 2: Derive it from Keycloak per read (Chosen)
- **Description**: `isArchived` is `!systemProvisioner.clientExists(...)`; nothing about archival is stored in the ASR
  database beyond the audit record of the action.
- **Pros**: One source of truth, so it cannot disagree with itself. An out-of-band client deletion is reflected
  immediately and correctly. Consistent with TDR-CORE-0040's treatment of suspension.
- **Cons**: One Keycloak call per system read, including the per-system fan-out on the participant profile.

## Decision Outcome

**Chosen option**: Option 2 — Keycloak holds the ground truth; ASR derives archived state per read.

### Rationale

Correctness beats the round-trip. A cached copy is only as good as its invalidation, and here there is no invalidation
hook at all: the Keycloak client can disappear by paths ASR never observes. The efficiency Option 1 bought is real but
bounded — systems per participant are few (the same argument TDR-CORE-0040 accepted) — while the inconsistency it admits is
unbounded and silent.

The `archived_by`/`archived_at` attribution Option 1 also provided is not lost: `archive()` records a `Deleted` audit
entry with actor and timestamp, which is where the portal already reads it from.

### Consequences
- **Positive**: A single, self-consistent answer; out-of-band deletions surface immediately.
- **Negative**: The per-system Keycloak call on profile reads returns, including its N+1 shape. If it becomes a
  measured problem, the answer is a batched/cached read of Keycloak — not a second stored copy.
- **Neutral**: Migration `009-system-archived-drop.yaml` drops the columns `008-system-archived.yaml` added; 008 is
  kept rather than edited out because it already ran against deployed databases.

## Implementation Plan

1. Revert COMP-482: drop `System.archivedAt`/`archivedBy`, restore `isArchived` to `!clientExists(...)`, restore the
   participant profile assembler's derivation.
2. Add changelog `009-system-archived-drop.yaml` dropping both columns.
3. Record the invariant on `SystemService#isArchived` so the optimisation is not re-attempted without reopening this
   TDR.

## Amendment 1 (COMP-1651): the archive record as one-way proof, the write guard, and audit retention

*Date: 2026-10-20*
*Deciders: Hartmut Benz*

### Context

Three things changed after this TDR was accepted, and none of them was recorded here:

1. COMP-1641 replaced the per-system `isArchived` with a bulk `SystemService#states`, and taught it to answer
   "archived" from the system's `Deleted` audit record before asking Keycloak.
2. COMP-993 and COMP-1651 added a write guard: update, suspend, unsuspend and the cascaded suspension refuse an
   archived system with `SystemArchivedException` (409). COMP-1651's text asked the guard to read the archive record
   only, "never Keycloak".
3. If an association applies a finite audit retention period, the record the shortcut relies on will not exist forever.
   The reference association's seven-year period (recorded in its own crosscutting concepts) is one example.

### The archive record is a one-way proof, not a stored copy

`archive()` writes the `Deleted` record in the transaction that hard-deletes the Keycloak client, and archiving is
terminal. A present record therefore proves a completed delete that can never be undone; it is read in that direction
only. A system without one is still answered by Keycloak, and a missing client (or a system that never had one) reads
as archived with no archive date. This is what Option 1 lacked: Option 1 also answered *live* from the database, which
is the direction that drifts. The shortcut keeps Keycloak as the ground truth and removes the Keycloak read only for
systems that are provably gone.

The invariant this TDR asked to be recorded on `SystemService#isArchived` now lives on `SystemService#states` and its
implementation note; `isArchived` no longer exists.

### The write guard asks the same question as every reader

The guard reads `states()`, not the archive record alone. A record-only guard disagreed with what the portal shows: a
system whose client was removed outside ASR read as archived yet could still be renamed, and suspending it answered
Keycloak's 404 instead of the documented 409. One definition of archived wins over the cheaper check, so COMP-1651's
"never Keycloak" is superseded by this TDR.

Consequence, accepted on this TDR's original rationale: update, suspend and unsuspend need Keycloak to be reachable for
any system that has no archive record, and each costs one Keycloak read before the write.

### Audit retention

When retention removes a system's `Deleted` record, the system falls back to the Keycloak read:

- It still reads as archived and the write guard still refuses it, so correctness holds.
- Its archive date (the validity end shown in the overview) and the archive's attribution are lost. Re-archiving it to
  restore a date stamps the date of the re-archive, not the moment its authority ended.
- It costs Keycloak reads again on every state read. Above the provisioner's direct-read limit a client that is never
  found keeps the paged search running to the end of the realm, and is then read directly for its 404. The cost grows
  with every archived system whose record has been purged.

**Accepted for now.** No purge job exists in the implementation described here; the reference association's example retention period is long. The deferred remedy is a one-way tombstone:
an `archived_at` on the system row, written in the archive transaction and read only as proof of *archived*, never of
*live*. It is not Option 1 again, because it carries the archive record's one-way semantics rather than a two-way flag.
Reopen this before any audit purge is introduced, or when the overview's Keycloak cost is measured to hurt.

## Related Documents

- [TDR-CORE-0040](TDR-CORE-0040-system-suspension.md) — the same choice, made for suspension.
- [TDR-CORE-0041](TDR-CORE-0041-reliable-audit-for-external-actions.md) — the audit record that carries archival attribution.
- [ADR-00002](../00002-define-a-preferred-stack.md) — preferred stack (Keycloak).

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-10 | Accepted | Reverses the COMP-482 persistence change |
| 2026-10-20 | Accepted | Amendment 1 (COMP-1651): the archive record is a one-way proof; the write guard reads `states()` and so needs Keycloak; audit retention degrades the shortcut, tombstone deferred |
