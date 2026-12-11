---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0073: Agents Fix and Extend `test-automation/` on a Same-Ticket Test Branch, Merged Back Without Waiting for Review

*Date: 2026-10-05*  
*Status: Accepted*  
*Deciders: Hartmut Benz (COMP-1460). Scope: milestone 1.0; reviewed at the start of milestone 1.1.*

## Context and Problem Statement

`test-automation/` is the tier-3 Playwright suite ([ADR-00023](../00023-test-strategy.md),
[ADR-000017](../000017-test-automation-using-playwright-with-typescript.md)). Until this
record it was the test engineer's alone: the AfkBuild profile fenced it read-only, and the docs called it "not ours
to author". Every GUI change therefore left the suite red until she caught up, and her board filled with drift
tickets — a renamed testid, a button moved into a popup, an expected label the ticket itself changed.

The build-to-test handoff proposal (pull request #673, still open) suggested letting agents make *mechanical* edits
on a separate test branch that she reviews and merges. That keeps her on the critical path of every edit, which is
the load this record removes.

Decision (2026-10-05), for milestone 1.0 and possibly into 1.1: we fix, and even extend, the existing automated
tests, to keep the suite green and take work off her board. She focuses on manual testing and on preparing and
sketching new automated tests.

## Considered Options

### Review route
- **A — test edits in the build branch, normal PR review**: simplest, but test edits mix into product commits and
  leave her nothing to find later.
- **B — separate test branch, merged by the test engineer** (the #673 proposal): she reviews every edit before it
  lands; the build waits on her or lands with a red suite.
- **C — separate test branch on the same ticket, merged back into the build branch by the agent, marked so she can
  find it** *(chosen)*: test edits stay in their own branch and their own merge, so they are reviewable as a unit;
  nobody waits for that review.

## Decision Outcome

**Chosen**: option C, with the rules below.

### 1. What is ours and what stays hers

- **Ours**: drift our product changes cause in the suite — locators, testids, navigation, routes, an expected value
  the ticket itself states; **extending an existing test** with a variation or a new path of a journey it already
  covers; keeping the suite compiling, linting and green.
- **Hers**: manual testing; sketches for new automated tests; the say on new test design. A **brand-new test** — a
  journey no existing spec covers — starts from her sketch. Without one it is handed to her, not written.

### 2. Hard stops — never allowed

Deleting, skipping or `.fixme`-ing a test; weakening an assertion (an exact match turned into `contains`, a dropped
check); loosening a timeout or a retry; editing a test to match behaviour the ticket does not state. Each turns red
into green without the behaviour being right.

### 3. The test branch

- **Named after the same ticket** as the build branch: `test/COMP-<n>-<slug>` beside `feat/COMP-<n>-<slug>`.
- **Cut from the build branch** at the first `test-automation/` edit — no empty branches.
- **Holds `test-automation/` changes only.** No product change goes on it, and no `test-automation/` change goes
  straight onto the build branch.
- **Merged back into the build branch** by whoever made the edits, with a merge commit, as soon as its edits pass
  their checks — never rebased, never squashed ([`pr-stacks.md`](../../../agents/pr-stacks.md)). Nobody waits for a
  review. The build branch's PR is reviewed as usual and carries the merge with it.

### 4. Finding the merges

The merge commit is the record. Its shape is fixed:

```
test(COMP-<n>): merge test/COMP-<n>-<slug>

Judgement calls:
- <one line per edit the author was not sure was right, with its reasoning — or "none">

Test-Branch: test/COMP-<n>-<slug>
```

Because develop keeps merge commits, the trailer finds every such merge, at any time, without anyone tracking them:

```
git log --merges --grep='^Test-Branch: ' origin/develop      # every test-branch merge
git diff <merge-sha>^1 <merge-sha> -- test-automation/       # what one of them changed
```

The test engineer reads them when she has a spare moment, to judge whether this way of working is workable. That
read is **feedback on the process, not a gate**: nothing waits for it, and what she finds feeds the review at
milestone 1.1 or a follow-up ticket.

### 5. What a run can prove there

An unattended run compiles and lints the suite (`npx tsc --noEmit`, `eslint`) every gate round; the frontend's
testid-contract spec catches a page-object getter whose `data-testid` is gone. It does **not** run the Playwright
suite, which needs a live stack. A `test-automation/` edit is therefore never reported as passing it.

### Rationale

The separate branch is kept because it previews the intended working model: test edits as their own reviewable unit.
Merging it back automatically, on the same ticket, removes the one thing that made that model expensive now — a
human on the critical path of every edit. The fixed merge shape makes the edits findable after the fact, which is
the only review this phase asks for.

### Consequences

- **Positive**: GUI changes keep tier 3 green in the change that breaks it; drift tickets stop landing on the test
  engineer's board.
- **Negative**: agents write in a suite whose design is hers, with no review before it lands. Bounded by the hard
  stops, by the sketch rule for new tests, and by the trailer that makes every merge findable.
- **Neutral**: the Jira handoff in #673 (per-Story test Subtask, `Test ready PO`) is untouched by this record and
  still waits for her agreement.

## Implementation

- AfkBuild profile `.claude/afkbuild-profile.md`, slot `readonlyScopes`: the fence on `test-automation/` replaced by
  these rules, spliced into `.claude/workflows/AfkBuild.js`.
- [`test-tiers.md`](../../../agents/test-tiers.md), the coding standard's tier table, the ADR-00023 tier-3 owner cell
  and `AGENTS.md`'s *Test tiers* section point here.
- **Review at the start of milestone 1.1**: keep, narrow, or revert, informed by the test engineer's read of the
  merges.

## Related Documents

- [ADR-00023](../00023-test-strategy.md) — test tiers and ownership
- [ADR-000017](../000017-test-automation-using-playwright-with-typescript.md) — the tier-3
  framework
- [`pr-stacks.md`](../../../agents/pr-stacks.md) — merge commits only
- [`test-tiers.md`](../../../agents/test-tiers.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-05 | Accepted | Operator decision for milestone 1.0 (COMP-1460); review at 1.1 |
