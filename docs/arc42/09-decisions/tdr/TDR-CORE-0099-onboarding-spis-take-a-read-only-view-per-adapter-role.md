---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0099: Onboarding SPIs Take a Read-Only View per Adapter Role, Not the OnboardingRequest Entity

*Date: 2026-11-20*  
*Status: Proposed*  
*Deciders: Hartmut Benz*

## Context and Problem Statement

Six onboarding SPI types hand their adapters the `OnboardingRequest` JPA entity: `OnboardingCheck.evaluate`,
`OnboardingRequirement.evaluate`, `OnboardingEvaluator.getAttributeRequirements` / `evaluationOf`,
`GuardEvaluator.vet`, and `EnrichmentStep.enrich` (both overloads) / `write`. The static helpers in
`EnrichmentProvenance` take it too. The entity is 537 lines with 30 public mutable fields and lazily-loaded
collections whose load state depends on the caller's transaction.

So the method signatures are narrow, but the interface an adapter author must learn is the whole aggregate. Nothing in
the type stops a check from mutating the request it judges; only the `@implSpec` asks it not to. And every adapter
test has to build a JPA graph.

A survey of what the adapters actually read (main @ `ab35ec13e`) shows how little they need:

| Adapter role | Adapters | Reads from the request |
|---|---|---|
| `OnboardingCheck` | 19 | identifiers with their evidence and attestations (most checks, through `EnrichedAttestations` and `AttestationReads`); `legalName`; the address lines; `intakeCountry`; the owning participant's id (`IdentifierAvailableCheck`); the request id (`RegisterNoBlockedWritesCheck`, to look up its latest enrichment run); the signed terms (`SignatureAttestations`); the judgement recorded for a check id (`JudgementFinding`) |
| `GuardEvaluator` steps | 4 | the request id (logging); `legalName` (`NameMatchGuardStep`); `intakeCountry` (`SameCountryGuardStep`); identifiers with validation status and attestation types (`VerifiedIdentifierWriteGuardStep`, through `DerivedIdentifierPolicy.isOverwritable`) |
| `EnrichmentStep.enrich` | 7 | identifiers only, plus the provenance questions `EnrichmentProvenance` answers: was output of type X recorded for input Y; is there a derived identifier under scheme S |
| `OnboardingEvaluator` | 4 | nothing: each returns a fixed requirement list for its country and only forwards the request to its checks |

This record was produced in a triage session on COMP-774 (architecture review of `asr-service`, 2026-08-25,
candidate 2 of 5).

## Considered Options

### Option 1: Keep the entity, document the contract

- **Description**: leave the signatures; tighten the `@implSpec` text and rely on review.
- **Pros**: no change.
- **Cons**: mutation stays possible and unenforced; tests keep building JPA graphs; the lazy-load behaviour stays every
  adapter's problem.

### Option 2: One shared read-only projection for all SPIs

- **Description**: one record carrying the union of what every adapter reads.
- **Pros**: one builder, one type to learn.
- **Cons**: the union is wide (identifiers with evidence, status and attestation types, address, signatures,
  judgements, provenance) and recreates the problem at one remove. It also hands status to enrichment steps, which must
  not reason about trust (see Decision 3).

### Option 3: A read-only view per adapter role (chosen)

- **Description**: each adapter role gets a record carrying only what that role reads. `EnrichmentStep.write` keeps
  the entity.
- **Pros**: each adapter learns a handful of fields; mutation impossible by type; tests construct records; persistence
  stops crossing the seam except on the one write path that owns it.
- **Cons**: several view types and builders to maintain; a new read means extending a view.

## Decision Outcome

**Chosen option**: Option 3.

### Decisions

1. **One view per adapter role.** `OnboardingCheck`, `OnboardingRequirement` and `OnboardingEvaluator` share the
   check view, because a requirement and an evaluator only compose checks and forward the request to them. The guard
   and the enrichment step each get their own view.
2. **`EnrichmentStep.write` keeps the entity.** It is the write path [ADR-00030](../00030-assembled-enricher-guard-recorder-in-result.md)
   gives the step, and trust inheritance (Decision 3) must read live state when it commits.
3. **[ADR-00026](../00026-onboarding-enricher-seam.md) trust inheritance is unchanged; the views
   respect it as follows:**
   - Trust is decided only on the write side, against the live entity: `OnboardingRequestWriter` resolves the source
     identifier and asks `DerivedIdentifierPolicy.inherited(source)`. A step proposes a `DerivedIdentifier`
     (identifier, source, evidence type) that carries **no status**, so no step can claim a trust level. That stays.
   - The **guard view** carries, per identifier, its URI, its validation status and its attestation types: the guard
     needs all three to apply `DerivedIdentifierPolicy.isOverwritable`. `DerivedIdentifierPolicy` takes a small
     identifier view defined in the `attribute` module next to it, instead of the `LegalEntityIdentifier` entity, so
     the rule stays in one place and every view reuses it.
   - The **enrichment view** carries identifiers and schemes and the provenance questions; no status.
     `EnrichmentProvenance` becomes methods on it.
   - The **check view** carries each identifier's stored status. Inheritance is stored on the row when it is written,
     not computed when read, so a check needs no link to the identifier's source.
4. **Build cadence.** The check view is built once per evaluation. The **enrichment view is built once per enrichment
   pass**, not once per run, because a later pass can depend on what an earlier one wrote (for example the GLEIF step's
   "already derived under LEI?"). The **guard view is built before each step's vet**, because the guard must see every
   write already committed in the run, including the one an earlier step of the same pass just made. A view taken any
   earlier would let the guard approve a write that duplicates or overwrites one already made. The build site is
   `EnrichmentRun`, where it hands a step's proposed facts to `OnboardingGuards.vet`. The view goes from there down
   the path the run actually takes: `ReportingGuardEvaluator.vetReporting` → `DefaultOnboardingGuard` → each
   `GuardStep.vet`. `GuardEvaluator.vet` is not on that path.
5. **Enforcement by test, not review.** `ArchitectureTest` gets a rule: no method of an onboarding SPI except
   `EnrichmentStep.write` takes `OnboardingRequest`. It lands with the removal of the deprecation layer (Decision 7).
6. **Views live in core** `org.bdinetwork.asr.onboarding`, next to the SPIs, so marketplace and association adapters
   can import them (the layering is `core ← org.bdinetwork.marketplace ← <association>`). The views and their builders hide
   the lazy loads: a builder fetches identifiers, evidence and attestation types explicitly inside the caller's
   transaction.
7. **Expand, then contract, through a deprecation layer.** Each slice adds the view-taking method as the abstract SPI
   member and migrates every implementation to it. The entity-taking method stays as a `default` bridge that builds
   the view from the entity and delegates, marked `@Deprecated(forRemoval = true)` with a `@deprecated` Javadoc
   line naming its replacement and this record. Callers, chiefly the tests that call an adapter with an entity, keep
   compiling and move over at their own pace. `EnrichmentProvenance`'s static helpers and the entity overloads of
   `DerivedIdentifierPolicy` are bridged the same way. A last slice deletes every bridge and only then adds the
   `ArchitectureTest` rule of Decision 5. Every implementation is in this repository, so the layer is not for outside
   plugins: it keeps each slice small and lets the callers move separately from the contract.

### Rationale

The survey shows the reads cluster cleanly by role. Checks read register-facing facts and attestations; guards read
trust state; steps read identifiers and provenance. Splitting by role keeps each view small. It also matches
ADR-00026's split between *what was derived* (the step's fact) and *how trusted it is* (the writer's decision): the
step's view cannot even see status.

### Consequences

- **Positive**: a check or step cannot mutate the request; adapter tests build records instead of entity graphs; lazy
  loading is handled once, in the builders; each SPI's dependency surface is visible in its view type.
- **Negative**: three view types plus an identifier view, each with a builder; a new adapter read means changing a core
  view, which is a core change for a marketplace adapter. Until the last slice, each SPI carries both signatures.
- **Neutral**: `OnboardingEvaluator` reads nothing from the request today. Dropping the parameter from
  `getAttributeRequirements` altogether is a possible follow-up, but not part of this record.

## Implementation Plan

One slice per adapter role, each green on its own:

1. **Check view**: `OnboardingCheck`, `OnboardingRequirement`, `OnboardingEvaluator` and the check helpers
   (`EnrichedAttestations`, `SignatureAttestations`, `JudgementFinding`, `AttestationReads`).
2. **Guard view**: `GuardEvaluator`, plus the internal path the run uses: `OnboardingGuards.vet`,
   `ReportingGuardEvaluator.vetReporting`, `DefaultOnboardingGuard` and the `GuardStep` interface with its four
   steps. Migrating `GuardEvaluator.vet` alone leaves the run on the entity, because every live call goes through
   `vetReporting`. `DerivedIdentifierPolicy` takes the identifier view. The view is built in `EnrichmentRun` before
   each step's vet (Decision 4).
3. **Enrichment view**: `EnrichmentStep.enrich`; `EnrichmentProvenance` folded into the view; rebuilt after a step writes, so a step reads every earlier write of the run, a sibling's in the same pass included.
4. **Contract**: move the remaining callers to the views, delete every deprecated bridge, and add the
   `ArchitectureTest` rule (Decision 5).

**View names**: `CheckView`, `GuardView`, `EnrichmentView`, and `IdentifierView` in the `attribute` module.
`…Facts` and `…Snapshot` are avoided because `RegisterFacts` and `EnterpriseSnapshot` already exist with other
meanings.

## Related Documents

- [ADR-00024](../00024-onboarding-evaluator-seam.md): Onboarding Evaluator seam (the pure judge)
- [ADR-00026](../00026-onboarding-enricher-seam.md): Onboarding Enricher seam, verified-identifier
  lock and trust inheritance
- [ADR-00030](../00030-assembled-enricher-guard-recorder-in-result.md): the enrichment step owns
  its write
- [TDR-CORE-0113](TDR-CORE-0113-kvk-one-call-acquisition-and-write-guard-semantics.md): write-guard semantics behind
  `DerivedIdentifierPolicy`

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-11-20 | Proposed | Initial proposal from triage of COMP-774 |
| 2026-11-20 | Proposed | Decision 4: the guard view is built before each step's vet, not once per pass, so a step is vetted against the previous step's write (COMP-2391) |
| 2026-12-01 | Proposed | Decision 3: the enrichment view is rebuilt after a step writes, not once per pass, so a step never reads an identifier a sibling replaced and a sibling's output costs no extra pass; it is built inside the step's failure handling, so an unreadable request fails that step, not the run (COMP-2392 review) |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
