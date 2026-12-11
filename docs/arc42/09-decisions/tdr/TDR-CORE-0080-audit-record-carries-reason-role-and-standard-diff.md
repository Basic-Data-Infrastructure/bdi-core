---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0080: Audit Record Carries a Reason, the Actor's Role, and a Standard Field Diff

*Date: 2026-10-14*  
*Status: Proposed*  
*Deciders: Aliaksei Lizunou (triage of COMP-1038 / COMP-1037)*

Partially supersedes [TDR-CORE-0005](TDR-CORE-0005-audit-payload-is-mapper-serialized-free-form-representation.md): its
"no shared diff idiom" clause. TDR-CORE-0005's rejection of a stored class hint and its choice of the application default
`ObjectMapper` stand.

## Context and Problem Statement

COMP-71's acceptance criteria require every audit record to carry *actor, role, action, object, timestamp, reason
and, where relevant, old/new values*. The `audit_record` row has no role and no reason; both, where present at all,
live inside the free-form `payload` whose shape each writer picks (TDR-CORE-0005). Testing confirmed (COMP-1038, COMP-1037):

- System `Suspended` / `Unsuspended` / `Deleted` recorded `payload: null`. COMP-1004 since added a reason to those
  endpoints (required for suspend and archive, optional for unsuspend), but writes it into the payload as `{reason}`.
- System `Modified` records `{from, to}` for the name only; a note change is lost.
- Participant records `{reason}` / `{reason, motivation}`; onboarding records carry the reason as `note`.
- `Modified` diffs come in three shapes: `{from,to}`, `{field,from,to}`, `{<field>:{from,to}}`.

A consumer (compliance export, "why was this suspended?") cannot rely on a reason, a role or a diff being present
or predictably shaped.

## Considered Options

### Option 1: Payload naming convention only
- **Description**: Every writer puts the reason under a top-level `"reason"` key; no schema change.
- **Pros**: No migration, no seam change.
- **Cons**: Unenforced; the same drift that produced this defect recurs. Role still has nowhere to go.

### Option 2: Fixed payload envelope `{reason, changes, snapshot}`
- **Description**: Replace the free-form payload with one canonical structure.
- **Pros**: Fully uniform.
- **Cons**: Throws away TDR-CORE-0005's free-form snapshot, breaks the onboarding activity feed (TDR-CORE-0051) that reads
  today's payloads, and forces fabricated shapes onto event-like records (a reminder has no old/new).

### Option 3: Dedicated `reason` and `actor_role` columns, standard diff for field edits (chosen)
- **Description**: Reason and role become first-class, nullable columns on `audit_record`, parameters on the
  `AuditRecorder` seam and fields on `AuditRecordResp`. A `Modified` record that represents a *field edit* uses the
  payload shape `{<field>: {from, to}, …}` through a small shared helper. Every other payload stays free-form.
- **Pros**: Reason and role are guaranteed, queryable and uniform across entity types; payload keeps its snapshot
  role; still no class hint in stored rows.
- **Cons**: Seam signature change touches every writer; a Liquibase change and a backfill.

## Decision Outcome

**Chosen option**: Option 3.

### Rules

1. **Reason** — required for lifecycle decisions: `Suspended` and `Unsuspended` on every entity type, System
   archive, and the onboarding decisions that already demand one (approve, reject, flag, check override). Optional
   (nullable) otherwise, including onboarding hard-delete and attestation removal.
2. **Reason transport** — a JSON body `{reason}` validated `@NotBlank`, no maximum length (`text` column), matching
   `SuspendParticipantReq`. System archive keeps COMP-1004's `DELETE /v1/systems/{id}` with a required body (both BFFs
   relay `DELETE` bodies); System unsuspend's body, optional under COMP-1004, becomes required. The two admin
   `DELETE` endpoints (onboarding hard-delete, attestation removal) take no required reason.
3. **Cascaded suspension** — a System suspended because its Participant was suspended records the fixed reason
   `participant suspended`, in the column and in the payload `{reason, cascadedFrom: {participantId}}`, attributed
   to the admin who suspended the Participant. The admin's own reason stays on the Participant's record, where the
   decision was taken; a System suspended directly records the reason given for it. Likewise, a request superseded
   because its identifier was admitted elsewhere carries the system-stated cause as its reason, attributed to the
   admin whose approval caused it.
4. **Participant `motivation`** stays in the payload; only `reason` goes to the column.
5. **Writers whose payload reason already has a reader** write the reason to the column *and* keep it in the
   payload, so those readers are untouched: onboarding keeps `note` and the per-check override reasons (activity
   feed, TDR-CORE-0051); System keeps COMP-1004's `{reason}` (the admin System activity dialog).
6. **Field diff** — `Modified` records for edits of descriptive fields (System name and note, Document correction)
   use `{<field>: {from, to}}` and capture every changed field. Status transitions (Verification, LegalEntityIdentifier
   and onboarding status) are lifecycle events, not field edits: like the other event-like `Modified` records
   (decision answered, reminder sent) they keep their own payload, which the onboarding activity feed reads.
   New writes only: existing rows keep their legacy shape (System's `{from,to}`).
7. **Role** — the single role under which the call was authorised, chosen at the endpoint
   (`ASSOCIATION_ADMIN` wins over `REQUESTOR` when both apply); `system` for a service-account actor; null for
   anonymous Intake. The `AuditRecorder` resolves it from the current identity when the entry is written, so a
   writer passes only the actor's `sub`; it is stored only when that identity is the actor. A writer that records
   from a thread without the acting request's identity (an async dispatch) captures the actor and role on the
   request (`AuditRecorder.captureActor`) and passes them along (`AuditRecorder.recordAs`); without that, its
   entries carry no role.
8. **Backfill** — a one-time Liquibase data change *copies* `payload->>'reason'` (and onboarding `payload->>'note'`
   on decision rows) into the new `reason` column; payloads are not modified. No role backfill: past roles are
   unknown and stay null.
9. **`Viewed`** (TDR-CORE-0079) records a read, not a decision: its reason is always null.

### Rationale

Reason and role describe the *decision*, not the entity, so they do not belong in an entity snapshot that each
writer shapes differently. A column is the only enforcement a writer cannot forget. The diff convention is
narrowed to field edits, where `{from, to}` is genuinely the content; this is the one clause of TDR-CORE-0005 reversed,
because a consumer that cannot rely on a diff shape cannot render "what changed" without per-writer code.

### Consequences
- **Positive**: COMP-71's reason, role and old/new criteria hold for every entity type; consumers read one place.
- **Negative**: System unsuspend now requires a body, so the portals' unsuspend action changes in lockstep, as do
  the tier-3 audit tests. Onboarding and System reasons are stored twice until their readers move to the column.
- **Neutral**: Legacy payload shapes remain in old rows; generic renderers display them unchanged.

## Implementation Plan

1. **COMP-1038**: `reason` column + backfill; `AuditRecorder`/`AuditRecordResp` reason; field-diff helper and
   the System name-and-note edit; required System unsuspend reason and the cascade; portal unsuspend dialogs;
   tier-3 test drift on `test/COMP-1038-…` (TDR-CORE-0073).
2. **COMP-1037** (branch cut from COMP-1038): role resolved in the `AuditRecorder`, `actor_role` column,
   `AuditRecordResp.actorRole`. **COMP-1889**: the captured role for writers on an async thread (the applicant
   invitation's `SENT`/`FAILED` entry).
3. **Later, not scheduled**: switch the onboarding activity feed and the System activity dialog to read the
   `reason` column and drop the duplicate from new payloads.

## Related Documents

- [TDR-CORE-0005](TDR-CORE-0005-audit-payload-is-mapper-serialized-free-form-representation.md) — partially superseded
- [TDR-CORE-0051](TDR-CORE-0051-descriptive-audit-log-with-actor-resolution.md) — activity feed reading audit payloads
- [TDR-CORE-0079](TDR-CORE-0079-document-reads-audited-as-viewed.md) — the `Viewed` action
- [TDR-CORE-0073](TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md) — test-automation drift
- `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — Audit Record, Audit Reason, Audit Payload

## Status History

| Date       | Status   | Notes                                                                                   |
|------------|----------|-----------------------------------------------------------------------------------------|
| 2026-10-14 | Proposed | From triage grilling of COMP-1038/COMP-1037                                             |
| 2026-10-14 | Proposed | Reconciled with COMP-1004 (archive stays `DELETE`; System payload `{reason}` kept)      |
| 2026-10-14 | Proposed | Status transitions classed as lifecycle events, outside the field-diff rule             |
| 2026-10-14 | Proposed | Supersession carries its system-stated cause as reason, like a cascade                  |
| 2026-10-21 | Proposed | Cascaded System suspension records the fixed reason `participant suspended` (COMP-1699) |
| 2026-11-05 | Proposed | Role resolved in the recorder, not carried on `Actor`; async writers capture it (COMP-1889) |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
