---
owner: CORE
lastUpdate: 2026-12-14
status: Proposed
---

# TDR-CORE-0092: Versioning and the Artifact Contract After the Repository Split

*Date: 2026-11-11*  
*Status: Proposed — candidate for promotion to an ADR by the PO*  
*Deciders: Hartmut Benz, in the CI/CD delivery-plan grilling session of 2026-11-10/11*

## Context and Problem Statement

The monorepo will be split into `bdi-core` (public), `bdi-marketplace`, the association's assembly repository, its deployment repositories (non-production and production) and an
infrastructure repository. Today every module shares `1.0.0-SNAPSHOT` and builds together, so nothing has to say which
versions fit together. After the split, versions in different repositories must be kept in step deliberately, and
no record yet says how core artifacts are published. The commitment this makes to adopters is board-level, which is
why the PO should decide whether it becomes an ADR.

## Considered Options

### Option 1: Lock-step versions across all repositories
- **Cons**: forces a release of everything for any change; hides real compatibility.

### Option 2: Independent SemVer per artifact, consumed only as releases
- **Pros**: each repository releases on its own cadence; compatibility is tested where it is consumed.

## Decision Outcome

**Chosen option**: Option 2.

The Core contract is SemVer, consumed across repositories as published versions rather than SNAPSHOTs on `main`,
with the Core publication and version rules below. BDI Core and BDI Marketplace share one version, and when a
version is published is decided in [TDR-CORE-0116](TDR-CORE-0116-release-candidates-and-po-approved-releases.md). The association's release units, image tags, chart release details
and digest promotion shown here are deployment-specific examples, not requirements on every Core adopter.

| Thing | Version | Source |
|---|---|---|
| bdi-core artifacts | a candidate `x.y.z-rc.n` on merge to `main`; a public `x.y.z` only after PO approval ([TDR-CORE-0116](TDR-CORE-0116-release-candidates-and-po-approved-releases.md)) | `x.y.z` from `scripts/publish/next-version.sh`, the release tags and the Conventional Commits since the latest; `./mvnw deploy -Drevision=…` to GitHub Packages |
| Association ASR and Keycloak release units (association example) | SemVer per unit | the `tst/<unit>/<semver>` tag (the association's own GitOps promotion-by-digest decision) |
| Association ASR images (association example) | immutable `sha-<12>` on every main build, plus `<semver>` on release; the Keycloak image is tagged `<upstream>-<unit semver>` (`26.8.2-1.3.0`) | Jib / the image build; **deployed by digest** |
| Association ASR charts (association example) | `version` is the unit's SemVer with no build metadata; `appVersion` is the upstream application version (Keycloak for `bdi-keycloak`) | the unit's release tag (the association's own separate-release-units decision) |

- **Every published version is a public `x.y.z` or a candidate `x.y.z-rc.n`** ([TDR-CORE-0116](TDR-CORE-0116-release-candidates-and-po-approved-releases.md)). No other prerelease part, no
  build metadata and no SNAPSHOT is ever published. `1.0.0-SNAPSHOT` stays the fallback version in the source.
- **No SNAPSHOT dependency across repositories on `main`.**
- **No SemVer build metadata (`+…`) in any version.** Registries reject `+` in tags and Helm rewrites it to `_` for
  OCI, so one version would need three spellings. SemVer also ignores build metadata for precedence. An upstream
  version travels in `appVersion` and in the image tag instead.
- Each adopter's CI validates compatibility with the Core, Marketplace and chart releases it consumes. The association's
  release and upgrade flow is an example, not a Core requirement.
- **A pull request publishes no version.** A change that spans Core and an adopter merges in Core first: the Core
  pull request merges and Core publishes a candidate `x.y.z-rc.n`, then the adopter pull request moves to that
  candidate and its CI tests the pair. Until then, the developer builds both together locally against a sibling Core
  checkout. An adopter's public release is built on a public Core version, never on a candidate ([TDR-CORE-0116](TDR-CORE-0116-release-candidates-and-po-approved-releases.md)). The association's concrete cross-repository flow (its own package-mapping and module-boundaries decision) is an
  example, not the source of this Core contract.
- **Core requirement for every adopter:** OCI labels and the embedded SBOM record the exact Core and Marketplace artifact
  versions present inside each image. The association's image tag and chart conventions in the table are deployment-specific examples.
- OpenAPI contract tests run between the portals, the backend and Keycloak.

### Consequences
- **Positive**: adopters consume releases with a stated contract; they learn of a breaking Core change in a PR, not
  in production.
- **Negative**: one more release step per core change that an association needs.

## Related Documents

- [TDR-CORE-0086](TDR-CORE-0086-every-image-builds-on-a-laptop.md)
- [TDR-CORE-0116](TDR-CORE-0116-release-candidates-and-po-approved-releases.md): release candidates, PO-approved public versions and the shared Core and Marketplace version
- Association release-unit example: the association's own decision that ASR and Keycloak are separate release units

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-11-11 | Proposed | From the CI/CD delivery-plan grilling session; recorded under COMP-2178 |
| 2026-11-12 | Proposed | Chart `version`/`appVersion` rule, the Keycloak image-tag form, and no build metadata in versions |
| 2026-12-07 | Proposed | Release first: every published version is plain `x.y.z`, and a pull request publishes none; pull-request prereleases dropped (COMP-2488) |
| 2026-12-07 | Proposed | Clarified the Core version and artifact contract and labeled the association's release and deployment details as examples; no behavior change. |
| 2026-12-07 | Proposed | Clarified that per-image Core/Marketplace SBOM provenance applies to every adopter, as confirmed during COMP-333 review. |
| 2026-12-10 | Proposed | The `bdi-asr` and `bdi-keycloak` charts are no longer `bdi-core` artifacts: they move to the association's assembly repository (COMP-2445) |
| 2026-12-14 | Proposed | Amended by TDR-CORE-0116 (COMP-2607): candidates `x.y.z-rc.n` on merge and public versions only after PO approval replace the release on every merge and the ban on prereleases; BDI Core and BDI Marketplace share one version |
