---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0086: Core Artifacts Build on a Laptop

*Date: 2026-11-11*  
*Status: Proposed*  
*Deciders: Hartmut Benz, in the CI/CD delivery-plan grilling session of 2026-11-10/11*  
*Core scope: downstream build systems and release gates are owned by their respective maintainers.*

## Context and Problem Statement

The tender promises a two-layer build: a portable Maven/container layer, with an association's pipeline on top. Today the images
are built only by `az acr build` from `release.sh`. `Dockerfile.acr` exists solely because the ACR scanner rejects
`${KC_VERSION:-…}` in `FROM`, and there is no root Maven wrapper. BDI core will be published for other consortia, who
cannot be asked to run our Azure tooling. The first association, by contrast, has committed to Azure and GitHub.

## Considered Options

### Option 1: All build logic CI-neutral
- **Description**: no Azure or GitHub facility anywhere in the build.
- **Pros**: one rule for everything.
- **Cons**: forbids useful Azure/GitHub facilities for the association without benefiting any adopter.

### Option 2: Laptop invariant for Core artifacts; downstream owners choose their own gates
- **Description**: Core-owned artifacts build on a laptop and use portable build recipes; downstream owners may adopt
  equivalent practices without being governed by Core's CI decision.
- **Pros**: the recipe never becomes cloud-only; the association keeps ACR Tasks, OIDC and GitHub environments.
- **Cons**: one more CI job (on a hosted runner) to keep green.

## Decision Outcome

**Chosen option**: Option 2.

> **Core boundary.** The portable laptop-build invariant applies to artifacts built and published by Core. Marketplace and association recipes, CI services, and deployment workflows described below are current monorepo examples, not requirements imposed by Core.

- **Invariant.** Core-owned artifacts build on a laptop with only JDK 25/Maven and Docker or Rancher Desktop, through a
  documented entry point. The Core build must not require `az`, `gh`, cloud login, or a globally installed Node runtime.
- **Current monorepo example.** The following recipes describe how this repository assembles and deploys the current
  association system; they do not prescribe Marketplace or association-owned build systems.
- **Recipes.**
  - Backend and portals build with Jib (`quarkus-container-image-jib`): multi-arch amd64 + arm64 when pushed, without a Docker
    daemon; a laptop build loads its own architecture into the local daemon. No registry is committed to the build.
  - `${revision}` versioning.
  - Keycloak providers and theme are driven from Maven with pinned Node.
  - **One** Keycloak Dockerfile, with a plain `ARG KC_VERSION` default; `Dockerfile.acr` is removed.
  - Database migrations run from the backend image; there is no separate migrations image. As a deployment
    example, the association's own decision to replace Kustomize with Helm charts runs them as a Helm hook
    Job.
- **Proof (current monorepo example).** A GitHub-hosted job runs the entry point nightly and on build-file changes
  (`pom.xml`, `**/Dockerfile`, `build/**`, `.mvn/**`). Each owner decides how to validate its own artifacts.
- **The association.** May use GitHub Actions marketplace actions, OIDC, ACR Tasks and GitHub environments, but only on the same
  Jib configuration and Dockerfile as the laptop build.
- **Toolbox.** A ci-toolbox image (helm, kubeconform, KubeLinter, trivy, gitver) serves core. For the time being it is
  published as a public GHCR package under `Basic-Data-Infrastructure`.

### Rationale
The invariant keeps Core recipes portable: whatever Core's pipeline automates is what a laptop runs. Downstream owners
choose their own CI and deployment policies without making Core depend on those workflows.

### Consequences
- **Positive**: no cloud-only image recipe; adopters get commands, not our YAML.
- **Negative**: the Jib migration and a root wrapper are up-front work.
- **Neutral**: `az acr build` stays allowed for the association, as one more runner of the same recipe.

## Implementation Plan

1. The root wrapper, Jib, `${revision}`, Keycloak Dockerfile and hosted-runner job describe the current monorepo rollout (COMP-2179); they are not required build steps for every Core adopter.
2. The toolbox image and Core build-command documentation are maintained with Core artifacts.

## Related Documents

- The association's own decision that ASR and Keycloak are separate release units
- [TDR-CORE-0092](TDR-CORE-0092-versioning-and-artifact-contract-after-the-split.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-11-11 | Proposed | From the CI/CD delivery-plan grilling session; recorded under COMP-2178 |
| 2026-12-07 | Proposed | Clarified the Core migration-image contract and identified the association's deployment as an example; no behavior change. |
| 2026-12-08 | Proposed | Scoped the laptop-build invariant to Core artifacts and identified downstream builds and CI as owner-specific examples. |
