---
status: Draft
lastUpdate: 2026-12-08
derived-at: 9e0627fa7
derived-from:
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEnricher.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/SubmissionEnricher.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/ReviewEnricher.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentStep.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentResult.java
  - asr-service/src/main/java/org/bdinetwork/asr/common/EnrichmentFact.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/DerivedIdentifier.java
  - asr-service/src/main/java/org/bdinetwork/asr/attribute/RegisterFacts.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/VatValidity.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/GuardEvaluator.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/GuardView.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentView.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/EvidenceWriter.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/EvaluationDelta.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRun.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingEnrichments.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/AwaitingStepResolver.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingGuards.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/DefaultOnboardingGuard.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/GuardStep.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/GuardVerdict.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/ReportingGuardEvaluator.java
  - asr-service/src/main/java/org/bdinetwork/asr/attribute/AttributeLifecycle.java
  - asr-service/src/main/java/org/bdinetwork/asr/attribute/DerivedIdentifierPolicy.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/VerifiedIdentifierWriteGuardStep.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/OneDerivedValuePerSchemeGuardStep.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/SameCountryGuardStep.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/NameMatchGuardStep.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/ReportedSubject.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/PlainEvidenceWriter.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/BlockedIdentifierWrite.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/ExternalEnrichmentTriggered.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/AfterCommitEnrichmentDispatch.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentInFlight.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/ListPrefetch.java
  - asr-service/src/main/java/org/bdinetwork/asr/common/ScopedBatch.java
  - asr-service/src/main/java/org/bdinetwork/asr/common/CompanyNames.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRunRecord.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/EnricherOutcome.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRunsImpl.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/OnboardingRequestWriter.java
  - asr-service/src/main/java/org/bdinetwork/asr/attribute/RegisterExtracts.java
  - asr-service/src/main/java/org/bdinetwork/asr/attribute/EvidenceTypes.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentRuns.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEnrichment.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingEvaluations.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/StepOutcome.java
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0113-kvk-one-call-acquisition-and-write-guard-semantics.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md
  - bdi-core/docs/arc42/09-decisions/00030-assembled-enricher-guard-recorder-in-result.md
  - bdi-core/docs/arc42/09-decisions/00029-enrichment-fact-open-recorder-seam.md
  - bdi-core/docs/arc42/09-decisions/00026-onboarding-enricher-seam.md
  - bdi-core/docs/arc42/09-decisions/00024-onboarding-evaluator-seam.md
  - bdi-core/docs/arc42/09-decisions/00012-onboarding-request-lifecycle-transition-seam.md
  - bdi-core/docs/arc42/09-decisions/00022-module-seam-pattern.md
  - bdi-core/docs/arc42/09-decisions/00032-attributes-evidence-attestations.md
---

# Core Onboarding Enrichment Seam (as-built)

Marketplace and association implementations and decisions mentioned below are illustrative downstream examples of the
seam, not sources of Core requirements. In particular, the CBE channel, per-scheme checks, KvK response handling, and
an association's check composition are downstream choices; Core's contracts stand independently of them.

`Association*` class names and `<association>.asr` packages below are placeholders for the association application's own
classes and packages; they are not part of Core.

The **as-built (IST)** view of the in-process `OnboardingEnricher` seam
([ADR-00026](../09-decisions/00026-onboarding-enricher-seam.md), COMP-183; reshaped
by [ADR-00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md), COMP-279..282, and refined since
by COMP-291 and COMP-308): how the running code automatically *derives* additional admission data for an onboarding
request, on a lifecycle trigger, without ever polluting the pure evaluator.

Since ADR-00030 the seam is **assembled** — the enrichment mirror-image of the
assembled [OnboardingEvaluator](../09-decisions/00024-onboarding-evaluator-seam.md): a concrete enricher is one per
(country × **trigger family**) composing an ordered list of atomic [
`EnrichmentStep`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentStep.java)s, exactly as a country
evaluator composes a `List<OnboardingRequirement>`. The old FREE/EXTERNAL **cost tiers are gone**
([ADR-00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md) ruling 1): the resolution axis is now
the trigger family — [
`SubmissionEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/SubmissionEnricher.java) (fires
submit→draft, the old FREE work) and [
`ReviewEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ReviewEnricher.java) (fires review-start,
the old networked EXTERNAL work).

This is the developer-facing companion to two neighbours, and deliberately narrower than both:

- It sits beside the [SPI & Seam Architecture (`bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`)](bdi-spi-seam-architecture.md) exemplar — same living-doc machinery, same
  legend — but focuses on the one seam that doc does not yet cover.
- It is **not** the Identifier Enrichment Architecture (archived in the former monorepo), an earlier design of external-registry enrichment (KvK / KBO / VIES / GLEIF) that was not built that way and was archived on 2026-11-14. This document describes only
  what the code wires *today*: the seam, its Submission-family deterministic steps, and the Review-family
  register-polling steps — the NL KVK Basisprofiel poll
  (COMP-190, [TDR-CORE-0113](../09-decisions/tdr/TDR-CORE-0113-kvk-one-call-acquisition-and-write-guard-semantics.md)) and its Belgian
  counterpart, the CBE register poll
  (COMP-194/COMP-206/COMP-334, TDR-MARKETPLACE-0009 + Amendments 1–2 —
  the kbodata.app REST wrapper, the only channel since Amendment 2 withdrew the SOAP one) — plus the keyless GLEIF LEI
  lookup (COMP-193) and the keyless EU VIES VAT-validity oracle (COMP-195, NL+BE). A DE enricher remains SOLL.

> **Scope.** The `OnboardingEnricher` SPI and its trigger-family sub-SPIs, the atomic `EnrichmentStep<F>`, the [
`GuardEvaluator`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/GuardEvaluator.java) write-path guard and
> the **step-owned** `write(List<F>, request)` write-back (the plain [
`EvidenceWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EvidenceWriter.java) over
> `AttributeWithEvidence` + the new-fact [
`OnboardingRequestWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingRequestWriter.java)),
> country resolution, the transitions/service-layer orchestration (the synchronous fixpoint Enrichment Run), the
> lifecycle
> trigger points, and the concrete steps: NL/BE EUID and the BE VAT derivation (COMP-191). The pure judge it runs
> alongside is the [OnboardingEvaluator](../09-decisions/00024-onboarding-evaluator-seam.md) seam (ADR-00024); the
> request
> lifecycle it hangs off is [ADR-00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md).

## How to keep this document alive

This is a **living document**. Each diagram carries a `<!-- derived-from -->` comment naming the Core contracts it
reflects and, where useful, a current association implementation example. The contract:

- **A Core contract change updates the matching diagram in the same PR.** Change the `OnboardingEnricher` contract,
  lifecycle orchestration, or a Core-owned guard step, and update the diagram plus its status markers here. The
  `derived-from` front-matter records provenance; changes to downstream country enrichers may refresh an example but do
  not require a change to the Core contract or this document.
- **Status markers are part of the diagram.** A likely real update is a new country's Submission/Review enricher going
  ⚪→✅, or a new guard step landing in the assembled guard.
- **The glossary is the authority for names.** *Enricher*, *Enrichment Step*, *Trigger Family*, *Enrichment Run*,
  *Guard (GuardEvaluator)*, *Intake Country*, *Evidence* are defined in [`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`](../12-glossary/GLOSSARY.md); do
  not redefine them here.

Legend used throughout:

| Marker         | Meaning                                                                      |
|----------------|------------------------------------------------------------------------------|
| ✅ implemented | code exists and is wired into a runtime path                                 |
| 🟡 stubbed     | wired, but the external edge is faked (e.g. a register client stubbed in CI) |
| ⚪ shape-only  | interface / SPI defined, **no implementor** yet — a marked seam              |
| 🔒 core-only   | exists in the pure core but no driver (endpoint/trigger) wired               |

---

## 1. Contracts (C4 Level 3)

The SPI and its value types live at the onboarding module root (`org.bdinetwork.asr.onboarding`) — the shared
`EnrichmentFact`/`Rollup` value types live in `org.bdinetwork.asr.common`, reachable from every module — mirroring [
`OnboardingEvaluator`](../09-decisions/00024-onboarding-evaluator-seam.md). The orchestration collaborators and the
guard implementation live one layer out in `onboarding.internal`; the new-fact `OnboardingRequestWriter` lives in
`org.bdinetwork.asr.onboarding` (the public onboarding zone the deleted recorders occupied, so the association application's enrichers
can own it); the concrete assembled enrichers live in their country homes under `<association>.asr`, while the atomic steps
they compose are reusable and live in the marketplace layer (`org.bdinetwork.marketplace.asr.onboarding`, COMP-304).

Interfaces and types named below link to source: [
`OnboardingEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEnricher.java) (`getName()`,
`supports(country)`, `steps()` — nothing else: an assembled enricher is pure composition) and its trigger-family
sub-SPIs [`SubmissionEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/SubmissionEnricher.java) / [
`ReviewEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ReviewEnricher.java), the atomic [
`EnrichmentStep<F>`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentStep.java) (parameterized by
the fact kind it emits, COMP-308), [
`EnrichmentResult<F>`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentResult.java) (facts +
`wasTimedOut`), the open [
`EnrichmentFact`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/EnrichmentFact.java) kinds ([
`DerivedIdentifier`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/DerivedIdentifier.java), [
`RegisterFacts`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/RegisterFacts.java), [
`VatValidity`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/VatValidity.java)), the step-owned
`write(List<F>, request)` write-back, the first-class [
`GuardEvaluator`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/GuardEvaluator.java), the plain [
`EvidenceWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EvidenceWriter.java) + the new-fact [
`OnboardingRequestWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingRequestWriter.java),
the [
`OnboardingEnrichments`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingEnrichments.java) / [
`OnboardingGuards`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingGuards.java)
resolvers, and the [
`EnrichmentRun`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRun.java)
orchestrator. Every trust judgement the write path makes about an attribute's validation status is split across two
pure static policies in the `org.bdinetwork.asr.attribute` module per
[TDR-CORE-0053](../09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md): [
`AttributeLifecycle`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/AttributeLifecycle.java) (the
legal manual verify/reject edges and the revisable acceptance-decision answer) and [
`DerivedIdentifierPolicy`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/DerivedIdentifierPolicy.java)
(the status a derived identifier inherits from its source, and whether enrichment may overwrite an earlier
derivation) — the guard step and the writers ask them instead of comparing `Status.Verified` themselves.

<!-- derived-from: org/bdinetwork/asr/onboarding/{OnboardingEnricher,SubmissionEnricher,ReviewEnricher,EnrichmentStep,EnrichmentResult,DerivedIdentifier,ReportedSubject,VatValidity,GuardEvaluator,EvidenceWriter}.java, org/bdinetwork/asr/common/EnrichmentFact.java, org/bdinetwork/asr/attribute/RegisterFacts.java, org/bdinetwork/asr/onboarding/OnboardingRequestWriter.java, onboarding/internal/{OnboardingEnrichments,OnboardingGuards,DefaultOnboardingGuard,PlainEvidenceWriter,EnrichmentRun}.java, org/bdinetwork/asr/attribute/{AttributeLifecycle,DerivedIdentifierPolicy}.java, ADR-00026, ADR-00029, ADR-00030, TDR-CORE-0053 -->

```mermaid
classDiagram
    class OnboardingEnricher {
        <<interface>>
        +getName() String
        +supports(intakeCountry) boolean
        +steps() List~EnrichmentStep~
    }
    class SubmissionEnricher {
        <<interface>>
    }
    class ReviewEnricher {
        <<interface>>
    }
    class EnrichmentStep~F~ {
        <<interface>>
        +getName() String
        +producedEvidenceTypes() Set~String~
        +enrich(EnrichmentView) EnrichmentResult~F~
        +enrich(EnrichmentView, timeout) EnrichmentResult~F~
        +write(survivors, request) void
    }
    class EnrichmentResult~F~ {
        +List~F~ facts
        +boolean wasTimedOut
        +empty() EnrichmentResult~F~
        +timedOut() EnrichmentResult~F~
    }
    class EnrichmentFact {
        <<interface>>
    }
    class DerivedIdentifier {
        +IdentifierUri identifier
        +IdentifierUri source
        +String evidenceType
        +String note
        +ReportedSubject subject
    }
    class ReportedSubject {
        +String country
        +List~String~ names
    }
    class RegisterFacts {
        +IdentifierUri source
        +Absence absence
        +String registrationNumber
        +String officialName
        +String statutoryName
        +String legalForm
        +String establishmentNumber
        +String address
        +LocalDate registrationStartDate
        +LocalDate registrationEndDate
        +List~String~ alternativeNames
        +entryFound() boolean
        +notFound(source) RegisterFacts
        +rejectedAsInvalid(source) RegisterFacts
    }
    class VatValidity {
        +IdentifierUri source
        +boolean valid
        +String name
        +String consultationNumber
    }
    class GuardEvaluator {
        <<interface>>
        +supports(intakeCountry) boolean
        +vet(GuardView, proposed) List~F~
    }
    class GuardView {
        <<record>>
        +requestId
        +legalName
        +intakeCountry
        +identifiers List~IdentifierView~
        +of(request)$ GuardView
    }
    class EnrichmentView {
        <<record>>
        +requestId
        +identifiers List~Identifier~
        +of(request)$ EnrichmentView
        +identifiersUnder(scheme) List~IdentifierUri~
        +hasOutputFrom(outputType, input) boolean
        +hasDerivedIdentifierUnder(outputScheme) boolean
    }
    class EvidenceWriter {
        <<interface>>
        +appendEvidence(request, AttributeWithEvidence on, NewEvidence evidence) Evidence
    }
    class OnboardingRequestWriter {
        +writeIdentifier(request, identifier, source, evidenceType, note) void
        +require(request, on) AttributeWithEvidence
    }
    class OnboardingEnrichments {
        +resolve(country, family) Optional~OnboardingEnricher~
    }
    class OnboardingGuards {
        +resolve(country) Optional~ReportingGuardEvaluator~
        +vet(GuardView, proposed) GuardVerdict
    }
    class EnrichmentRun {
        +run(request, enrichers, trigger) void
        +runSubmission(request) void
        +runManual(request) void
        +onExternalEnrichmentTriggered(event) void
    }
    class AssociationNlSubmissionEnricher
    class NlEuidEnricher
    class DefaultOnboardingGuard
    class PlainEvidenceWriter

    SubmissionEnricher --|> OnboardingEnricher
    ReviewEnricher --|> OnboardingEnricher
    AssociationNlSubmissionEnricher ..|> SubmissionEnricher
    NlEuidEnricher ..|> EnrichmentStep
    DefaultOnboardingGuard ..|> GuardEvaluator
    PlainEvidenceWriter ..|> EvidenceWriter
    OnboardingEnricher o-- EnrichmentStep
    EnrichmentStep --> EnrichmentResult
    EnrichmentStep --> EvidenceWriter
    EnrichmentStep --> OnboardingRequestWriter
    EnrichmentResult *-- EnrichmentFact
    EnrichmentFact <|.. DerivedIdentifier
    DerivedIdentifier --> ReportedSubject
    EnrichmentFact <|.. RegisterFacts
    EnrichmentFact <|.. VatValidity
    GuardEvaluator --> EnrichmentResult
    GuardEvaluator --> GuardView
    EnrichmentStep --> EnrichmentView
    OnboardingEnrichments --> OnboardingEnricher
    OnboardingGuards --> GuardEvaluator
    EnrichmentRun --> OnboardingEnrichments
    EnrichmentRun --> OnboardingGuards
```

**Concrete step inventory.** The Submission-family steps ✅ are 
`NlEuidEnricher`
(composed into 
`AssociationNlSubmissionEnricher`),
and 
`BeEuidEnricher` + 
`BeVatEnricher`
(composed into 
`AssociationBeSubmissionEnricher`;
COMP-2116 — `BeEuidEnricher` mints `BEKBOBCE.` + the KBO number grouped 4-3-3 with dots (`BEKBOBCE.0108.000.986`), and
only from a stored KBO value of exactly 10 digits starting with 0 or 1; any other value derives no EUID. COMP-191 —
`BeVatEnricher` mints `BE<enterprise number>` under `urn:bdi:legal-id:vat`, but only from a **mod-97-valid**
KBO number; an invalid check digit derives nothing and never fails the run). The Review-family steps ✅ are the register
polls 
`NlKvkEnricher`
(COMP-190, TDR-CORE-0113 — one paid KVK Basisprofiel call per KvK source, register facts only: since an association-level TDR removed the RSIN it neither derives nor stores it; a KVK 404 is a *successful* poll that yields `RegisterFacts.notFound` — negative evidence, COMP-1076 — and a KVK 400 likewise yields `RegisterFacts.rejectedAsInvalid`. The downstream TDR-MARKETPLACE-0065 originally chose `notFound` for 400; the current implementation distinguishes the reasons. Any other 4xx/5xx fails the step with a readable reason;
the `kvk.api.key`-gated bean is composed into 
`AssociationNlReviewEnricher` only when
configured) and 
`BeKboEnricher`
(COMP-194/COMP-206/COMP-334, TDR-MARKETPLACE-0009 + Amendments 1–2 — one
paid CBE register call through the 
`CbePublicSearchClient`
seam, implemented since Amendment 2 by 
`KbodataCbeClient`
alone — the kbodata.app REST wrapper, which translates the wrapper's semantic denomination types onto CBE's `001`..`003`
codes and costs three HTTP calls per read (enterprise, denominations, address; production wraps each reply in an
envelope and embeds neither names nor address in the enterprise resource); register facts only, the first `001`
denomination as the official name, every other multilingual/typed denomination as an alternative name, plus address,
legal form, start date and end date, no derived identifier; a wrapper 404 on the enterprise comes back from the client as
an empty snapshot and becomes `RegisterFacts.notFound`, COMP-1076, whereas a found enterprise with no denomination
is archived without an official name (WARN-logged), so a dissolved entity's end date still reaches `register.active`
and the paid read is not repeated; composed into 
`AssociationBeReviewEnricher` only when
the `cbe.kbodata.token` gate is satisfied). The **shared** multi-country Review steps are composed into **each**
country's `ReviewEnricher`: 
`GleifEnricher`
(COMP-193 — keyless GLEIF `lei-records` lookup for NL and BE, in a shared `gleif` package; a found LEI lands under
`urn:iso6523:0199` with its registration status ISSUED/LAPSED/RETIRED as the `note` → Evidence `reason`; each
found LEI carries a `ReportedSubject` — the company's names and its country, taken from the GLEIF jurisdiction and
falling back to the legal-address country (
`LeiRecords`),
COMP-1888 — which the default guard's country and name steps judge before the write; gated on `gleif.enabled=true`,
the default in every environment since COMP-2192, off only under `%test` and wherever a deployment sets
`GLEIF_ENABLED=false`) and 
`ViesEnricher`
(COMP-195 — a keyless VAT-validity **oracle** for NL and BE, in its own marketplace package `org.bdinetwork.marketplace.asr.vies`
since COMP-332, beside the read model the VAT check uses; derives *no* identifier, POSTs
the VAT number to the free EU VIES `check-vat-number` via 
`ViesClient` and
returns a validity **verdict** (validity, best-effort trader name, consultation number); VIES signals faults in the HTTP-200 body so the client inspects the body not the status,
and a fault fails *only this step* — COMP-192 isolation — recoverable via Enrich now; always composed since it needs no
credential). A DE Submission and DE Review enricher are ⚪ shape-only.

The core fact kinds are [
`DerivedIdentifier`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/DerivedIdentifier.java) (with the
optional `note`, COMP-193, a free-form `String` evidence type, COMP-328, and the optional [
`ReportedSubject`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ReportedSubject.java) an external
lookup attaches — null on a deterministic derivation, COMP-1888), [
`RegisterFacts`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/RegisterFacts.java) (what the register said,
including COMP-194 multilingual `alternativeNames`; `entryFound()` is true when `absence` is null. A non-null `absence` makes it false: `NOT_FOUND` via `RegisterFacts.notFound(source)` means the register holds no entry under the identifier; `REJECTED_AS_INVALID` via `RegisterFacts.rejectedAsInvalid(source)` means the register refused the identifier as invalid. Both are negative answers, distinct from a failed lookup, which does not establish either fact) and [
`VatValidity`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/VatValidity.java) (the VIES verdict).
Evidence types are plain strings: the step that writes a type owns its constant (`NlEuidEnricher.EVIDENCE_TYPE` /
`BeEuidEnricher.EVIDENCE_TYPE` = `EuidDerivation`, `BeVatEnricher.EVIDENCE_TYPE` = `VatDerivation`,
`GleifEnricher.EVIDENCE_TYPE` = `LeiCheck`), and the two types read models match on — `RegisterExtract` (core `RegisterExtracts`) and `VatValidation` (the
marketplace `VatValidations`) — stay in [
`EvidenceTypes`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceTypes.java). Since
ADR-00030 ruling 3 was reshaped (COMP-291, then COMP-308) there are **no** per-kind recorders and **no** enricher-level
write-back: each **atomic step** writes its own surviving facts back in its own `write(List<F>, request)`, through two
writers it injects as members — the plain [
`EvidenceWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EvidenceWriter.java) ([
`PlainEvidenceWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/PlainEvidenceWriter.java),
append-only over `AttributeWithEvidence`) and the new-fact [
`OnboardingRequestWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingRequestWriter.java)
(attach/overwrite derived identifiers with the trust inheritance [
`DerivedIdentifierPolicy`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/DerivedIdentifierPolicy.java)
decides — never more than the source has earned; resolve an existing identifier to append onto). An attribute's
validation status is never absent (COMP-371): a minted identifier starts `Pending` unless it inherits `Verified`, the
entity fields are non-null, and the schema declares the columns `NOT NULL DEFAULT 'Pending'` (today in [`001-core-base-schema.yaml`](../../../bdi-core-runtime/src/main/resources/db/changelog/bdi-core/001-core-base-schema.yaml)). The register-polling
steps 
`NlKvkEnricher`
and 
`BeKboEnricher`
each own the register-extract archival in their own `write`, through the shared static helper 
`RegisterExtractArchival`
over the [
`RegisterExtracts`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/RegisterExtracts.java) seam they inject
themselves: a `RegisterExtract` Evidence row on the consulted identifier — `Approved` when the entry was found, `Rejected` (with the reason code naming a not-found or a rejected-as-invalid answer) otherwise — with the register-extract satellite row hanging off it.

**A step's fact kind is a type parameter (COMP-308).** `EnrichmentStep<F extends EnrichmentFact>` names the kind the
step emits, so `enrich` returns `EnrichmentResult<F>` and the same `F` comes back into that step's `write` — the guard
chain is **kind-preserving** (it may drop a fact, it never fabricates one), which is what carries `F` across the vet. A
single-kind step therefore stops re-narrowing facts it produced itself: `BeKboEnricher` is an
`EnrichmentStep<RegisterFacts>`, `NlEuidEnricher` / `BeEuidEnricher` / `BeVatEnricher` / `GleifEnricher` are
`EnrichmentStep<DerivedIdentifier>`, `ViesEnricher` is an `EnrichmentStep<VatValidity>`. Only `NlKvkEnricher` is still declared `EnrichmentStep<EnrichmentFact>` and keeps its `switch` — a leftover of the mixed-kind step it was while one Basisprofiel call yielded register facts *and* a derived RSIN; since an association-level TDR removed the RSIN it emits `RegisterFacts` only, and its `switch` fails the run on any other kind. The core loop names no kind: `OnboardingEnricher.steps()`
returns `List<EnrichmentStep<?>>` and [
`EnrichmentRun.runStep`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRun.java)
is generic purely to capture one step's `F` for the duration of its triple.

**A pending check names the step it waits for (COMP-1238).** Each step declares the evidence types it writes
(`EnrichmentStep.producedEvidenceTypes()`), and each check reading enrichment output declares the (scheme, Attestation
Type) pairs it consumes (`OnboardingCheck.consumedAttestations()`). [
`AwaitingStepResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/AwaitingStepResolver.java)
turns each step's types into pairs through the Intake Country's catalogues, and names on a `PENDING` or `MISSING` result
the first composed step producing a pair the request does not yet carry. When no composed step produces any consumed
pair — a deployment without `kvk.api.key`, or one that switched GLEIF off with `gleif.enabled=false` — the result
reads `not-configured`. The evaluation read serves it as `awaitingStep` to admins only.

---

## 2. Layered packages & the seam (C4 Level 2)

The seam obeys the [module seam pattern](../09-decisions/00022-module-seam-pattern.md): the pure core defines the
contracts and never depends on a marketplace or association implementor (an ArchUnit rule enforces the direction). CDI discovers
the assembled enrichers and guards; the resolvers pick the ones a country + trigger family admits, first-match.

<!-- derived-from: org/bdinetwork/asr/onboarding/, org/bdinetwork/asr/common/, org/bdinetwork/asr/attribute/, onboarding/internal/ (incl. EnrichmentInFlight, BlockedIdentifierWrite.Reason), ADR-00022, ADR-00026, ADR-00030, ADR-00032, TDR-CORE-0053, COMP-371, COMP-1888, COMP-2123 -->

```mermaid
graph TB
    subgraph core["org.bdinetwork.asr.onboarding — behavior seam contract"]
        spi["OnboardingEnricher (getName/supports/steps) / SubmissionEnricher / ReviewEnricher ✅<br/>EnrichmentStep of F (+write) ✅<br/>EnrichmentResult of F (+ EnrichmentFact kinds, org.bdinetwork.asr.common) ✅<br/>GuardEvaluator (kind-preserving vet) ✅<br/>EvidenceWriter (over AttributeWithEvidence) ✅<br/>EnrichmentView (per-pass step view) ✅<br/>EnrichmentRuns (reader seam) ✅"]
    end
    subgraph attributeseam["org.bdinetwork.asr.attribute — evidence-carrying facts"]
        attr["RegisterExtracts (+ RegisterFacts) ✅<br/>EvidenceTypes (RegisterExtract / VatValidation) ✅"]
        trust["AttributeLifecycle ✅ (manual edges) / DerivedIdentifierPolicy ✅<br/>(pure static policies: inherited status / overwritable-derivation lock)"]
    end
    subgraph reqwriter["org.bdinetwork.asr.onboarding — new-fact writer"]
        rec["OnboardingRequestWriter ✅<br/>(attach/overwrite derived identifiers; resolve existing)"]
    end
    subgraph internal["org.bdinetwork.asr.onboarding.internal — orchestration + guard"]
        run["EnrichmentRun ✅<br/>(synchronous fixpoint loop)"]
        resolver["OnboardingEnrichments ✅<br/>(CDI @All, family + country)"]
        guards["OnboardingGuards ✅<br/>DefaultOnboardingGuard ✅ (universal)"]
        gsteps["VerifiedIdentifierWriteGuardStep ✅ (B3, COLLISION ends the run)<br/>SameCountryGuardStep ✅ (FOREIGN_COUNTRY, reported)<br/>NameMatchGuardStep ✅ (NAME_MISMATCH, reported)<br/>OneDerivedValuePerSchemeGuardStep ✅"]
        writer["PlainEvidenceWriter ✅ (EvidenceWriter over AttributeWithEvidence)"]
        evt["ExternalEnrichmentTriggered ✅<br/>AfterCommitEnrichmentDispatch ✅<br/>EnrichmentInFlight ✅ (settle gauge)"]
    end
    subgraph mktchecks["org.bdinetwork.marketplace.asr.checks — reusable checks"]
        chk["identifier.vat-valid ✅<br/>register.entry-present / name-match / active / no-blocked-writes ✅<br/>identifier.euid / kbo / lei .verified ✅ (per-scheme, TDR-MARKETPLACE-0056)"]
    end
    subgraph mktonb["org.bdinetwork.marketplace.asr.onboarding — enricher atoms (steps)"]
        steps["NlEuidEnricher / BeEuidEnricher / BeVatEnricher ✅ (submission steps)<br/>NlKvkEnricher / BeKboEnricher ✅ (review register steps)<br/>RegisterExtractArchival ✅ (shared archival helper)<br/>GleifEnricher ✅ (shared review step)<br/>DE step ⚪ shape-only"]
    end
    subgraph mktvies["org.bdinetwork.marketplace.asr.vies — VIES module"]
        vies["ViesEnricher ✅ (shared review step) / ViesClient ✅<br/>VatValidations ✅ (reader seam, impl in vies.internal)"]
    end
    subgraph assocapp["association application onboarding packages — country implementors (assemblies)"]
        subenr["AssociationNlSubmissionEnricher ✅<br/>AssociationBeSubmissionEnricher ✅"]
        revenr["AssociationNlReviewEnricher ✅<br/>AssociationBeReviewEnricher ✅"]
    end

    subenr -.implements.-> spi
    revenr -.implements.-> spi
    steps -.implements.-> spi
    vies -.implements.-> spi
    subenr -->|composes ordered steps| steps
    revenr -->|composes ordered steps| steps
    revenr -->|composes the VIES step| vies
    steps -->|"write(): injects the writers"| rec
    steps -->|"write(): appendEvidence"| writer
    steps -->|"register steps archive the extract"| attr
    vies -->|"write(): appendEvidence"| writer
    guards -.implements.-> spi
    gsteps -->|composed by| guards
    resolver -->|"CDI @All, filters by family + country"| spi
    run --> resolver
    run --> guards
    run -->|"per step: enrich → vet → write(survivors)"| steps
    chk -->|"reads the latest run via core reader seams"| spi
    chk -->|"reads the register snapshot"| attr
    chk -->|"reads the VIES verdict"| vies
    run -.observes.-> evt
    gsteps -.asks the overwrite lock.-> trust
    rec -.asks the inherited status.-> trust
    core -. "ArchUnit: core must NOT depend on marketplace/association; marketplace not on association" .- assocapp
```

The trigger wiring lives in the lifecycle shell [
`OnboardingTransitionsImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java)
and the intake path [
`OnboardingRequestServiceImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java);
see §3–§4. The Review trigger crosses threads as the CDI async event [
`ExternalEnrichmentTriggered`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/ExternalEnrichmentTriggered.java).
The reusable checks that make a run's effect visible include 
`IdentifierEuidVerifiedCheck`
(`identifier.euid.verified`, composed into the NL, BE and DE admission requirements); the derived VAT number shows through `identifier.vat-valid` (BE composes no separate presence check). §5 lists the full set. The NL and BE country evaluators (
`AssociationNlOnboardingEvaluator`, 
`AssociationBeOnboardingEvaluator`)
compose them; DE, which has no enricher, composes only `identifier.euid.verified` of them.

---

## 3. Enrichment Run flow (synchronous fixpoint loop)

Since [ADR-00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md) ruling 4 an Enrichment Run is a
**predictable synchronous fixpoint loop**: it repeats full sequential passes over the resolved enrichers' steps and
**terminates as soon as a whole pass records no new facts** (a [
`MAX_PASSES`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRun.java) cap guards a
pathological producer). It no longer brackets `evaluate → enrich → evaluate`: the
Evaluator is irrelevant to termination (what bounds the run is whether new *facts* appeared), and the manual [
`EvaluationDelta`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EvaluationDelta.java) is computed at the
service call-site around the whole run, outside loop control. A pass walks each resolved enricher's `steps()` in order
and runs **per step** the triple `step.enrich(view, timeout)` → `guard.vet` → `step.write(survivors, request)`, with
per-step failure isolation: a throwing step folds `FAILED` into its owning enricher's outcome but never aborts its
siblings. A step derives from a read-only [
`EnrichmentView`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentView.java) — request id
and each identifier's URI with the provenance its live Evidence records, but no validation status — which the run
builds once at the top of each pass: every step of a pass reads the request as the earlier passes left it, and a
sibling's write in the same pass reaches it on the next pass. The guard reads a read-only [
`GuardView`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/GuardView.java) — request id, legal name,
Intake Country and each identifier's `IdentifierView` — which the run builds from the live request immediately before
each step's vet ([TDR-CORE-0099](../09-decisions/tdr/TDR-CORE-0099-onboarding-spis-take-a-read-only-view-per-adapter-role.md)). Because
the view is rebuilt per step and writing is per step, a later step vets and writes against the facts an earlier step just
persisted, in the same pass. Trust stays on the write side: `OnboardingRequestWriter` resolves the source identifier on
the live request at write time and asks `DerivedIdentifierPolicy` for the inherited status, so a source verified after
the guard's view was built still passes Verified on. **A collision ends the run** ([ADR-00032 §6](../09-decisions/00032-attributes-evidence-attestations.md)):
each blocked write carries a [
`BlockedIdentifierWrite.Reason`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/BlockedIdentifierWrite.java)
— `COLLISION` (a protected identifier under the same scheme), `FOREIGN_COUNTRY` or `NAME_MISMATCH` (COMP-1888). Once a
step's verdict blocks a write, that step still writes its survivors; a `COLLISION` then ends the run — no later step
and no further pass runs, and the record reads `CONFLICT`, naming the step — while a country or name block is only
recorded (once, although a later pass proposes it again) and the run carries on. Because nothing was written, the next
run proposes and blocks that value again until an admin resolves the discrepancy. A guard step that only narrows the
proposed facts is no conflict.
Because the run can only end on a *reported* blocked write, `OnboardingGuards` accepts only a guard that reports them
(the core-internal `ReportingGuardEvaluator`) and fails the boot, naming the class, on any other `GuardEvaluator`. A
country guard shipped outside core therefore needs blocked-write reporting opened on the SPI first.

<!-- derived-from: onboarding/internal/EnrichmentRun.java (run, runPass, runStep, runSubmission, runManual, onExternalEnrichmentTriggered, recordBlocked), OnboardingTransitionsImpl.java (submit, resubmit), OnboardingGuards.java, GuardVerdict.java, BlockedIdentifierWrite.java (Reason), PlainEvidenceWriter.java, org/bdinetwork/asr/onboarding/{EnrichmentStep,EnrichmentResult,GuardEvaluator}.java, org/bdinetwork/asr/onboarding/OnboardingRequestWriter.java, org/bdinetwork/asr/onboarding/EnrichmentRuns.java (LatestRun.step), org/bdinetwork/asr/onboarding/OnboardingEnrichment.java (evaluate, evaluateForReview), ADR-00030, COMP-308 -->

```mermaid
sequenceDiagram
    actor Req as Requestor
    participant T as OnboardingTransitionsImpl
    participant R as EnrichmentRun
    participant E as OnboardingEnrichments
    participant Enr as SubmissionEnricher (assembled)
    participant S as EnrichmentStep of F (atomic)
    participant G as OnboardingGuards
    participant W as writers the step injects (EvidenceWriter + OnboardingRequestWriter)

    Req->>T: submit(id) / resubmit(id)
    T->>R: runSubmission(request)
    R->>E: resolve(country, SubmissionEnricher.class)
    E-->>R: the country's assembled SubmissionEnricher (first-match, 0-or-1)
    loop fixpoint pass until a pass records no new facts (MAX_PASSES cap)
        R->>Enr: steps()
        Enr-->>R: the composed steps, in execution order
        loop for each step, in order
            R->>S: enrich(view, stepTimeout) — view = EnrichmentView.of(request), built once at the top of the pass
            S-->>R: EnrichmentResult of F — facts + wasTimedOut (or timedOut no-change, which skips vet and write)
            R->>G: vet(GuardView.of(request), result) — view built just before this vet
            G-->>R: GuardVerdict of F — survivors + blocked writes
            R->>S: write(survivors, request)
            S->>W: writeIdentifier / appendEvidence (writers it injects)
            Note over R,W: the guard vets BEFORE write, so write sees only survivors and the B3 write-guard (a guard step) runs exactly once before any write. Vetting is kind-preserving, so the survivors arrive as the step's own kind F. A throwing step is caught here — its siblings still run.
            Note over R,S: a verdict with a COLLISION block ends the run here, after the write — no later step, no further pass. A FOREIGN_COUNTRY or NAME_MISMATCH block is recorded and the run carries on.
        end
        Note over R,S: a pass with no surviving fact from any step ends the loop
    end
    R->>R: persist EnrichmentRunRecord — trigger, CONFLICT/FAILED/SUCCEEDED, blocked writes, one EnricherOutcome (with its StepOutcomes) per enricher
    R-->>T: void
    T->>T: guardSubmittable, transition
    Note over T,R: submit and resubmit — the two entries into NeedsReview (COMP-410) — additionally fire ExternalEnrichmentTriggered — AfterCommitEnrichmentDispatch re-fires it async AFTER commit, running the ReviewEnricher once to a fixpoint (lands once, no loop re-entry). Manual Enrich now runs BOTH families sync and the EvaluationDelta is computed at the enrichManually call-site.
```

Each **step** call is handed a per-call timeout (`asr.enrichment.step-timeout`, default `PT30S`, in 
`application.properties`): a **synchronous** step
ignores it; one that bounds an async wait caps that wait and returns [
`EnrichmentResult.timedOut()`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentResult.java) — a
*no-change* verdict that produces no facts, does not block termination and is naturally retried on the next pass, so a
persistent timeout never stalls the loop. Redundant external calls are avoided **inside** the steps by input-level
idempotence over the persisted facts, read off the step's [
`EnrichmentView`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentView.java)
(`hasOutputFrom` for the register/oracle append pattern, `hasDerivedIdentifierUnder` for the mint pattern) — the
persisted output *is* the ledger, so only newly-appeared inputs trigger a fresh call. The guard cannot save the call,
only drop the redundant *output*.

Every run — Submission, Review or Manual — persists an [
`EnrichmentRunRecord`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRunRecord.java)
(trigger, CONFLICT/FAILED/SUCCEEDED + reason, blocked writes), so a failed paid poll is admin-visible state, recovered via the
COMP-189 manual "Enrich now" trigger. Because every external call runs inside the run's transaction, **every register
channel carries short pinned timeouts** (3s connect / 5s read, configurable per channel in 
`application.properties`): the KVK, GLEIF, VIES and
kbodata.app MicroProfile rest-clients via `quarkus.rest-client.*.{connect,read}-timeout`. A hung register therefore
lands as this step's failure instead of pinning a pooled DB connection. Each register step translates a transport or HTTP failure into an admin-readable reason (unauthorized/forbidden, or the HTTP status the register answered) before it lands on the record. A register's **negative answer** is not a lookup failure: for example, the KVK and CBE steps turn a 404 into `RegisterFacts.notFound`, and the KVK step turns a 400 into `RegisterFacts.rejectedAsInvalid`. These facts are archived as a `Rejected` `RegisterExtract`, so the run succeeds, the
input-level idempotence stops a re-poll, and the 
`register.entry-present`
check turns FAILED (COMP-1076). The register and VAT checks judge the newest live attestation of that evidence on the
identifier under judgement, through the shared 
`EnrichedAttestations`
read, and an administrator's rejection of the extract or verdict moves their outcome as a not-found answer does. Since COMP-202 a guard-blocked write is also
checklist-visible: the ADVISORY 
`register.no-blocked-writes`
check reads the latest run through the [
`EnrichmentRuns`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentRuns.java) reader seam and turns
FAILED when the run carries blocked writes of any reason; each `BlockedWrite` names its reason, and a row recorded
before reasons existed reads as `COLLISION`.

**Per-enricher run report (COMP-192).** The record carries **one [
`EnricherOutcome`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnricherOutcome.java) per
resolved enricher** (JSON column `enricher_outcomes`), aggregated across passes: `OK` (produced facts), `FAILED`
(threw — each failing enricher keeps *its own* reason, never null), `NOTHING_TO_RUN` (ran fine, derived nothing), or the
ADR-00030 addition `TIMED_OUT` (a bounded call kept timing out every pass — distinct from NOTHING_TO_RUN so an admin can
tell an unreachable source from one that had nothing to contribute). Semantics:

- **Isolation** — one enricher throwing never aborts the run; every other enricher still runs and its Evidence stays
  recorded (TDR-CORE-0113 B2 rejected "failure loses the rest of the run").
- **Run-level status is three-valued** — CONFLICT once a guard blocked a write as a `COLLISION` and so ended the run
  (a country or name block alone leaves the status to the other rules), else FAILED as
  soon as ANY enricher failed, else SUCCEEDED (`failureReason` = the conflicting step, then the joined summary of every
  failing enricher). Deliberately no PARTIAL value.
- **Per-step outcomes** — each `EnricherOutcome` carries one
  [`StepOutcome`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/StepOutcome.java) per step
  that ran, folded across passes with the same precedence. [
  `EnrichmentRuns.LatestRun`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentRuns.java)
  exposes the run status and these step reports. A Manual run runs both trigger families, so one step can report from
  two enrichers; `LatestRun.step` then returns a `FAILED` or `TIMED_OUT` report over a clean one. Only the admin's
  review read, [
  `OnboardingEnrichment.evaluateForReview`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEnrichment.java),
  reads the run, to put an awaited step's `FAILED` or `TIMED_OUT` outcome (and failure reason) on a PENDING check; the
  check's own outcome stays PENDING. The submit and approve guards, the admin-list rollup and the requestor's read use
  `evaluate`, which never reads the run.
- **Deterministic order** — [
  `OnboardingEnrichments.resolve`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingEnrichments.java)
  takes the first supporting enricher of the family by CDI `@All` priority order, and the per-outcome name is the
  enricher's scope-independent [
  `getName()`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEnricher.java) (COMP-266/COMP-203, by
  convention the simple class name), never the generated `_ClientProxy` alias a `getClass()`-derived key would surface.
- **Admin surface** — `GET {id}/enrichment-run` and the review screen render each enricher's own outcome; recovery stays
  the manual "Enrich now" re-run, idempotent for the already-succeeded steps through the guard's B3 same-value drop and
  the steps' input-level idempotence.

The initial-submit Submission run also fires from [
`OnboardingRequestServiceImpl.save`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java)
(intake creation), because the lifecycle has no distinct *submit* verb at intake — intake creation *is* the first
submit.

---

## 4. Trigger points (when a run fires)

The trigger→family policy is owned by the orchestrator, not the enricher
([ADR-00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md) ruling 1 replaced the ADR-00026 cost
tiers). The [
`EnrichmentRunRecord.TriggerKind`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentRunRecord.java)
values are now **SUBMISSION, REVIEW, MANUAL**.

<!-- derived-from: OnboardingTransitionsImpl.java (submit, resubmit), OnboardingRequestServiceImpl.java (save, enrichManually, importAll), EnrichmentRun.java (runSubmission, runManual, onExternalEnrichmentTriggered), AfterCommitEnrichmentDispatch.java, EnrichmentInFlight.java, ADR-00030, COMP-410, COMP-2123 -->

**COMP-410 collapsed the review states.** The lifecycle no longer has a `Submitted` state an admin claims: the
statuses are `Created, InProgress, SentBack, NeedsReview, Approved, Declined, Cancelled, Archived`
([`OnboardingRequest.Status`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/entity/OnboardingRequest.java)),
and the admin's former `startReview` verb is gone. `submit` now lands a request **directly** in `NeedsReview`, so the
Review Enrichment Run is dispatched from [
`submit`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java) and [
`resubmit`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java) —
the two, and only two, entries into review.

| Trigger point                                        | Source                                                                 | Family                     | Dispatch                                                                                                                | Status                                                                                                                             |
|------------------------------------------------------|------------------------------------------------------------------------|----------------------------|-------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------|
| Intake (creation into `Created`, COMP-252)           | `OnboardingRequestServiceImpl.save` → `runSubmission`                  | Submission                 | synchronous                                                                                                             | ✅                                                                                                                                 |
| Submit (`Created`\|`InProgress`\|`SentBack` → `NeedsReview`) | `OnboardingTransitionsImpl.submit` → `runSubmission`                   | Submission                 | synchronous, before the submit gate                                                                                     | ✅                                                                                                                                 |
| Submit — entry into review (COMP-410)                | `OnboardingTransitionsImpl.submit` → `externalEnrichmentTrigger.fire`  | Review                     | commit-then-fire: sync `fire` → `AFTER_SUCCESS` observer → `fireAsync` → `@ObservesAsync`; lands once, no loop re-entry | ✅ live (COMP-190 NL KVK when `kvk.api.key`; COMP-194/COMP-206/COMP-334 BE KBO when `cbe.kbodata.token` is set; GLEIF/VIES shared) |
| Resubmit (`SentBack` → `NeedsReview`)                | `OnboardingTransitionsImpl.resubmit` → `runSubmission`                 | Submission                 | synchronous, before the submit gate                                                                                     | ✅                                                                                                                                 |
| Resubmit — entry into review                         | `OnboardingTransitionsImpl.resubmit` → `externalEnrichmentTrigger.fire`| Review                     | commit-then-fire (as above) — same request also ran the Submission family synchronously                                 | ✅ live                                                                                                                            |
| Manual "Enrich now" (admin, any open status)         | `OnboardingRequestServiceImpl.enrichManually` → `runManual` (COMP-189) | Submission + Review (both) | synchronous — the admin waits for the delta, computed at the call-site                                                  | ✅                                                                                                                                 |
| Bulk import                                          | `OnboardingRequestServiceImpl.importAll`                               | —                          | not wired                                                                                                               | ⚪ deliberately excluded (ADR-00025 gate)                                                                                          |

The pre-COMP-190 caveat (the Review dispatch firing before the transition committed) is resolved: [
`AfterCommitEnrichmentDispatch`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/AfterCommitEnrichmentDispatch.java)
observes the sync event only in `TransactionPhase.AFTER_SUCCESS` and re-fires it async, so the paid poll always reloads
a committed row and a rolled-back transition never spends a call. At-most-once by design — no retry, no outbox; recovery
is the manual trigger. Since COMP-2123 the dispatch also counts each async run on the [
`EnrichmentInFlight`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EnrichmentInFlight.java)
gauge, from the hand-off to the executor until the observer's transaction has committed or failed; the gauge changes
nothing about delivery, and only the integration-test fixtures' onboarding wipe reads it, waiting until it is settled so
a run's late commit cannot race the wipe. The async Review run itself fires **no** further event, so a late async result lands exactly once
and any cascade waits for the next trigger
([ADR-00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md) ruling 4).

---

## 5. Seam summary

> **Downstream example:** Country-specific check compositions below, including one association's NL/BE judgement described
> in its own registered-company judgement TDR,
> describe association implementations, not Core-wide rules. Each association owns its own check composition.

<!-- derived-from: org/bdinetwork/asr/onboarding/, org/bdinetwork/asr/common/, org/bdinetwork/asr/attribute/, onboarding/internal/, org/bdinetwork/asr/common/{CompanyNames,ScopedBatch}.java, ADR-00026, ADR-00029, ADR-00030, ADR-00032, TDR-CORE-0053, COMP-308, COMP-371, COMP-1888, COMP-2116, COMP-2123, COMP-2180, COMP-2192 -->

| Element                                                                                                            | Kind                                                                                                                                                                                                                                           | Where                                                    | Status                                                          |
|--------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------|-----------------------------------------------------------------|
| `OnboardingEnricher` (`getName()`, `supports(country)`, `steps()`)                                                 | assembled SPI (contract) — **pure composition** since COMP-308: no `enrich`, no write-back of its own                                                                                                                                          | `org.bdinetwork.asr.onboarding`                                 | ✅                                                              |
| `SubmissionEnricher` / `ReviewEnricher`                                                                            | trigger-family SPIs — the resolution axis that replaced the cost tiers (ADR-00030 ruling 1)                                                                                                                                                    | `org.bdinetwork.asr.onboarding`                                 | ✅                                                              |
| `EnrichmentStep<F>`                                                                                                | atomic enrich operation composed into an assembled enricher; `F` is the fact kind it emits (COMP-308), so its own `write` receives `List<F>`; the loop holds them as `EnrichmentStep<?>`                                                       | `org.bdinetwork.asr.onboarding`                                 | ✅                                                              |
| `EnrichmentResult<F>` (facts + `wasTimedOut`)                                                                      | the step's facts in its own kind; the guard is kind-preserving, so `F` survives `enrich → vet → write`                                                                                                                                         | `org.bdinetwork.asr.onboarding`                                 | ✅                                                              |
| `EnrichmentFact` (+ `DerivedIdentifier` / `RegisterFacts` / `VatValidity`)                                         | open fact kinds (ADR-00029); `RegisterFacts.notFound` / `.rejectedAsInvalid` distinguish a missing entry from an identifier refused as invalid                                                                                                                                           | `EnrichmentFact` in `org.bdinetwork.asr.common`, `RegisterFacts` in `org.bdinetwork.asr.attribute`, the others in `org.bdinetwork.asr.onboarding` | ✅                                                              |
| `EnrichmentStep.write(List<F>, request)` (COMP-291/292 → COMP-308)                                                 | **step-owned** write-back; the step persists the very facts it derived, in its own kind, through the writers it injects                                                                                                                        | `org.bdinetwork.asr.onboarding`                                 | ✅                                                              |
| `GuardEvaluator.vet` (+ internal `GuardStep`/`GuardVerdict<F>`, COMP-280/308)                                      | assembled, country-resolved write-path guard (allow/block/filter → survivors), **kind-preserving** — it may drop a fact, never fabricate one                                                                                                   | `org.bdinetwork.asr.onboarding` (impl in `onboarding.internal`) | ✅                                                              |
| `EvidenceWriter` (plain pen over `AttributeWithEvidence`; `PlainEvidenceWriter`)                                   | non-judging append-only Evidence write vocabulary                                                                                                                                                                                              | `org.bdinetwork.asr.onboarding` (impl in `onboarding.internal`) | ✅                                                              |
| `EnrichmentView`                                                                                                   | what a step reads: a read-only, entity-free view of the request with every earlier write of the run, rebuilt after a step writes, answering input-level idempotence over the persisted facts (`hasOutputFrom` / `hasDerivedIdentifierUnder`) (TDR-CORE-0099)| `org.bdinetwork.asr.onboarding`                                 | ✅                                                              |
| `OnboardingEnrichments`                                                                                            | family + country resolver (first-match, 0-or-1)                                                                                                                                                                                                | `onboarding.internal`                                    | ✅                                                              |
| `OnboardingGuards`                                                                                                 | guard resolver (first-match, total via the universal floor)                                                                                                                                                                                    | `onboarding.internal`                                    | ✅                                                              |
| `EnrichmentRun`                                                                                                    | orchestrator — synchronous fixpoint loop (`MAX_PASSES` cap), Submission/Manual sync, Review async                                                                                                                                              | `onboarding.internal`                                    | ✅                                                              |
| `DefaultOnboardingGuard`                                                                                           | universal assembled guard (`@Priority(MIN_VALUE)`) composing the four guard steps in order: B3, same-country, name match, one-value-per-scheme                                                                                                 | `onboarding.internal`                                    | ✅                                                              |
| `VerifiedIdentifierWriteGuardStep`                                                                                 | the TDR-CORE-0113 B3 write-guard, extracted out of the writer into an explicit step (ADR-00030 ruling 2), first in the chain; drops a re-proposed present value together with every sibling the step proposes under that scheme, and blocks a differing value that collides with a protected identifier as `COLLISION`, which ends the run; asks `DerivedIdentifierPolicy` which collisions are overwritable | `onboarding.internal`                                    | ✅                                                              |
| `AttributeLifecycle`                                                                                               | the attribute lifecycle policy (pure static) — the legal manual verify/reject edges into `Status.Verified`/`Rejected` and the revisable acceptance-decision answer        | `org.bdinetwork.asr.attribute` (TDR-CORE-0053) | ✅                                                              |
| `DerivedIdentifierPolicy`                                                                                          | the derived-identifier trust policy (pure static) — the status a derivation inherits from its source, and the overwritable-derivation lock        | `org.bdinetwork.asr.attribute` (TDR-CORE-0053) | ✅                                                              |
| `OneDerivedValuePerSchemeGuardStep`                                                                                | narrows **one step's** convert-all output to one derived value per scheme (first in processing order wins); cross-step and already-persisted collisions are the B3 step's job                                                    | `onboarding.internal`                                    | ✅                                                              |
| `SameCountryGuardStep`                                                                                             | blocks a derived identifier whose `ReportedSubject` country differs from the Intake Country (a foreign sister's LEI; GLEIF's country is the jurisdiction's, else the legal address's); reported as `FOREIGN_COUNTRY`; the run continues | `onboarding.internal`                                    | ✅                                                              |
| `NameMatchGuardStep`                                                                                               | blocks a looked-up identifier (one carrying a `ReportedSubject`) unless a name its source reports names the same company as the legal name under `CompanyNames` — case, diacritics, punctuation and an omitted legal form do not tell names apart, two differing legal forms do; single hits and nameless hits included; reported as `NAME_MISMATCH`; the run continues | `onboarding.internal`                                    | ✅                                                              |
| `OnboardingRequestWriter`                                                                                          | new-fact writer over `OnboardingRequest` — attach/overwrite derived identifiers with the trust inheritance `DerivedIdentifierPolicy` decides; resolve an existing identifier to append onto (took over the deleted per-kind recorders' identifier path) | `org.bdinetwork.asr.onboarding`                          | ✅                                                              |
| `register.name-match`, `register.active`                                                                           | pure offline register checks (NL **and** BE; name-match compares against every register denomination; both NOT_APPLICABLE on a not-found extract)                                                                                                                                          | `org.bdinetwork.marketplace.asr.checks`                  | ✅                                                              |
| `register.entry-present` | pure offline register check (NL **and** BE, COMP-1076) — reads the newest live `present` attestation on the request's register identifier, from an automatic `RegisterExtract` or from a `RegisterExtractDocument` the applicant uploaded (BE only: `AssociationBeEvidenceTypeCatalogue` admits it on the KBO scheme, and only this check reads it, since a PDF carries no register answer for name-match or active): SATISFIED when approved, FAILED when rejected (a not-found answer, or an admin rejection), PENDING while awaiting a verdict or before any poll; ADVISORY at submit, BLOCKS at approval (admin-overridable, ceiling BLOCKS) | `org.bdinetwork.marketplace.asr.checks` | ✅ |
| `identifier.vat-valid` (`IdentifierVatValidCheck`) | pure offline VAT-validity check (NL **and** BE, ADVISORY; COMP-195 — from the newest live `VatValidation` `active` attestation on the VAT identifier; NOT_APPLICABLE without a VAT identifier; an invalid verdict never auto-rejects)                                                                                                   | `org.bdinetwork.marketplace.asr.checks`                  | ✅                                                              |
| `register.no-blocked-writes`                                                                                       | pure offline check over the latest run's guard-blocked writes of every reason — `COLLISION`, `FOREIGN_COUNTRY`, `NAME_MISMATCH` (NL **and** BE, ADVISORY; COMP-202, COMP-1888) | `org.bdinetwork.marketplace.asr.checks`                  | ✅                                                              |
| `identifier.euid.verified` / `.kbo.verified` / `.lei.verified` (`IdentifierSchemeVerifiedCheck` subclasses) | per-scheme verification checks (TDR-MARKETPLACE-0056) over the identifiers' validation status — the status enrichment set through `DerivedIdentifierPolicy` inheritance; each declares only the enrichment evidence that verifies its scheme (`EuidDerivation`, `RegisterExtract`, `LeiCheck`). NL and BE compose euid/lei and DE composes euid — the kvk and kbo checks are composed nowhere, since the `valid-registered-company` judgement covers the primary register number (an association-level TDR); ADVISORY on both axes in NL and BE, while DE's euid check is ADVISORY at submit and BLOCKS at approval (an association-level TDR removed the VAT scheme check and the RSIN) | `org.bdinetwork.marketplace.asr.checks` | ✅ |
| `verification.on-file` (`VerificationOnFileCheck`) | pure offline proof-of-control check (NL only; BLOCKS at submit and resubmit, ADVISORY at accept) — SATISFIED when the request's identifiers carry a live `Approved` eHerkenning attestation or a live Mandate document that is not `Rejected` or `Expired`; NOT_APPLICABLE without an identifier | `org.bdinetwork.marketplace.asr.checks` | ✅ |
| `RegisterExtracts`                                                                                                 | offline reader/writer seam over the persisted register snapshot, read back by the evidence behind the attestation a check judged (`extractOf`; `RegisterView.entryFound` distinguishes a not-found answer); written through the shared `RegisterExtractArchival` helper; `withPrefetched` batches one admin-list page's snapshots into one statement (COMP-2141/COMP-2180)                                 | `org.bdinetwork.asr.attribute` (impl in `attribute.internal`)   | ✅                                                              |
| `VatValidations`                                                                                                   | offline reader seam over a persisted VIES verdict (COMP-195 — parses the `VatValidation` Evidence behind the attestation a check judged; moved out of core with the VIES module, COMP-332)                                                                                                                      | `org.bdinetwork.marketplace.asr.vies` (impl in `vies.internal`) | ✅                                                              |
| `EnrichmentRuns`                                                                                                   | offline reader seam over the latest run's status, blocked writes (each with its reason) and per-step outcomes (COMP-202); `withLatestPrefetched` batches one admin-list page's latest runs into one statement, visible on the calling thread only through a `ScopedBatch` (COMP-2141/COMP-2180) | `org.bdinetwork.asr.onboarding` (impl in `onboarding.internal`) | ✅                                                              |
| `EnrichmentRunRecord` (+ repository)                                                                               | persisted run report: trigger, status, failure reason, blocked writes, per-enricher outcomes (COMP-192)                                                                                                                                        | `onboarding.internal`                                    | ✅                                                              |
| `EnricherOutcome` {OK, FAILED, NOTHING_TO_RUN, TIMED_OUT}                                                          | per-enricher report entry, one per resolved enricher (TIMED_OUT added by ADR-00030 ruling 4)                                                                                                                                                   | `onboarding.internal`                                    | ✅                                                              |
| `AfterCommitEnrichmentDispatch`                                                                                    | commit-then-fire bridge for the Review trigger                                                                                                                                                                                                 | `onboarding.internal`                                    | ✅                                                              |
| `EnrichmentInFlight` (COMP-2123)                                                                                   | settle gauge over the dispatched, unfinished async Review runs; read only by the integration-test fixtures' wipe                                                                                                                               | `onboarding.internal`                                    | ✅                                                              |
| `AssociationNlSubmissionEnricher` / `AssociationBeSubmissionEnricher`                                                              | assembled Submission enrichers (NL: EUID; BE: EUID + VAT)                                                                                                                                                                                      | `<association>.asr.onboarding.nl` / `.be`                       | ✅                                                              |
| `AssociationNlReviewEnricher` / `AssociationBeReviewEnricher`                                                                      | assembled Review enrichers (register poll + shared GLEIF + shared VIES; gated steps composed only when resolvable)                                                                                                                             | `<association>.asr.onboarding.nl` / `.be`                       | ✅                                                              |
| `NlEuidEnricher` (`NLNHR.<kvk>`)                                                                                   | Submission step — `EnrichmentStep<DerivedIdentifier>`                                                                                                                                                                                          | `org.bdinetwork.marketplace.asr.onboarding`              | ✅                                                              |
| `BeEuidEnricher` (`BEKBOBCE.<kbo 4-3-3>`, only a 10-digit KBO starting 0 or 1, COMP-2116)                          | Submission step — `EnrichmentStep<DerivedIdentifier>`                                                                                                                                                                                          | `org.bdinetwork.marketplace.asr.onboarding`              | ✅                                                              |
| `BeVatEnricher` (`BE<kbo>`, mod-97-gated)                                                                          | Submission step — `EnrichmentStep<DerivedIdentifier>`                                                                                                                                                                                          | `org.bdinetwork.marketplace.asr.onboarding`              | ✅                                                              |
| DE Submission / DE Review enricher                                                                                 | Submission / Review step                                                                                                                                                                                                                       | —                                                        | ⚪ shape-only                                                   |
| `NlKvkEnricher` (KVK Basisprofiel, one call per run)                                                               | Review register step — still declared `EnrichmentStep<EnrichmentFact>` with a `switch`, but register facts only since an association-level TDR removed the RSIN (no derived RSIN); a 404 yields `RegisterFacts.notFound`, a 400 `RegisterFacts.rejectedAsInvalid` (TDR-MARKETPLACE-0065)                                                                           | `org.bdinetwork.marketplace.asr.onboarding.kvk`          | ✅ live (inactive without `kvk.api.key`)                        |
| `BeKboEnricher` (CBE register via kbodata.app, one seam call per run, register facts only)                        | Review register step — `EnrichmentStep<RegisterFacts>`; a 404 yields `RegisterFacts.notFound`, a found enterprise with no denomination fails the run                                                                                                                                                                                         | `org.bdinetwork.marketplace.asr.onboarding.kbo`          | ✅ live (inactive without `cbe.kbodata.token`)                  |
| `CbePublicSearchClient` / `KbodataCbeClient` (kbodata.app REST v2 wrapper, the only channel; TDR-MARKETPLACE-0009 Amendment 2) | one-operation client seam + adapter                                                                                                                                                                                                            | `org.bdinetwork.marketplace.asr.onboarding.kbo`          | ✅ (stubbed in CI; live smoke skip-gated)                       |
| `GleifEnricher` (GLEIF lei-records, NL+BE, keyless)                                                                | shared Review step — `EnrichmentStep<DerivedIdentifier>`; each found LEI carries a `ReportedSubject` for the country and name guard steps (COMP-1888)                                                                                         | `org.bdinetwork.marketplace.asr.onboarding.gleif`        | ✅ live (on by default in every environment since COMP-2192; inactive with `gleif.enabled=false`, and under `%test`; stubbed in CI) |
| `ViesEnricher` (EU VIES `check-vat-number`, NL+BE, keyless VAT-validity oracle — no derived identifier)            | shared Review step — `EnrichmentStep<VatValidity>`                                                                                                                                                                                             | `org.bdinetwork.marketplace.asr.vies`                    | ✅ live (always composed; stubbed in CI, live smoke skip-gated) |
| `ViesClient` (MicroProfile REST, parses the HTTP-200 fault body — `actionSucceed`/`errorWrappers`)                 | keyless client seam                                                                                                                                                                                                                            | `org.bdinetwork.marketplace.asr.vies`                    | ✅                                                              |

---

## Related documents

- Downstream example: Marketplace Catalogue — the menu of every check and enrichment step the marketplace
  module offers, with triggers and activation keys.
- [ADR-00030 — Assembled enricher, first-class guard & recorder-in-result](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md) —
  the reshape this reflects (COMP-279..282). It records the pre-generics signatures as history: the recorder was
  dissolved into the enricher by COMP-291 and the write-back then pushed down onto the atomic step by COMP-308 — this
  document is the current shape.
- [ADR-00029 — EnrichmentFact open-recorder seam](../09-decisions/00029-enrichment-fact-open-recorder-seam.md) — the
  open fact-kind model, now the `F` a step is parameterized by.
- [ADR-00026 — Onboarding Enricher seam](../09-decisions/00026-onboarding-enricher-seam.md) — the original design
  ADR-00030 reshapes.
- [ADR-00024 — Onboarding Evaluator seam](../09-decisions/00024-onboarding-evaluator-seam.md) — the pure judge the run
  runs alongside.
- [ADR-00012 — Onboarding request lifecycle transition seam](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md) —
  the lifecycle the triggers hang off.
- [ADR-00022 — Module seam pattern](../09-decisions/00022-module-seam-pattern.md) — core-vs-implementor layering.
- [TDR-CORE-0053 — The attribute module owns evidence-carrying facts](../09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) —
  the `org.bdinetwork.asr.attribute` module that now holds `AttributeLifecycle`, `DerivedIdentifierPolicy` and the
  evidence-owned seams.
- Downstream example: TDR-MARKETPLACE-0056 — Per-scheme identifier verification checks —
  the `identifier.<scheme>.verified` checks that read the status enrichment sets.
- [SPI & Seam Architecture (as-built, `bdi-core/docs/arc42/05-building-blocks/bdi-spi-seam-architecture.md`)](bdi-spi-seam-architecture.md) — sibling IST doc for the other seams.
- Identifier Enrichment Architecture (archived in the former monorepo) — archived earlier design; kept for its background on register data sources.
- Downstream example: an association application's Building Blocks — its SOLL component tree (not in this repository).
