---
owner: CORE
status: Proposed
lastUpdate: 2026-12-14
---

# TDR-CORE-0116: Release Candidates and PO-Approved Releases

*Date: 2026-12-14*  
*Status: Proposed*  
*Deciders: Aliaksei Lizunou (developer), in the refinement of COMP-2414; the PO confirms by moving this record to
Accepted*

## Context and Problem Statement

[TDR-CORE-0092](TDR-CORE-0092-versioning-and-artifact-contract-after-the-split.md) made every merge to `main` of
`bdi-core` a public `x.y.z` release and banned prerelease versions. After the repository split that is what happened:
versions 0.1.0 to 0.1.4 were published one merge at a time, some for CI-only changes. A tested build and an approved
release could not be told apart, and frequent builds used up patch numbers before anyone had accepted them.

COMP-2414 asks for the opposite: builds that are being tested carry a build number, and a public version exists only
after the PO has approved a tested candidate. Since bdi-core `b558bf5` a release is a guarded manual run and a merge
publishes nothing; this record states the policy that run and the work after it are built to.

The record covers the BDI artifact set (BDI Core and BDI Marketplace) and the products that assemble it, such as an
association's application and the BDI Demonstrator. How a product promotes its images through its environments is
that product's own decision.

## Considered Options

### Option 1: Keep a public release on every merge (TDR-CORE-0092 as it was)
- **Pros**: no manual step; adopters always see the newest code.
- **Cons**: no PO approval; untested versions look final; version numbers jump.

### Option 2: Candidates as ordinary patch versions
- **Pros**: no prerelease handling in any tool.
- **Cons**: the problem COMP-2414 describes: a reader cannot tell a candidate from a release, and approved versions
  have gaps.

### Option 3: SemVer prerelease candidates and PO-approved public versions
- **Description**: a candidate is `x.y.z-rc.n`; a public version is a plain `x.y.z`, published only after the PO
  approves a tested candidate.
- **Pros**: SemVer 2.0.0 ranks every candidate below its release; the version says what it is.
- **Cons**: prerelease versions sit in the registries next to the releases; tooling must check the format and the
  order.

Within Option 3 the candidate's form was chosen by measurement, not taste:

| Form | SemVer 2.0.0 (npm `semver` 7.6.3) | Maven (`ComparableVersion` 3.9.16) | Verdict |
|---|---|---|---|
| `x.y.z-build-n` | `build-10 < build-9`: text comparison | n/a | rejected |
| `x.y.z-build.n` | below the release, `build.10 > build.9` | **above** the release: `1.2.0-build.3 > 1.2.0`; Maven ranks a word it does not know after the release | rejected |
| `x.y.z+build.n` | build metadata is ignored for precedence: `+build.5 = +build.4` | n/a | rejected |
| `x.y.z-rc.n` | below the release, `rc.10 > rc.9` | below the release, `rc.10 > rc.9` | **chosen** |

## Decision Outcome

**Chosen option**: Option 3, with candidates written `x.y.z-rc.n`.

### Versions

| Kind | Form | Published | Example |
|---|---|---|---|
| Public version | `x.y.z` | yes, after PO approval | `1.3.0` |
| Candidate | `x.y.z-rc.n` | yes | `1.3.0-rc.4` |
| Snapshot (a local or CI build) | `x.y.z-rc.n-SNAPSHOT` | **never** | `1.3.0-rc.5-SNAPSHOT` |

- **`x.y.z` follows the change, as SemVer 2.0.0 §6-8 ties it.** A candidate's `x.y.z` is the highest public version
  raised by the Conventional Commits since it: a breaking change raises the major, a `feat` the minor, anything else
  the patch, which is the rule `scripts/publish/next-version.sh` already applies. A candidate therefore predicts the
  kind of release it leads to.
  It is never below the `x.y.z` of a candidate already tagged since the latest public version, so a stream that
  started at a given candidate (decision 4 below) continues from it instead of falling back to the last public version.
- **`n` is never reused.** It starts at 1 for each `x.y.z` and is one more than the highest `n` ever tagged for that
  `x.y.z`. A run reserves its number by pushing the tag `vx.y.z-rc.n` before it builds, so a build that fails after
  taking a number leaves that number used.
- **A snapshot is the next candidate, unpublished.** The source is not edited to move it: the POM's `revision` stays
  the fallback for a build without tags, and the build tooling passes `-Drevision=<next candidate>-SNAPSHOT`, worked
  out from the tags by the same rule. No commit ever bumps a version. A snapshot is never published, because SemVer
  ranks the text identifier `5-SNAPSHOT` above the number `5` (and above `10`): on npm a snapshot would outrank its own
  candidate and later ones.
- **No other suffix is published:** no `-beta.1`, no build metadata (`+…`) and no SNAPSHOT. Every publish workflow
  refuses any other form.

### Who publishes what, and when

- **A merge to `main` publishes a candidate**, never a public version. A pull request publishes nothing.
- **A public version is published only by a manual run** that names the version the PO approved and the candidate it
  was tested as. For the BDI artifact set the run builds from exactly that candidate's commit, with only the version
  changed, because a library carries its version inside it; a product's images are re-tagged instead (decision 1
  below). The run refuses: a run
  off `main`; any other form; a version whose tag exists; a version not above the latest public version; a version
  below the candidate's `x.y.z`; and a second public version on one commit. The PO may choose a higher version than the
  candidate's `x.y.z`, never a lower one.
- **Tags and published versions are immutable.** A version is never published twice and a `v*` tag is never moved or
  deleted.
- **npm dist-tags:** a public version gets `latest`, a candidate `rc`, so a consumer who asks npm for the newest
  version gets a public one.

### The BDI artifact set shares one version

BDI Core and BDI Marketplace are released as one set with one candidate version and one public version, unchanged
artifacts included. Marketplace never chooses a version of its own: each Core candidate is followed by a Marketplace
candidate with the same version, built against that Core candidate from the registry, and a public Marketplace version
exists only for a version Core has published as public. This replaces "independent SemVer per artifact" in
TDR-CORE-0092 for these two repositories.

### Products

- Each product (an association's application, the BDI Demonstrator) has its own version stream and its own PO
  approval, and is released independently of every other product.
- A product builds on one published BDI version, set in one place in its build, and every image it builds records the
  BDI Core and BDI Marketplace versions it contains in OCI labels and its SBOM (kept from TDR-CORE-0092).
- **A product candidate built on a BDI candidate can qualify that BDI candidate, but it can never become a public
  product release.** Once the BDI set is published as public, the product moves to that version and is tested again
  before its own public release.
- A product's candidates follow the same version rules and move through the product's environments by image digest,
  without a rebuild (decisions 1 to 3 below).

### Consequences
- **Positive**: a public version means "approved"; candidates are easy to tell apart and rank below their release in
  Maven and npm alike; version numbers stop jumping.
- **Negative**: a release needs a person; candidates accumulate in the registries; every tool that compares versions
  must handle the `-rc.n` suffix.
- **Negative**: from `1.0.4` on, a breaking change to a Core SPI means a new major version, so SPI changes cost more.
- **Negative**: a re-tagged product image reports its candidate version, not its public one.
- **Neutral**: the stopgap in bdi-core `b558bf5` already implements the manual, guarded public release and accepts
  `x.y.z-rc.n`; candidates on merge are the next step.

## Decisions on the Questions Left Open

The first proposal left these open. The developer decided them on 2026-12-14; the PO confirms them by moving this
record to Accepted.

1. **A product's public release re-tags the tested images; it does not rebuild them.** The images that passed
   acceptance as `x.y.z-rc.n` gain the tag `x.y.z`, by digest. Their OCI labels, SBOM and the version the application
   reports keep saying `x.y.z-rc.n`; the release record maps the public version to the candidate and its digests, so the
   two can always be matched. A candidate built on a BDI candidate is still never released: it is rebuilt on the public
   BDI version and tested as a new candidate.
2. **The association's application passes dev, tst, preview and acc, in that order, and the PO approves after acc.**
   This is the ladder its release tooling already enforces; a skipped rung is refused. Production is outside this
   record.
3. **The BDI Demonstrator has no environment for now.** A Demonstrator candidate can be approved once its CI is green,
   integration tests included, and the PO has seen it demonstrated. Its images are published, publicly, to the GitHub
   Container Registry (GHCR) under the Basic-Data-Infrastructure organisation: it needs no new tool, account or secret,
   and public images there cost nothing.
4. **Every version stream starts at `1.0.4-rc.1`**: the BDI artifact set, the association's application and the BDI
   Demonstrator. It continues the monorepo's last release, `v1.0.3`. Each stream is given that version explicitly,
   because no stream has a public `1.x` tag to compute it from: as the lowest version its release workflow publishes
   (bdi-core: `--floor 1.0.4`), or as the version of its first run; after that the rule above applies. For BDI
   Core this leaves major version zero: its tags `v0.1.0` to `v0.1.4` stay as they are, and from `1.0.4` on SemVer
   2.0.0 §8 holds, so a breaking change to a Core SPI raises the major version.
5. **Who starts a public release: the developer, after the PO has approved in Jira.** GitHub does not enforce the
   approval; the release notes link the Jira item that records it.

## Implementation Plan

1. **Done**: a manual, guarded public release that accepts `x.y.z-rc.n` (bdi-core `b558bf5`).
2. **BDI Core** (COMP-2608): a candidate on every merge, with the number reserved by its tag, and no version below
   `1.0.4`, so the first merge publishes `1.0.4-rc.1`; the manual run takes the candidate it releases. Core's candidates
   run ahead of Marketplace's until step 3.
3. **BDI Marketplace** (COMP-2609): a release workflow that follows Core's version.
4. **Products** (COMP-2610, COMP-2611, COMP-2612): build on a published BDI version and record it; numbered candidates
   and a public version after PO approval, per product.

## Related Documents

- [TDR-CORE-0092](TDR-CORE-0092-versioning-and-artifact-contract-after-the-split.md): the artifact contract this
  record amends
- [Semantic Versioning 2.0.0](https://semver.org/spec/v2.0.0.html), §4 (major version zero), §6-8 (what raises which
  number), §9-11 (prerelease, build metadata, precedence)
- [Maven version order](https://maven.apache.org/pom.html#version-order-specification)
- The association's own records on promotion by digest, its release units and the repository split (decoupling); they
  are amended to match this record in the association's repository

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-12-14 | Proposed | Initial proposal from the refinement of COMP-2414 (COMP-2607) |
| 2026-12-14 | Proposed | The open questions decided by the developer: re-tag on release, the dev-tst-preview-acc ladder, no Demonstrator environment yet, every stream starts at `1.0.4-rc.1`, and the developer starts a release after PO approval in Jira (COMP-2607) |
| 2026-12-14 | Proposed | The BDI Demonstrator's images go to GHCR, publicly, decided by the developer (COMP-2607) |
| 2026-12-14 | Proposed | A stream's first version may be given as its release workflow's floor; BDI Core publishes `1.0.4-rc.1` on its first merge, ahead of Marketplace (COMP-2608) |
