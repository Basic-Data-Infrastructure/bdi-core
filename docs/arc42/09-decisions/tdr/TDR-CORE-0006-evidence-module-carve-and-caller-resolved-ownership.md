---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0006: Evidence module carve, caller-resolved ownership, and the two-graph boundary

*Date: 2026-07-06*  
*Status: Proposed*  
*Deciders: Hartmut Benz*

## Context and Problem Statement

ADR-00022 (module seam pattern) declared the target: each business package under
`org.bdinetwork.asr` exposes a small seam (root interface + `dto` + `exceptions`
+ published `entity`) and hides everything else behind `internal..`, enforced by
`ModuleBoundaryTest`. Audit was the pilot (Phase 1). COMP-146's roll-out
(Phase 3) had to take the pattern into the harder territory the pilot did not
exercise: **two mutually-referencing domains that share one database** —
onboarding and evidence.

The concrete situation the builder faces:

- Evidence (control-verification results, KvK/eHerkenning/document checks) hung
  off `model.LegalEntityIdentifier` as a naked `@OneToMany getEvidences()`, with
  an `EvidenceRepository` in the layer-first `repository` parking package. There
  was no evidence *module* — recording and reading evidence was scattered, and a
  sibling module could reach any of it.
- Onboarding needs evidence: the request read view embeds per-identifier
  evidence and the back-office review screen shows a control-evidence summary.
- Evidence needs onboarding *data*: an `Evidence` links to a
  `LegalEntityIdentifier`, which links back to the owning `OnboardingRequest`;
  the repository navigates `legalEntityIdentifier.onboardingRequest` to scope
  queries to a request.

That is a **two-way relationship**. Naively modelled it is a cycle, which the
seam pattern forbids. Three builder-level questions fall out and are hard to
reverse once the packages are cut:

1. **Where does authorization live** when onboarding drives evidence — does the
   evidence seam re-check who owns the request (and thus call back into
   onboarding behavior, closing a behavior cycle)?
2. **Where does `Actor` live** — it was an onboarding type, but evidence (and
   audit) also need the acting identity.
3. **How is the two-way onboarding↔evidence relationship legal** under a
   cycle-forbidding boundary rule, and **how much of it can actually be
   enforced today** given the `model` parking package still sits in the middle?

## Considered Options

### Option 1: Leave evidence in the parking packages, no module

- **Description**: keep `getEvidences()` on the `model` entity and the repository
  in `repository`; skip the carve.
- **Pros**: no work.
- **Cons**: evidence has no seam, so onboarding (and marketplace satellites)
  reach evidence persistence directly; the entity-leak class of coupling the ADR
  exists to kill stays open; Phase 3 never advances for the domain that needs it
  most.

### Option 2: Carve evidence, but let the evidence seam resolve ownership

- **Description**: give the evidence seam authorization-aware methods —
  `listEvidence(requestId, actor)` — that load the request, check the caller owns
  it, then return evidence.
- **Pros**: one call from the resource; evidence looks self-contained.
- **Cons**: the evidence module must know onboarding's ownership model
  (`actor.sub == request.applicantUserId`) and call onboarding behavior to load
  and check the request — a **behavior** dependency evidence→onboarding. Combined
  with onboarding→evidence (it already drives evidence), that is a real
  **behavior-graph cycle** — exactly what the boundary rule must reject. It also
  duplicates the ownership guard that ADR-00012's transition shell already owns.

### Option 3: Carve evidence with a **caller-resolved** seam (chosen)

- **Description**: carve `org.bdinetwork.asr.evidence` with the ADR-00022 zones
  (`root` seam / `dto` / `entity` / `exceptions` / `internal` /
  `internal.persistence`). The seam takes **already-resolved context**:
  `record(LegalEntityIdentifier, NewEvidence)`,
  `listEvidence(LegalEntityIdentifier)`,
  `evidenceDetailsFor(requestId)` — never `(requestId, actor)`. Ownership and
  authorization stay in onboarding's resource/shell, which resolve the owning
  request and the target `LegalEntityIdentifier` *before* calling the evidence
  seam. Evidence imports **zero onboarding behavior**. `Actor` moves to a shared
  `org.bdinetwork.asr.common`. The onboarding↔evidence two-way relationship is
  legalised by the **two-graph** boundary model (ADR-00022 Amendment 1):
  onboarding→evidence is a *behavior* edge, evidence→onboarding is a *data* edge
  (evidence entities `@ManyToOne` into `onboarding.entity`), and the two graphs
  are judged for cycles independently.
- **Pros**: evidence stays a leaf of the behavior graph — no behavior cycle;
  ownership stays in one place (onboarding), not duplicated; the seam signature
  documents its own contract ("give me the resolved identifier, I don't do
  auth"); `Actor` is reusable without either module depending on the other.
- **Cons**: callers must resolve context first (a small ceremony); the *data*
  graph does still cycle today through the `model` parking package, so the data
  cycle rule cannot be turned on yet (see enforcement status below).

## Decision Outcome

**Chosen option**: Option 3 — a caller-resolved evidence seam, `Actor` promoted
to `common`, and the two-way relationship legalised by the two-graph model with
enforcement staged.

### Rationale

**The caller-resolves-ownership rule is the crux.** Authorization is an
onboarding concern: it is onboarding that knows a request has an owner
(`applicantUserId`) and what roles may act on it (ADR-00012's two-layer
authorization — coarse `@RolesAllowed` at the resource, data-dependent ownership
guard in the transition shell). If the evidence seam re-derived that, it would
have to depend on onboarding behavior, and evidence→onboarding(behavior) +
onboarding→evidence(behavior) is a cycle. Keeping the seam *context-taking* —
`listEvidence(LegalEntityIdentifier)` rather than `listEvidence(requestId,
actor)` — pushes resolution and authorization to the one module that owns them
and leaves evidence a clean downstream leaf. The seam's own javadoc states the
contract: it takes resolved context and "imports zero onboarding behavior".

**`Actor` belongs in `common`, not onboarding.** `Actor` (the authenticated
identity that performed an action, ADR-00003 / GLOSSARY.md) is needed by
onboarding *and* evidence *and* audit. Had it stayed in onboarding, evidence's
`transition(requestId, evidenceId, action, Actor)` seam method would drag a
behavior dependency evidence→onboarding for a value type. Promoting it to
`org.bdinetwork.asr.common` (a shared, dependency-free home) lets every module
name the acting identity without pointing at another module.

**Two graphs, staged enforcement.** ADR-00022 Amendment 1 splits cross-module
dependencies into a **data graph** (edges into `M.entity..`) and a **behavior
graph** (edges into a module root, `dto`, `exceptions`), each cycle-checked
independently. That is what makes the onboarding↔evidence pair legal: the two
edges point in opposite directions but live in different graphs. The honest
status on the ground:

- **Behavior graph: ENFORCED.** `ModuleBoundaryTest.behaviorGraphIsCycleFree` is
  an active `@ArchTest`. Because evidence takes resolved context and calls no
  onboarding behavior, the behavior graph is acyclic and stays enforced.
- **Data graph: IMPLEMENTED BUT DEFERRED.** The live code still has a real
  data-zone cycle `onboarding → evidence → onboarding`, routed through the
  `model` parking package: `onboarding.dto.OnboardingReqResp` reads
  `evidence.entity.Evidence` (because `model.LegalEntityIdentifier.getEvidences()`
  hands back evidence entities), while `EvidenceRepository` navigates
  `legalEntityIdentifier.onboardingRequest` into `onboarding.entity`. Each edge
  is an individually-legal published-entity read; together they cycle the data
  graph. The rule exists as a non-`@ArchTest` method
  (`dataGraphCycleForFutureEnforcement`) plus a **tripwire** test
  (`dataGraphEnforcementRemainsDeferred`) that pins the deferred state and starts
  failing — the signal to promote the method to `@ArchTest` — the moment the
  cycle is gone. Closing it requires dissolving the `model` parking package
  (ADR-00022 Phase 3), a production migration tracked on **GitHub issue #159**.

### Consequences

- **Positive**: evidence is a real module with an enforced seam; ownership is not
  duplicated; the behavior graph is provably acyclic and enforced; `Actor` is a
  reusable value type; the deferred data rule is *code, not a TODO* — its
  detection machinery is unit-tested and a tripwire announces when it can be
  turned on.
- **Negative**: callers carry a resolve-then-call ceremony; the boundary is only
  *partially* enforced (behavior yes, data no) until `model` dissolves, so a new
  data-zone cycle among the still-hybrid packages would not be caught yet.
- **Neutral**: the published-entity zone widens the seam (a published entity's
  whole public surface is reachable); write-discipline on published entities
  rests on review plus a possible later ArchUnit rule (ADR-00022 Amendment 1).

## Implementation Plan

1. **Phase 1 (done, this chain)**: characterize onboarding+evidence behavior over
   HTTP (#160); promote `Actor` to `org.bdinetwork.asr.common` (#161); add the
   `legal_entity_identifier → onboarding_request` FK (#162); carve
   `org.bdinetwork.asr.evidence` with seam zones (#163); zone onboarding into
   `seam/rest/internal/entity` (#164); upgrade `ModuleBoundaryTest` to the
   two-graph model with the behavior rule enforced and the data rule deferred +
   tripwired (#165).
2. **Phase 2 (future)**: dissolve the `model` parking package into each owning
   module's `internal.persistence` (in particular remove
   `LegalEntityIdentifier.getEvidences()` so `onboarding.dto` no longer reads
   `evidence.entity`), breaking the data-zone cycle — tracked on GitHub #159.
3. **Phase 3 (future)**: promote `dataGraphCycleForFutureEnforcement` to an
   `@ArchTest` (the tripwire `dataGraphEnforcementRemainsDeferred` fails when the
   cycle is gone, cueing the flip) so the data graph is enforced exactly as the
   behavior graph is today.

## Related Documents

- [ADR-00022: Module seam pattern](../00022-module-seam-pattern.md)
  — the pattern this TDR rolls out; Amendment 1 defines the `entity/` zone and
  the two-graph cycle model.
- [ADR-00012: Onboarding-request lifecycle transition seam](../00012-onboarding-request-lifecycle-transition-seam.md)
  — owns the ownership/authorization guard the evidence seam deliberately does
  *not* duplicate.
- [ADR-00014: Claim verification provider seam and eHerkenning](../00014-claim-verification-provider-seam-and-eherkenning.md)
  — the control-evidence attestations the evidence module records and summarizes.
- [ADR-00003: Separate users and participants](../00003-separate-users-and-participants.md)
  — Keycloak owns identity; the basis for `Actor` being a `sub`.
- [TDR-CORE-0005: Audit payload serialization](TDR-CORE-0005-audit-payload-is-mapper-serialized-free-form-representation.md)
  — the evidence seam's `StatusChange` payload is serialized through the audit
  seam per this TDR.
- [SPI & Seam Architecture (as-built)](../../05-building-blocks/bdi-spi-seam-architecture.md)
  — living diagram of the modules and their edges.
- `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — "Evidence", "Control evidence" and "Actor" glossary
  candidates.
- GitHub issue #159 — dissolve the `model` parking package (unblocks data-graph
  enforcement).

## Status History

| Date       | Status   | Notes            |
|------------|----------|------------------|
| 2026-07-06 | Proposed | Initial proposal |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
