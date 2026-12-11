# Issue tracker: Jira (project COMP)

Work items for this repo are tracked in **Jira**, project **COMP** on
`topsectorlogistiek.atlassian.net`.

## Always `acli-comp`, never bare `acli`

Use the **`acli-comp`** wrapper for every COMP command on this page (see the
[`atlassian-cli`](../../../.claude/skills/atlassian-cli/SKILL.md) skill, vendored into this
repo because most people here cannot install it from its marketplace). Bare `acli` is
**not** pinned to this site: its active
account is global mutable state that another agent, or an earlier session, can
leave parked on `first8.atlassian.net`. `acli-comp` pins the site and cannot be
flipped out from under you.

**The symptom is disguised.** A command aimed at the wrong site returns

    Issue does not exist or you do not have permission to see it.

which reads as a permissions problem on a ticket that is in fact fine and open.
On that error, **check the site before concluding anything about the ticket** —
`acli-comp jira auth status` prints the site it authenticated against.

**If your machine has no `acli-comp`**, create it — do not fall back to bare `acli`, and
do not read its absence as "this machine doesn't need one". From the repo root:

    .claude/skills/atlassian-cli/scripts/setup-acli-wrapper.sh comp topsectorlogistiek.atlassian.net

(after `acli jira auth login` against that site at least once). If this site is the only
one you have, the wrapper is a pass-through and still worth the one command: every command
on this page, both `guard-jira-*` hooks and every colleague's paste then work unchanged on
your machine.

> This is not hypothetical. On 2026-08-10 an unattended AfkBuild run resolved
> COMP-411/412/413/414 with bare `acli` while it happened to be parked on
> first8; all four reads failed, three tickets were reported "does not exist"
> and dropped with no branch and no code, and only COMP-411 survived because
> its agent happened to retry with `acli-comp`.

## A refused write still exits 0

`acli jira workitem edit` prints a rejected payload as

    ✗ Failure: COMP-380 can't be edited: ... CONTENT_LIMIT_EXCEEDED

on **stdout**, and **exits 0**. A script that trusts the exit code — or an agent
reading only the last line — records a write that never happened. Check the
output for a leading `✗`, and for anything that matters read the field back (the
`atlassian-cli` skill's *Verify by reading the field back* section).

The limit behind that particular refusal: a description's **ADF payload must stay
under 32768 bytes**. Two tickets are already past it (COMP-392 at ~62 KB,
COMP-380 near the line), which means they cannot be edited at all until someone
shortens them. Treat a >30 KB description as a ticket that has outgrown Jira.

## Migration state (2026-07-07)

- **Jira is the forward tracker.** All *new* work items go here.
- **GitHub Issues are frozen, not migrated.** Issues already open in
  the former monorepo's GitHub repository stay in GitHub and are **dealt with
  manually by humans**. Don't create new GitHub issues and don't run `/triage`
  over them.

## What agents may write

Agents create **only** `Taak` (Task) and `Subtask` work items:

- **Create a Task**:
  `acli-comp jira workitem create --project COMP --type "Taak" --summary "..." --description "..."`
- **Create a Sub-task under a parent**:
  `acli-comp jira workitem create --project COMP --type "Subtask" --parent COMP-<n> --summary "..." --description "..."`
- A Task or Sub-task may be attached under an existing Epic or Story via
  `--parent COMP-<n>`.

> `Taak` / `Subtask` are the COMP project's actual type names (Dutch board). Not
> `Task`. Other types present — `Epic`, `Story`, `Bug`, `Functie` — are **not**
> agent-creatable (see below).

**Set the parent at creation or not at all.** `--parent` works on `create`;
`edit` has **no parent field under any name** — `parentIssueId`, `parent` and
`additionalAttributes` are each rejected outright as unknown JSON fields (probed
2026-08-10). A ticket created without a parent therefore cannot be filed under
its Epic or Story from the CLI later; that needs the web UI or a REST call with
an API token. Creation is the only cheap moment to get it right.

## Blocking links — REQUIRED, not optional

Whenever you publish a set of tickets that have Blocked-by relationships,
creating the native `Blocks` link is **mandatory** — run it as a post-publish
pass once every ticket ID exists (you cannot link to an ID that isn't created
yet, so this is always a second pass over the batch).

A "Blocked by" line written into a description is a **human convenience, NOT the
dependency edge**. The edge exists only once `acli-comp … link create` has run and a
`view --json --fields issuelinks` confirms it. Prose in the description does not
count and does not discharge this requirement — downstream tooling reads the link
graph, not the description text.

**Direction is INVERTED — `--in` is the blocker, `--out` is the blocked ticket**
(verified 2026-07-19; acli's flag names read backwards for `Blocks`). To record
"COMP-A blocks COMP-B" (COMP-A is the blocker, COMP-B depends on it):

- **`acli-comp jira workitem link create --out COMP-B --in COMP-A --type Blocks`**
- Verify after creating with
  `acli-comp jira workitem view COMP-A --json --fields issuelinks` — on the blocker the
  Blocks link's `outwardIssue` must be COMP-B. If it is backwards, delete the link
  and recreate it with `--out`/`--in` swapped.
- `link list` **cannot** confirm direction (it blanks the outward key and labels
  both directions "Blocks"), and `view --json` without `--fields issuelinks` omits
  links entirely. See the `atlassian-cli` skill's
[*Issue links*](../../../.claude/skills/atlassian-cli/reference/issue-links.md) reference.

## Read-only (never modify)

- **Epics** and **Issues (Story / Bug / Functie)** are read-only. Do **not**
  edit their summary, description, status, or any field except for these six
  narrow writes. The first two touch no field a human owns; the third adds only
  a release version; the fourth is one skill's status roll-up; the fifth and
  sixth belong to the two refinement skills:
  - creating a `Taak`/`Subtask` under them (`--parent`);
  - creating an **issue link** to them (`acli-comp jira workitem link create`).
    Triage splits a defect into several agent-owned items, and without a link
    the ones filed under a different parent are unreachable from the report
    they came from. Link them.
  - one add-only **Fix Version** write by `release.sh deploy --version X.Y.Z` (REST,
    an API token, not `acli`): it adds the release version to the tickets of the release
    notes that do not carry it yet, Epics, Stories and Bugs among them, so a shipped
    ticket lists every release that carried it. It only adds the version (any other
    Fix Version, the 1.0 milestone `1.0.0` included, stays), never adds the same
    version twice, and touches no other field. Besides the tickets it writes one
    project version: it creates `X.Y.Z` in COMP as released when it does not exist,
    and never releases a version that already exists unreleased (a planned one). See [`RELEASE.md`](../../../RELEASE.md).
  - the **status roll-up** of the
    [`jira-status-rollup`](../../../.claude/skills/jira-status-rollup/SKILL.md) skill, after the
    user confirmed it in that run: a comment on a **Story** or **Bug** that says why its
    development is done, and a **Story** moved to `Ready for Testing QA`. It moves a Story no
    further (`Test ready PO` is the test engineer's, `Done` the PO's), moves no Bug, and
    leaves Epics alone.
  - the explicitly invoked [`apply-refinement`](../../../.claude/skills/apply-refinement/SKILL.md)
    skill may update only the selected Story's description, after the user approves the
    complete rewrite, and add a comment with the complete original description as a backup.
    It must not change another field, existing comment, or work item.
  - the explicitly invoked [`prepare-refinement`](../../../.claude/skills/prepare-refinement/SKILL.md)
    skill may, on the selected Story only, post new `Questions`, `Relevant / already decided`,
    `Design review` and `Preliminary estimate` comments, and set its 'Story point estimate'
    field (never once the Story is in `Doing` or beyond). When the user asks, it may also
    edit the user's own earlier refinement comments, after backing each one up. It changes
    no other field, comment or work item.

  These two refinement exceptions do not authorize any other skill or Story edit.
- Read a work item: `acli-comp jira workitem view COMP-<n>`
- Search: `acli-comp jira workitem search --jql "project = COMP AND ..."`

## Workflow statuses

COMP work items move `To Do → Ready for dev → Doing → In Review → Done`.
Agents move **their own** Tasks/Sub-tasks only; Epic/Story/Bug statuses are
human-owned and read-only, with one exception: the status roll-up moves a Story whose
development is done to `Ready for Testing QA` (see *Read-only* above).

Stories and Bugs have one more status, **`Test ready PO`**: the test engineer has
tested it and passed it, and the PO's acceptance is pending. She sets it; the PO
closes it or moves it back. Agents never set it. How built work reaches her in the
first place — the test Subtask, the `Blocks` links from every delivering Taak to
the Story and to that Subtask, the test branch — is in
[`test-handoff.md`](test-handoff.md).

**An agent may close its own Task/Sub-task to `Done`** (revised 2026-08-07; the
earlier rule stopped agents at `Doing`, and no longer matched how either attended
or unattended runs work). Closing is earned, not automatic — all three:

1. the work is **verified** — the gate passed, or the ticket's own checks did;
2. every review finding against it was **audited as landed in the code**, not
   merely reported as fixed;
3. a close-out comment carries the **evidence** — branch and head commit, what
   changed, what was run, and anything a reader would need to check the claim.

Short of that, do not transition. A ticket whose finding could not be located
in the code, or that is blocked, ambiguous, or stopped mid-work, stays where it
is with a factual comment, the `help-wanted` label and a reviewer assigned —
open and honest beats closed and tidy. Partial verification is stated, never
implied: a frontend ticket whose browser e2e did not run may still close, but the
comment must say plainly that the behaviour is browser-unverified.

`In Review` is the right resting place when a **human must see the diff before it
closes** — generated output, a convention change, anything where the reviewer is
the point. Comment, leave it there, and let the human close it.

### A ticket labelled `bug` never closes itself

A defect found before go-live is tracked as a `Taak`/`Subtask` carrying the label
**`bug`** — not as a Jira `Bug`, which is reserved for production defects and is
read-only to agents anyway. So the **label is the only reliable signal**: the
`BUG` prefix some summaries carry is applied inconsistently and must never be
used as a trigger.

Whoever found the bug has to see it fail and then see it pass. Closing the ticket
takes it off their board before they ever retested it. So on success a `bug`
ticket goes to **`In Review`**, assigned to its **reporter**, with the same
evidence comment a close-out would carry. The reporter closes it after retesting,
or moves it back with a comment. Everything else about close-out is unchanged.

`In Review` alone does not say **where** the reporter can go and test. There are
three answers, and the comment has to give one of them:

| Ticket state | Means |
| --- | --- |
| `In Review` + **a branch named** | testable **on that branch** — check it out and run against it |
| `In Review` + `ready-for-testing` | merged and deployed — testable on preview |
| `In Review`, neither | fixed on a branch not yet pushed — nothing to test yet |
| `Done` | the reporter retested it and closed it |

**Naming the branch is the normal case, not the fallback.** A reporter who tests
the branch does so *before* the merge, and their verdict is what releases it — so
telling them to wait for `ready-for-testing` inverts the order and stalls the
merge behind a signal that only arrives after it. Give the branch name and the
head commit, and say plainly that the merge is waiting on them:

> Testable now, on branch `fix/COMP-587-strict-workbook-shape` (head `c80583c2`,
> pushed). The merge is waiting on you — nothing lands on main until you are
> happy with it.

Reserve `ready-for-testing` for a fix that genuinely can only be exercised on
preview — a realm change, an IdP redirect, anything needing the deployed stack.

Never write "nothing to retest yet" for a branch that is pushed. Push first if
you can, then name it; a reporter sent to wait when they could already be testing
costs the same as one sent to a preview that has nothing on it.

The `needs-human-review` label is **legacy**: nothing applies it any more and it
does not need adding. Tickets already carrying it still mean what they said.

## When a skill says "publish to the issue tracker"

Create a Jira `Taak` (or `Subtask` under the relevant parent) in COMP.

### Every ticket is navigable

Two rules, so a reader can walk the ticket graph by clicking instead of pasting
keys into a search box:

- **Every `COMP-nnn` you write is a link.** Plain text does *not* auto-link in
  ADF — Jira Cloud's storage format — so a bare key renders as dead characters.
  Attach a link mark pointing at `https://topsectorlogistiek.atlassian.net/browse/COMP-nnn`
  to the key's own text node. (The old wiki markup did auto-link keys; that is
  part of why so many existing tickets read as dead text.)
- **A sub-ticket opens by naming the story it came out of**, on the first line:
  `This is part of story COMP-nnn 'story title'`, with the key linked. This holds
  whether the ticket hangs off the story directly or was spun out of a wayfinder
  map underneath it — the reader wants the story, not the map.

`tools/jira/navlinks.py` enforces both, **one ticket at a time** — call it right
after `acli jira workitem create` for every ticket you create:

    tools/jira/navlinks.py COMP-1234              # apply
    tools/jira/navlinks.py COMP-1234 --dry-run     # preview, push nothing

It is idempotent (re-running on the same ticket changes nothing) and does not
touch parents, other tickets, or the rest of the project. **Single-ticket only,
deliberately, no bulk/retrospective sweep** — an earlier project-wide `apply`
mode had a `with_intro` bug that silently discarded a ticket's whole body down
to just the back-reference line whenever the description had been authored as
plain text (acli collapses multi-paragraph plain text into one ADF block, and
the old bulk logic replaced that whole block). The bug is fixed, but the sweep
capability that made one bad run project-wide is gone along with it — write the
link correctly once, at create time, via this tool.

### Every ticket names its seams

A leaf ticket carrying the `ready-for-agent` label — one an agent will implement
directly — has a **Seams** section alongside its acceptance criteria: the public
boundaries the work will be tested at, named before any test is written. One line
each; the interface, not the file. Specs and parent issues do not need one, since
nobody implements them directly.

**Why it is the ticket's job and not the implementer's.** Test-first practice here
requires the seams under test to be agreed with a human *before* a test exists —
no test at an unconfirmed seam. An unattended agent has nobody to ask, so a silent
ticket makes that confirmation impossible: the agent either stalls or decides it
holds an agreement nobody gave. The ticket author knows what the public boundary is
meant to be; the implementer meets the codebase minutes before writing the test.
Naming seams up front is also what keeps testing effort on the critical paths
instead of spreading it over every edge case.

**Precedence, so both sides read an absent section the same way:**

- Seams named on the ticket are **authoritative**. An implementing agent tests
  there and does not renegotiate them mid-slice.
- If the section is **absent**, an agent may infer the seams — and must then say
  in its result that they were **inferred, not agreed**. An inferred seam is not a
  confirmed one, and a report that blurs the two is claiming an agreement that
  never happened.
- An agent that believes a named seam is wrong **reports that as a finding** and
  proceeds; it does not silently test somewhere else.

Existing tickets predate this and mostly have no Seams section — that is what the
inference fallback is for. Do not retrofit them in bulk.

### Every agent-written ticket has one layout

People read these tickets too: a PO who lands on one, and the developer who has to
explain it. So a description has four parts, always in this order. [COMP-2396](https://topsectorlogistiek.atlassian.net/browse/COMP-2396) and
[COMP-2449](https://topsectorlogistiek.atlassian.net/browse/COMP-2449) are written this way; copy their shape.

1. **The part for people.** It has no heading of its own. It starts with the story
   line (see *Every ticket is navigable* above), then:
   - `## TL;DR`: at most three sentences, with no code names. They say what is wrong
     today, what this ticket does, and what anyone would notice afterwards. A reader
     who stops here can still judge whether the ticket is the right work.
   - `## Why` and `## What changes`, and `## What to know before you judge this`
     when there are limits or side effects. Use plain words and glossary terms.
2. **`# Build contract`.** People and agents both read this part. It holds
   `## Acceptance criteria` (a list), `## Seams`, `## Test-automation impact` and
   `## Out of scope`.
3. **`# Agent brief`.** Code-level detail that only an implementing agent needs:
   the current and the target behaviour in code terms, key interfaces, file paths,
   and the commit the facts were read at.
4. **`# Refinement log`.** One dated line per refinement: who changed what, and why.

**A description has exactly one "Acceptance criteria" list and one "Seams" section.**
AfkBuild builds from those two and from nothing else in the description. A second
list, or a criterion written as a paragraph, leaves the run to guess which text counts.

**"Agent brief" means part 3 only.** It does not repeat the criteria or the seams.
The installed `triage` skill uses the same words for a complete ticket text; in this
project that text is spread over the four parts.

**Readable does not mean shorter criteria.** Exact strings, named fixtures and
"recorded failing, then passing" stay in the criteria. The parts around them carry
the explanation.

#### Refine in place, never in a comment

When `triage` (or an explicitly authorized skill) says "post an agent brief
comment", or asks for an agent brief at all, **edit the description in place**:

- put each piece of content in its part;
- change the one criteria list and the one Seams section where they stand;
- add one line to the refinement log that says what changed and why.

Do not add a second copy above or below the existing text, and do not keep an
"original description" section. Jira's history holds the earlier version. When a
person wrote the ticket before triage, their words stay in the part for people;
triage adds the TL;DR and the other parts around them.

Nothing that a run must build goes in a comment. AfkBuild builds its spec from the
description only: a criterion in a comment is not built, and seams in a comment are
reported as inferred.

Before you publish, check the file: `tools/jira/ticket_layout.py FILE.md`. Its last
line is the verdict: `OK:`, `FINDINGS:` with one line per finding above it, or
`CANNOT EVALUATE:` for a file it could not read or parse. It counts what can be
counted (the TL;DR budget, one criteria list with list items, one Seams section);
whether the text is plain is still yours to judge.

Write the description with `jira-publish.py description` and read its last line. An
in-place refinement keeps most of the old text, so the tool refuses it as "looks
already filled" (exit 4) unless you add `--force`: publish a refinement with
`jira-publish.py description COMP-<n> FILE.md --apply --force`. Exit 4 without
`--force` is that guard, not a reason to post the change as a comment. If the tool
saved the old description as a comment, delete that comment, so only one copy exists.

Tickets written before this layout stay as they are. A ticket gets the layout when
it is written or triaged again; do not rewrite existing tickets in bulk.

### Every ticket classifies its test-automation impact

Next to **Seams**, the same leaf ticket carries a **Test-automation impact** section:
`required`, `best-effort` or `none`, with one line of why. It decides whether the
agent must keep `test-automation/` green, should try, or can ignore it. **Absent
reads as `best-effort`** — never `required`, so a silent ticket cannot block a build.
Values and gate effect: [`test-handoff.md`](test-handoff.md).

## When a skill says "fetch the relevant ticket"

`acli-comp jira workitem view COMP-<n>`.

## Commit linkage

- The commit subject scope carries the Jira id: `<type>(COMP-<n>[; extra]): ...`.
  This is **mandatory and the sole ticket linkage** — enforced by
  `.githooks/commit-msg` and `.claude/hooks/guard-commit-attribution.sh`.
- The former GitHub `Refs: #<n>` requirement was **dropped 2026-07-07**. There
  is no `#<n>` / `no-issue` requirement anymore. A commit that happens to touch
  a still-open GitHub issue *may* still add `Refs: #<n>` for linkage, but it is
  optional.
