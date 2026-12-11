# AfkBuild runbook (this repository)

How to launch an unattended AfkBuild run here and how to check the result
afterwards. Written for whoever runs one next — a colleague, or an agent that has
never seen this repo.

**Where the pieces live.** The script is no longer generated from a spec in this
repository. It is **spliced** from two files — a Template owned by the afkbuild
repository (what Maven makes true) and a Profile owned by *this* one (what this
repository answers) — and the result is vendored in. AFK-32.

| File | Job |
|---|---|
| `.claude/workflows/AfkBuild.js` | The runnable script. **Derived output — never hand-edit it**; the next splice silently reverts you. Its `HARNESS_REVISION` names the afkbuild revision it was spliced from. |
| [`.claude/afkbuild-profile.md`](../../../.claude/afkbuild-profile.md) | **This repository's Profile** — the canonical source for everything about THIS project: the ladder and its measured durations, the tracker, the module layout, the Docker and browser policies, the fenced scope. Behaviour changes that are about *this project* are made here. |
| `profiles/maven-template.md` *(in the afkbuild checkout)* | The Maven Template this profile extends. Build-system knowledge, shared by every Maven consumer — not ours to edit for our own convenience. |
| [`.claude/skills/build-afkbuild/reference/unattended-agent-lessons.md`](../../../.claude/skills/build-afkbuild/reference/unattended-agent-lessons.md) | What these runs taught about unattended agent work in general — not repo-specific, and it travels with the skill. |

> The `build-afkbuild` skill's `afkbuild-spec.md` and `verification-checks.md` are
> **retired as sources of truth.** Neither file is regenerated from the spec any
> more, and `/build-afkbuild` is not how a change lands.
>
> **CORRECTION.** Between COMP-861 (2026-08-30) and COMP-594 (2026-09-01) this
> repo ran a plain, unspliced vendor of afkbuild's hand-maintained multi-profile
> `baseline/AfkBuild.js` — silently discarding the splice and, with it, this
> project's ownership of its own profile. It went unnoticed because the inline
> block for this project that afkbuild's maintainer kept up to date by hand happened to still
> be current at the time. The harness here is **spliced again**, from an
> up-to-date `.claude/afkbuild-profile.md`, and `scripts/vendor-afkbuild.sh` now
> refuses (without `--force`) to repeat that mistake — see
> [afkbuild-update.md](afkbuild-update.md).

> **The `docs` rung is implemented** (COMP-861, 2026-08-30). AFK-232 pins a gate
> round to it when every live ticket's measured diff is documents-only;
> `testing-support/verify docs` runs the whole `org.bdinetwork.asr.docs` package —
> 57 tests, surefire only, one Maven invocation at `test` — in ~28 s with no
> Docker and no packaging. It is deliberately absent from the ladder table in the
> profile: the table is per-MODULE and this rung is not, since the doc-link check
> reads `git ls-files` and spans both modules by construction. The gate prompt
> names its command directly when the pin fires.

**To change this project's half** — a rung command, a duration, a policy paragraph
— edit `.claude/afkbuild-profile.md`, then re-splice. Full commands, including
how to pull in a new afkbuild.js version and how to check what's currently
vendored:  [afkbuild-update.md](afkbuild-update.md). Short version, from an
afkbuild checkout:

```
scripts/vendor-afkbuild.sh <this repo> --write \
  --profile <this repo>/.claude/afkbuild-profile.md --name <profile-name> --key COMP-9
```

The splice refuses to write anything unless the result starts, defines every slot
the harness reads, leaves no template hole in a prompt, and mentions this project
by its own declared markers. A failed splice writes nothing. `--write` also
refuses (without `--force`) to overwrite this project's splice with the
unspliced multi-profile baseline, or with a splice for a different project —
see the correction above.

This file is the **operator's** half: the local hazards, the local reds, the
local checklist. Invocation tokens, config keys and phase behaviour are stated
once, in the afkbuild repository's own docs — read them there.

---

## Before you launch

1. **Commit or stash your own work.** An agent has swept a user's uncommitted WIP
   into a commit on the user's checked-out branch. Recovery is
   `git reset --soft <pre-run-head>`, but only if you noticed.
2. **`acli-comp auth status` must be authenticated *and* name the right site** —
   on the host, and inside the container if the run is containerised. Always
   `acli-comp`, never bare `acli`, whose active account is global mutable state
   and may be parked on `first8.atlassian.net`; every COMP read then fails with
   "Issue does not exist or you do not have permission to see it", which reads
   as a permissions problem on a perfectly open ticket. A run that cannot read a
   ticket does **not** reliably stop at phase 1 — on 2026-08-10 it marked three
   of four tickets `blocked` and carried on into plan and implement with nothing
   to build, so check the site yourself before launching.
3. **Exit plan mode.** Under plan mode every subagent is read-only: the run comes
   back all-red having built nothing. Consolidate the plan, exit, then launch.
4. **Put the machine on AC power, or leave the lid open.** This is the *away from
   keyboard* workflow and the most ordinary way to leave a keyboard kills it: on
   battery, closing the lid sleeps unconditionally, freezing every agent and the
   build. `caffeinate` does **not** help — it blocks idle sleep, not clamshell
   sleep. `pmset -g custom` shows why: `sleep 1` on battery against `sleep 0` on
   AC. AfkBuild tolerates about 2.5 hours of freeze by itself (see *When the run
   dies*), so a lunch is survivable and an afternoon is not.
5. **Launch from a terminal, not from an IDE agent panel.** A permission prompt
   in IntelliJ's ACP panel becomes an IDE modal with no terminal behind it, and
   an unattended run has nobody to click it.
6. **Quit IntelliJ for a long run, or confirm it excludes the worktree tree.**
   `asr-service/.claude` is a symlink to `../.claude/`, so the IDE follows it
   and indexes every agent worktree's `target/`, `node_modules` and jars as
   project source — hundreds of log hits per run, and CPU/IO contention
   throughout. Excluding `$MODULE_DIR$/.claude` alone does not stop it;
   `$MODULE_DIR$/asr-service/.claude` must be excluded too, and that `.iml` is
   untracked, so the fix is per-developer. With both excludes in place IntelliJ
   may stay open; `grep -n 'excludeFolder.*\.claude' *.iml asr-service/*.iml`
   shows whether they are.
   See [skill-workflow.md](skill-workflow.md#exclude-the-worktree-tree-from-indexing).
7. **One AfkBuild per repository at a time.** The reason is the **shared Docker
   daemon**, not ports: the `buildslots` ceiling is in-process, so it bounds
   builders within one run and knows nothing about a second. Two runs permit
   twice the DevServices stacks against one ~7.65 GiB daemon.
8. **Verify the base branch.** Confirm the ref you pin with `main=<ref>` is
   actually ahead of `origin/main` for the files the tickets touch.
9. **Pass `args` as a plain token string**, never an object. A named workflow
   JSON-stringifies its `args`, so `{"tickets": …}` reaches the tokenizer as
   junk and fails preflight. `"COMP-22 COMP-23 sequential main=feat/COMP-20"`.

Your own `mvn verify` may run **alongside** a live run — both modules bind test
port `0` (COMP-434/435), and five overlapping runs bound 67 distinct ports with
zero `BindException` (COMP-436, procedure in
`docs/ai/research/concurrent-test-runs-port-isolation-2026-08-07.md`).

**Never `cd` in the session that launched a live run.** A Bash `cd` into a
worktree becomes that session's working directory, and every agent the run
starts afterwards inherits it. Their location check then sees the wrong
directory and refuses to write, so the remaining tickets are never built and
the gate measures nothing. Reach other checkouts with `git -C <path>` or a
subshell `( cd <path> && … )`.

---

## After every run — the checklist

Run all nine. Items 2–4 catch damage the report cannot see; items 5 and 6 catch
a run reporting success over work that is absent or over coverage that was
quietly removed.

**Run the checks from a worktree of your own, never from the shared checkout.**
Sessions that are not worktree-isolated share the main checkout of this repository, and a
peer session can `git checkout` another branch there mid-task; git carries your
uncommitted changes across without a word, and a commit then lands them on the
peer's branch. Check a result branch out *detached* —
`git worktree add --detach .claude/worktrees/review-COMP-<n> <result-branch>` —
because its `wf_*` worktree usually still holds the branch name, and two
worktrees on one branch is the stale-index trap described below.

1. **Every intended ticket was actually built.** The `logs[0]` banner and
   `plan.partition` must between them name every key you passed. A range that
   expanded short, or a ticket dropped at resolve, shows up here and nowhere
   else.
2. **Stale base.** `git merge-base <result-branch> <base-ref>` equals the base
   head. The isolated worktree can spawn off a stale main-era HEAD despite
   `main=<ref>` — that token steers the agent's explicit `git switch -c` and its
   diff anchors, not worktree creation.
3. **Upstreams.** `git rev-parse --abbrev-ref <branch>@{upstream}` for every
   produced branch must not name the base branch. `git switch -c feat/X origin/<base>`
   sets upstream to the *base*; a later plain `git push` then overwrites the
   remote base branch. That happened (COMP-204 / PR #200). Repair:
   `git push origin <br>:refs/heads/<br>`, retrack, then `--force-with-lease` the
   base tip back.
4. **Your own checkout.** Its branch HEAD is unchanged and your WIP is still
   uncommitted.
5. **Every `mustFix` review finding, against the code.** Not against the report.
   `git show <branch>:<file>` and read it. The run's `reworked` flag has meant
   "a rework agent was spawned"; a ticket has closed `Done` over a fix that was
   never written. Runs from a checkout carrying COMP-439's script audit this
   themselves and hold the ticket open (`status: 'done-with-unlanded'`) — read
   the report for that status, and still spot-check. A fix lost to an older
   script's shared-worktree race is usually recoverable from `git stash list`
   (entries named `leftover COMP-<n> WIP before switching to COMP-<m>`); expect
   one fix per stash, and expect the *production* half to be missing while the
   test survived. **This excludes the shared-branch stale index below** — that
   staged diff is not a lost fix to rescue from a stash; read that section
   before treating one as a stash-recovery case.
6. **Every "make the tests pass" change the gate produced.** A fix agent has
   globally disabled all 39 DB tests — `skipITs` by default plus
   `datasource.active=false` — and reported coverage unchanged. Full coverage
   stays the default; Docker-less skipping belongs behind an opt-in profile.
   Read the diff, not the claim.
7. **Leftovers.** `feat/COMP-*` strays, `afkbuild/int-*` branches,
   `.claude/worktrees/wf_*`, stashes. Clean with the user's approval.
8. **Leaked testcontainers — a human step.** The auto-mode classifier denies
   container removal to agents, so an agent told to do this stalls rather than
   cleans.

   ```bash
   docker ps -a --filter label=org.testcontainers=true
   docker rm -f $(docker ps -aq --filter label=org.testcontainers=true)
   ```

   A run exports `TESTCONTAINERS_REUSE_ENABLE=false` so it stops *accumulating*
   orphans, but containers left by earlier runs are already unreapable.
9. **Compliance, ledger and retest — read the three report lines.** See
   [Compliance and retest](#compliance-and-retest) below.
   - **Compliance:** for every ticket, `clean`, `red <name>` or `unmeasured <name>`.
     If it says *"none configured"*, the profile lost its `compliance.*` slots —
     re-splice. A `red` ticket is withheld from Done; `unmeasured` is not a pass.
   - **Ledger:** the compliance-ledger total. Nothing fires on it yet (no owner, no
     threshold), so a rising total is yours to sweep.
   - **Retest:** every `bug`-labelled ticket sits in In Review, assigned to its
     reporter — not Done.

## Compliance and retest

The profile declares these six. The design is afkbuild's decision 0008 (Enforcers)
and its GLOSSARY entries *Enforcer* and *Compliance Ledger*.

| Slot | Here | What a run does with it |
|---|---|---|
| `compliance.red-then-green` | [`scripts/afkbuild-enforcers/red-then-green.sh`](../../../scripts/afkbuild-enforcers/red-then-green.sh) | After a green gate and before review, red when the ticket's description asks for a red-then-green proof and neither a ticket comment nor a commit body scoped to the ticket records one. Red sends an Enforcer fix agent (`enforcerFixRounds: 3`); still red after that, the ticket is withheld from Done. |
| `compliance.forbidden-constructs` | [`scripts/afkbuild-enforcers/forbidden-constructs.sh`](../../../scripts/afkbuild-enforcers/forbidden-constructs.sh) | Red when a line the ticket's own commits added, and still on the branch, breaks a written rule: another module's `internal..` imported in production code (§5.2), `{@link` in a `///` comment (java-conventions), a Tailwind arbitrary value in a `.vue` file (portal-styling). Only written rules: add a pattern there when its rule is written down. |
| `compliance.protected-files` | [`scripts/afkbuild-enforcers/protected-files.sh`](../../../scripts/afkbuild-enforcers/protected-files.sh) | Red when the ticket's commits leave `.claude/workflows/AfkBuild.js` or `.claude/skills/atlassian-cli/**` changed, unless each such commit is a `re-vendor`/`re-sync` commit (or, for AfkBuild.js, the ticket is COMP-1017); or add a `*BrowserE2EIT` the ticket's description does not name. The branch-side check behind the `guard-generated-files` and `guard-browser-e2e-tier` hooks, which a Bash write slips past. |
| `complianceTimeoutSeconds` | 30 | Measured ~1 s against live Jira; the two branch-only Enforcers take under 1 s. |
| `retest.*` | `bug` → In Review, reporter | A successful `bug` ticket waits for its reporter's retest instead of closing. |
| `complianceLedger` | none | Compliance-class review findings are appended to `.afkbuild/compliance-ledger.jsonl` on the integration branch instead of blocking their ticket; nothing fires. |

**Write-time rules are git hooks, not Enforcers.** Enforcers measure on the
integration branch, where a merged commit can no longer be reworded, so a rule
about how a commit is written is enforced when it is written: `.githooks/commit-msg`
refuses AI attribution trailers and, for an agent's commit (`CLAUDECODE` /
`AI_AGENT` set), a commit with no WHY body; `.githooks/pre-commit` refuses bare
ticket tags. An Enforcer is for what only becomes true later: tracker state, or
what the branch as a whole carries.

**Adding an Enforcer:** a script under `scripts/afkbuild-enforcers/` that exits 0
clean and non-zero red. The harness reads every non-zero exit as red, so when the
script cannot measure (tracker down, base unset) it exits 2 with a
`could not run:` line, which the fix agent and you can tell apart from a
violation. Then add a case in
`scripts/afkbuild-enforcers/test-enforcers.sh`; a `compliance.<name>` line in the
profile; then re-splice. An Enforcer's red must be repairable by a **new** commit
on the integration branch — if it is not, it belongs in a hook.

### Shared-branch stale index — benign by construction, not a rescue case

Two sibling worktrees (`.claude/worktrees/wf_*`) can end up checked out onto the
**same branch name** — the branch is the shared thing, not the worktree. `HEAD`
is a symbolic ref pointing at that branch, so when one sibling commits, the
branch tip moves under **every** worktree that has it checked out, while each
worktree's own on-disk **index** is untouched. The sibling that did not commit
now shows `git diff --cached` (or `git status`) reporting the *exact inverse* of
the commit the other sibling just made — files that were added now read as
staged-deletions, and vice versa. Nothing was un-done: the tree is exactly what
the commit says it is, and the stale index is a stale snapshot, not new work.

**This is benign by construction, and it is a different mechanism from item 5's
stash-rescue guidance above** — that guidance is about a real fix lost to a race
and recoverable from `git stash list`; this is a display artifact with nothing
to recover, on a branch that was never yours to rescue in the first place.
Re-analysing the inverted diff, or trying to "rescue" it by re-applying,
stashing, or committing it, wastes a guardian's time on a non-defect and can
corrupt the sibling's real commit if acted on.

**Direction check** — a one-glance command, not "go investigate":

```bash
git worktree list | awk '{print $3}' | sort | uniq -d
```

Any branch name printed more than once is shared across worktrees. Confirm the
staged diff is the stale-index artifact, not real work, by comparing the
branch's actual tip to what your index thinks is staged:

```bash
git log -1 <shared-branch>
git diff --cached
```

If `git log -1` shows a commit you did not make, from a moment your worktree was
not driving, the staged diff is the inverse of that commit — the artifact above,
not a rescue case.

This is a workaround, not a fix: the real fix is giving concurrent worktrees
their own branches so they never share one, tracked as AFK-338. Retire this
passage once AFK-338 lands.

---

## Reds that are not defects

Every signature below is *all tests green, `BUILD FAILURE` anyway*, or a startup
error that reads as a code bug. Recognise them before you chase them. Some of
them the gate carries as `NON_DEFECT_REDS` and re-runs once; you get the rest by
hand. Which rows those are is stated in the profile's own `nonDefectReds`
section, not inferred from this table's order — **the first two rows below are
deliberately NOT on it**, and the second is a genuine defect that merely looks
environmental.

| Signature | What it is | Do |
|---|---|---|
| `Unable to start … BffFrontendTestResource` → `Packaged asr-participant-portal BFF not found at <worktree>/asr-participant-portal/target/quarkus-app/quarkus-run.jar`, every other test green | **Not a non-defect any more — read this row before you match it.** Since COMP-622 (2026-08-18) the `full` rung of `asr-service/testing-support/verify` packages that jar as a preflight, and `full` is the only rung that runs browser e2e. So this symptom means the round **did not go through the wrapper**: someone ran a hand-rolled Maven command. Before COMP-622 it was a plain fresh-worktree precondition, which is the reading this row used to carry and the one agents still reach for. | Prove which it is from the log's *first line*, not from the signature: `verify: rung=full` (wrapper, preflight ran) vs `[INFO] Scanning for projects...` (raw Maven). Re-run through `./testing-support/verify full`. Attribute the red to the runner, never to the ticket's diff. |
| `error: packaging the asr-participant-portal BFF jar failed — browser e2e cannot run without it` | **A real red.** The preflight ran and the frontend build under it failed for its own reason — a `vue-tsc` type error, a failing vitest spec, a broken install — printed directly above this line. | Diagnose the failure above the line. Do **not** re-run without the wrapper: that converts this honest red into the row above and buries the cause. Observed 2026-09-18 on `wf_0db9acae-c9f-12` (COMP-1156), where the bypass got a real frontend break reported as an environmental non-defect. |
| `vue-tsc` errors that read as real type bugs | `bdi-core/portal-shared/src/data/api-types.gen.d.ts` and `node_modules` are git-ignored, so a fresh worktree has neither. Bit us three times, and it is the expensive one: it invites an agent to "fix" working code. | Nothing, usually. `openapi/openapi.json` is committed and `package.json` hooks `prebuild`/`pretest` → `generate:api`, so `npm run build`, `npm run test` and any Maven path self-heal. Only bare `vue-tsc` and `npm run lint` are exposed. |
| `BUILD FAILURE` whose only `[ERROR]` is `TestEngine with ID 'archunit' failed to discover tests`, with no test failure anywhere | An orphan dumpstream. A killed run's forked test JVM writes `<ts>-jvmRun1.dumpstream` into `asr-service/target/failsafe-reports` *as it dies*, possibly landing after your recovery `clean` wiped the directory. Your `failsafe:verify` then fails on the corpse. | Confirm the dumpstream timestamp matches the moment the run was killed, check `ps` for stray maven, re-run `clean verify`. Do not go hunting ArchUnit rules. |
| `QuarkusBindException: Port already bound: 8081` (or 9001), on a rotating victim class | Since COMP-434/435 both modules bind `0` under `%test`, so this now means **a fixed port escaped the sweep**. Go find it; do not blame the concurrency. | Locate the pinned port. |
| Startup `BindException` inside a `*BrowserE2EIT` | `E2EPorts` reserves a port and Quarkus/DevServices performs the eventual bind, so the window is still open and cannot be closed here. | Re-run **once** before believing it. A deterministic regression fails both attempts, so this masks nothing. |
| `EmailFooterConfiguredIT` (and any other `KeycloakProvisioningTestProfile` IT) timing out on `ConditionTimeoutException`, expecting the themed footer — `<a href=…>Privacy statement` — in a mail rendered from stock Keycloak templates. Until COMP-1523 the same signature showed as `EmailLocalizationIT` expecting `"Activeer uw account"` and getting `"Uw account bijwerken"` | `asr-service/src/dev-services/keycloak/keycloak-login-theme.jar` is missing. It is a build artifact of the `keycloak-theme` module, which joins the reactor only under the root pom's `-Pimages`, so an `asr-service` build never produces it; the jar is tracked, so it is missing only when something deleted it. **This one degrades silently**: an unresolved `resource-aliases.login-theme` does not fail the DevService, so Keycloak boots themeless and serves stock templates. It reads as a mail/localization defect. Cost two full AfkBuild runs (2026-08-27), both red on work that could not have caused it. | Nothing, now: `testing-support/verify standard` and `full` install or rebuild the jar as a preflight. By hand, `keycloak-theme/build.sh`, then copy `keycloak-theme/dist_keycloak/keycloak-theme-for-kc-all-other-versions.jar` to that path (the copy alone suffices when the theme itself is current). |
| `BUILD FAILURE` from `failsafe:verify` reporting more runs than exist — e.g. `There are test failures` with `completed=14, errors=7` while the test output itself is 7/7 green | `target/failsafe-reports/failsafe-summary.xml` **accumulates** across successive non-`clean` invocations in one working tree: each run appends its own counts, so after two runs the summary reports double the completed and every earlier error again, and `failsafe:verify` reads that summary rather than the run you just watched. Distinct mechanism from the orphan-dumpstream row above — there the corpse is a stray dumpstream file, here it is the summary's own arithmetic. | `rm -rf asr-service/target/failsafe-reports` (which removes the accumulated `failsafe-summary.xml`), then re-run. |

**Preflight for a focused failsafe re-run.** The accumulation row above is
reactive — you hit the red, then explain it. Do not wait to hit it: before any
*focused* re-run of IT classes (`-Dit.test=...` or `testing-support/verify
focused ...`, not a `clean verify`), clear `asr-service/target/failsafe-reports`
first. Its `failsafe-summary.xml` carries counts forward from every prior
non-`clean` invocation in that working tree, so a focused re-run over a dirty
directory can red on completed/error counts left by a run that has nothing to
do with the classes you are re-running — a still-failing re-run and a stale red
from an earlier run look identical from the `BUILD FAILURE` alone. If you did
not clear the directory first, treat a focused-run red as **unproven**, clear
it, and re-run before believing it.

**Two preconditions that produce reds of their own.**
`mvn -f asr-participant-portal/pom.xml verify` dies at Java surefire before it ever reaches
Quinoa, so eslint, vitest, `vue-tsc` and the locale-parity gate silently do not
run — add `-Dmaven.test.failure.ignore=true` to reach the full chain, or check the
JS side directly and far faster with
`nix-shell -p nodejs --run "npm run test"` in `asr-participant-portal/src/main/webui`.
And an `asr-participant-portal` `clean verify` that fails before `package` simply deletes
`target/quarkus-app/quarkus-run.jar`, so the next `asr-service` browser-e2e run
fails loudly on the missing BFF. `testing-support/verify full` repackages it for
you (COMP-622, and it deliberately does not `clean`); only a hand-rolled Maven
gate needs you to package it yourself.

---

## When a green is not a measurement

The table above is reds that look like defects but aren't. This section is the
opposite hazard, and it is the more dangerous one: a gate that *reports* green (or
reports a count at all) without having actually measured what it claims to.
Recognise these three shapes before trusting a number.

**Mode 1 — the gate stops waiting and reports a result it never measured.**
`surefire -1 · failsafe -1` is not zero and it is not failed — it means
*unmeasured*. A gate can give up on a `verify` that is still running (a patience
timer, not process exit) and report the in-flight counts as if they were final.
The Maven process does not stop just because the gate stopped watching it: it can
be orphaned by the run's exit (reparented to PID 1) and keep running to completion
minutes later, unwatched, eventually writing a fully green set of reports nobody
reads. Detect a live run before believing a `-1`, or any suspiciously stale
count, with a process check rather than the gate's own narrative:

```
ps -eo pid,ppid,etime,args | grep surefirebooter
```

A hit — especially one with `ppid` `1` — means the build is still executing.
Wait on it and re-measure from `target/{surefire,failsafe}-reports/`, don't accept
the abandoned `-1` as red.

**Mode 2 — a Keycloak DevServices boot timeout silently zeros the whole
browser-e2e tier.** A DevServices Keycloak container that misses its boot-log
match (`Timed out waiting for log output matching '.*Keycloak.*started.*'`)
disables the **entire** browser-e2e tier for that JVM run, not just the one test
class that hit it. Quarkus only logs the timeout on the *first* class of the
affected `@TestProfile`, so a handful of `[ERROR]` lines can mask far more lost
coverage than they appear to: 3 boot-timeout errors have masked 15 lost suites in
one observed run. Never size the damage from the `[ERROR]` count — it sizes
failed *profiles*, not lost *suites*.

The tell is at `[INFO]` level and easy to miss because it never shows up as a
skip: `Tests run: 0, Failures: 0, Errors: 0, Skipped: 0`. No skip counter
anywhere reveals it, so a gate that only checks "0 failures, 0 skipped" reads a
zeroed suite as a clean pass.

Detection rule: **count tests per suite XML, never just count suite files.** A
zeroed tier still leaves every `TEST-*BrowserE2EIT*.xml` file behind, so
`ls target/failsafe-reports/*BrowserE2EIT*.xml | wc -l` still reports the full
suite count and looks perfect. Assert `tests >= 1` on every suite instead:

```
for f in target/failsafe-reports/*BrowserE2EIT*.xml; do
  grep -o 'tests="[0-9]*"' "$f" | head -1
done
```

Any `tests="0"` in that output is a silently skipped suite. Script the sum —
adding the per-suite counts by hand has already produced one wrong total in this
project; that is harmless when it undercounts, but the same slip in the other
direction reads a zeroed tier as a plausible number. And never accept a narrative
explanation for a `Tests run: 0` hit in place of the log — a plausible-sounding
excuse ("that's just the unit-test summary line") is exactly the failure mode
this rule exists to catch, even when the underlying conclusion happens to be
right. If the log isn't in hand and `target/` is already gone, treat the hit as
unverified, not as explained.

Likely cause, so a first retry isn't mistaken for a fix that needs investigating:
this project's Docker VM is 2 vCPU / 6 GB and can be carrying an existing k3s
cluster plus an unrelated Keycloak/Postgres pair already, which is enough
contention to blow a 60 s DevServices wait strategy. A retry may simply pass —
which is exactly what makes this dangerous to treat as a real red or a real green
without checking.

**Mode 3 — a broken helper inside an otherwise-passing suite that no test
invokes.** A suite can report fully green while containing a locator or helper
that is broken and simply never exercised by any of its passing tests —
`AdminQueueBulkActionsBrowserE2EIT`'s `selectRow` helper originally walked up a
fixed one-hop `xpath=".."` to reach the row-select checkbox's ancestor, and
COMP-496's ARIA restructuring (the request-row link and the row-select checkbox
became sibling `role="cell"` wrappers under a shared `role="row"` div) invalidated
that hop count while the suite it lived in still reported green, because nothing
in that run's assertions actually depended on the broken hop count doing the
right thing at that moment. COMP-494 landed the interim fix, a two-hop
`xpath="../.."` that matched the reshape's new depth. COMP-514 later replaced the
hop-counting approach entirely with an ancestor-role query,
`xpath="ancestor::*[@role='row']"`, which does not break the next time a wrapper
is inserted. The lesson: a green suite only proves what it actually exercised. An
unexercised helper or locator carries no proof of soundness at all, however
confidently the suite around it reports green.

**Also worth adding:** `target/` has a short evidence life. A build's own
reports can be destroyed roughly two minutes after being produced, by the very
next build starting in the same module. Measure promptly, and never re-measure
into a build that is still in flight — a freshly emptied report directory looks
exactly like a zeroed tier, and the two are not distinguishable from the
directory listing alone.

Full detail on both the boot-timeout and the abandoned-gate fault lives in the
agent's AfkBuild post-rebuild fault ledger memory (`afkbuild-post-rebuild-fault-ledger.md`),
under "Keycloak DevServices boot timeout zeroes the whole browser tier, log still
reads green" and "The gate stops waiting and reports a red it never measured".

---

## When the run dies

A workflow crash is not a red build. Three shapes, all recoverable, and in all
three **the build is usually fine** — inspect before reacting.

**`agent({schema}): subagent completed without calling StructuredOutput`, 0 agents
errored.** The agent finished its real work and failed to emit its verdict. Two
causes seen: it ran out of turns busy-waiting on a detached `mvn`, or its first
StructuredOutput call failed validation.

**Recover without resuming** — resume replays stale summaries and verdicts
verbatim, and a resumed run can report "done" while building nothing:

1. Read `journal.jsonl` in the run directory. Each phase's `result` is logged, so
   you can see resolve / plan / implement / integrate all succeeded and only the
   last agent died.
2. Check real git state. The integration branch usually holds the finished
   commits.
3. **Find the orphan.** A detached `mvn` survives the workflow's death:
   `ps -eo pid,etime,command | grep [m]aven`. Wait it out and read its log rather
   than re-running ten minutes of build.
4. Re-run the gate by hand in the integration worktree, run the owed review pass
   (two independent read-only reviewers, Standards + Spec), and do close-out by
   hand. The post-run checklist still applies.

**`agent stalled on all 6 attempts (no progress for 180000ms each)`.** Suspect the
machine, not the agent. On battery a closed lid sleeps unconditionally, and the
engine's stall window is wall-clock, so a nap consumes the whole retry budget
without one real attempt being made. The tell is that a *local* process stopped
at the same moment as the remote ones — a frozen `mvn` writes nothing to its log,
where an expired API token would not touch it. Confirm before theorising:

```bash
pmset -g log | grep -E "Entering Sleep state|^.{25}Wake" | grep -v DarkWake
```

`'Clamshell Sleep'` names the lid. Every stalled attempt will line up with a
DarkWake — the ~2-second maintenance windows during deep sleep — and each
transcript in the run directory will be the prompt plus an interruption with **no
assistant turn**, because no model was ever reached. A `/login` prompt on wake is
a co-symptom of the same nap, not the cause.

The run now absorbs about 2.5 hours of this by itself (`AGENT_STALL_RETRIES`),
logging each retry and reporting `stallRetriesUsed`. Past that, **resume rather
than restart** — the completed agents replay from cache and only the dead one
re-runs:

```
Workflow({scriptPath: '.claude/workflows/AfkBuild.js', resumeFromRunId: 'wf_…', args: '…'})
```

Check for the orphan `mvn` first (step 3 above): a detached build freezes and
resumes with the machine, so it is often still running or already finished, and
re-running it wastes ten minutes.

**A poor `verification` block is evidence of a schema retry, not of a poor build.**
A run has reported `browserRan: false` over a run whose journal proves all eleven
`*BrowserE2EIT` suites executed. Read the gate agent's transcript before believing
either direction.

**Resuming, when you do it.** Inspect `journal.jsonl` and real git state first,
rescue-commit any verified-but-uncommitted worktree work yourself, and resume
from the **same session** (run state lives under that session's `workflows/`
dir). Pause is kill — there is no suspend. Do not resume twice expecting a
different result; finish small remainders by hand.

**Was it stalled, or working?** Scan `agent-*.jsonl` in the run directory for the
largest delta between consecutive `timestamp` fields. Over 10 minutes with no
build command before it is a stall. On the 4.6-hour run that prompted this
detector, the largest gap between agents was 30 s and the largest gap inside an
agent transcript was 3 minutes, always straight after an `mvn` call.
`ps -eo pid,command | grep -c "[s]urefire\|[f]ailsafe"` tells you whether a run is
testing right now; `TaskStop <task-id>` stops one cleanly with its committed
branches intact.

**"It stalled on a GUI prompt" was investigated and falsified** — do not re-open
it on a hunch. The macOS firewall is off, so Chromium cannot raise an
incoming-connection prompt; the Playwright browser is already cached; and the
harness Bash tool's own timeout (120 s default, 600 s maximum) bounds any
TTY-prompting foreground command, so such a command dies rather than hangs. What
remains genuinely exposed is a *detached* child and a run launched from an IDE
agent panel — which is why item 4 above says launch from a terminal.

---

## Gating by hand

**Prefer the ladder script over hand-spelled flags.** Since COMP-622,
`asr-service/testing-support/verify` is the one place a rung's Maven flags live, so
a gate run by hand is a rung name:

```bash
cd asr-service && testing-support/verify full      # gate scope: browser e2e + the -Prelease checks
cd asr-service && testing-support/verify standard  # same, minus browser e2e
```

**Frontend-only work is gated with the frontend module, not with `asr-service`.**
`asr-participant-portal/testing-support/verify` carries the same four rung names (COMP-852), and
a change confined to `asr-participant-portal` closes on its **`standard`** rung — eslint,
`vue-tsc -b`, vitest, the production `vite build`, the module's Java surefire
tests (43 of them, ~15 s, no Docker) and `spotless:check`, which that rung names
explicitly because the plugin binds it to `verify` and a `test` run would skip it.
That rung also scrubs `target/test-classes` first, so a deleted or renamed test
cannot keep passing from a warm target; it deliberately does not `clean`, which
would delete the packaged BFF jar the browser e2e boots from. `asr-service`'s rungs cannot observe a Vue
change at all, so gating one there buys nine minutes of unrelated Java:

```bash
cd asr-participant-portal && testing-support/verify focused CountryTag  # the named vitest specs only
cd asr-participant-portal && testing-support/verify fast                # eslint + vue-tsc + vitest
cd asr-participant-portal && testing-support/verify standard            # closes a frontend-only change
cd asr-participant-portal && testing-support/verify full                # + Quinoa packaging and the failsafe ITs
```

**A run launched with `module=asr-participant-portal` is told the frontend contract, not
`asr-service`'s** (COMP-861). `PROFILE_DEFAULTS['<profile-name>'].verifyByModule` carries
a second rung table, and `verifyTableFor(PD, MODULE)` picks it, so the gate agent
reads frontend `proves` strings (no database tier, no browser e2e below `full`) and
a wait budget derived from frontend minutes — seconds and low single minutes rather
than asr-service's 2–12. A module with no table of its own falls back to
`asr-service`'s, so an unrecognised `module=` still gets a real ladder. `build=` /
`buildclean=` still override every rung; that is an escape hatch, not the way to
get the right frontend command. The numbers are dated snapshots measured in one
worktree — re-measure rather than trust them once they read stale.

> **This one lives only in the vendored copy, and a vendor run will delete it.**
> **RESOLVED (AFK-32, 2026-08-30).** COMP-861's per-module rung table
> (`verifyByModule` / `verifyTableFor`) has been carried up into afkbuild's
> `baseline/AfkBuild.js`, and this project's half of it now lives in
> `.claude/afkbuild-profile.md` as ordinary Profile rows. The vendored copy is
> derived output again: a re-splice reproduces the feature instead of reverting
> it, and `vendor-afkbuild.sh --check` no longer reports drift over it. Verified
> by rendering `module=asr-participant-portal` against the delivered script and reading the
> frontend's own measured durations back out of the prompt.
>
> One gap carried forward deliberately: the frontend table has **no `docs` rung**,
> because it was measured (2026-08-28) before AFK-232 added one, and inventing a
> duration nobody measured is the exact fault those rows exist to prevent. A docs
> run against `asr-participant-portal` therefore degrades to `full` — wider than asked for,
> never narrower. Measure it and add the four rows when convenient.

A change that touches BOTH modules still closes on `asr-service`'s `full` rung —
that is the only rung that runs browser e2e, and it boots the packaged BFF.

**Point Maven at a module pom** when you do need raw Maven — for a phase the ladder
has no rung for, say. The root `mvnw` pins Maven and the `mvnw` in each module delegates to it; the root
`bdi-aggregator` pom is a pure aggregator (not a parent) that also builds the Keycloak
theme and image, and `-Drevision=x.y.z` versions every module. Use nix Maven, module-scoped, and do not drop `-Prelease,coverage` — CycloneDX
and verify-kubernetes-manifest live in `release` (COMP-623), JaCoCo in `coverage`:

```bash
mvn -f asr-service/pom.xml -Prelease,coverage clean verify
```

AfkBuild's own default is `./mvnw`, deliberately: `docker/afkbuild` installs a JDK
and no Maven, and the gate runs it from `${intWorktree}/${MODULE}`, so it is
already the module build.

**Package the BFF jar first if browser-e2e is in scope** —
`mvn -f asr-participant-portal/pom.xml package -DskipTests`. Since COMP-369 only the eight
`*BrowserE2EIT` classes need it. `testing-support/verify full` does this for you
(COMP-622); a raw Maven gate does not.

**Wait on a long build in one blocking call**, never a poll loop of filler turns.
The filler loop is not merely wasteful — it is what killed a run, the agent dying
mid-poll after its work was committed:

```bash
nohup mvn -f asr-service/pom.xml -B -Prelease clean verify > build.log 2>&1 & echo $! > build.pid
timeout 570 bash -c 'while kill -0 $(cat build.pid) 2>/dev/null; do sleep 20; done'
```

**Trust the `BUILD SUCCESS` / `BUILD FAILURE` line, not the exit code** — a `tee`
wrapper prints an empty `EXIT_CODE=` even on success.

**Gate with `clean verify`.** A deleted test resource lingers in
`target/test-classes` and keeps running, so a plain `verify` can pass over a class
that no longer exists in the source tree.

A first gate that fails only `spotless:check` with every test passing is the
repo's routine case: `mvn spotless:apply` plus a `style(COMP-<n>)` commit.

Adding a DB test needs **no pom edit**: tag the class `@Tag("requires-database")`
and name it `*Test`/`*IT`. That is live on `feat/COMP-140` and its descendants
(COMP-394); `main` still carries the old hand-maintained include list.

---

## A night of several runs

How to drive one is the
[`afkbuild-night-loop`](../../../.claude/skills/afkbuild-night-loop/SKILL.md) skill:
one run per ticket, what re-enters the queue, when to stop. That skill is
vendored from the afkbuild repository and is stack-neutral, so it names none of
this repository's tools. What follows is the part of it that is ours, kept here
because the vendor run overwrites the skill (COMP-2155).

**The reference night, 2026-09-18/19.** Four seeded tickets built, five
follow-ups identified, none of them built before the session stopped. These are
the five, with the verdict the skill's triage gives each:

| Ticket | Shape | Verdict |
|---|---|---|
| COMP-1167 — `origin/main` red on a cold `vue-tsc` | blocks **every** frontend ticket in the queue | build now, first. (Fixed by hand mid-session, and only because it was blocking.) |
| COMP-1166 — the load-bearing `pom.xml` surefire/failsafe system properties are pinned by no test: delete either line and the bug returns with the suite fully green | a guard that cannot fail, over work shipped hours earlier | build now |
| COMP-1168 — nothing tests that the shell starts/stops the keep-alive (deleting the `onMounted` line leaves all 1833 tests green), and the composable's default ping/recover bindings are never observed | same shape | build now |
| COMP-1169 — the keep-alive swallows a 499 as transient, so a dead session leaves the tab looking signed in; the AC said "401/499 must route through this guard" and only 401 does | a **declared** AC of the ticket just built, shipped half-done | build now — unfinished business, not new scope |
| COMP-1170 — three screens keep byte-identical copies of the document preview/download wiring, and a fourth spelling of the gate lives in `RequestDetailsView` | a real refactor whose shape is a judgement call about where the composable seam belongs | hold |

**Per run, read `module=` off the ticket's own diff.** A frontend ticket
launched without `module=asr-participant-portal` is gated as `asr-service` and
measured on a surefire total for a diff containing no Java at all. What a run
launched with it is told is in [Gating by hand](#gating-by-hand).

**Local traps between runs**, beyond the ones the sections above already carry
(`-1` and `surefirebooter` in
[When a green is not a measurement](#when-a-green-is-not-a-measurement), the
`tests="0"` check in the same section, the `vue-tsc` row for a fresh worktree in
[Reds that are not defects](#reds-that-are-not-defects)):

1. **A warm tree hides a `vue-tsc` red that every fresh worktree finds.**
   `vue-tsc -b` is incremental and keyed on `.tsbuildinfo`. This is the opposite
   of the fresh-worktree row above: there the errors are not real, here the green
   is not. When a gate goes red on a file the ticket does not own, check
   `origin/main` first, from a cold cache. That is how COMP-1167 was found.
2. **A `bug`-labelled ticket rests in In Review with its reporter, and a run does
   not reliably leave it there.** Two were moved back by hand on the reference
   night. Check the status of every `bug` ticket after its run instead of reading
   the report's retest line as done.
3. **`acli-comp workitem edit --labels` ADDS; it does not replace.** A label
   comes off only with `--remove-labels` — dropping `help-wanted` by re-sending
   the others leaves it on. Pass one comma-separated value, then read each label
   back.

---

## Changing AfkBuild's behaviour

Edit the **Profile**, never the script. Which half you are changing decides where
it goes, and getting this wrong is how a fix lands in the wrong repository:

- **About THIS project** — a rung command, a measured duration, the Docker or
  browser policy, the fenced scope, the tracker: `.claude/afkbuild-profile.md`
  here. Then re-splice with the command in *Where the pieces live* above, and
  commit both the profile and the re-vendored script.
- **About Maven, or about the harness itself** — a new phase, a change to how the
  gate reads a report, anything a second Maven consumer would also want: the
  afkbuild repository. It has its own tests and its own review.

The splice is deterministic, so the `git diff` of `AfkBuild.js` is a real review
surface: a profile edit shows up as exactly the rows it changed.

`AfkBuild.js` is never merged as a source of truth — if it conflicts between
branches, discard the conflict, merge the profile, re-splice.

---

## Rules that were retired

Anyone carrying an older model of this system is still obeying these. Each one was
true, and each was retired because the defect underneath it was fixed — not
because it was ever wrong.

| Retired rule | Replaced by | Since |
|---|---|---|
| *Never gate while an AfkBuild is building.* | Both modules bind test port `0` under `%test`, and five overlapping runs were measured clean. Hand-gating beside a live run is safe. A port-collision signature now means a **fixed port that escaped the sweep**. | COMP-434/435, proven COMP-436 |
| *One ticket per AfkBuild run.* | Rework is grouped by worktree and serialised within each group, and close-out audits each finding against the integration branch. Multi-ticket and `sequential` runs are safe — **from a checkout carrying COMP-439's script**. An older `AfkBuild.js` still races. | COMP-439 |
| *Agents never transition a ticket past `Doing`.* | An agent may close its **own** Task/Sub-task to `Done` when the work is verified, every finding was audited as landed in the code, and the close-out comment carries the evidence. Read the current text — the conditions are the point. See [issue-tracker.md → Workflow statuses](issue-tracker.md#workflow-statuses). **Amended COMP-588:** a ticket labelled `bug` is exempt — it rests in `In Review` assigned to its reporter, who retests and closes it. | 2026-08-07, amended 2026-08-14 |
| *`base <ref>` pins the base branch.* | The token is `main=<ref>`. An unrecognised token now throws in preflight, and bare `base` is answered with `did you mean main=<value>?`. On an older checkout it is still swallowed and the run builds on the default branch. | COMP-440 |
| *The bare `feat/t<N>` branch form.* | `feat/COMP-<n>`, the full Jira key, per AGENTS.md. Cleanup sweeps written before this must match both patterns. | COMP-241 |
| *Ignore `ArchitectureTest.packages_must_be_null_marked` and `RestArchitectureTest.every_rest_endpoint_must_have_happy_and_unhappy_path_tests` — they are red on `main`.* | Both rules are green. `MeResource` gained the `package-info.java` and the `MeResourceTest` it landed without, and COMP-368 is an ancestor of `origin/main`. A failure in either is now **your regression** — read the rule and fix the code. `mvn clean` before a cross-branch verify still applies: stale `target/` classes have contaminated a gate run. | COMP-368, verified COMP-900 |

**One rule survives, for a changed reason.** *One AfkBuild run per repository at a
time* still holds — but ports are no longer the argument. The **shared Docker
daemon** is: COMP-443's `buildslots` ceiling is in-process, so it protects a run
from itself and not the host from two runs. A conclusion kept for a retired reason
is how a rule outlives its evidence, so state the surviving one when you repeat it.

---

## Judgement, not procedure

Some of what makes these runs work is a call made in the moment. Written as a rule
it produces confident-sounding instructions, and an agent forty turns deep will
follow them. So these are marked as judgement on purpose:

**Whether a report's claim is worth believing.** The run reports what an agent
said, and the gap between "an agent ran" and "the work landed" is where every
expensive failure here has lived. There is no procedure that closes it — the
checklist above tells you *where* to look, not what will be wrong. Weigh: does the
claim carry numbers, or an adjective? Does the evidence come from the branch ref
or from a working directory? Could the field have been derived rather than
asserted?

**Whether a red is environmental.** The catalogue above names the six signatures
seen so far. The seventh will not be in it. What generalises is the shape — every
test passing beside a `BUILD FAILURE`, or a failure at *class construction* rather
than an assertion — and the discipline of re-running once before believing.
Re-running twice, or re-running a deterministic assertion failure, is how you talk
yourself out of a real regression.

**How much of a ticket to hand to one agent.** Partition too coarsely and one
agent carries work it cannot finish in its turns; too finely and integration
becomes the hard part. Nobody has found the rule. What went wrong the last two
times was coarse: an agent stopped mid-ticket and the half-built work rolled
forward into the next phase.

**Whether a ticket's own text is true.** COMP-435's key facts asserted a framework
default that does not exist, and the obvious reading of the ticket would have
re-introduced the bug it was filed to fix. The plan agent caught it. So read
`plan.perTicket[].approach` in the report **even on a green run** — that is where
corrections to your own ticket text surface — and verify any framework default a
ticket asserts.

**When to stop and ask.** An unattended run cannot ask, which is exactly why the
seam convention exists: the ticket is the only place a human agreement can be
recorded ahead of time. Working attended, the call is yours, and the honest
default is that a stop with a factual comment beats a guess that reports success.
