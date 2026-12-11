# Matt-Pocock Skill Workflow

How the skills chain from idea → shipped code, plus the side-channels (handoff, prototype) and context hygiene.

**Where these skills come from** — a globally installed plugin, a project-owned skill, or a vendored copy — and what each of the AfkBuild skills is for: [section 0](#0-where-the-skills-come-from). Claude Code namespaces plugin skills, so the real invocation is **`/mattpocock-skills:<name>`**; this document writes the short `/<name>` throughout for readability.

Label semantics live in [triage-labels.md](triage-labels.md); issue mechanics in [issue-tracker.md](issue-tracker.md). **Running `/AfkBuild` and checking its result: [afkbuild-runbook.md](afkbuild-runbook.md)** — this document maps how the skills chain, the runbook is what you read before launching one.

📺 Walkthrough video: [New Skills! v1.1 brings /wayfinder, /research, /implement, /to-spec, /to-tickets](https://www.youtube.com/watch?v=A8mokin_YOs).

> **Not sure which skill fits?** Run `/mattpocock-skills:ask-matt` — a router over the collection's user-invoked skills. Describe your situation and it points you at the right skill or flow (grill / to-spec / to-tickets / tdd / AfkBuild / prototype / handoff / …). Use it as the entry point when the map below doesn't obviously answer "what do I run now?".

`/AfkBuild` is the exception in every diagram below: it is a **vendored** workflow (`.claude/workflows/AfkBuild.js`, spliced for this repo's profile from the `afkbuild` repository, see [section 0](#0-where-the-skills-come-from)), and it loads `/implement`, `/tdd`, `/codebase-design` and `/code-review` from the plugin install by reading their files.


---

## 0. Where the skills come from

Every skill an agent can load here comes from one of three places. Which one decides **where you change it**: an edit in the wrong place is lost on the next update and reaches nobody.

```mermaid
flowchart LR
    subgraph machine["Per machine: installed plugins (/plugin)"]
        mp["mattpocock-skills<br/>/mattpocock-skills:&lt;name&gt;"]
        ac["atlassian-cli<br/>(first8 marketplace)"]
        ap["afkbuild<br/>(afkbuild repo)"]
    end
    subgraph repo["In this repo: .claude/"]
        own["project-owned skills<br/>edit here, like code"]
        vac["atlassian-cli<br/>vendored copy"]
        vafk["AfkBuild.js + 8 AfkBuild skills<br/>vendored copy"]
    end
    ac -. vendor-into-repo.sh .-> vac
    ap -. vendor-afkbuild.sh .-> vafk

    classDef src fill:#2d333b,color:#fff,stroke:#444c56;
    classDef owned fill:#1f6feb,color:#fff,stroke:#0b3a8c;
    classDef copy fill:#d29922,color:#000,stroke:#9a6700;
    class mp,ac,ap src;
    class own owned;
    class vac,vafk copy;
```

| Source | Where it lives | Change it by |
|---|---|---|
| **Installed plugin** | `~/.claude/plugins/`, one install per machine, shared by every repo | updating the plugin (`/plugin`); never edit the cache. Override behaviour from a project skill, `AGENTS.md` or this folder. |
| **Project-owned skill** | `.claude/skills/<name>/` | editing it in a PR, like code |
| **Vendored copy** | `.claude/skills/<name>/` (and `.claude/workflows/AfkBuild.js`) | fixing the source repository, then re-syncing with its script. A hand edit here is overwritten by the next sync. |

### Project-owned skills

`code-navigation`, `configure-grill-with-docs`, `design-workflow`, `java-coding-standard`, `jira-status-rollup`, `living-architecture`, `portal-styling`, `prepare-refinement`, `preview-test-notes`, `review-sweep`. Each one's `description:` says when it fires. `build-afkbuild` is **retired** (2026-08-15): it no longer generates the workflow and only holds reference material awaiting a new home, so read it but don't act on it.

### Vendored: atlassian-cli

Copied from `plugins/atlassian-cli` in the first8 claude-marketplace because most people on this repo cannot reach that marketplace. [`VENDORED.md`](../../../.claude/skills/atlassian-cli/VENDORED.md) stamps the source commit. From a checkout of the marketplace:

```bash
plugins/atlassian-cli/scripts/vendor-into-repo.sh <this-repo>           # re-sync
plugins/atlassian-cli/scripts/vendor-into-repo.sh <this-repo> --check   # drift only; non-zero and a diff when behind
```

If you *can* install the plugin, do: the installed copy wins, and this copy exists only so that the rest of the team isn't working from a hand-copied summary.

### Vendored: the AfkBuild skill set

AfkBuild is one workflow script plus the skills its prompts load. All of it comes from the `afkbuild` repository and is vendored together, so an unattended run finds every skill in this repo's `.claude/skills/` first and does not depend on what is installed on the machine it runs on.

| Part | What it is for | Who loads it |
|---|---|---|
| `.claude/workflows/AfkBuild.js` | The workflow: resolve tickets, plan, TDD fan-out, green gate, review, close-out, report. Spliced for this repo's profile (`.claude/afkbuild-profile.md`). | `/AfkBuild` |
| `launch-afkbuild` | How an **agent** starts a run for you: always `no-close`, then the agent does the tracker writes itself. | an agent asked in words to build a ticket |
| `afkbuild-night-loop` | Several tickets in one session, each run's review findings feeding the next. A night is a loop, not a list. | an agent running a night |
| `afkbuild-discipline` | Stack-neutral rules for unattended pipelines: fail-closed reporting, evidence behind every verdict, proof from the branch ref. | anyone designing or reviewing a workflow, prompt or check |
| `afkbuild-gate-discipline`, `afkbuild-implement-discipline`, `afkbuild-plan-and-review-discipline`, `afkbuild-report-honesty` | **Prompt-hook skills**: prose moved out of `AfkBuild.js` to keep the script under the Workflow tool's size cap. A run's agent loads one section when its prompt names it. | AfkBuild's own agents only; never invoke them by hand |
| `onboard-offline-consumer` | Packaging AfkBuild for a repo that can't be reached directly (air-gapped). Rides along with the set and isn't used day to day here. | whoever ships AfkBuild elsewhere |

The `afkbuild` plugin may also be installed. The skill list then shows each skill twice (`afkbuild:launch-afkbuild` and `launch-afkbuild`), and a run reads this repo's copy, the one its script was spliced with. From a checkout of the `afkbuild` repository (its consumer-update guide has the full procedure; the profile name and sample ticket key are this repo's own and do not change between updates):

```bash
scripts/vendor-afkbuild.sh <this-repo> --check     # the harness revision and profile vendored here
scripts/vendor-afkbuild.sh <this-repo> --write --profile <this-repo>/.claude/afkbuild-profile.md \
  --name <profile-name> --key <SAMPLE-TICKET-KEY>
```

Vendor only from a commit the `afkbuild` repository itself calls finished. Running and checking a run: [afkbuild-runbook.md](afkbuild-runbook.md).

---

## 1. Master flow — idea to merged code

The spine: sharpen the plan, write it down as a spec, slice it into leaf tickets, let agents build them, review by hand. When the idea is too big or fuzzy for one session, `/wayfinder` comes first: it charts the effort as a shared map of investigation tickets on the tracker and resolves them one at a time until the way is clear — then the normal spine takes over.

```mermaid
flowchart TD
    idea([Rough idea / plan]) -->|manageable| grill
    idea -->|"big / fuzzy"| wayfind

    subgraph think["Think — clean it up"]
        wayfind["/wayfinder<br/>chart shared map of investigation tickets<br/>resolve one at a time until the way is clear"]
        grill["/grill-with-docs<br/>stress-test plan vs domain model<br/>updates GLOSSARY.md + ADRs inline"]
        wayfind -->|way clear| grill
    end

    grill --> prd["/to-spec<br/>synthesize spec from conversation"]
    prd --> prdIssue[["Spec issue created<br/>label: ready-for-human<br/>next action = run to-tickets"]]

    prdIssue --> issues["/to-tickets<br/>break spec into vertical-slice leaf tickets"]
    issues --> leaves[["N leaf tickets<br/>label: ready-for-agent"]]

    leaves --> afk["/AfkBuild COMP-N [...] COMP-M ...<br/>resolve → plan/partition → TDD fan-out<br/>→ green gate → review → close-out → report"]
    leaves --> manual["/implement #N<br/>Manual build while you watch; commit"]

    afk --> done[["Tickets built<br/>Done (closed in Jira)<br/>branch + commit per ticket"]]
    afk -. on blocker .-> stuck[["help-wanted label + blocker comment<br/>reviewer assigned, stays in Doing"]]

    manual --> review

    done --> review{"Human review<br/>read diff, run app, /verify"}
    review -->|good| merge([Merge PR])
    review -->|rework| grill

    classDef agent fill:#1f6feb,color:#fff,stroke:#0b3a8c;
    classDef human fill:#d29922,color:#000,stroke:#9a6700;
    classDef art fill:#2d333b,color:#fff,stroke:#444c56;
    class wayfind,grill,prd,issues,afk,manual agent;
    class review,merge human;
    class prdIssue,leaves,done,stuck art;
```

**If the PR being merged is one hop of a stack**, and that stack catches up
lower hops into higher ones via merges (rather than rebases): never use
GitHub's "Rebase stack" button and never squash-merge a hop — either one
destroys the stack's recorded conflict resolutions or forces a rebase on every
remaining hop. See [`pr-stacks.md`](pr-stacks.md) for the rules and the
verification commands that prove a catch-up merge is safe before you click
merge.

**Key rule:** specs never carry `ready-for-agent` — that label is **leaf-ticket-only**. A fresh spec sits at `ready-for-human` (its next human action is "run `/to-tickets`"); only the sliced children get `ready-for-agent`, and only those are what you feed AfkBuild.

**Leaf tickets name their seams.** `/tdd` forbids writing a test at a seam the user has not confirmed, and AfkBuild runs unattended — so the ticket is the only place that confirmation can happen. `/to-tickets` gives each `ready-for-agent` leaf a **Seams** section; absent one, an implementing agent may infer the seams but must report them as inferred rather than agreed. See [`issue-tracker.md`](issue-tracker.md).

`/triage` is the optional gatekeeper that moves any issue through the label state machine (see diagram 4) — use it when tickets arrive unspecified rather than freshly minted by to-spec/to-tickets.

---

## 2. Grill detour — when a question is too hard to answer inline

Grilling sometimes raises a question you can't answer from the chair: needs prototyping or a deep tangent. Don't pollute the grill context — punt it to a fresh session via `handoff`, then bring the answer back.

```mermaid
flowchart LR
    subgraph A["Grill session (context A)"]
        g1["/grill-with-docs or /wayfinder<br/>hits hard question"]
        g2["resume grill<br/>load answer file, continue"]
    end

    g1 -->|"/handoff 'prototype/discuss this Q'"| f1[["handoff .md<br/>written to $TMPDIR"]]

    subgraph B["Fresh session (context B)"]
        b1["read handoff file from tmp"]
        b2["discuss / /prototype<br/>work the question"]
        b1 --> b2
    end

    f1 -->|open new claude| b1
    b2 -->|"/handoff 'pass results back'"| f2[["results .md<br/>written to $TMPDIR"]]
    f2 -->|switch back, read tmp| g2

    classDef agent fill:#1f6feb,color:#fff,stroke:#0b3a8c;
    classDef art fill:#2d333b,color:#fff,stroke:#444c56;
    class g1,g2,b1,b2 agent;
    class f1,f2 art;
```

`handoff` writes a markdown file to the OS temp dir (`$TMPDIR`) and prints its path. The receiving session just reads that path. The round-trip is two handoffs: one out (the question + context), one back (the findings).

---

## 3. Prototype skill — when & what

`/prototype` builds **throwaway** code to de-risk a design before committing. It routes by question type.

```mermaid
flowchart TD
    q{"What are you<br/>unsure about?"}
    q -->|"state / business logic /<br/>data model / state machine"| term["Runnable terminal app<br/>play with the logic live"]
    q -->|"UI / layout / look-and-feel"| ui["Several radically different<br/>UI variants, toggle from one route"]

    term --> learn[["Learning, not code to keep"]]
    ui --> learn
    learn --> feed(["Feed insight back into<br/>grill / spec / the real build"])

    classDef agent fill:#1f6feb,color:#fff,stroke:#0b3a8c;
    classDef art fill:#2d333b,color:#fff,stroke:#444c56;
    class term,ui agent;
    class learn,feed art;
```

Use it from a grill detour (diagram 2) or standalone whenever "let me play with it / try a few designs" beats arguing on paper. Output is disposable — the **decision** is the deliverable, captured back in GLOSSARY.md / the spec.

---

## 4. Ticket lifecycle — triage labels × Jira status

Two orthogonal axes on every leaf `Taak`/`Subtask` in Jira project COMP (see [triage-labels.md](triage-labels.md)):

- **Triage labels** — the five-role vocabulary, applied by `/triage` / `/to-tickets`: *who acts next*.
- **Jira status** — the column flow `To Do → Ready for dev → Doing → In Review → Done`.

`ready-for-agent` implies status **Ready for dev** — the AFK signal is label *and* column together; apply both when triaging. From there the label stays put and the **status** carries the lifecycle: AfkBuild makes exactly two transitions per successful ticket (claim → `Doing`, success → `Done`) — it **closes** its own Task/Sub-tasks on success. (PR-level review and merge in git are still a human's job; the Jira ticket is closed independently.)

**Exception — a ticket labelled `bug`** stops at `In Review`, assigned to its reporter, who retests and closes it. Its second transition is `Doing → In Review`, never `Done`. See [issue-tracker.md → A ticket labelled `bug` never closes itself](issue-tracker.md#a-ticket-labelled-bug-never-closes-itself).

**Triage labels** (set before any agent runs):

```mermaid
stateDiagram-v2
    [*] --> needs_triage: issue opened
    needs_triage: needs-triage
    needs_info: needs-info
    ready_agent: ready-for-agent
    ready_human: ready-for-human
    wontfix: wontfix

    needs_triage --> needs_info: missing detail
    needs_info --> needs_triage: reporter replies
    needs_triage --> ready_agent: fully specified, AFK-able (leaf) — also status → Ready for dev
    needs_triage --> ready_human: needs a human (incl. specs)
    needs_triage --> wontfix: not actioning

    ready_agent --> [*]: fed to AfkBuild — label stays, status flow takes over
    ready_human --> [*]: human-handled / run to-tickets
    wontfix --> [*]

    note right of ready_agent
        Leaf Taak/Subtask only.
        Epics/Stories/Bugs/Functies are
        read-only — never relabeled.
    end note
```

**Jira status** (what AfkBuild actually drives, via `acli-comp` — never bare
`acli`, see [`issue-tracker.md`](issue-tracker.md)):

```mermaid
stateDiagram-v2
    todo: To Do
    ready: Ready for dev
    doing: Doing
    inreview: In Review
    done: Done

    [*] --> todo: ticket created
    todo --> ready: triage / to-tickets (with ready-for-agent label)
    ready --> doing: AfkBuild claims — before writing any code
    doing --> done: green + close-out comment, stale help-wanted cleared — AfkBuild CLOSES it
    doing --> inreview: ticket labelled bug — AfkBuild NEVER closes it
    inreview --> done: reporter retested it (bug), or the board routes Done via In Review
    done --> [*]

    note right of doing
        Blocker: stays in Doing —
        comment + help-wanted label
        + reviewer assigned,
        NO transition (not reviewable).
    end note
```

`help-wanted` is an **operational label**, not a triage role: AfkBuild adds it (with a blocker comment) when a ticket can't be completed, and clears it again on a later successful run. A browser-unverified success is still **closed** (`Done`), but its comment must say the browser e2e never ran so a human runs it before relying on that behavior.

---

## 5. Context hygiene — watch the budget, save work cheaply

Long contexts get summarized and degrade. Two habits keep sessions sharp.

```mermaid
flowchart TD
    sl["Status line shows live token fill"]
    sl --> black["< 100k : carry on"]
    sl --> amber["100k–200k : amber — wrap up / plan a split"]
    sl --> red["> 200k : red — seriously consider split"]

    red --> pick{"How to shed context?"}
    amber -. partial problem,<br/>want clean context .-> pick
    save["Need to stop / park work"] -.-> pick

    pick -->|"quick, lossy"| compress["compress / compact in place<br/>NOT arbitrarily repeatable —<br/>each pass degrades, summary of a summary"]
    pick -->|"clean"| ho["/handoff 'topic'<br/>→ .md in $TMPDIR"]

    ho --> new["start fresh claude<br/>read tmp file"]
    ho --> clear["clear + read handoff, continue<br/>same session — loses the rest,<br/>but cheaper than compress when the<br/>handoff topic is all you want to keep"]
    new -->|optional| back["/handoff results back<br/>to original session"]

    classDef agent fill:#1f6feb,color:#fff,stroke:#0b3a8c;
    classDef warnA fill:#d29922,color:#000;
    classDef warnR fill:#da3633,color:#fff;
    classDef lossy fill:#444c56,color:#fff,stroke:#636e7b;
    class ho,new,back,clear agent;
    class amber warnA;
    class red warnR;
    class compress lossy;
```

`handoff` doubles as both a **clean-context split** (discuss one sub-problem without the noise, optionally return results) and a **save-for-later** checkpoint. Same skill, same `$TMPDIR` file — only difference is whether you ever hand back.

### Status line — drop-in prompt

Hand this to the `statusline-setup` agent (or `/statusline`) to generate the line. Target shape — model + context window, a fill bar, percent, absolute tokens, then the current task:

```
Opus 4.8 (1M context) [░░░░░░░░░░] 4% 41.5k  (Create Mermaid diagrams for Matt Pockock skills workflow)
```

**Prompt:**

> Configure my Claude Code status line. Render, in this order on one line:
> 1. Model display name and context window, e.g. `Opus 4.8 (1M context)` — from the session model info.
> 2. A 10-cell fill bar `[░░░░░░░░░░]` where filled cells = `round(usedTokens / contextWindow * 10)`, using `█` for filled and `░` for empty.
> 3. Percent of context used, integer, e.g. `4%`.
> 4. Absolute used tokens in k with one decimal, e.g. `41.5k`.
> 5. Two spaces, then the current task/topic in parentheses.
>
> Coloring drives off **absolute** used tokens, not percent: under 100k → default terminal color (black/no color, NOT green); 100k–200k → amber/yellow; over 200k → red. Color the bar, percent, and token figure together; leave the model name and task text uncolored. Keep it to a single line.

Example only — adapt to your own setup.

---

## 6. Many Claudes side-by-side — use worktrees

The prototype detour (diagram 2) is one case of a general pattern: running **several Claude sessions at once**. Fine when they only read, or touch disjoint files. But the moment two sessions may **write** — different features, a prototype vs the real build, parallel tickets — they fight over the same working tree: half-saved edits leak between sessions, branches collide, one session's `git checkout` yanks the floor out from under another.

Fix: give each writing session its own **git worktree** — a separate checkout dir on its own branch, sharing one `.git`. Isolated files, isolated branch, zero cross-talk.

```mermaid
flowchart TD
    repo[("One repo / one .git")]

    repo --- wtMain["main checkout<br/>branch: feat/t45<br/>session: you, reviewing"]
    repo --- wtA["worktree A<br/>branch: feat/proto-x<br/>session: prototype"]
    repo --- wtB["worktree B<br/>branch: feat/t46<br/>session: AfkBuild ticket"]
    repo --- wtC["worktree C<br/>branch: feat/t47<br/>session: AfkBuild ticket"]

    wtA -.->|"/handoff results"| wtMain
    wtB --> pr[["PR per branch"]]
    wtC --> pr
    wtMain --> pr

    classDef wt fill:#1f6feb,color:#fff,stroke:#0b3a8c;
    classDef art fill:#2d333b,color:#fff,stroke:#444c56;
    class wtMain,wtA,wtB,wtC wt;
    class pr,repo art;
```

**Rule of thumb:** read-only parallel sessions → no worktree needed. Any session that may edit files → its own worktree on its own branch. (AfkBuild already does this internally via `isolation: worktree` when it fans out; this is the same trick done by hand for your own parallel sessions.)

### Create / switch — command line

```bash
# new worktree + new branch off current HEAD, in a sibling dir
git worktree add ../<repo>-proto -b feat/proto-x

# new worktree off an existing branch
git worktree add ../<repo>-t46 feat/t46

# list them
git worktree list

# remove when done (deletes the dir; branch stays)
git worktree remove ../<repo>-proto
```

Open a new terminal in that dir and start `claude` there — it's a normal, fully isolated checkout. "Switching" = `cd` to the worktree dir (or open a new terminal tab per worktree); you don't `git checkout` between them, that's the whole point.

### Create / switch — IntelliJ

- **Create:** `Git ▸ Branches…` (or the branch widget, bottom-right) → `+ New Branch` → tick **"Checkout in new worktree"**. IntelliJ creates the worktree dir and opens it.
- Or `Git ▸ Manage Worktrees…` (newer IDEs) → **Add** → pick branch / new branch + target dir.
- **Switch:** each worktree opens as its own project window — `Window` menu or `⌘\`` cycles between them. One IDE window = one worktree = one branch; no in-place branch swapping needed.
- The Git tool window's branch widget shows which worktree/branch the current window is on, so parallel windows can't be confused.

### Exclude the worktree tree from indexing

Worktrees live under `.claude/worktrees/` (and the same tree again via the `asr-service/.claude` symlink), so each one is a **full second checkout inside the project** — currently a few hundred MB. Left indexed, IntelliJ serves duplicate symbols in Go-to-class, search hits from a branch you are not editing, refactorings offering to rewrite files on another branch, and a re-index every time an agent creates or removes a worktree.

Mark `.claude/worktrees` (and `asr-service/.claude/worktrees`) **Excluded** — right-click ▸ *Mark Directory as* ▸ *Excluded*, or add to the root module's exclude list. Exclude only `worktrees`: the rest of `.claude/` is small and you want *Find in Files* reaching the skills, hooks and workflows.

This is per-developer on purpose. The root `.iml` is git-ignored because IntelliJ rewrites it unprompted and drops an `excludeFolder` whose path does not exist locally, so a tracked copy would churn and would quietly lose the exclusion for anyone who has not run an agent.

> One AfkBuild run per repo at a time even with worktrees. The reason has changed: test ports are OS-assigned now (COMP-434/435, proven concurrent by COMP-436), so ports are no longer the argument. What survives is the **shared Docker daemon** — the concurrency ceiling COMP-443 added is in-process, bounding builders within a single run, so two runs on one host permit twice the DevServices stacks. Parallelism here is for *your* interactive sessions, not stacked AfkBuild runs. See COMP-444.
