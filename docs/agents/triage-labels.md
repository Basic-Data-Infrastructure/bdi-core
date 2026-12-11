# Triage Labels

The skills speak in terms of canonical triage roles on two axes: five **state** roles and two **category** roles. Since
work moved to **Jira** (project COMP, 2026-07-07), those roles map to Jira **labels** on
`Taak`/`Subtask` work items — orthogonal to the human-owned status workflow.

## State labels

| Role in mattpocock/skills | Jira label in COMP | Meaning                                                |
|---------------------------|--------------------|--------------------------------------------------------|
| `needs-triage`            | `needs-triage`     | Maintainer needs to triage this item                   |
| `needs-info`              | `needs-info`       | Waiting on reporter for more information               |
| `ready-for-agent`         | `ready-for-agent`  | Fully specified, ready for an AFK agent                |
| `ready-for-human`         | `ready-for-human`  | Requires human implementation                          |
| `wontfix`                 | `wontfix`          | Will not be actioned                                   |

Apply the labels when creating or updating a `Taak`/`Subtask` — `--label` (singular) on `create`, `--labels` (plural,
and `--remove-labels` to take one off) on `edit`:
`acli-comp jira workitem create --project COMP --type "Taak" --label "ready-for-agent,enhancement" ...`
or on an existing agent-owned item via `acli-comp jira workitem edit`.

(`acli-comp`, never bare `acli` — see [`issue-tracker.md`](issue-tracker.md).)

**`ready-for-agent` also implies the status `Ready for dev`** — the AFK signal is both the label and that column. Move
the item to `Ready for dev` when you apply
`ready-for-agent`.

## Category labels

A triaged `Taak`/`Subtask` carries **one state** label and **one category** label:

| Role in mattpocock/skills | Jira label in COMP | Meaning                    |
|---------------------------|--------------------|----------------------------|
| `bug`                     | `bug`              | Something is broken        |
| `enhancement`             | `enhancement`      | New feature or improvement |

`bug` is **also** an operational label, and carries a status rule — the ticket never self-closes — documented once
under *Operational labels* below. Picking it is therefore a workflow decision and not only a classification: an
unfinished stub that was never promised to work is an `enhancement`, while a behaviour that was specified and then
broke is a `bug`.

**A missing category label does not mean untriaged.** `enhancement` was introduced on 2026-09-16 (COMP-1091); tickets
triaged before that date carry a state label and no category. No backfill is planned — read the state label.

## Scope limits (Jira migration)

- Triage applies **only** to agent-creatable `Taak`/`Subtask` items. **Epics, Stories, Bugs, and Functies are
  read-only** — never relabel or restatus them (see [`issue-tracker.md`](issue-tracker.md)). Do **link** the
  `Taak`/`Subtask` items a triage split produced back to the item that reported it: a link is not a field edit, and
  a split whose parts are only reachable from the agent's report is a split nobody else can follow.
- **Do not run `/triage` over the frozen GitHub Issues.** Those remaining gh tickets are handled manually by humans.

## Operational labels (not triage roles)

Sit outside the triage state machine — applied by tooling, not by `/triage`:

| Label                | Applied by                 | Meaning                                                                                                                                                                                                                                                                                                                                                                                                                                                               |
|----------------------|----------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `help-wanted`        | AfkBuild                   | AfkBuild hit a blocker it could not resolve; needs a human. Added with a blocker comment, reviewer assigned, ticket left in `Doing`; cleared again on a later successful run. Triage labels are untouched.                                                                                                                                                                                                                                                            |
| `bug`                | the reporter               | A defect found **before go-live**, tracked as a `Taak`/`Subtask` rather than a Jira `Bug` (which is reserved for production defects). Carries a status rule: the ticket **never self-closes** — on success it rests in `In Review`, assigned to its reporter, who retests and closes it. See *Workflow statuses* in [`issue-tracker.md`](issue-tracker.md). The `BUG` prefix on some summaries is applied inconsistently and is **not** a trigger; this label is. Doubles as the `bug` **category** label — see *Category labels* above.     |
| `ready-for-testing`  | whoever merges and deploys | The fix is on preview and can be retested there. **Only for fixes that genuinely need the deployed stack** — a realm change, an IdP redirect. The normal case is that the reporter tests the *branch* before the merge, so the comment names the branch and this label never appears; waiting for it would stall the merge behind a signal that only arrives afterwards. See *A ticket labelled `bug` never closes itself* in [`issue-tracker.md`](issue-tracker.md). |
| `needs-human-review` | — (legacy)                 | **No longer applied** (2026-08-07). It encoded a rule that has been retired: agents now close their own verified Task/Sub-tasks to `Done`, and park work needing a human's eyes in `In Review` instead of flagging it in `Doing` — see *Workflow statuses* in [`issue-tracker.md`](issue-tracker.md). Tickets already carrying the label keep their meaning; do not add it to new ones.                                                                               |
