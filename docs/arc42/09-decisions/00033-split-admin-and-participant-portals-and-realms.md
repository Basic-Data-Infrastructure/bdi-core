---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00033: Split the Admin Portal and Participant Portal into separate deployables and separate Keycloak realms

*Date: 2026-09-24*
*Status: Proposed*
*Deciders: Aliaksei Lizunou*

## Context and Problem Statement

COMP-951 asks, as solution architect, that the admin portal and the participant portal
become separate deployables with their own lifecycle and realm, so that:

- there are separate projects for the participant portal and the admin portal;
- the UX design (which already treats them as isolated) is matched in the implementation;
- there are separate login pages, so it is visibly clear — e.g. in a demo — whether someone
  is signing in as an association admin or as a participant;
- there are separate Keycloak realms, so users can have a different source, different
  constraints, and a different lifecycle per audience;
- a natural person who is both an association admin and a participant ends up with two
  distinct identities, one per realm.

This is a reversal of the currently-Proposed [ADR-00028](00028-asr-portal-frontend-stack.md),
which deliberately chose **one** `asr-frontend` deployable with path-prefixed surfaces
(`/admin/*` today; the member/participant self-service surface "joins later as a route
prefix in the same app, not a separate app") and **one** Keycloak realm, with admin vs.
participant modeled as a role distinction (`association-admin` vs. `requestor`) rather than
a realm distinction. It also narrows one strand of
[ADR-00027 Amendment 1](00027-frontend-auth-bff-via-quarkus-oidc.md#amendment-1-2026-08-03-comp-249-applicant-session)
(COMP-249), which rejected a second Keycloak client/realm for the *applicant* audience as
"only nominal blast-radius separation... at the cost of a duplicated client lifecycle." That
rejection was scoped to applicant vs. admin *inside one realm*; it did not evaluate the
admin-vs-participant boundary COMP-951 now asks for, and does not by itself settle this
question.

The target-state repository plan already sketches the shape of this split — see
`docs/target-repository-plan.md` §2.2 ("Portal Decoupling Strategy", "as established in
COMP-951": separate source trees, an Admin Realm and a Participant Realm, independent OCI
images, a shared `@bdi/core-ui` library) — but that document is explicit that *"a final
decision on the split has not yet been made"* at the ADR tier, and its scope (a possible
future multi-repository/Eclipse Foundation layering, Scenarios A/B/C) is much larger than
what COMP-951 asks for today. This ADR settles only the portal/realm split; it does not
decide the multi-repository question.

Related prior decisions:

- [ADR-00003](00003-separate-users-and-participants.md) — **User** (a Keycloak-backed
  identity) is already modeled separately from **Participant** (the organization); this ADR
  does not change that model, it changes how many realms a **User**'s Keycloak account can
  live in.
- [ADR-00031](00031-onboarding-approval-promotes-to-participant.md) — onboarding approval
  promotes an applicant to a **Participant**; the applicant and the eventual participant stay
  the *same* identity throughout that lifecycle, so the "Participant Portal" side of this
  split must cover both the applicant journey and the post-approval participant journey
  under one realm — it is the **admin** boundary that is new, not a third split.
- `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` "Portal frontend" section (`[candidate]` glossary entries) currently
  documents the single-app model and calls the applicant/participant surface the "Member
  portal", not "Participant portal" — COMP-951 uses "Participant Portal". Reconciling that
  naming is a documentation follow-up (see Consequences), not part of this decision.

## Considered Options

### Option 1: Status quo — one deployable, one realm, role-based separation
- **Description**: Keep `asr-frontend` as the single Quinoa/Vue deployable and the `quarkus`
  Keycloak realm as the single realm, exactly as ADR-00028/ADR-00027 describe today, relying
  on `association-admin` vs. `requestor` roles and route guards to separate the two
  audiences.
- **Pros**: Nothing to build; already working; one Keycloak client, one login theme, one CI
  pipeline.
- **Cons**: Fails every COMP-951 acceptance criterion — not separate projects, not separate
  deployables/lifecycles, no visibly distinct login page per audience, no realm-level
  isolation of source/constraints/lifecycle, and a dual-role person has only one identity.
  Rejected — this is exactly what COMP-951 was filed to change.

### Option 2: Split deployables and realms now, inside the current monorepo (chosen)
- **Description**: Replace the single `asr-frontend` module with two Quinoa/Vue Quarkus
  deployables — an admin-portal app (`/admin/*` today) and a participant-portal app (the
  applicant intake/edit journey plus the post-approval participant self-service journey) —
  each its own Maven module, OCI image, and confidential OIDC (`web-app`) client per
  ADR-00027's BFF pattern. Split the single `quarkus` Keycloak realm into two realms (working
  names: an **Admin Realm** for `association-admin` staff, and a **Participant Realm** for
  applicants/requestors, participants, org representatives, and the existing Keycloak
  Organizations-feature per-org clients and eHerkenning step-up tenant). Give each realm its
  own Keycloakify login theme variant so the two login pages are visibly distinct. `asr-service`
  stays the single headless resource server behind both (`application-type=service`), validating
  bearer tokens issued by either realm via per-realm issuer/JWK configuration — it does not need
  to be split, since COMP-951 asks only about the portals.
- **Pros**: Satisfies all five acceptance criteria directly; realm isolation gives each
  audience its own account source, password/MFA policy, and lifecycle without touching the
  other; a person who is both an admin and a participant naturally ends up with two Keycloak
  accounts (one per realm), matching the acceptance criterion instead of requiring extra work
  to force it; incremental — does not require the larger multi-repository/Eclipse Foundation
  restructuring (`docs/target-repository-plan.md` Scenarios A/B/C) to land first, and does not
  block it either, since a shared internal UI/i18n/API-client module here is a natural
  precursor to the `@bdi/core-ui` package that plan describes.
- **Cons**: Doubles the number of frontend deployables to build, test, and operate (two Maven
  modules, two OCI images, two Helm/ArgoCD entries, two OIDC clients, two login themes) before
  any of the larger repository-layering work happens; the applicant's anonymous-intake and
  authenticated-edit flows (ADR-00027 Amendment 1) move from `asr-frontend` into the new
  participant-portal deployable, so that amendment's proxy-resource design must be carried
  over rather than rebuilt from scratch; shared Vue components/business logic must be actively
  extracted into a shared module to avoid the two portals drifting apart, since they are no
  longer one codebase by construction; no built-in SSO between the two realms — a dual-role
  person must sign in twice, once per portal, which is the acceptance criterion but is also a
  real UX cost worth naming.

### Option 3: Split realms only, keep one frontend deployable
- **Description**: Keep a single `asr-frontend` app but point it at two Keycloak realms
  depending on route (`/admin/*` against the Admin Realm, everything else against the
  Participant Realm), with realm-specific login themes.
- **Pros**: Gets the separate-realms and separate-login-page criteria without doubling the
  number of frontend deployables.
- **Cons**: Fails the "separate projects"/"separate deployables... own lifecycle" criterion
  outright — COMP-951 explicitly asks for this. Also awkward under the BFF pattern this
  project already committed to (ADR-00027): a single Quarkus OIDC `web-app` client is
  configured against one realm; serving two realms from one deployable means either a second
  named OIDC tenant (as ADR-00027 Amendment 1 already does for the eHerkenning step-up,
  scoped to a path) carrying full session/role semantics for a whole audience rather than one
  action, or running two OIDC clients in the same process — both add real complexity in
  exchange for none of the deployable-independence COMP-951 asks for. Rejected.

## Decision Outcome

**Chosen option**: Option 2 — split into two frontend deployables (admin portal,
participant portal) and two Keycloak realms (Admin Realm, Participant Realm), each with its
own login theme variant, inside the current monorepo. `asr-service` remains one shared,
headless resource server behind both realms.

> **Core boundary.** The reusable decision is the separation of administration and participant trust/session boundaries and the use of distinct portal assemblies. Realm names, hostnames, Keycloak clients, deployment manifests, and module paths below are the current implementation example of the first association application; Core adopters choose their own deployment identifiers and configuration.

### Decision details

These settle the open points Option 2 leaves; the implementation follows them.

1. **Realm names (current association example).** The **Participant Realm** is `asr-participant` and the **Admin Realm** is
   `asr-admin`. The Participant Realm kept the realm `quarkus` unchanged through the split and was
   renamed afterwards (COMP-2124): the name is the issuer and token endpoint every external client
   sees, and `quarkus` names the framework, not the register. The deployed environments take the
   new realm by a Keycloak reset, which deletes the retired `quarkus` realm.
2. **Module names.** `asr-frontend` is renamed `asr-participant-portal`; the new module is
   `asr-admin-portal`. Each is a confidential `web-app` BFF client of its own realm (ADR-00027):
   `asr-frontend` in `quarkus`, `asr-admin-portal` in `asr-admin`. The rename is the source
   module's only. What is deployed keeps the name `asr-frontend`: the Keycloak client id, its
   vaulted secrets, the image and the Kubernetes Deployment/Service. Renaming those would
   rotate secrets and replace a running Deployment for no behavioural gain, so it waits for
   the realm rename.
3. **One host per portal.** On preview the admin portal gets its own subdomain
   (`asr-admin.preview.<association-domain>`, a sibling of `asr.preview.…` so the existing
   `*.preview.<association-domain>` wildcard certificate covers it); locally it listens on `:8082` next to the participant
   portal's `:8081`. Two BFFs behind path prefixes on one origin are *rejected*: their session
   cookies would share one origin, kept apart only by path scoping, and the ingress would have to
   route SPA deep links by prefix.
4. **Shared frontend code is one source tree, not a copy.** Code both portals use (the API
   seam and generated types, the auth store, shared components and lib, theme preset, i18n)
   lives in `bdi-core/portal-shared/` — the precursor to `@bdi/core-ui` in
   `docs/target-repository-plan.md`. It is not a separately built npm package: each portal
   compiles it through an `@/` *overlay* (a portal's own `src/x` first, else
   `bdi-core/portal-shared/src/x`), so moving a file between the trees rewrites no import, and bare
   packages resolve from the compiling portal's `node_modules`, one copy each. A package with its
   own `node_modules`, or an npm workspace, is *rejected* for now: each portal's Quinoa build
   installs dependencies in its own webui directory, and a second copy of Vue or Pinia breaks at
   runtime. Copying the code into both modules is *rejected* as the drift the Risk assessment
   names. Two things are the exception, because tooling cannot share them from one place: the
   stylesheet (Tailwind resolves its package imports relative to the file) and the BFF Java
   (an IDE cannot give one source root to two modules). Each portal keeps an identical copy of
   those, and a test fails the build on any difference. Mechanism and rules:
   `bdi-core/portal-shared/README.md`.
5. **`asr-service` is multi-issuer, and admin authority is bound to the realm.** A second OIDC
   tenant, `admin`, is resolved by the token's issuer. Every endpoint that requires
   `association-admin` additionally requires the `admin` tenant, through one
   `SecurityIdentityAugmentor` (`AdminRealmRoleBinding`) that removes the role from any identity
   another tenant authenticated — so every `@RolesAllowed` and `hasRole` check inherits the binding
   without being touched, and a Participant Realm token can never act as an administrator, even
   one that carries a stray `association-admin` role.
6. **Keycloak Admin API ownership.** Organizations, applicant user provisioning, the
   `requestor` role and system (M2M) clients all belong to the Participant Realm, which is where
   `asr-service`'s admin client keeps pointing. Only `MeResource`'s own-profile update follows
   the caller's realm.
7. **The COMP-673 stale-organization-claim risk stays dormant.** It needs a *second
   interactive client in one realm*; after the split each realm still has exactly one.
8. **Guards paint first in both portals** (COMP-1090, COMP-1093, COMP-1094). No router guard
   awaits an identity or store load before its navigation resolves. What the single-app model
   needed and the split makes dead is not carried over: the admin arm of the post-login landing
   and navigation in the participant portal, and the route-level role gate in the admin portal.
   The Admin Realm grants `association-admin` per account, not as a default role, so an Admin
   Realm account without it can still sign in; the admin portal's shell shows such a caller a
   no-access card with sign-out instead of the routed screens, which `asr-service` would refuse
   anyway.

### Rationale

- **Business alignment**: matches every COMP-951 acceptance criterion directly, including the
  demo-visibility requirement (distinct login pages) and the two-distinct-identities
  requirement (a structural consequence of separate realms, not something bolted on).
- **Technical considerations**: builds on the BFF pattern already chosen in ADR-00027 (each
  new deployable is again a confidential `web-app` OIDC client) and the stack already chosen
  in ADR-00028 (Quarkus + Quinoa + Vue 3 + PrimeVue + Tailwind + Pinia + vue-i18n) — only the
  *portal count* and *realm count* change, not the underlying technology.
- **Risk assessment**: the main risk is UI/logic drift between two now-independent codebases;
  mitigated by extracting shared Vue components, the Pinia auth/session store shape, PrimeVue
  theme preset, and i18n catalog tooling into one internal shared module before or alongside
  the split, rather than copy-pasting `asr-frontend`'s current contents twice.
- **Cost/benefit**: doubling deployables has real operational cost (two OCI images, two
  Keycloak clients, two Helm/ArgoCD entries), but it is the cost COMP-951 explicitly asks the
  team to accept in exchange for independent lifecycle, independent realm policy, and demo
  clarity.

### Consequences

- **Positive**: admin portal and participant portal can now release, scale, and evolve on
  independent schedules; each realm can carry different password/MFA/session-lifetime
  policy without affecting the other; a dual-role person genuinely has two distinct
  identities, closing the ambiguity the single-realm model had; the applicant-to-participant
  identity continuity from ADR-00031 is preserved, since both stay inside the Participant
  Realm.
- **Negative**: no SSO between the two realms out of the box — a dual-role person signs in
  twice; two OIDC clients and two login themes to keep in sync with Keycloak/Keycloakify
  upgrades; two CI/build/deploy pipelines instead of one; the shared-component extraction is
  new work with no COMP-951 acceptance criterion of its own, so it is easy to under-scope.
- **Neutral**: `asr-service` is unaffected in shape (still one headless resource server); it
  only needs to accept bearer tokens from two issuers instead of one. The multi-repository
  question in `docs/target-repository-plan.md` (Scenarios A/B/C) remains open and is not
  decided here. `bdi-core/docs/arc42/12-glossary/GLOSSARY.md`'s "Member portal" glossary entry and ADR-00028's "one
  frontend app" bullet become stale and need a documentation follow-up (see Implementation
  Plan).

## Implementation Plan

The following phases record the first association's current rollout; they are illustrative and do not prescribe names or deployment manifests for other Core adopters.

1. **Phase 1 — realms**: split `asr-service/src/dev-services/keycloak/asr-participant-realm.json`
   into an Admin Realm and a Participant Realm dev-services config; move the Keycloak
   Organizations-feature per-org clients and the eHerkenning step-up tenant
   (ADR-00027 Amendment 1) into the Participant Realm; keep `asr-service` validating bearer
   tokens from both issuers.
2. **Phase 2 — shared frontend module**: extract the Vue components, Pinia auth/session
   store shape, PrimeVue theme preset, and i18n tooling that both portals need out of the
   current `asr-frontend` into one internal shared module (precursor to the future
   `@bdi/core-ui` package named in `docs/target-repository-plan.md`).
3. **Phase 3 — two deployables**: create the admin-portal and participant-portal Quinoa
   modules from that shared base; move `/admin/*` views/guards into the admin-portal module;
   move the applicant intake/edit journey (public intake, `/my-requests`, the anonymous and
   authenticated proxy resources from ADR-00027 Amendment 1) plus the participant
   self-service views into the participant-portal module; retire the single `asr-frontend`
   module once both are covered end-to-end.
4. **Phase 4 — login themes and deploy wiring**: split `keycloak-theme/` into an admin
   login-theme variant and a participant login-theme variant (or per-client page variants
   within one Keycloakify build); update the root aggregator `pom.xml` module list,
   Helm/ArgoCD configs, and `infrastructure/` deploy scripts for two OCI images instead of
   one.
5. **Phase 5 — documentation follow-up**: update `bdi-core/docs/arc42/12-glossary/GLOSSARY.md`'s "Portal frontend"
   glossary section (rename/adjust "Member portal" to line up with COMP-951's "Participant
   portal" naming, or record the intentional difference) and add the superseding cross-link
   ADR-00028's "one frontend app" bullet needs.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00028](00028-asr-portal-frontend-stack.md) — current single-deployable/single-realm
  stack decision; its "one frontend app, path-prefixed surfaces" bullet is superseded by this
  ADR for the admin/participant boundary. The rest of ADR-00028 (Quarkus + Quinoa + Vue 3 +
  PrimeVue + Tailwind + Pinia + vue-i18n, BFF-hosted) is unchanged and applies to both new
  deployables.
- [ADR-00027](00027-frontend-auth-bff-via-quarkus-oidc.md) — BFF authentication pattern
  each new deployable reuses; Amendment 1's "no second client/realm" reasoning is narrowed by
  this ADR to the applicant-vs-admin boundary it actually evaluated, not the admin-vs-
  participant boundary decided here.
- [ADR-00003](00003-separate-users-and-participants.md) — User/Participant separation this
  ADR builds on.
- [ADR-00031](00031-onboarding-approval-promotes-to-participant.md) — applicant→participant
  identity continuity, preserved inside the Participant Realm.
- [ADR-00002](00002-define-a-preferred-stack.md) — preferred stack, unchanged.
- `docs/target-repository-plan.md` §2.2 and `docs/target-repository-presentation.md` §4 —
  forward-looking target-state sketch this ADR partially formalizes (portal/realm split
  only, not the multi-repository question).
- `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — "Portal frontend" glossary section, due a follow-up update.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-24 | Proposed | Initial proposal (COMP-951) |
| 2026-09-29 | Proposed | Decision details added: realm and module names, hosts, shared package, issuer-bound admin authority (COMP-951) |
| 2026-09-29 | Proposed | Implemented on the COMP-951 branch: phases 1–5 (realms and issuer binding, `portal-shared`, both portals, login themes, preview wiring). Outstanding: renaming the `quarkus` realm and the deployed `asr-frontend` names, and the preview DNS record for the admin host |
| 2026-10-13 | Proposed | Decision 3 wording: the one-origin rejection no longer cites `__Host-` cookies, which ADR-00027 Amendment 3 dropped (COMP-1487) |
| 2026-11-10 | Proposed | Decision 1: the Participant Realm `quarkus` is renamed `asr-participant` (COMP-2124) |
| 2026-12-08 | Proposed | Clarified that realm names, hostnames, and deployment wiring in this Core record are association examples. |
