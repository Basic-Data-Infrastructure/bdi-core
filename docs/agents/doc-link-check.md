# The internal doc-link check

Every internal document reference in this repository must resolve to a file that exists. The build enforces it:
`DocReferenceLinkTest` (tier 1, in `asr-service`) runs in `./mvnw verify` and on every verification rung from `fast`
upwards. The decision behind it is
[TDR-CORE-0046](../arc42/09-decisions/tdr/TDR-CORE-0046-build-enforced-internal-doc-link-check.md); this page is the operating note.

## What counts as a reference

- A repository path containing a whole `docs` path segment and ending in a document extension —
  `bdi-core/docs/agents/test-tiers.md`, `docs/ai/research/kvk/api_zoeken.yaml`. A `../`-relative form written from the
  citing file's own directory resolves too. A trailing `#section` anchor is part of the reference as reported, and
  is dropped when the path is resolved: the document is what rots, and whether the section still exists is out of
  scope.
- A decision citation at its series' written width: `ADR-00023`, `ADR-000017`, `TDR-CORE-0010`.

Not a reference, deliberately:

- an external URL — network liveness is out of scope. Whether a match belongs to a URL is decided by where the
  enclosing construct ends: a Markdown link's `)`, an autolink's `>`, a code span's backtick, a quoted attribute's
  quote, whitespace in prose. So an internal reference is still inspected where a URL ends immediately before it;
- a placeholder shape in prose or a template — `NNNNN-active-sentence.md`, `ADR-000NN`, `<slug>`;
- a Markdown link target with no `docs/` segment — `[label](../../../agents/sibling.md)` is unchecked (a stated gap, TDR-CORE-0046
  phase 3).

## Which files are read

The repository's **tracked** files — `git ls-files`, not a filesystem walk. An untracked or git-ignored file is not
repository content, so a broken reference in your scratch notes or in a generated artefact never reds the gate. The
file set is the index rather than `HEAD`, so a reference broken in a file you have only `git add`ed is reported before
you commit it.

That is also why nested checkouts need no rule of their own: `.claude/worktrees/` (the AfkBuild agent worktrees), a
submodule and a vendored clone are separate working trees, and none of their files is in this repository's index.
Scanning them would red the main checkout for as long as any worktree existed, while the worktree a gate ran in stayed
green because it has none of its own. For the same reason resolution never leaves the repository: a `../` chain that
normalises above the root resolves nowhere, however real the file sitting there — otherwise the verdict would depend on
where the checkout is parked.

Anything under `target/`, `node_modules/` and the other generated or vendored trees is never read even where a subtree
tracks it, and neither are the check's own fixtures under `asr-service/src/test/java/org/bdinetwork/asr/docs/`. The
full scope table is in TDR-CORE-0046.

**If `git ls-files` cannot report the contents, hangs, or leaves no file to read, the check fails loudly.** A scan over
an empty file set finds no broken reference and would pass — the one green this check must never produce. Three ways
that can happen, each named in its own message: git reported nothing; git reported entries but the working tree holds
none of them as a regular file (a staged deletion, a submodule gitlink); git never finished, in which case it is killed
after 30s rather than holding the build.

A `git` that never finishes is killed once its timeout passes, and the failure names the command. That holds for the
check's own fixture repositories too: every subprocess here drains its output on a thread of its own, so the wait is
reached while the process is still running. Reading the output first would bound nothing — a `git` wedged on a stale
`index.lock` blocks in the read instead, for as long as the build is allowed to run.

## Reading a red

Each finding is one line:

```
<citing file>:<line> -> <reference> (<reason>)
```

| Reason | What it means | Fix |
|---|---|---|
| `no file at this path` | nothing resolves the reference | correct the path, write the document, or accept it |
| `written as if the citing file's own subtree were the repository root` | the document exists; the path only works if you pretend the subtree is the root | write the path that works from the citing file — the document is fine |
| `no decision file carries this number` | the ADR/TDR number does not exist | cite the number that does |
| `this number is carried by two files` | two decision files claim one number | rename one of them |
| `this number exists in several decision trees…` | the TDR namespace is not repository-unique | see below |

## The decision trees

The trees are **discovered from the repository**, never listed in the check's source: a tree is a tracked directory
whose own name names a series — `adr`, `adrs`, `tdr`, `tdrs`, `decisions`, `*-decisions` — holding at least one record
whose filename matches `[ADR-|TDR-]<number>-<slug>.md` at that series' written number width (ADR five or six digits,
TDR four). A subtree that starts keeping its own decisions is therefore found without a code change.

Discovery applies the same scope as the scan, so a series-named directory under `target/`, `node_modules/` or any other
excluded tree contributes no tree: a vendored dependency's or a generated copy's decisions are not this repository's, and
indexing them would resolve a citation to a document nobody here maintains.

Two consequences worth knowing:

- An explicit filename prefix wins over the directory's name, so an owner-prefixed TDR and a retained legacy TDR can
  share a physical directory while belonging to distinct citation series.
- A record whose number is not written at its series' width is not indexed at all. The instance that motivated the
  rule was `asr-service/docs/adr/0003-…`: four digits wide in an ADR directory, so no `ADR-000NN` citation could name
  it, and indexing it as ADR 3 would have resolved asr-service's citations of the repository-wide `ADR-00003` to the
  wrong document. COMP-858 filed it into a series as
  [`bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0017-jspecify-nullability-enforcement.md`](../arc42/09-decisions/tdr/TDR-CORE-0017-jspecify-nullability-enforcement.md),
  so no record is currently mis-numbered — the rule stands to catch the next one.

Today the discovered series occupy five directories, and `DocReferenceLinkTest` asserts the exact set of series and
directories — a series appearing or disappearing changes what citations can resolve to, so it reds rather than
shifting quietly:

- `bdi-core/docs/arc42/09-decisions/` — Core ADRs;
- an association application's own `docs/arc42/09-decisions/` — that association's ADRs;
- each owner's `09-decisions/tdr/` — owner-prefixed and unique legacy TDRs.

Marketplace's ADR directory is empty and is not discovered until it contains an ADR record.

An owner-prefixed citation selects its owner's series; a bare `TDR-NNNN` is resolved against the citing file's own
subtree first, then the remaining legacy series. Colliding legacy suffixes have been prefixed, so each remaining bare
TDR number identifies one record. Same-number records in different owner-prefixed series are unambiguous.

## Accepting a reference

`asr-service/src/test/resources/doc-links/accepted-references.txt`, one line per accepted reference:

```
<citing file> -> <reference>  # <reason>
```

The reason is mandatory. The key carries no line number, so an edit above the citation does not rot the entry. The
reason marker is ` #` — whitespace and then `#` — so a key may itself carry a `#section` anchor.

**Do not repair a reference by deleting its `docs/` segment.** [`bdi-core/docs/agents/domain.md`](domain.md) resolves
for a human but the target is invisible to this check, so the next time it rots nothing reports it. For a link to a
sibling document, put the repository-root path in the **label** and keep the sibling filename as the target:

```
[`bdi-core/docs/agents/domain.md`](domain.md)
```

The label is checked; the target stays clickable.

**An entry whose finding has disappeared fails the build.** Delete the line when you fix the reference — that is what
keeps the allow-list from rotting the way the pointers it covers did.
