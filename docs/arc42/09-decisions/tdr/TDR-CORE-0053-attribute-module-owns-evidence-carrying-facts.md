---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0053: An `attribute` module owns evidence-carrying facts; participant and onboarding compose them

*Date: 2026-09-10*
*Status: Proposed*
*Deciders: Hartmut Benz, Arjan Lamers*

## Context and Problem Statement

Dissolving the `model`/`repository` parking packages (COMP-773) is blocked. Five trial moves performed in
throwaway worktrees on 2026-09-10 (COMP-1027…1032) measured the cost of each slice against the real ArchUnit
suites, and three of the six could not be made green:

- The data graph has **1** cycle today, `evidence <-> onboarding`.
- Publishing `Participant` and `LegalEntityIdentifier` into a `participant` module turns `evidence`,
  `onboarding` and `participant` into a complete triangle — all six directed edges, **5** simple cycles.

The coupling is not created by the move. It is invisible today only because `model` belongs to no module, so
`ModuleBoundaryTest.owningModule` returns null for it and neither direction is counted.

Two fixes that sound right were measured and are provably worthless on their own: deleting the
`Participant → onboarding` back-reference produces a byte-identical failure message, and dropping
`LegalEntityIdentifier.getEvidences()` removes zero cycles. An edge exists because a module *mentions* a type,
so removing one field among several changes nothing.

Three mechanisms carry the cycles, and they turned out to be one defect in three costumes — an evidence-carrying
fact that no module owns:

1. **`ParticipantAdmission.admit(OnboardingRequest, Actor) -> Participant`** (ADR-00031 §2). The participant
   module's only seam verb takes an onboarding entity and returns a participant entity.
2. **`Evidence` fakes a polymorphic association with three nullable `@ManyToOne` columns** —
   `legalEntityIdentifier`, `termsAndConditionsSignature`, `onboardingDecisionAttribute` — because
   `AttributeWithEvidence` is a plain interface, which JPA cannot target. So `evidence` must name a concrete
   type in every module that owns an attribute kind. This is a cycle *generator*: every future attribute kind
   in a new module adds another `evidence -> <module>` edge.
3. **`ParticipantProfileAssembler` renders the participant's own live profile from an onboarding-owned type**,
   via `decisionAttributes.findTermsAndConditionsSignedForParticipant(participantId)` — an onboarding entity
   with a participant-keyed finder. ADR-00031 §6 forbids the obvious fix (participant calling onboarding's
   behaviour seam) because `onboarding -> participant` behaviour already exists; that is why COMP-1028 fails as
   written.

Underneath all three sits **ADR-00031 §4**: one `LegalEntityIdentifier` row is deliberately anchored to *both*
`Participant.identifiers` and `OnboardingRequest.identifiers`, each mapped `CascadeType.ALL` with
`orphanRemoval = true`. §4b records the resulting hazard knowingly. Two aggregates hold full cascade rights over
one row.

Three rules from ADR-00022 Amendment 1 constrain any fix, and two of them rule out approaches that look obvious:

- **Rule 2** — a published entity has no outbound module references; associations point *into* the `entity`
  zone, never out of it, and no inverse `@OneToMany` may cross a boundary. Both `// Debt:` comments on
  `OnboardingRequest` are Rule 2 violations that no rule can currently see.
- **Rule 3** — every cross-module `@ManyToOne` is backed by a real Liquibase FK with decided `ON DELETE`
  semantics. This forbids bare-id severing. Amendment 1's own Context section records that bare-id severing was
  already **tried on this exact pair of types** in COMP-146 (#154) and reverted: it destroyed referential
  integrity and did not remove the coupling, because `EvidenceRepository` kept traversing the path in JPQL, just
  untyped.
- **Rule 4** — the data and behaviour graphs are judged separately, and a module may be upstream in one and
  downstream in the other; but a cycle *within* either graph remains forbidden. ADR-00031 §2 read this ruling
  more permissively than it reads when it declared its data-graph edge harmless.

One further measured fact bears on any "accept the cycle" option: the rules are bytecode-only, so JPQL path
navigation is invisible to all of them. `EvidenceRepository` navigates
`legalEntityIdentifier.onboardingRequest.id` four times; only the one in `owningRequestId(Evidence)` is a
countable edge, the other three are query strings. The graph under-counts this coupling 3-to-1.

## Considered Options

### Option 1: Drop the evidence back-reference from the identifier
- **Description**: Remove `LegalEntityIdentifier.getEvidences()`.
- **Pros**: Trivial.
- **Cons**: **Measured: removes 0 cycles.** The return edges survive because `ParticipantProfileAssembler` and
  `ParticipantAdmission(Impl)` name those types independently. Dead on its own.

### Option 2: Make `evidence` the owner of `LegalEntityIdentifier`
- **Description**: Move the identifier into the evidence module.
- **Pros**: **Measured: restores the baseline** (5 cycles → 1). The only single move found that does not worsen
  the graph.
- **Cons**: Puts the participant register's primary fact inside the evidence-gathering module, and works only
  because `evidence` is already inside the cycle it hides in. Does not touch `evidence <-> onboarding`. Buys a
  green build without settling ownership.

### Option 3: Retype the admission seam
- **Description**: `admit` takes a participant-owned command type and returns an id or read model, so
  `participant` never names an `onboarding` type.
- **Pros**: Cuts the `participant -> onboarding` direction at its source. Follows TDR-MARKETPLACE-0007's precedent of a seam
  returning read models rather than entities.
- **Cons**: Cuts 3 of the 4 references only; `ParticipantProfileAssembler` is untouched by any seam retyping.
  Justified by domain need only if onboarding is genuinely optional, which it is not today (see Decision, Q7).

### Option 4: Stop sharing the row — copy into participant-owned rows at admission
- **Description**: Admission copies claimed identifiers into rows the participant owns.
- **Cons**: **Already rejected by ADR-00031 §4**, on the grounds that two rows for one business register
  identifier make "who holds this identifier" ambiguous exactly where `identifier.available` asks it, and the
  evidence chain would have to be duplicated. Carries a schema migration.

### Option 5: Accept and document — keep the data-graph rule deferred, or narrow it
- **Cons**: There is no allow-list to narrow. `dataGraphCycleForFutureEnforcement` is an unannotated static that
  never gates, and `dataGraphEnforcementRemainsDeferred` is an inverted tripwire pinned to a message naming
  "onboarding" and "evidence". Choosing this means *building* an exemption mechanism, for a graph that already
  under-counts the coupling 3-to-1.

### Option 6: Split the live attribute from the admission decision record
- **Description**: `participant` owns the live identifier; `onboarding` owns an immutable record of what was
  approved, with its verdict and evidence ids as at approval.
- **Pros**: Dissolves the double ownership by separating two concepts with opposite natures — one current and
  mutable, one historical and immutable.
- **Cons**: Buys correctness with a copy, a migration and a duplicated evidence chain — the same costs §4
  rejected Option 4 for. Solves by division what Option 7 dissolves.

### Option 7: An `attribute` module owns evidence-carrying facts (chosen)
- **Description**: A new module owns `Evidence` and the evidence-carrying attribute types, making the attribute
  an entity in its own right. `participant` and `onboarding` each become a *composition* of the attributes that
  fit their use case.
- **Pros**: One row, no copy, no duplicated evidence chain. Satisfies Rule 2 exactly — a published attribute has
  zero outbound references and both consumers point in with real FK-backed `@ManyToOne`s. Removes the
  `evidence -> onboarding` and `evidence -> participant` references entirely, because they stop crossing a
  boundary. Stops future attribute kinds from regenerating the cycle.
- **Cons**: A new module and a schema change to the two composition collections. Does **not** resolve the
  `participant <-> onboarding` pair (see Decision).

## Decision Outcome

**Chosen option: Option 7**, with the residual cycle accepted and enforced rather than cut.

### Rationale

Option 7 keeps one attribute row in a module neither claimant owns, which dissolves the ownership dispute
instead of dividing it (Option 6) or relocating it (Option 2). It is the only option that also removes the
*generator*: with `Evidence` and the attribute types in one module, a new attribute kind in a new module adds no
edge at all.

Composition is expressed as **each consuming module's own join entity** holding a `@ManyToOne` into
`attribute.entity`. Rule 2 forbids an inverse `@OneToMany` back across a boundary, so today's two
`CascadeType.ALL` collections over one shared row cannot survive in any case. Two independent compositions
replace them: one attribute row, one evidence chain, no shared cascade, and "who holds this identifier" answered
from the participant module's own data.

### What this leaves, and why it is accepted

With the `attribute` module in place, every surviving data edge is
`participant -> attribute`, `onboarding -> attribute`, `document -> attribute`, `eherkenning -> attribute`,
`eherkenning -> onboarding`, `document -> onboarding`, and the pair `participant <-> onboarding`. **That pair is
the only remaining cycle**, down from 5 simple cycles, and it is carried by two references each way:

- `participant -> onboarding`: `ParticipantAdmission.admit(OnboardingRequest, …)` and its implementation.
  Nothing else — both `OnboardingDecisionAttribute` references relocate into `attribute`.
- `onboarding -> participant`: `OnboardingRequest.participant` and `OnboardingTransitionsImpl` receiving the
  returned `Participant`.

**The pair is accepted, not cut.** Cutting it via Option 3 was considered and declined: the "onboarding is
optional" use case that would have made the current signature a domain defect is a **direction of travel, not a
commitment**, and the envisaged onboarding-free path would technically create an `OnboardingRequest` and derive
the participant from it — which wants the present signature rather than a command type. Absent that
requirement, Option 3 buys graph purity and a redundant translation hop. Dropping
`OnboardingRequest.participant` does not help either: onboarding must still record what a request became, so the
edge survives from an unpublished class.

Accepting the pair is only honest if it is enforced, so:

- `dataGraphCycleForFutureEnforcement` is **promoted to a real `@ArchTest`**, with a **one-entry allow-list** for
  `participant <-> onboarding` carrying a comment naming ADR-00031 §2 as the reason.
- The inverted tripwire `dataGraphEnforcementRemainsDeferred` is **deleted**. It asserts the deferred state still
  holds by matching a failure message containing "onboarding" and "evidence", and will go red the moment the
  `attribute` module removes that cycle.

This is strictly better than today, where the rule is deferred, ungated and blind. COMP-773 therefore keeps its
headline promise, in this form.

### Further rulings from the same session

- **`AttributeTrust` moves into the `attribute` module.** It is the single authority on
  `AttributeWithEvidence.Status` transitions (COMP-371) and currently sits in `onboarding.internal`. If
  onboarding is optional in intent but trust policy is not, trust policy cannot live inside onboarding. This
  corrects *which* module answers trust questions without disturbing COMP-371's ruling that exactly one does. It
  also gives the new module a behaviour seam rather than only entities.
- **Naming: the bare word `Attribute` is pinned to this concept.** `Attribute` is the most overloaded term in
  the repo — `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` already carries an `_Avoid_` note distinguishing **Profile Attribute**,
  **Boolean Attribute Id**, **Attribute Requirement** and **Onboarding Decision Attribute**. The near
  neighbours are taken: **Attestation** means the verification module's write-once row, and **Claim** is spoken
  for by JWT/VAD claims and the Claim Verification Provider seam (ADR-00014). Rather than invent a fifth word in
  an over-populated vocabulary, the module is `attribute`, the unqualified term means "an evidence-carrying fact
  about an organization with a trust verdict", and the other four must always appear qualified.
- **`LegalEntityIdentifier` keeps its name; the glossary is what gets fixed.** The arc42 glossary defines
  "Legal Entity Identifier" as the GLEIF **LEI**, a 20-character code from one issuer, whereas our entity is any
  business register identifier claim (KvK, KBO, EUID) with evidence and a verdict. Our definition wins and the
  GLEIF LEI is treated as a separate domain. This is a **deliberate exception** to the repo rule that the arc42
  glossary wins on conflict: the arc42 LEI entry is qualified as GLEIF's, and our term is added alongside it.

### Consequences

- **Positive**: the data-graph rule becomes enforceable for the first time, with one named exemption. Three
  blocked sibling slices unblock. Future attribute kinds cost no module edges. The double-`CascadeType.ALL`
  hazard recorded in ADR-00031 §4b is removed. Trust policy stops living inside an optional module.
- **Negative**: a new module, a schema change to the two composition collections, and a rename sweep for the
  attribute types moving out of parking. `participant <-> onboarding` remains as a permanent, documented
  exemption that a future reader must be told about rather than discover.
- **Neutral**: Option 3 stays on the shelf as the known way to cut the residual pair, should
  "onboarding is optional" ever become a commitment. Nothing here decides the synthetic-`OnboardingRequest`
  design; that question should drive Option 3 when it is taken up.

## Implementation Plan

1. **Phase 1 — go first, unchanged**: COMP-1032 (identifier kernel + `MetaEntity` → shared kernel). Measured
   fully green and independent of everything here.
2. **Phase 2 — create the `attribute` module**: move `Evidence`, `AttributeWithEvidence` and the
   evidence-carrying attribute types in, with `AttributeTrust` as its behaviour seam. This is the slice that
   removes cycles `evidence <-> onboarding` and the prospective `evidence <-> participant`.
3. **Phase 3 — compositions**: replace `Participant.identifiers` and `OnboardingRequest.identifiers` with each
   module's own join entity pointing into `attribute.entity`; rework `EvidenceRepository`'s four
   `legalEntityIdentifier.onboardingRequest` navigations, which no longer have a path to walk.
4. **Phase 4 — the remaining slices**: COMP-1027 (T&C family → governance) and COMP-1029 (participant-internal
   entities), both already measured green. COMP-1028, COMP-1030 and COMP-1031 are re-scoped by Phases 2–3 and
   need re-planning rather than execution as written.
5. **Phase 5 — promote the rule**: `dataGraphCycleForFutureEnforcement` becomes an `@ArchTest` with the
   single `participant <-> onboarding` allow-list entry; delete `dataGraphEnforcementRemainsDeferred`.

Each phase is verifiable with `ModuleDependencyGraphReport` (branch
`chore/COMP-1040-module-dependency-graph-report`), which prints both graphs, every class reference behind each
edge, and every simple cycle, and is gated on `-DmoduleGraphReport=true` so it can never redden a build.

## Related Documents

- [ADR-00022](../00022-module-seam-pattern.md) — module seam pattern; **Amendment 1** is
  the governing constraint here (published-entity zone, Rules 2, 3 and 4).
- [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) — §2 the admission
  seam, §4 the shared attribute row this TDR replaces, §4b the hazard it recorded.
- [ADR-00011](../00011-uri-based-legal-entity-identifier-scheme.md) — the identifier
  kernel moved by COMP-1032.
- [TDR-CORE-0006](TDR-CORE-0006-evidence-module-carve-and-caller-resolved-ownership.md) — the evidence module carve and
  caller-resolved ownership, which this TDR extends rather than overturns.
- [TDR-MARKETPLACE-0007](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0007-document-entities-hidden-seam-returns-read-models.md) — a historical Marketplace precedent for a seam returning
  read models rather than entities; its bare-UUID variant is **not** applicable here, per Amendment 1 Rule 3.
- [`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`](../../12-glossary/GLOSSARY.md) — the **Attribute**, **Evidence**, **Legal Entity Identifier** and
  **Admission** entries updated by this decision.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-10 | Proposed | Initial proposal — grilling session on COMP-1040. Option 7 chosen over the ticket's five listed options and over Option 6 raised in session; residual `participant <-> onboarding` pair accepted and allow-listed rather than cut. |
| 2026-09-12 | Proposed | COMP-1062 closed the last of Phase 3's four `legalEntityIdentifier.onboardingRequest` JPQL navigations: `EvidenceRepository`'s three remaining request-scoped queries now take caller-resolved identifiers instead of an onboarding request id, so `attribute` names no onboarding (or participant) entity in any query string. `ModuleBoundaryTest` gained a query-string guard for this class of coupling, proven red-then-green against a real reintroduced reference. `ModuleDependencyGraphReport`'s bytecode-only graphs were unchanged by this ticket (0 data-graph cycles before and after) — expected, since `EvidenceRepository` never held a Java-level reference to the onboarding entity it named only in JPQL text; the report cannot see this class of coupling at all, which is exactly why the new guard exists. `dataGraphCycleForFutureEnforcement`/`dataGraphEnforcementRemainsDeferred`, named in this TDR's Phase 5 plan, no longer exist in `ModuleBoundaryTest` — the data-graph rule is already a plain, unconditional `@ArchTest` with no allow-list, so Phase 5 read as already done; nothing here promotes or re-defers it. |
| 2026-09-12 | Proposed | COMP-1028 re-executed as re-scoped by Phase 4: the parking `asr.repository.OnboardingDecisionAttributeRepository` (mechanism 3 in Context) is retired, and its `findTermsAndConditionsSignedForParticipant` finder moves onto `participant.internal.persistence.ParticipantDecisionAttributeRepository` — the module's own repository over its own join entity, navigating into `attribute.entity.OnboardingDecisionAttribute` through the mapped association rather than by naming it in a JPQL string. `ParticipantProfileAssembler` now depends only on that in-module repository; no dependency on `onboarding.internal` was added, so the pair this TDR accepts and allow-lists is unchanged. The dead request-level finder (`findTermsAndConditionsSignedForRequest`) is deleted along with the parking class, not carried forward. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
