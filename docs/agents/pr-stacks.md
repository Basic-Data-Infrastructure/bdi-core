# PR stacks — handling a stack whose hops catch up via merges

A **stack** here means a chain of PRs, each one branched from the previous
(`stack/COMP-N` from `stack/COMP-N-1`, and so on), where a lower hop that gets
new upstream commits is caught up into the hops above it **by merging**, not by
rebasing — the pattern the onboarding-gui stack (#321–#347) already uses.

Two GitHub actions look convenient on a stack like this and both destroy it.
Do not reach for either.

## Rule 1 — never press "Rebase stack"

GitHub's "Rebase stack" button rewrites every hop's commits onto a new base,
discarding the original commit objects. A hop that carries a merge commit from
a lower hop is **not** replayable by rebase in the first place — `git rebase`
linearizes history and drops merge commits (or, with `--rebase-merges`, tries
to recreate them from scratch) — so a stack whose hops catch up via merges
loses those merge commits' conflict resolutions the moment "Rebase stack" runs.
The button has no dry-run and no per-hop review step; by the time you see the
result, every hop above the one it touched has silently lost its resolutions
and needs mediation from scratch.

If a hop is behind and needs to catch up: merge the upstream hop into it,
bottom-up, one hop at a time — exactly as the current stack does. Never rebase
to catch up.

## Rule 2 — never squash-merge a stack member

Squash-merging hop N into its base rewrites hop N's *content* into one new
commit on the base branch. Hop N+1 branched from hop N's original (pre-squash)
commits, so its merge-base with the base branch is now a commit that no longer
exists on the base's line of history — the squash commit contains the same
file content but is an unrelated commit object. Every hop above N built its
prior merges against the *original* commits; `git merge`/rebase now has to
diff against a base whose recent history diverged from what those merges
recorded, so **every remaining member of the stack requires a rebase** to
reconcile — the exact costly, resolution-destroying operation Rule 1 exists to
avoid. A squash at any point in the stack forces that cost on everything above
it, not just on the hop being merged.

Merge stack members normally (a merge commit, or fast-forward), never squash.

## Rule 3 — if a real rebase ever becomes necessary

Sometimes a hop genuinely must be rebased (e.g. its base branch is being
retired, or history must be linearized before the stack can be merged
upstream). Do it locally, never through GitHub's UI:

- Rebase **bottom-up**, one hop at a time — never the whole stack in one
  command. Land and verify the lowest hop's rebase before touching the one
  above it.
- Enable `git rerere` (`git config rerere.enabled true`) **and then seed its
  cache from the stack's existing merges** — both halves, or you get neither.
  rerere only replays a resolution its own cache recorded at the moment someone
  resolved that conflict locally; this stack's resolutions live in merge
  commits, so turning the flag on now records nothing retroactively and
  `.git/rr-cache` starts out absent. Feed the history in first. There is **no
  `git rerere train` subcommand** (`git rerere` takes only `clear`, `forget`,
  `diff`, `status`, `remaining`, `gc`); the tool is a contrib script, shipped
  but not on `PATH`:

  ```
  sh "$(dirname "$(dirname "$(command -v git)")")/share/git/contrib/rerere-train.sh" <rev-list-args>
  ```

  Pass it the stack's merge commits (`rerere-train.sh` takes `rev-list` args and
  primes the cache from every merge it sees). Skip that step and every conflict
  the stack already solved comes back to be solved again by hand — which is most
  of the day this budget is for.
- If the stack has drifted too far for a hop-by-hop rebase to be practical, use
  the linearize-then-re-stack recipe instead: flatten the history once, then
  re-cut the stack's branch points from the flattened line. The onboarding-gui
  stack is the worked instance — it is deliberately cut from the last `main` it
  shared so each hop stays byte-identical to the work as authored, with a single
  visible catch-up merge on top; COMP-483 records that shape and its
  resolutions.
- Budget a day for this, not a click. A rebase across a stack with recorded
  merge-conflict resolutions is a multi-hop manual verification job, not a
  button.

## Verification commands

Two read-only commands answer "does this catch-up merge actually do anything,
and is it safe" without touching the working tree or any branch.

**Dry-run an ordinary merge** — shows what tree merging `<b>` into `<a>` would
produce (using git's own computed merge base of the two), without creating a
commit or touching the working tree:

```
git merge-tree --write-tree <a> <b>
```

Compare that tree SHA against a ref's own tree (below) to tell whether the
merge is a no-op.

`--merge-base <explicit-base>` is a different tool: it overrides which commit
git treats as the merge base, and its real purpose is dry-running a *rebase*
replay — `git merge-tree --write-tree --merge-base <old-base> <new-base> <hop>`
answers "what would replaying `<hop>` onto `<new-base>` produce". Do not pass
it a merge-base equal to one of the two sides you're merging: with
`--merge-base <a> <a> <b>`, side `<a>` is by construction identical to the
merge base, so it contributes an empty diff and the result is *always* side
`<b>`'s tree — exit 0, no conflicts, regardless of what `<a>` actually
contains. That degenerate form verifies nothing; running it against this very
worktree (`git merge-tree --write-tree --merge-base feat/COMP-558 feat/COMP-558
main`) prints `main`'s own tree hash unchanged, as if catching up a branch that
carries real commits were a no-op. Always let git compute the merge base itself
(the plain two-tree form above) unless you are specifically dry-running a
rebase.

**Read the result**: exit 0 with a single tree-hash line on stdout means a
clean merge. Exit 1, with the tree-hash line followed by additional stdout
sections (conflicted-file list and informational messages), means conflicts.
Nothing is written to stderr either way — watching stderr for conflicts shows
a false-clean result on every conflicting merge.

**Prove a catch-up is a no-op** — compare the resulting tree hash to the tree
of the branch being caught up:

```
git rev-parse <ref>^{tree}
```

If the two hashes match, the merge changes nothing on disk — it is a genuinely
empty merge, safe to do purely to advance the merge graph.

### Worked example — stack #337 (2026-08-14)

Verifying that merging `staging/onboarding-gui` into `stack/COMP-410` is
conflict-free and a no-op. First, confirm it's already an ancestor (the cheap
check):

```
$ git merge-base --is-ancestor staging/onboarding-gui stack/COMP-410
$ echo $?
0
```

It already is — so the merge is expected to be empty. Confirming with
`merge-tree`, letting git compute its own merge base (never `--merge-base
staging/onboarding-gui staging/onboarding-gui stack/COMP-410` — that's the
degenerate form described above, and it would report `stack/COMP-410`'s tree
as "the merge result" even if `staging/onboarding-gui` carried unmerged
commits):

```
$ git merge-tree --write-tree stack/COMP-410 staging/onboarding-gui
73bfe1834b0ffdce0f6cf460e1c4c73def87191d

$ git rev-parse stack/COMP-410^{tree}
73bfe1834b0ffdce0f6cf460e1c4c73def87191d
```

Both hashes match and `merge-tree` reported no conflicts (exit 0, single tree
line, no conflict output) — the merge is genuinely empty. **Action for stack
#337: none required.** Dismiss any suggestion to rebase this stack; keep
merging #321 through #347 bottom-up, per Rule 1.
