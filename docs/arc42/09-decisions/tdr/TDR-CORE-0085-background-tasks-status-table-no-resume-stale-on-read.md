---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0085: Background Tasks — a Status Table, No Resume, Stale Derived on Read

*Date: 2026-10-26*  
*Status: Proposed*  
*Deciders: Development Team*

## Context and Problem Statement

A bulk import at the configured maximum (`bulkimport.max-rows=500`) succeeds but is reported as failed (COMP-1520):
`OnboardingRequestServiceImpl#importAll` provisions up to 500 Keycloak accounts inside one transaction, the admin
portal proxy stops waiting after 30 s (`ApiProxyResource.REQUEST_TIMEOUT`) and answers 502, and the Quarkus default
60 s transaction timeout can roll a slow import back after its Keycloak accounts were created.
[TDR-CORE-0077](TDR-CORE-0077-asynchronous-applicant-invite-dispatch.md) already moved invite mail off the request thread; the
remaining cost is the commit itself.

The admin must learn how an import ended without holding an HTTP request open for it, including after navigating
away or reloading the portal.

## Considered Options

### Option 1: Raise the proxy and transaction timeouts
- **Description**: Keep the import synchronous; raise the 30 s and 60 s limits.
- **Pros**: No new concept, no contract change.
- **Cons**: Any limit is reached again under load; a worker thread and a browser tab are held for minutes; a dropped
  connection still reports an unknown outcome as a failure.

### Option 2: A job framework or transactional outbox (JobRunr, Quartz, outbox table)
- **Description**: Persist the work itself and resume or retry it after a restart.
- **Pros**: Survives restarts; retries for free.
- **Cons**: A new dependency and its operational model for one task kind; resuming an import needs the uploaded rows
  persisted and an idempotent commit across Keycloak and the database, which TDR-CORE-0041 already deferred as too complex.

### Option 3: A Background Task status table, no resume (Chosen)
- **Description**: Validate synchronously; run the commit on an executor; record each run as a row holding owner,
  kind, start, finish and outcome. Never resume or retry it.
- **Pros**: Small; the record survives a restart even though the work does not; no cleanup code that could race a
  live replica.
- **Cons**: Work cut off by a restart is lost and only becomes visible as "failed for unknown reasons" after
  `stale-after`.

## Decision Outcome

**Chosen option**: Option 3 — it records what happened without promising to finish what a restart cut off.

### Rationale

1. **Synchronous validation, background commit.** The upload parses the workbook and runs a read-only pre-check of the
   intake-grade gate (row mapping, Bean Validation, active-participant lookup), answering a bad file with today's 400
   at once. A valid file is answered `202 {taskId, total}` and its commit runs as a **Background Task**. `importAll`
   keeps its own in-transaction checks as the guard: a row that passes the pre-check but fails in the transaction (a
   race) fails the task, its row errors carried as message parameters (point 3).
2. **The record lives outside the work's transaction.** The task row is inserted in its own transaction before the
   commit starts and its finish and outcome written in another after it ends, so a rolled-back import still leaves a
   `FAILED` record.
3. **Outcome is a typed, keyed record.** A task row holds its kind (`BULK_IMPORT`), a human label (the uploaded
   file's name), the row `total`, and on finishing a state (`SUCCEEDED` / `FAILED`) and an **outcome**. On the wire
   the outcome is `TaskOutcomeResp`, a `oneOf` discriminated on its `key`, with one record per outcome key. The key
   selects the frontend's translated message(s) for that task kind. The record's other properties fill them: created
   ids and duplicate-open warnings on success, which only exist after commit; row errors or the failed dependency on
   failure. The core `backgroundtask` module cannot name the bulk import's records. A build-time
   `TaskOutcomeSchemaFilter` therefore assembles the union from every schema that names its key in an `x-outcome-key`
   extension. The backend never sends display text. A failed commit is all-or-nothing: no failure message may claim
   some rows were created.
   - **Warnings travel without their sentence.** A success outcome's warning is `ImportRowWarningResp`: row, key,
     column and params, without the English `message` that the synchronous `RowWarningResp` carries. An outcome holds
     no display text, so the sentence is left out. Row errors follow the same rule as `ImportRowErrorResp`. This
     supersedes COMP-1765's acceptance criterion that the outcome carry the same `RowWarningResp` shape. Every
     warning carries its key, so the portal can word each one.
4. **Stale is a reading, never a write.** A task unfinished longer than `asr.background-task.stale-after` (default
   20 min) is reported as `FAILED_UNKNOWN`, with an outcome key of its own whose message tells the admin to check the
   request list before uploading again. Nothing writes that verdict: no startup sweep, no scheduler. The row stays
   truthful (it never finished), and with several replicas no instance can close another's live task.
5. **Own transaction timeout.** The commit runs under `bulkimport.transaction-timeout` (default 10 min), separate from
   the Quarkus default. It is configured independently of `stale-after`; operators keep it below `stale-after`, or a
   task already read as `FAILED_UNKNOWN` can still finish.
6. **Visibility.** `GET /v1/background-tasks`, association-admin only, returns the caller's own tasks (matched on
   `sub`) started within `asr.background-task.visible-for` (default 24 h), each with its derived state and its typed
   outcome (point 3). `visible-for` exceeds `stale-after`, or a lost task would leave the list at the moment it turned
   failed. There is no `GET /{id}`; nothing exposes another admin's task.
7. **Frontend.** The import progress pill of the COMP-1597 design proposal, on every admin screen, is fed by the list:
   read once on page load, polled while any task is `RUNNING`, and polled from the moment an upload is accepted. It
   shows the newest task, noting further unfinished ones ("+1 more running"), with a spinner and no bar — no live row
   count, since the commit is one transaction. Its steps are *checked → importing → done*; invitations follow after
   commit under TDR-CORE-0077 and are mentioned, not tracked. A success announces itself only when observed while polling;
   a `FAILED` or `FAILED_UNKNOWN` task within `visible-for` is shown on page load too until dismissed, the dismissed
   task ids kept in the browser's `localStorage`. No dismissal state is stored server-side.
8. **No lock.** Concurrent imports, by one admin or several, are allowed; overlapping rows meet the existing
   duplicate-open-request warning.
9. **Scope.** Bulk import's commit is the only task kind. The single-request admin form (one row through `importAll`)
   stays synchronous. Rows are never purged for now.
10. **Queue cut-off.** At most four tasks run at once; further tasks wait in the executor's queue. A worker stamps
    `startedAt` again when it begins a task, so `stale-after` counts from the start of the work, not from the upload.
    A task still queued within a tenth of `stale-after` of reading as stale is never begun. It ends `FAILED` with the
    generic `backgroundTask.failed` outcome. Without the cut-off, a task could start, or even succeed, after readers
    were already told its outcome was unknown.
11. **Client-side unknown.** The portal gives up on a task it knows is running once `MAX_UNLISTED_POLLS` (10) answers
    of the list in a row leave it out. It shows that task as of unknown outcome and stops polling for it. Without
    this, an accepted upload that the list never shows would keep the page polling forever. This verdict is the
    client's own, beside the server's stale-on-read rule (point 4). The two can differ: the portal may show a task as
    unknown while the server still reports it running, or later reports how it ended.

### Consequences
- **Positive**: A full-size import no longer reports a false failure; the admin can leave the page and still learn the
  outcome; the slow commit no longer holds an HTTP worker or the proxy.
- **Negative**: The upload contract changes from `200 {created, warnings}` to `202 {taskId, total}`; the frontend
  must ship with it. Every confirmed rollback — a failed row, a provisioning failure, the transaction timeout — still
  deletes the accounts the import minted (`MintedAccountsRollbackCompensation`). A server killed mid-commit does not:
  the database rolls back but no completion callback runs, so its minted accounts stay, password-less and without a
  request, behind a `FAILED_UNKNOWN` task. Such an account reads as unclaimed, so the next import or intake for the
  same email reuses it and invites its applicant as if it were new; it is not deleted until COMP-1597's work. A success that happens while no portal tab is open produces no notice, only a
  list entry; dismissals do not follow the admin to another browser.
- **Neutral**: Tests that assert on import results poll the task (Awaitility), as TDR-CORE-0077 already does for invites.

## Implementation Plan

1. **Phase 1 (backend)**: Liquibase changeset for the task table; extract the read-only pre-check from `importAll`;
   run the commit on a managed executor under its own transaction timeout; `202 {taskId, total}`; `GET
   /v1/background-tasks`.
2. **Phase 2 (admin portal)**: Merge the COMP-1597 design branch; replace its simulated `useImportJob` with the poller;
   one translated message set per outcome key, replacing the proposal's partial-failure copy; a design-drop-log row
   recording those copy changes for design to rule on.
3. **Phase 3 (later)**: Live progress counts; purge policy and further task kinds when a second one appears;
   orphaned-account clean-up with COMP-1597.

## Related Documents

- [TDR-CORE-0077: Asynchronous Applicant Invite Dispatch via Bounded Execution Queue](TDR-CORE-0077-asynchronous-applicant-invite-dispatch.md)
- [TDR-CORE-0041: Reliable Audit for External Service Actions](TDR-CORE-0041-reliable-audit-for-external-actions.md)
- An association application's own decision that its spreadsheet bulk import maps each row to one Onboarding Request — historical bulk-import context

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-26 | Proposed | Initial proposal from the COMP-1520 grilling session |
| 2026-10-27 | Proposed | Points 3 and 6 describe the typed outcome; warnings travel as key and params, without their sentence |
| 2026-10-27 | Proposed | Points 10 and 11 record the queue cut-off and the portal's own unknown-outcome verdict |
