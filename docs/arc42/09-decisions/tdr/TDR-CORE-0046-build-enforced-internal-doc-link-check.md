---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0046: Build-enforced internal document-link check

*Date: 2026-08-27*
*Status: Proposed*
*Deciders: Hartmut Benz*

## Context and Problem Statement

Prose pointers are load-bearing in this repository. Source comments cite decisions (`ADR-00023`, `TDR-CORE-0010`), agent
instructions point at `bdi-core/docs/agents/*.md`, decision bodies cross-reference each other, and every one of those pointers
is what a reader — human or agent — follows to find the reason behind a piece of code. Nothing verified them, so they
rot in silence: the file moves or is never written, and the whole suite stays green.

A survey of the repository at the time of writing found 74 unresolvable references, in five distinct shapes. Only one
of them was a plain typo. The rest came from structure:

- **Class A (24 references)** — the target exists, but the path is written as if the citing file's own subtree were
  the repository root: a `docs/<name>.md` cited from `visibility-dashboard/backend/...` while the document lives
  at `visibility-dashboard/docs/<name>.md`. One root cause, 22 sites.
- **Class B (4 references)** — the target was never written, or was written and never committed.
- **Class C (7 references)** — paths in another repository, quoted deliberately.
- **Class D (5 references)** — upstream Keycloak documentation paths (`docs/guides/.../*.adoc`), indistinguishable
  from a genuine internal miss by path shape alone.
- **Class E** — illustrative placeholders in templates (`NNNNN-active-sentence.md`, `ADR-000NN`).

Two properties of the decision corpus make naive resolution wrong on top of that. Filename widths are inconsistent
(`ADR-00017` is filed as `000017-…`), and the TDR records historically lived in three independently numbered trees.
COMP-333 moved them into owner-specific trees and prefixed colliding identifiers; unique legacy numbers remain bare.
`TDR-CORE-0044` was additionally used by two files in one tree and was cleared under COMP-858 by renaming the i18n record
to `TDR-CORE-0047`.

## Considered Options

### Option 1: A Maven plugin execution on the repository-root aggregator
- **Description**: Bind `exec-maven-plugin` (or a custom mojo) to the root `pom.xml`.
- **Pros**: Naturally repository-wide; no test module reaches outside itself.
- **Cons**: The root aggregator is deliberately **not** what the ordinary or the gate build runs — those run
  `verify` on `asr-service`. A check bound there would not run in the normal build, which is the one thing this
  decision is for. The root reactor also drives a yarn/keycloakify build and a container image.

### Option 2: A standalone script plus a CI step
- **Description**: A shell or Python script, invoked from a workflow.
- **Pros**: No Java, no module coupling.
- **Cons**: Not in the normal build, so it fails only after a push; and GitHub Actions is unfunded here
  (`bdi-core/docs/agents/afkbuild-runbook.md`), so a CI-only gate is a gate nobody sees.

### Option 3: A plain JUnit 5 test in `asr-service`'s test tree
- **Description**: `DocReferenceLinkTest`, tier 1, reading the repository root as `../`.
- **Pros**: Runs in `./mvnw verify` on `asr-service`, which is exactly what the ordinary and the gate build run.
  Precedent exists for a module test reading a sibling (`OpenApiContractSnapshotTest` reads
  `../asr-participant-portal/src/main/webui/openapi/openapi.json`), and for repository-convention guard tests
  (`TestConventionTest`, `ModuleBoundaryTest`).
- **Cons**: A repository-wide concern lives inside one module; the module boundary is crossed for reading only.

## Decision Outcome

**Chosen option**: Option 3 — a tier-1 JUnit test in `asr-service`.

### Rationale

A check that does not run in the build people actually run does not exist. That single criterion eliminates options 1
and 2 here, and the existing precedent removes most of option 3's cost.

The resolver is separated from the check for the same reason the survey above is structured: the interesting rules
(padding width, owner-prefixed and legacy TDR series, subtree-root-relative paths) are worth proving in isolation against fixture trees,
where they stay provable after the repository stops exhibiting the shape that motivated them.

### Scope, decided

Scanned: every **tracked** file — `git ls-files` against the repository root, never a filesystem walk — with a source,
markup or configuration extension: `.java`, `.md`, `.ts`, `.tsx`, `.vue`, `.js`, `.mjs`, `.cjs`, `.sh`, `.bats`,
`.properties`, `.sql`, `.xml`, `.yaml`, `.yml`, `.tf`, `.hcl`, `.json`, `.txt`. Git's index is what defines repository
content; a walk also sees whatever happens to sit in the working tree, so an untracked scratch file could red the gate
over a document the repository does not contain while a second checkout of the same commit stayed green. The file set is
the **index**, not `HEAD`: a reference broken in a staged file reds before the commit rather than after it.

An empty or unusable file source is an error, not an answer. A scan over no files finds no broken reference and passes,
so `git ls-files` failing — or reporting nothing at all — fails the check loudly.

Excluded, and why:

| Excluded | Reason |
|---|---|
| `target/`, `node_modules/`, `dist/`, `build/`, `coverage/`, `playwright-report/`, `test-results/`, `.venv/`, `.terraform/`, editor and tool caches | generated or vendored; not ours to keep true |
| untracked and git-ignored files, including `.claude/worktrees/` and any nested checkout or submodule | not repository content; kept true by whoever owns them |
| `*.gen.d.ts`, `*.gen.ts`, lockfiles | generated |
| `asr-service/src/test/java/org/bdinetwork/asr/docs/`, `asr-service/src/test/resources/doc-links/` | the check's own fixtures and allow-list exist to hold broken references |
| external URLs | network liveness is out of scope; a dead website link is neither silent nor ours to fix. Membership of a URL is decided by parsing the enclosing construct — a Markdown link's `)`, an autolink's `>`, a code span's backtick, a quoted attribute's quote, whitespace — rather than by looking back for a space, which dropped a real internal reference whenever a URL ended without one |
| Class E placeholders (`...`, `NNN+`, `<slug>`) | prose about a shape, not a pointer at a document |
| Class C and Class D references | listed individually in `accepted-references.txt` with a reason each — Class D cannot be told from a genuine miss by path shape, so its exclusion is explicit rather than pattern-based |
| a Markdown link target with no `docs/` path segment | not recognised as a reference; see Consequences |

Recognised as a reference: a repository path containing a whole `docs` path segment and ending in a document
extension plus an optional `#section` anchor, and a decision citation at its series' written width (`ADR-\d{5,6}`,
`TDR-(CORE-|MARKETPLACE-|<ASSOCIATION>-)?\d{4}`, where `<ASSOCIATION>` is the association application's own TDR series) delimited by a non-alphanumeric character. The anchor is part of the reference as reported — the accepted
list is keyed on the reference text, and an entry cannot name what the scan truncated — and is dropped for resolution,
because it names a section rather than a file.

### Decision trees, discovered

The trees a citation resolves against are **measured from the repository**, not listed in the check's source. A tree is
a tracked directory whose own name names a series (`adr`, `adrs`, `tdr`, `tdrs`, `decisions`, `*-decisions`) holding at
least one record whose filename matches `[ADR-|TDR-]<number>-<slug>.md` at that series' written width. An explicit
filename prefix wins over the directory name, which is how owner-prefixed TDRs share an owner directory with the
retained legacy TDR series.

An inventory in source was the alternative, and it rots in one direction only: a subtree that starts keeping its own
decisions stays invisible until somebody extends the list, and until then every citation of the new tree reads as a
missing decision. Discovery rots in the other direction — a tree could appear or vanish unnoticed — so
`DocReferenceLinkTest` asserts the discovered set exactly.

This assertion describes the current monorepo integration: the test runs from the repository root and discovers the
owner trees present in that repository. It is not a Core requirement to scan other owners' repositories or decision
trees. If the documentation is split, each repository's check uses that repository as its root and validates its own
internal references and discovered decision trees.

The width rule is load-bearing rather than tidiness. The record that motivated it, `asr-service/docs/adr/0003-…`, was
numbered four digits wide in a directory naming the ADR series; indexing it as ADR 3 would have made asr-service's
citations of the repository-wide `ADR-00003` resolve to it — a wrong answer that produces no finding, which is worse
than a red. COMP-858 has since filed it into a series as
[`bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0017-jspecify-nullability-enforcement.md`](TDR-CORE-0017-jspecify-nullability-enforcement.md);
the rule stays, to catch the next one.

### Consequences

- **Positive**: every internal reference either resolves or is listed with a reason. An accepted entry that no longer
  matches a finding fails the build, so the allow-list cannot rot the way the pointers did. A red names the citing
  file, the line, the reference and the reason, so it is fixable without a search.
- **Negative**: a reference written as a same-directory Markdown link with no `docs/` segment
  (`[label](../sibling.md)`) is not checked. Broadening to every Markdown link target is a follow-up; it needs its own
  false-positive survey. Until then a same-directory link is written with the repository-root path in the **label**
  and the sibling filename as the target, so the pointer is both checked and clickable — repairing such a link by
  deleting its `docs/` segment makes it resolve for a human and vanish from the check at the same time, which is
  how seven of them were quietly removed from the gate's reach and had to be restored.
- **Neutral**: the two decision-numbering defects the check surfaced were resolved: COMP-858 cleared the `TDR-CORE-0044`
  collision by renaming the i18n record to `TDR-CORE-0047`, and COMP-333 gave colliding TDR series owner prefixes and moved
  records to their canonical owner trees.

## Implementation Plan

1. **Phase 1** (this decision): `DocReferenceIndex` (resolver), `DocReferenceScanner` (scope and extraction),
   `DocReferenceLinkTest` (the build-integrated check), and `accepted-references.txt`. Fix all 24 Class A references.
2. **Phase 2**: owner-prefix the i18n TDR (now `TDR-CORE-0047`), disambiguate the TDR namespace across the trees, and
   file `asr-service/docs/adr/0003-…` into a series at its written width. **Completed**: COMP-858
   renamed the i18n record to `TDR-CORE-0047` and filed the JSpecify record as `TDR-CORE-0017`; COMP-333 established owner
   prefixes for collisions and moved records to owner-specific trees.
3. **Phase 3**: consider Markdown link targets outside a `docs/` directory, and decide each Class B gap on its merits
   — write the document or drop the pointer.

## Related Documents

- [ADR-00023](../00023-test-strategy.md) — the four test tiers; this check is tier 1
- [TDR-CORE-0012](TDR-CORE-0012-enforce-non-empty-test-bodies.md) — the same shape of decision: a convention the build enforces
- [ADR-00018](../00018-build-enforced-java-formatting-via-spotless.md) — build-enforced rather
  than review-enforced, for the same reason
- [doc-link-check.md](../../../agents/doc-link-check.md) — the operating notes: how to fix a red, how to accept a
  reference

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-27 | Proposed | Initial proposal (COMP-847) |
| 2026-08-28 | Proposed | Factual correction (COMP-863): phase 2's `TDR-CORE-0044` and jspecify renames landed under COMP-858, so the width example, the neutral consequence and the phase-2 list are restated as history. No part of the decision changes. |
| 2026-12-07 | Proposed | Factual correction (COMP-333): recorded owner-specific decision trees and the resolution of colliding TDR identifiers; the check's behavior is unchanged. |
| 2026-12-08 | Proposed | Factual correction (COMP-333): updated historical wording to the owner-prefixed TDR identifiers; the check's behavior is unchanged. |
| 2026-12-08 | Proposed | Clarified that scanning all owner trees is the current monorepo implementation, not a Core dependency on other repositories. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-OWNER-NNNN`.*
