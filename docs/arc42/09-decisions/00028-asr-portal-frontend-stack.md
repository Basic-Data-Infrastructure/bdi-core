---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00028: ASR portal frontend stack — Quarkus + Quinoa BFF serving a Vue 3 SPA

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-07-16 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Pending | — |
| BDI Framework Team | Pending | — |

> **Portal-count note (superseded in part, [ADR-00033](00033-split-admin-and-participant-portals-and-realms.md), 2026-09-24).**
> The "One frontend app, path-prefixed surfaces" bullet below is superseded by ADR-00033
> (COMP-951): the admin portal and participant portal become two separate Quinoa
> deployables with two separate Keycloak realms, not route prefixes in one app. Everything
> else here — the Quarkus + Quinoa + Vue 3 + PrimeVue + Tailwind + Pinia + vue-i18n stack,
> the BFF hosting model — is unchanged and applies to both resulting deployables.

## Context and Problem Statement

The ASR needs a real portal frontend, starting with the onboarding admin portal. The
frontend stack was left as an explicit open decision in the
association application's constraints ("Frontend: not yet decided"), with a
React + TypeScript SPA and a server-rendered Quarkus + Qute approach named as candidates.
A UX colleague produces visual designs with Claude Design (framework-neutral HTML
prototypes); the first onboarding-portal design exists in
`asr-participant-portal/design/2026-07-15-onboarding/`.

Requirements shaping the choice:

- Stay close to the preferred stack ([ADR-00002](00002-define-a-preferred-stack.md):
  Quarkus, Keycloak) — uniform CI, deployment, and operational patterns with `asr-service`.
- Secure browser authentication against Keycloak — the BFF pattern chosen in
  [ADR-00027](00027-frontend-auth-bff-via-quarkus-oidc.md) (no browser-held tokens).
- All UIs must support i18n and each association chooses its default locale; en-GB is the first association's example
  ([ADR-00016](00016-language-support-and-documentation-policy.md)), with a translation
  workflow reviewable by non-developers.
- Interactive, wizard- and queue-heavy screens (intake wizard, review queue, evidence
  verdicts) — beyond comfortable server-rendered territory.
- A proven Vue 3 scaffold with the same shape (Quarkus 3 + Quinoa, Vue 3 + TypeScript,
  PrimeVue 4, Tailwind v4, Pinia, Keycloak OIDC) already exists from a prior First8
  project and can be copied.

## Considered Options

### Option 1: Quarkus + Quinoa BFF serving a Vue 3 + TypeScript SPA (PrimeVue 4, Tailwind v4, Pinia, vue-i18n)
- **Description**: A separate `asr-frontend` Quarkus deployable uses the Quinoa extension
  to build and serve a Vue 3 SPA (Vite). The Quarkus side is the confidential OIDC
  client / BFF per ADR-00027 and proxies `/api/*` to `asr-service` with bearer-token
  propagation. UI components from PrimeVue 4 (theme preset derived from the Claude Design
  tokens), utility styling via Tailwind v4, state via Pinia, i18n via vue-i18n v11.
- **Pros**:
  - Stays on the preferred Quarkus stack: one build (`./mvnw verify`), same OIDC,
    container-image, health and deployment machinery as `asr-service`.
  - Realizes ADR-00027's BFF with zero extra services — the frontend deployable *is* the BFF.
  - Proven scaffold exists; team experience with exactly this combination.
  - PrimeVue provides the data-table/wizard/form component depth an admin portal needs.
- **Cons**:
  - Vue talent pool is smaller than React's in the NL market.
  - Two ecosystems (Maven + npm) in one module — mitigated by Quinoa pinning the Node
    toolchain in the build.

### Option 2: React + TypeScript SPA
- **Description**: Standalone React SPA (the candidate named in the constraints), served
  by the same kind of Quarkus BFF or a static host.
- **Pros**: Largest talent pool and ecosystem; also compatible with the BFF pattern.
- **Cons**: No existing scaffold or team experience advantage; component-library and
  theming choices start from zero; no technical advantage over Option 1 for this
  application — the Claude Design exports are framework-neutral HTML, so designer tooling
  favors neither framework.

### Option 3: Server-rendered Quarkus + Qute
- **Description**: Server-side rendered templates inside a Quarkus app.
- **Pros**: Single ecosystem, no SPA toolchain, trivially aligned with ADR-00002.
- **Cons**: Poor fit for the interactive surfaces (multi-step intake wizard, live review
  queue, client-side filtering/tabs); modern admin-portal UX would need heavy JS anyway,
  ending in an ad-hoc hybrid.

## Decision Outcome

**Chosen option**: Option 1 — a separate `asr-frontend` Quarkus + Quinoa deployable
serving a Vue 3 + TypeScript SPA with PrimeVue 4, Tailwind v4, Pinia, and vue-i18n.

The stack table of ADR-00002 is extended with this component (per its "extended over
time" clause).

### Architecture decisions bundled here

- **Separate deployable**: `asr-frontend` is its own application and pod; `asr-service`
  stays a headless API (it has M2M consumers). This *refines the hosting assumption in
  ADR-00027*, which describes `asr-service` itself as the web-app OIDC client: the BFF
  role moves to `asr-frontend`, which authenticates the browser (web-app flow, encrypted
  session cookie) and propagates bearer tokens on the `/api/*` proxy to `asr-service`
  (which stays `application-type=service`). ADR-00027's pattern choice (BFF, no
  browser-held tokens) is unchanged. ADR-00027 should be aligned before acceptance.
- **Login is Keycloak-hosted**, themed via the existing `keycloak-theme/` (Keycloakify)
  to match the portal design. No in-app credential form (would require the deprecated
  password grant).
- **One frontend app, path-prefixed surfaces**: admin portal first (`/admin/*`); the
  public intake wizard and applicant member portal join later as route prefixes in the
  same app, not separate apps. *Superseded in part by [ADR-00033](00033-split-admin-and-participant-portals-and-realms.md)
  (COMP-951) — see the note above.*
- **i18n**: vue-i18n v11 with per-locale JSON catalogs (association-owned default; the first association uses `en-GB` per ADR-00016,
  plus `nl-NL`), centralized (no per-component `<i18n>` blocks) so catalogs round-trip
  through external translation tooling (the PO-editor-style workflow requested in
  ADR-00016's review comments). CI enforces key parity across locale catalogs.
- **Theming**: the Claude Design visual language is translated once into a PrimeVue 4
  theme preset (semantic design tokens); admin portal ships dark-scheme-only until a
  light scheme comes from the design side.
- **UI language follows the glossary** ([ADR-00004](00004-naming-follows-glossary.md)):
  code and types use canonical backend terms (`Rejected`, `ChangesRequested`, …);
  display copy lives only in locale catalogs.

### Rationale

- **Business alignment**: fastest path to a portal stakeholders can see, reusing a
  scaffold and team experience; keeps hiring/handover risk explicit (Vue vs React) as
  the only named trade-off.
- **Technical considerations**: uniformity with ADR-00002 machinery; ADR-00027's BFF
  realized without a new service type; Quinoa gives one artifact and one CI pipeline.
- **Risk assessment**: main risk is designer/implementation drift — addressed by a
  design-token translation step and a component-library sync back to Claude Design
  (workflow, not architecture; see `asr-participant-portal/design/DESIGN-FEEDBACK.md`).
- **Cost/benefit**: no license costs; all named libraries are open source and broadly
  adopted (Vue 3, PrimeVue, Tailwind, Pinia, vue-i18n are each the de-facto standard in
  their slot of the Vue ecosystem).

### Consequences

- **Positive**: portal development decoupled from `asr-service` releases; secure-by-default
  auth; designs become implementable against a stable component library.
- **Negative**: Vue expertise required next to Java/Quarkus; one more deployable to
  operate (Helm/ArgoCD, Keycloak client).
- **Neutral**: the API coupling mechanics (contract-typed mock seam, committed OpenAPI
  snapshot) are a builder-level choice recorded separately in
  [TDR-CORE-0010](tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md).

## Implementation Plan

1. **Phase 1**: scaffold `asr-frontend` from the existing Vue/Quinoa frame (Quarkus
   3.36 / Java 25, pinned Node via Quinoa), path-scoped CI workflow, PrimeVue theme
   preset from the design tokens, i18n catalogs.
2. **Phase 2**: admin portal screens against the contract-typed mock seam (TDR-CORE-0010);
   Playwright flows per [ADR-00023](00023-test-strategy.md) conventions.
3. **Phase 3**: couple the seam to `asr-service` through the BFF proxy (ADR-00027
   wiring); full-stack journeys join `test-automation/`; retire `asr-demo-frontend`
   once it is covered end-to-end; update the constraints document (frontend no longer
   an open decision).

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00002](00002-define-a-preferred-stack.md) — preferred stack (extended with this component)
- [ADR-00016](00016-language-support-and-documentation-policy.md) — i18n mandate, default locale
- [ADR-00027](00027-frontend-auth-bff-via-quarkus-oidc.md) — BFF authentication pattern (hosting refined here)
- [ADR-00004](00004-naming-follows-glossary.md) — naming follows the glossary
- [TDR-CORE-0010](tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md) — contract-typed mock seam / OpenAPI snapshot
- [00017](000017-test-automation-using-playwright-with-typescript.md) / [ADR-00023](00023-test-strategy.md) — test tooling and strategy
- `asr-participant-portal/design/` — versioned Claude Design exports (the visual spec)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-16 | Proposed | Initial proposal |
| 2026-12-08 | Proposed | Clarified that each association chooses its UI locale default; `en-GB` is the first association's implementation example. |
