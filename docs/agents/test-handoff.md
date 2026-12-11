# Handing built work to the test engineer

Authority: [TDR-CORE-0068](../arc42/09-decisions/tdr/TDR-CORE-0068-build-to-test-handoff-and-mechanical-test-automation-changes.md)
(status `Proposed` — the test engineer's agreement is still pending) for the Jira handoff;
[TDR-CORE-0073](../arc42/09-decisions/tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md)
(Accepted) for what an agent may change in `test-automation/`. This page is the short form: what to do, in order, when you build something that ends up in front of her.

## Before the build — on the ticket

Every leaf ticket an agent will implement carries, next to **Seams**:

    ## Test-automation impact
    required | best-effort | none — one line why

| Value | Use when | Gate |
|---|---|---|
| `required` | a GUI change the suite already covers, and the test edit is drift TDR-CORE-0073 lets you fix | targeted Playwright run blocks |
| `best-effort` | the suite may be touched, but whether TDR-CORE-0073 lets you make the edit is unclear | runs, reported, never blocks |
| `none` | backend-only, docs, tooling — nothing the suite drives | skipped |

**Absent means `best-effort`.** Never read a silent ticket as `required`.

## Links — every build ticket traces to a PO ticket

POs read Epics, Stories and Bugs, not Taaks. Make the build visible on *their* ticket:

1. The delivering Taak **blocks the Story (or Bug)** directly. Chains alone do not count —
   the PO does not walk them. An enabling-only Taak (a refactor, a hook fix) may reach the
   Story through another Taak instead.
2. The delivering Taak also **blocks the test Subtask** — `Create manual and automated tests
   for COMP-<story>`, owned by the test engineer, under the Story. If it does not exist,
   create it in exactly that naming, unassigned, and say so in your close-out.
3. Work with no PO ticket: the topmost Taak of the change stands in for the Story.

`Blocks` direction is inverted in `acli` — see [*Blocking links*](issue-tracker.md#blocking-links--required-not-optional).

## During the build — the test branch

The rules for editing `test-automation/` are [TDR-CORE-0073](../arc42/09-decisions/tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md)
(Accepted, milestone 1.0). In short:

- **Ours**: the drift our change causes (locators, testids, navigation, an expected value the ticket states) and
  extending an existing test. **Hers**: a brand-new test starts from her sketch — without one, hand it over.
- **Never**: delete, skip or `.fixme` a test; weaken an assertion; loosen a timeout or retry; match behaviour the
  ticket does not state.
- **Branch**: `test/COMP-<n>-<slug>`, same ticket as the build branch, cut from it at the first edit, merged back
  with `--no-ff` and a `Test-Branch:` trailer listing your *Judgement calls*. Nobody waits for review.

### Proof

- Static: every `getByTestId('…')` in `test-automation/drivers/pages/*.locators.ts`
  resolves to a `data-testid` in `asr-participant-portal` or `asr-admin-portal`. `tsc` and `eslint` cannot see a
  dead locator.
- Runtime (proposed, [TDR-CORE-0068 §5](../arc42/09-decisions/tdr/TDR-CORE-0068-build-to-test-handoff-and-mechanical-test-automation-changes.md)):
  the specs whose page objects your diff touched, against a running stack. Not built yet — until it is, a
  `test-automation/` edit is never reported as passing Playwright.

A `required` ticket whose suite change you cannot make under TDR-CORE-0073 (it needs a brand-new test): downgrade
it to `best-effort`, hand the change to the test engineer, and finish the build. Do not stall on it.

## After the build — the handoff

When you close the **last** ticket blocking the test Subtask, comment on the test Subtask:

> Testable now on `feat/COMP-1231-…` (head `abc1234`, pushed) — covers COMP-1230, COMP-1231.
> Test: *what changed, from the user's view*. Test-branch merges: *none | `git log --merges --grep='^Test-Branch: '`*.

Where to test follows the table in [*A ticket labelled `bug` never closes itself*](issue-tracker.md#a-ticket-labelled-bug-never-closes-itself):
a named branch is the normal case, preview only when the change needs the deployed stack.

## After the handoff — hers, then the PO's

| Who | Does |
|---|---|
| test engineer | tests; defects → `bug`-labelled Subtask under the Story |
| test engineer | closes the test Subtask as `Done`, moves the **Story** to `Test ready PO` |
| PO | accepts → `Done`, or moves the Story back |

Agents never move the Story past `Ready for Testing QA` — `Test ready PO` is hers and `Done` the PO's. The one agent
move is the [`jira-status-rollup`](../../../.claude/skills/jira-status-rollup/SKILL.md) skill's: a Story whose development
is done goes to `Ready for Testing QA`, with a comment that says why.
