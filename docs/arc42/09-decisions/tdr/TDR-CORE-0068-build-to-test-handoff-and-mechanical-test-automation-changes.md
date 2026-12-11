---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0068: Build-to-Test Handoff via Linked Jira Tickets, and Agent-Made Mechanical Changes to `test-automation/`

*Date: 2026-09-24*  
*Status: Proposed — §3 and §4 superseded by [TDR-CORE-0073](TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md)*<br>
*Deciders: Hartmut Benz (grilling session, COMP-1252). The test engineer has not yet been consulted — the
handoff steps need her agreement before this moves to `Accepted`.*

## Context and Problem Statement

Two frictions slow the path from "built" to "tested":

1. **The handoff is implicit.** Agents signal "testable" through an `In Review` status, a branch name in a
   comment, or the `ready-for-testing` label; the test engineer sends defects back as `bug`-labelled Subtasks.
   When a change is spread over several Taaks, nothing says *when the last part landed* and testing can start.
   POs, meanwhile, read Epics, Stories and Bugs and ignore Taak/Subtask almost completely, so build progress
   is invisible to them.
2. **`test-automation/` lags every GUI change.** [ADR-00023](../00023-test-strategy.md)
   makes tier 3 the test engineer's alone; the AfkBuild profile fences the directory read-only. A renamed
   testid or a moved button therefore leaves the suite red until the test engineer catches up, on her own
   cadence — and the static gate (`tsc`, `eslint`) cannot even see a dead locator.

Ground truth at decision time (2026-09-24): the test engineer is in COMP Jira and already files one Subtask per
Story, `Create manual and automated tests for COMP-<story>`; she files defects as `bug`-labelled Subtasks
under the Story; `Test ready PO` is an existing status, used on 10 Stories and 9 Bugs, meaning "tester passed,
PO acceptance pending" (e.g. COMP-1127: retested on preview, *Result: Pass*, moved to `Test ready PO`).
`test-automation/` lives in this repository, not a separate one.

## Considered Options

### Handoff unit
- **A — the test engineer's per-Story test Subtask, gated by `Blocks` links** *(chosen)*: agents reuse her
  Subtask, or create it in her naming when absent, and wire every build Taak to block it.
- **B — a new handoff Taak per delivery**: duplicates her Subtask; two tickets saying the same thing.
- **C — a label or status only**: cannot express "only once the last of N parts is built".

### "PO accepts" signal
- **Status `Test ready PO`** *(chosen)*: exists, already a PO board column.
- **A label, removed by the PO on acceptance**: a forgotten removal and an approval look identical, the Story
  still needs `Done` afterwards, and agents may not write Story fields anyway.

### Test-branch topology
- **A — same branch and PR as the build**: forces the build PR to wait for test review.
- **B — separate test branch as the top hop, caught up by merge** *(chosen)*: build and test PRs merge
  independently; consistent with [`pr-stacks.md`](../../../agents/pr-stacks.md).
- **C — separate test branch, auto-rebased**: needs an exception to the rebase guard, rewrites history under
  the test engineer's review, and breaks the merge-based stack rule.

## Decision Outcome

**Chosen**: handoff A, status `Test ready PO`, topology B, plus the mechanical-change rule and the
test-automation impact classification below.

### 1. Link rules — every build ticket traces to a PO ticket

- Every Taak/Subtask reaches a PO-owned ticket (Epic, Story, Bug) — directly as a Subtask of it, or through
  `Blocks`. Taaks are preferred over Subtasks for build work because a Story takes only one level of Subtasks.
- Every **delivering** Taak blocks its PO ticket **directly**, not only through a chain, so the PO sees the
  Story's blockers turn green one by one. Enabling-only Taaks (a refactor, a hook fix) may stay indirect.
- Every delivering Taak also **blocks the test engineer's test Subtask** for that Story.

### 2. Handoff

- The **Testable root** is the Story (or Bug) the work traces to; for work with no PO ticket, the topmost
  Taak of the change.
- The **Test handoff** is the test engineer's test Subtask under that root. It is testable when every ticket
  blocking it is closed. The agent closing the last blocker comments on the test Subtask what to test, where
  (test branch, build branch or preview), and which build tickets it covers.
- The test engineer closes her test Subtask as **`Done`** and moves the **Story** to **`Test ready PO`**. The
  PO accepts (`Done`) or moves it back. Defects return as `bug`-labelled Subtasks, as today; the
  `bug`-never-self-closes rule in [`issue-tracker.md`](../../../agents/issue-tracker.md) is unchanged.

### 3. Test branch — superseded by TDR-CORE-0073

### 4. Mechanical change — superseded by TDR-CORE-0073

Both sections proposed a test branch named after the test Subtask whose PR the test engineer reviews and merges,
limited to *mechanical* edits. [TDR-CORE-0073](TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md)
(Accepted 2026-10-05, COMP-1460) considered that route and chose a same-ticket test branch merged back by the agent
without waiting for review, with its own boundary (fix drift, extend existing tests; a brand-new test starts from her
sketch) and hard stops. That record is the rule; the
*Test-branch topology* option chosen above is superseded with it.

### 5. Test-automation impact — classified before the build

Every leaf ticket an agent will implement carries a **Test-automation impact** section, next to **Seams**,
set by the ticket author or triage (or AfkBuild prep when absent):

| Value | Meaning | Gate effect |
|---|---|---|
| `required` | the suite has to stay green | targeted Playwright run on the test branch **blocks** the gate |
| `best-effort` | nice to keep green | runs, reported, **never blocks** |
| `none` | not expected to be affected | skipped |

An absent section reads as `best-effort`, never `required` — a silent ticket must not block a build. When a
`required` ticket turns out to need a change TDR-CORE-0073 does not allow (a brand-new test), the ticket downgrades to `best-effort` and the
change is handed to the test engineer; the build is not stalled for it.

Proof of a `test-automation/` edit is both a **static testid-resolution check** (every `getByTestId` in the page
objects resolves to a `data-testid` in the frontend) and a **targeted Playwright run** of the specs whose page
objects the diff touched. AfkBuild does this **in the same run**: after the build gate is green, it cuts the
test branch in a second worktree, makes the edits and runs both checks there. Until that is built,
TDR-CORE-0073 §5 applies: compile and lint only.

### Rationale

The test engineer already runs half of this process; the decision plugs agents into her conventions rather
than inventing parallel ones. The native `Blocks` graph gives "testable when the last part lands" and PO
visibility with no new status and no label.

### Consequences

- **Positive**: simple GUI changes keep tier 3 green in the same run that makes them; POs see progress on
  their own tickets; the test engineer gets an explicit "start now, test this" signal.
- **Negative**: two links per delivering Taak.
- **Neutral**: who may edit `test-automation/`, and how, is TDR-CORE-0073's; ADR-00023's ownership sentence points
  there, not here.

## Implementation Plan

1. **Docs** (COMP-1252): this TDR, [`test-handoff.md`](../../../agents/test-handoff.md), the tracker and
   test-tier pages, `[candidate]` glossary entries.
2. **Build**: the static testid-resolution check; the impact-gated Playwright run (the `test-automation/`
   fence itself was opened by TDR-CORE-0073). Needs a prior investigation
   of running the suite against a local stack from a worktree.
3. **Open, owned by the test engineer**: how tests for **completely new** features are authored — by her
   alone, or written by her ahead of the build against the milestone's guiding GUI designs and bound to the
   real interface by the building agent.
4. **Later**: a Jira Automation rule moving the Story to `Test ready PO` when every blocker and the test
   Subtask are closed, if the manual step gets forgotten; a CODEOWNERS entry for `test-automation/`.

## Related Documents

- [ADR-00023](../00023-test-strategy.md) — test tiers and ownership
- [ADR-000017](../000017-test-automation-using-playwright-with-typescript.md) — the tier-3 framework
- [`issue-tracker.md`](../../../agents/issue-tracker.md), [`pr-stacks.md`](../../../agents/pr-stacks.md),
  [`test-tiers.md`](../../../agents/test-tiers.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-24 | Proposed | Initial proposal (COMP-1252) |
| 2026-10-08 | Proposed | §3 and §4 superseded by TDR-CORE-0073 (Accepted 2026-10-05); handoff (§1, §2) and impact classification (§5) still proposed |
