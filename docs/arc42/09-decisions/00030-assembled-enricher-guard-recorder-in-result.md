---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00030: Assembled Enricher & Guard pattern, recorder-in-result write-back, synchronous fixpoint loop

*Date: 2026-07-20*
*Status: Proposed*
*Deciders: Hartmut Benz*

> **Amended by COMP-1239, 2026-09-28 — a guard conflict ends the run (ruling 4).** Following
> [ADR-00032 §6](00032-attributes-evidence-attestations.md#6-enricher-and-enrichment-run), an Enrichment Run no longer
> only stops on a pass that produces no new facts: it also stops **as soon as a step's guard verdict blocks a write**
> (a `BlockedIdentifierWrite`). That step still writes its survivors; no later step and no further pass runs. The run
> record's status becomes three-valued — `CONFLICT` (outranking `FAILED`), `FAILED`, `SUCCEEDED` — and its
> `failureReason` names the conflicting step. A guard step that only narrows the proposed facts (no blocked write) is
> not a conflict. Each enricher outcome also carries one outcome per step, which the `EnrichmentRuns` read model exposes
> so an evaluation can say why a PENDING check's awaited step failed or timed out.

> **Amended by COMP-308 (build COMP-317), 2026-07-23 — write-back pushed DOWN onto the atomic step; the assembled
enricher becomes pure composition.**
> This supersedes the COMP-291 amendment below. The write-back method no longer lives on
> the enricher (`apply(survivors, request)` is **removed** from the SPI). Instead:
> - **`OnboardingEnricher` is pure composition**: it exposes `List<EnrichmentStep> steps()`
>   plus `supports(country)`, `getName()` and its trigger-family marker (`SubmissionEnricher`
>   / `ReviewEnricher`) — and **nothing else**. `enrich()`, `enrich(request, timeout)` and
>   `apply(...)` are all **removed** from the enricher SPI; the **core loop drives the steps**.
> - **The triple runs at STEP granularity**: `enrich → guard.vet → write` executes **per
    > step**, nested inside a per-enricher outer loop kept **only for outcome grouping** (the
>   run-record layer is unchanged — ruling 7 of COMP-308).
> - **Write-back is `write(List<EnrichmentFact> survivors, OnboardingRequest request)` ON
    > THE STEP** (renamed from the enricher's `apply`), a **default no-op** on the
>   `EnrichmentStep` interface. Each step writes **only the kinds it emits**, so the former
>   foreign-kind `default → throw IllegalStateException` is **struck as structurally
    > impossible** (a step cannot receive a kind it did not emit).
> - **Per-step vetting**: the `GuardEvaluator` is still resolved **once by country**
>   (first-match), but `vet` is now called **per step** — a later step vets against the
>   **just-persisted writes** of the earlier steps in the same pass.
> - **Per-step failure isolation (ruling 8b)**: a throwing step **no longer suppresses
    > independent sibling steps** (or sibling enrichers); the owning enricher's outcome still
>   lands **FAILED** on the run record. This **explicitly supersedes/strikes the prior "the
    > assembled enricher fails/writes as a whole" framing** in this ADR (ruling 3's single
>   `apply` writing all N kinds atomically). ADR-00024's echo of that atomic-assembled
>   framing (the assembled unit judged/acted-on as one) is likewise **superseded for the
    > enricher/step path** — recorded here per the doc-only constraint; **no edit is made to
    > ADR-00024** itself.
> - **Home of the write ().** After the COMP-302..305 marketplace move, the reusable atom
>   enrichers-now-steps live in `org.bdinetwork.marketplace.asr.onboarding.*` and carry
>   their own `write()`; the assembled `<Association>*` enrichers stay in `<association>.asr.onboarding.*`.
>   The write seams the steps inject — `OnboardingRequestWriter`, `EvidenceWriter`,
>   `RegisterExtracts` — are **core** (`org.bdinetwork.asr.spi`): a legal
>   `marketplace → core` dependency.
>
> Ruling 3 and the COMP-291 banner below are rewritten/marked-superseded to this
> step-owned shape; the guard-before-write invariant (ruling 2) is unchanged — `write` still
> sees only the guard's survivors, so B3 runs before any persistence, now once per step. The
> document title and filename keep the historical *recorder-in-result* phrase for stable
> linking. See the Status History row dated 2026-07-23 (COMP-308/COMP-317).

> **Amended by COMP-291 (build COMP-292), 2026-07-21 — ruling 3 reshaped, *recorder-in-result* retired.** *(Superseded
2026-07-23 by the COMP-308 banner above: `apply` moved off the enricher and down onto the step as `write`.)*
> Write-back no longer travels in the `EnrichmentResult` as a `FactRecorder`. It is a
> method on the enricher itself: `OnboardingEnricher.apply(survivors, request)`. The
> `FactRecorder` SPI and its per-kind recorders (`DerivedIdentifierRecorder`,
> `RegisterFactsRecorder`, `VatValidityRecorder`) are **deleted**; `EnrichmentResult`
> carries **facts + `wasTimedOut` only**. The plain `EvidenceWriter` is re-typed onto the
> generic `AttributeWithEvidence` seam (`appendEvidence(AttributeWithEvidence on,
> NewEvidence)`), and the identifier attach/overwrite-with-trust-inheritance path becomes
> a **new-fact writer over `OnboardingRequest`**. Each enricher **owns its writers** and
> decides how/where its facts persist; the NL/BE review enrichers' `apply` internalise the
> register-extract archival the deleted `RegisterFactsRecorder` did. Everything else in
> this ADR stands unchanged — rulings 1, 2, 4; the guard-before-write invariant (ruling 2):
> `apply` receives only the guard's survivors, so the B3 write-guard still runs exactly
> once before any persistence even though the writer now lives on the enricher. The core
> triple becomes `enrich (pure) → guard.vet → enricher.apply(survivors, request)`. Ruling
> 3 below is rewritten to this shape; the superseded *recorder-in-result* text survives
> only in git history. See the Status History row dated 2026-07-21. The document title and
> filename keep the historical *recorder-in-result* phrase for stable linking.

> **Relationship to earlier records.** This ADR records the convergence decided in the
> 2026-07-20 design sessions (COMP-269, COMP-270, COMP-271, COMP-272; map COMP-275),
> arising from the COMP-250 review comments.
> - It **supersedes ADR-00029** (*Enrichment Fact — Open Fact Kinds, Recorder Seam,
    > Guarded Evidence Writer*). ADR-00029's central mechanism — the CDI-discovered,
>   per-fact-type `EnrichmentFactRecorder<F>`, the `EnrichmentFactDispatcher` with its
>   fact-type registry and fail-loud dispatch, and the "guard-becomes-the-writer"
>   `GuardedEvidenceWriter` — is replaced. What survives from ADR-00029 (open fact
>   kinds; the B3 write-guard semantics; kind-agnostic core; association extensibility
>   without core patches) is re-stated here in its new shape.
> - It **amends ADR-00026** (*Onboarding Enricher seam*). ADR-00026's evaluator-purity
>   invariant, country-resolution idiom, evidence-output rule and the *single*
>   write-guard all stay in force; its `CostTier {FREE, EXTERNAL}` axis is removed
>   (replaced by trigger families) and its single write-gatekeeper is reshaped from a
>   guarding writer into an explicit guard step. ADR-00026's status line is marked
>   accordingly; its body is left intact.
>
> **Sequencing (not a design decision).** ADR-00029 is already merged on the reshape
> train (PR #238). This ADR and the code rework (COMP-265–268 and the follow-on build)
> land on `main` **together**, once the rework is approved. There is therefore no
> "land-vs-hold" choice to make here — the stale note to that effect on COMP-274 is
> superseded by this observation.

## Context and Problem Statement

Three producer seams in the onboarding subsystem grew up separately and drifted apart in shape:

- The **Evaluator** (ADR-00024) settled on an *assembled* form: a concrete country class — `<Association>BeOnboardingEvaluator`,
  `<Association>NlOnboardingEvaluator`,
  `<Association>DeOnboardingEvaluator` — composes an ordered `List<OnboardingRequirement>` of atomic checks, is resolved by Intake
  Country (first-supporting match), and stays a pure judge. This is the pattern the subsystem converged *toward*.
- The **Enricher** (ADR-00026) chose a different axis: a per-country SPI self-declaring a `CostTier {FREE, EXTERNAL}`,
  with the *when-to-run* policy owned by an orchestrator keyed on the tier. There is no assembled per-country unit;
  enrichers are discovered loose and grouped by tier at run time.
- **Write-back** (ADR-00029) chose yet a third shape: an open `EnrichmentFact`
  interface recorded through a CDI-discovered, per-fact-type `EnrichmentFactRecorder<F>`, resolved by an
  `EnrichmentFactDispatcher` against a fact-type registry, with the B3 verified-identifier guard *baked into* the
  `GuardedEvidenceWriter` ("the guard becomes the writer"). The **guardrails** COMP-19 calls for ("verplichte guards")
  had no first-class model at all — the only guard in the tree was the B3 write-lock, and it was hidden inside the
  writer.

The COMP-250 review surfaced the cost of this divergence: three unrelated mental models for what is conceptually one
thing ("a country-specific producer of admission data"); a recorder-resolution apparatus (registry + dispatch +
duplicate-refusal + fail-loud orphan handling) whose weight is only justified if recorders are genuinely looked up by
type; a guard that cannot be reasoned about independently of the writer; and an
`EnrichmentRun` loop that watches the wrong signal (it brackets `evaluate → enrich →
evaluate` and terminates on evaluation change, when what actually bounds enrichment is whether new
*facts*
appeared).

The through-line the reshape hangs on: **all three follow the same assembled pattern.**
A concrete evaluator already *is* the assembled unit; enrichers and guards get the same shape. "Profile" terminology is
dropped — no new abstraction is introduced, an existing one is applied consistently.

This ADR records **what shape** that convergence takes across four settled decisions. The **build** is handed off
(AfkBuild / to-tickets); it is not done here. The decisions are written against the **target names** already decided by
in-flight renames:
`OnboardingRequirement` (was `AdmissionRequirement`, COMP-265), `Evaluation.evaluate()`
(was `Evaluation.of()`, COMP-268), the atomic step's `getName()` (COMP-266), and convert-all enrichers (COMP-267).

## Considered Options

### Option 1: Keep ADR-00026 / ADR-00029 as-is

- **Description**: leave the three seams in their current, divergent shapes — CostTier tiers for enrichers, the
  dispatcher + fact-type registry for write-back, the guard baked into the writer, and the evaluation-watching run loop.
- **Pros**: no rework; ADR-00029 is already merged (PR #238).
- **Cons**: three mental models for one concept persist; the recorder registry carries its full weight (type lookup,
  duplicate-refusal, fail-loud orphan handling) for a set of recorders that are, in practice, co-authored with their
  enrichers and never looked up cross-module; the guard is not independently reasoned about or testable; COMP-19's
  "verplichte guards" still have no first-class home; the loop terminates on the wrong signal.

### Option 2: Partial convergence

- **Description**: assemble the enrichers like evaluators, but keep ADR-00029's recorder dispatcher and the
  guard-in-writer.
- **Pros**: smaller change; the most visible drift (loose enrichers) is fixed.
- **Cons**: leaves the two subtler inconsistencies (dispatcher/registry apparatus; guard hidden in the writer) exactly
  as the review flagged them; the core write path still cannot be expressed as the plain `enrich → guard → record`
  triple.

### Option 3: Full convergence onto the assembled pattern (chosen)

- **Description**: enrichers *and* guards become concrete, country-resolved, assembled classes composing atomic steps,
  exactly like evaluators; write-back moves into the result (recorder-in-result), dissolving the dispatcher and
  registry; the B3 guard is extracted out of the writer into an explicit guard step; and the run loop becomes a
  predictable synchronous fixpoint over *facts*.
- **Pros**: one pattern spans evaluate/enrich/guard; the core write path is the plain triple
  `enrich → guard.vet → record`; the guard is first-class and independently testable; the recorder-registry apparatus
  disappears because the producer *is* the writer; the loop watches the signal that actually bounds it.
- **Cons**: supersedes a just-merged ADR (00029) and amends 00026; a mechanical but non-trivial rework of the enrichers,
  the gatekeeper split and the run loop.

**Chosen option**: Option 3.

## Decision Outcome

Four rulings, each settled in its own design session and recorded below. Together they define one assembled producer
pattern with an explicit `enrich → guard → record` core.

Shapes below are **illustrative** — they fix the structure and the vocabulary, not the final signatures/names, which
settle at build time (mirroring ADR-00026/00029's own
"illustrative" convention).

### 1. Enrichers assembled like evaluators; trigger families replace CostTier (COMP-269)

An enricher becomes a concrete class **per (country × trigger)**, composing an ordered list of atomic enrichment steps —
exactly as a country evaluator composes a
`List<OnboardingRequirement>`. No new "Profile" type: the concrete evaluator already *is* the assembled unit, and
enrichers take the same shape.

`CostTier {FREE, EXTERNAL}` is **removed**. The **trigger family** is the axis instead:

- `SubmissionEnricher` — fires on **submit → draft** (was the FREE tier);
- `ReviewEnricher` — fires on **review-start** (was the EXTERNAL tier).

Resolution mirrors the evaluators: *the `SubmissionEnricher` (resp. `ReviewEnricher`)
that `supports(country)`*, resolved by trigger-type + `supports(country)`, first-match.

The **atomic step** sheds `supports()` and `costTier()` (those move up to the concrete assembled class); it is the
enrich operation plus `getName()` (COMP-266) — and, since **COMP-308**, its own **`write(...)` write-back** (see ruling
3, as amended).

```java
// Trigger family = the resolution axis (replaces CostTier). Resolved by
// trigger-type + supports(country), first-match — the ADR-00024/00014 idiom.
public interface SubmissionEnricher extends OnboardingEnricher { } // submit -> draft
public interface ReviewEnricher     extends OnboardingEnricher { } // review-start

// A concrete enricher, one per (country × trigger), mirrors a country evaluator:
// e.g. <Association>BeSubmissionEnricher, <Association>NlReviewEnricher. It composes an ordered list of
// atomic steps, just as <Association>BeOnboardingEvaluator composes List<OnboardingRequirement>.

// COMP-308: the enricher is PURE COMPOSITION — it exposes only steps() + supports() +
// getName() + its trigger-family marker; the core loop drives the steps.
public interface OnboardingEnricher {
    List<EnrichmentStep> steps();
    boolean supports(Country country);
    String getName();
    // enrich()/enrich(request,timeout)/apply(...) REMOVED from the SPI (COMP-308).
}

// Atomic step: enrich op + name + its own write-back (COMP-308).
// supports()/costTier() removed (moved up to the assembled enricher).
public interface EnrichmentStep {
    String getName();                                 // COMP-266
    EnrichmentResult enrich(OnboardingRequest request);
    default void write(List<EnrichmentFact> survivors, OnboardingRequest request) { }  // COMP-308: default no-op
}
```

Because submit now lands in **DRAFT**, async is the default: both families run async into the draft. **Sync-vs-async is
not an SPI property** — it is a loop/orchestration concern (see ruling 4). Cost and latency are the **assembler's**
responsibility; there is no framework tier-guard. (Considered and rejected: a new "Profile" type; keeping the
`CostTier` enum as a run-time gate.)

*Bulk is **not** a third trigger family here (COMP-273, resolved 2026-07-20). **Submission + Review are enough for this
delivery.** Bulk *import* (ADR-00025) turns each row into an ordinary DRAFT `OnboardingRequest` with enrichment kept out
of the all-or-nothing intake, so imported rows already traverse Submission → Review like any other request — the per-row
fixpoint loop (ruling 4) applies per row, unchanged, and the intake gate runs before enrichment, so "timeout = no
change" never touches it. The real future distinction is **per-row vs batch** (bulk uploads processed as a batch,
favouring COMP-19's offline bulk sources) — not discovery-vs-verification; a batch-shaped
`BulkEnricher` is a follow-on effort if and when bulk gets distinct batch treatment.*

### 2. Guards first-class, mirroring evaluators; the B3 write-guard extracted (COMP-270)

Guards (COMP-19's "verplichte guards") become first-class and follow the same assembled pattern: a concrete guard class,
country-resolved, composing atomic `GuardEvaluator`
steps. A `GuardEvaluator` **vets PROPOSED facts before they are written**:
`(request, proposedFacts) → allow / block / FILTER`; only the surviving facts reach
`record`.

The **B3 write-guard is extracted** out of `VerifiedIdentifierGatekeeper` /
`GuardedEvidenceWriter` and becomes an explicit `GuardEvaluator` step (no-overwrite-of-verified, collision-blocked).
`GuardedEvidenceWriter` **degrades to a plain writer** — a bare write vocabulary (`writeIdentifier` / `appendEvidence`)
that no longer judges (see ruling 3).

```java
/// Assembled guard: concrete class, country-resolved, composing atomic GuardEvaluator
/// steps. Vets proposed facts before record; returns the survivors (allow = all,
/// block = none, filter = a subset).
public interface GuardEvaluator {
    List<EnrichmentFact> vet(OnboardingRequest request, EnrichmentResult proposed);
}
```

Call-site: **between `enrich()` and the write** (ruling 3's core triple). The guard filters **output** — it cannot
prevent a redundant external **call**; that is handled by input-level idempotence (ruling 4).

> **Amended by COMP-308 (2026-07-23) — per-step vetting.** The `GuardEvaluator` is still
> resolved **once by country** (first-match), but `vet` is now invoked **per step** rather
> than once per enricher: the triple runs at step granularity, so a later step's `vet`
> sees — and can vet against — the **just-persisted writes** of the earlier steps in the
> same pass. B3 still runs before any persistence, now once per step.

Item 5 of the review — the **"one identifier value per company"** policy — lands **here, as a guard**, *not* in the
enricher: enrichers convert **all** matches (COMP-267) and the guard filters down to the admitted set.

This **reshapes (does not reverse)** ADR-00026's "single write-gatekeeper" and ADR-00029's "the guard becomes the
writer": the guard leaves the writer and becomes an explicit step in the `enrich → guard → record` core. The write-guard
is still enforced **once**, structurally — now as a guard step rather than inside the writer. (Considered and rejected:
leaving B3 baked into the writer, per ADR-00029.)

### 3. Step-owned

`write` write-back; dispatcher + fact-type registry removed (COMP-271; reshaped by COMP-291, build COMP-292; reshaped
again by COMP-308, build COMP-317)

> **Reshaped 2026-07-23 (COMP-308) — SUPERSEDES the COMP-291 shape below.** Write-back is
> **pushed DOWN onto the atomic `EnrichmentStep`**: the method is renamed from the
> enricher's `apply` to **`write(List<EnrichmentFact> survivors, OnboardingRequest request)`
> on the step**, a **default no-op** on the `EnrichmentStep` interface. The enricher becomes
> **pure composition** — it exposes only `steps()` + `supports(country)` + `getName()` + its
> trigger-family marker; **`enrich()`, `enrich(request,timeout)` and `apply(...)` are removed
> from the enricher SPI** and the **core loop drives the steps**. The triple
> `enrich → guard.vet → write` therefore runs **per step**, nested in a per-enricher outer
> loop kept **only for outcome grouping** (run-record layer unchanged, ruling 7). Each step
> writes **only the kinds it emits**, so the foreign-kind `default → throw
> IllegalStateException` described below is **struck as structurally impossible**. Failure is
> now **isolated per step** (ruling 8b): a throwing step does not suppress independent sibling
> steps, while the owning enricher's outcome still lands FAILED — this **strikes the prior
> "the assembled enricher fails/writes as a whole" framing** (the single `apply` writing all N
> atomically) here, and supersedes ADR-00024's echo of that atomic-assembled framing for the
> enricher/step path (no edit to ADR-00024). The **COMP-291 "each enricher owns its writers"
> statement** below is superseded: the write seams now inject into the **steps** —
> `OnboardingRequestWriter`, `EvidenceWriter`, `RegisterExtracts` are **core**
> (`org.bdinetwork.asr.spi`), and after the COMP-302..305 move the atoms-now-steps carrying
> `write()` live in `org.bdinetwork.marketplace.asr.onboarding.*` (a legal `marketplace → core`
> dependency). The paragraphs and code sketch below are retained for history but read under
> this amendment.

> **Reshaped 2026-07-21 (COMP-291) — itself superseded by COMP-308 above.** The original
> COMP-271 ruling put write-back in the
> result as a `FactRecorder` ("recorder-in-result"). COMP-291 collapsed that indirection:
> **the enricher writes its own facts back through an `apply` method it owns**, so there
> is no recorder type and `EnrichmentResult` carries only facts. This subsection is
> rewritten to the reshaped shape; the paragraphs below describe what is built today.

`EnrichmentResult` carries its facts **and the `wasTimedOut` flag — nothing else**. The enricher writes its surviving
facts back through **`apply(survivors, request)`**, a method on `OnboardingEnricher`. An enricher emitting N fact kinds
implements one `apply`
that writes all N, matching only the kinds *its own* steps emit (a foreign kind is a programming error the switch
rejects, never silently ignored). *(COMP-308: this
`apply`-writes-all-N shape is superseded — write-back is now per step, each step writing only the single kind it emits;
the foreign-kind `default → throw IllegalStateException` is struck as structurally impossible.)* Write-back is thus
**co-located with the enricher in the same module** — the natural home the co-authored recorder-in-result pair only
approximated. (COMP-304: the reusable atom enrichers now live in the marketplace under
`org.bdinetwork.marketplace.asr.onboarding.*`, their
`apply` write-back travelling with them; the assembled `<Association>*` review/submission enrichers stay in
`<association>.asr.onboarding.*`. The `EvidenceWriter` /
`RegisterExtracts` seams they write through are core, rehomed to
`org.bdinetwork.asr.spi` in COMP-305 — a legal `marketplace -> core` dependency.)

`EnrichmentFactDispatcher` and the central **fact-type registry are removed** (unchanged from the original ruling).
There is no type → recorder lookup; ADR-00029's "unknown kind → FAILED / duplicate recorder → refuse startup" apparatus
**dissolves**, because the enricher *is* the writer.

Openness is preserved: an association's enricher persists its own custom facts in its own
`apply`, from its own module; the core stays ignorant of custom fact kinds and holds no registry. The **write
vocabulary** the enricher uses is a pair of injected writers it **owns as members** — no shared base class between the
country variants (COMP-291):

> **Superseded by COMP-308 (2026-07-23).** The "*the enricher owns two writers as members*"
> statement no longer holds: the write seams inject into the **step** (which owns its
> `write`), not the enricher. Openness is unchanged — an association's **step** persists its
> own custom facts from its own module — but the injection point moved down one level, and
> after the COMP-302..305 move the atoms-now-steps live in
> `org.bdinetwork.marketplace.asr.onboarding.*` while `OnboardingRequestWriter` /
> `EvidenceWriter` / `RegisterExtracts` stay core in `org.bdinetwork.asr.spi`.

- a plain **`EvidenceWriter`**, re-typed onto the generic `AttributeWithEvidence` seam
  (`appendEvidence(AttributeWithEvidence on, NewEvidence)`), for append-only Evidence (register snapshots, VAT
  verdicts) — it no longer judges (the B3 guard left it, ruling
    2) and no longer resolves identifiers;
- a **new-fact writer over `OnboardingRequest`** that attaches/overwrites derived identifiers with ADR-00026 trust
  inheritance, and resolves an existing identifier the request holds so the enricher can append Evidence onto it.

The guard-before-write invariant (ruling 2) is unchanged **structurally**: `apply`
receives only `guard.vet`'s survivors, so the B3 `VerifiedIdentifierWriteGuardStep` still runs exactly once before any
persistence even though the writer now lives on the enricher (COMP-291 open sub-question 3, resolved: yes, B3 still
holds).

```java
/// The container now carries ONLY facts + the timed-out flag.
public record EnrichmentResult(List<EnrichmentFact> facts, boolean wasTimedOut) {
    public boolean isEmpty();          // still drives NOTHING_TO_RUN
    public static EnrichmentResult empty();
    public static EnrichmentResult timedOut();
}

/// SUPERSEDED by COMP-308: apply is removed from the enricher; enrich + write live on
/// the step, and the enricher is pure composition (steps() + supports() + getName()).
/// Retained for history — the COMP-308 shape is:
///   public interface OnboardingEnricher {         // pure composition
///       List<EnrichmentStep> steps();
///       boolean supports(Country country);
///       String getName();
///   }
///   public interface EnrichmentStep {
///       String getName();
///       EnrichmentResult enrich(OnboardingRequest request);
///       default void write(List<EnrichmentFact> survivors, OnboardingRequest request) { }
///   }
public interface OnboardingEnricher {
    EnrichmentResult enrich(OnboardingRequest request);
    void apply(List<EnrichmentFact> survivors, OnboardingRequest request);
}

/// The plain writer, re-typed onto AttributeWithEvidence (append-only; no judging).
/// (COMP-308: injected into the STEP, not the enricher; a core seam in org.bdinetwork.asr.spi.)
public interface EvidenceWriter {
    Evidence appendEvidence(AttributeWithEvidence on, NewEvidence evidence);
}
```

**Core — the load-bearing shape.** SUPERSEDED by COMP-308: the triple runs **per step**, nested in a per-enricher outer
loop kept only for outcome grouping:

```
// COMP-308 shape (per resolved enricher, then per step):
for (EnrichmentStep step : enricher.steps()) {
    result    = step.enrich(request)          // pure
    survivors = guard.vet(request, result)    // per step; B3 runs here, once per step
    step.write(survivors, request)            // the step writes only the kinds it emits
}                                             // a throwing step is isolated (ruling 8b);
                                              // enricher outcome still FAILED on the run record

// COMP-291 shape (superseded) — per resolved enricher:
//   result    = enricher.enrich(request)          // pure
//   survivors = guard.vet(request, result)        // B3 runs here, exactly once
//   enricher.apply(survivors, request)            // enricher writes its own facts back
```

This **amends ADR-00029 substantially** (dispatcher/registry removal + guard extraction from the writer) and, since
COMP-291, drops the `FactRecorder` indirection entirely. (Considered and rejected: ADR-00029's dispatcher + fact-type
registry; the COMP-271 recorder-in-result seam, superseded by enricher-owned `apply`.)

### 4. Predictable synchronous fixpoint loop (COMP-272)

The loop is **sequential and synchronous** (for now) and predictable: it iterates the resolved enrichers' steps one by
one.

- Each enricher call takes a **configurable timeout** (a new parameter). Sync enrichers ignore it; async ones bound
  their wait on it. A **timeout yields a 'timed-out' result = NO CHANGE** — no progress, and it does not block
  termination.
- **Loop until a full pass produces NO NEW FACTS.** Evaluation outcomes are **irrelevant**
  to termination (the loop no longer brackets `evaluate → enrich → evaluate`).
- **A guard conflict ends the run** *(amendment, 2026-09-28)*: the step whose verdict blocked a write writes its
  survivors, then the run stops and records `CONFLICT` naming that step
  ([ADR-00032 §6](00032-attributes-evidence-attestations.md#6-enricher-and-enrichment-run)).
- **Async completions do NOT re-enter the loop** (chosen over event-driven re-trigger, for predictability): an async
  write lands **once** into the draft; cascading from a late external result waits for the **next trigger** (e.g.
  review-start).
- **Redundant external calls are prevented by input-level idempotence**: an enricher does external work for an input
  only if its own output for that input is **not already present**, checked via **provenance/source on the persisted
  facts** — the persisted facts **are the ledger** (no separate cache). A tiny shared helper
  (`hasOutputFrom(source, input)`) encapsulates it. This composes with convert-all (COMP-267): only **newly-appeared**
  inputs trigger a fresh call. The guard cannot do this — it runs post-call.
- A timed-out async enricher leaves no output → it is naturally retried next pass; a persistent timeout simply yields
  no-change and never stalls termination.

(Considered and rejected: an event-driven re-trigger on async completion; terminating on evaluation change.) **Cross-run
freshness** (re-fetch at review-start) is a per-trigger-family policy, **out of scope** here — a later effort.

### Rationale

- **Business alignment**: COMP-19 asks for automatic verrijking *with* mandatory guards. Modelling enrichers, guards and
  evaluators as one assembled pattern gives the guards a first-class home and keeps the whole producer surface learnable
  as a single idea.
- **Technical considerations**: reuses the ADR-00024 assembled-evaluator form and the ADR-00014 country-resolution idiom
  already in the tree; the `enrich → guard → record`
  triple makes the core write path explicit; recorder-in-result deletes a whole resolution apparatus (registry +
  dispatch + duplicate-refusal + fail-loud orphan handling) whose weight was only justified if recorders were genuinely
  looked up by type — they are not.
- **Risk assessment**: the dominant risk — a custom (association) fact bypassing the B3 write-guard — stays removed
  structurally: the plain writer is handed in by the core *after* the guard, so no recorder ever reaches an unguarded
  write path. Extracting the guard from the writer makes it independently testable, which lowers the risk that its
  semantics silently drift.
- **Cost/benefit**: one assembled pattern and a mechanical rework of the enrichers, gatekeeper split and run loop,
  against three convergent seams, a first-class guard, a smaller core, and a loop that terminates on the right signal.

### Consequences

- **Positive**: evaluate/enrich/guard share one shape; the guard is first-class and testable; the
  dispatcher/registry apparatus is gone; the core write path is the plain triple; the loop is predictable and bounded by
  facts, not evaluation; associations still extend enrichment from their own modules.
- **Negative**: supersedes a just-merged ADR (00029) and amends 00026 — the reshape must land as one coherent change; no
  compile-time exhaustiveness over fact kinds (unchanged from 00029's open-set trade-off); assemblers now own
  cost/latency, with no framework tier-guard to lean on.
- **Neutral**: sync-vs-async stops being an SPI concept and becomes a loop concern;
  "Profile" terminology is dropped project-wide; the glossary candidates *Cost Tier* / *Fact Recorder* / *Guarded
  Evidence Writer* are retired or reshaped in
  `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` in favour of *Trigger Family*, *Guard (GuardEvaluator)* and the recorder-in-result vocabulary.

## Implementation Plan

Plan-only here; the build is handed off (AfkBuild / to-tickets). Prerequisite renames are already in flight and are
**not** waited on: `OnboardingRequirement` (COMP-265),
`getName()` (COMP-266), convert-all enrichers (COMP-267), `Evaluation.evaluate()`
(COMP-268).

1. **Assembled enrichers**: introduce `SubmissionEnricher` / `ReviewEnricher` trigger families; refactor the loose
   enrichers into concrete per- (country × trigger) classes composing atomic `EnrichmentStep`s; remove `CostTier`.
2. **First-class guards**: introduce the assembled `GuardEvaluator`; extract the B3 write-guard out of
   `VerifiedIdentifierGatekeeper` into an explicit guard step; land Item 5's one-identifier-per-company policy as a
   guard; degrade
   `GuardedEvidenceWriter` to a plain writer.
3. **Enricher-owned `apply` write-back** (reshaped by COMP-291, build COMP-292): give
   `OnboardingEnricher` an `apply(survivors, request)`; `EnrichmentResult` carries facts +
   `wasTimedOut` only; drop `EnrichmentFactRecorder<F>`, `FactRecorder` and the per-kind recorders; remove
   `EnrichmentFactDispatcher` and the fact-type registry; re-type
   `EvidenceWriter` onto `AttributeWithEvidence` and add the new-fact writer over
   `OnboardingRequest`; wire the core `enrich → guard.vet → enricher.apply` triple.
4. **Fixpoint loop**: rewrite the run loop to iterate steps synchronously with a per-call timeout, terminate on
   no-new-facts, land async once (no re-entry), and add the `hasOutputFrom(source, input)` provenance helper for
   input-level idempotence.
5. **Bulk (resolved, COMP-273)**: not a third trigger family — Submission + Review suffice; imported rows traverse them
   as ordinary DRAFT requests. A batch-shaped
   `BulkEnricher` is a follow-on effort only if bulk gets distinct batch treatment.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00029](00029-enrichment-fact-open-recorder-seam.md) — **superseded by this record**; its open-fact-kinds intent
  is preserved, its recorder-dispatcher mechanism and guard-in-writer are replaced
- [ADR-00026](00026-onboarding-enricher-seam.md) — **amended by this record**; evaluator purity, country resolution,
  evidence output and the single write-guard stay in force; `CostTier` removed (→ trigger families) and the
  write-gatekeeper reshaped into an explicit guard step
- [ADR-00024](00024-onboarding-evaluator-seam.md) — the assembled-evaluator form (`<Association>BeOnboardingEvaluator` composing
  `List<OnboardingRequirement>`) that enrichers and guards now mirror
- [ADR-00014](00014-claim-verification-provider-seam-and-eherkenning.md) — the CDI-discovery + `supports(country)`
  country-resolution idiom
- [ADR-00022](00022-module-seam-pattern.md) — package zones the homes follow
- TDR-CORE-0113 (`docs/ai/adrs/`) — B3 collision semantics the extracted guard step carries unchanged
- COMP-19 (parent story), COMP-275 (map), COMP-269 / COMP-270 / COMP-271 / COMP-272 (the four settled decisions),
  COMP-273 (resolved: Bulk deferred, not a trigger family), COMP-265–268 (in-flight renames), COMP-274 (this ADR) — Jira
- Glossary: `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — *Trigger Family*, *Guard (GuardEvaluator)*, enricher-owned `apply` write-back
  vocabulary (candidates; supersede *Cost Tier* / *Fact Recorder* / *recorder-in-result*)
- COMP-291 (the reshape decision), COMP-292 (this build) — Jira
- COMP-308 (the step-owned reshape decision), COMP-317 (this build), COMP-318 (this doc amendment) — Jira

## Status History

| Date       | Status   | Notes                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                          |
|------------|----------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-07-20 | Proposed | Initial record of the 2026-07-20 convergence sessions (COMP-269/270/271/272, map COMP-275): enrichers and guards assembled like evaluators; trigger families replace `CostTier`; recorder-in-result replaces the dispatcher + fact-type registry; the B3 guard is extracted from the writer into an explicit `GuardEvaluator` step; a predictable synchronous fixpoint loop bounded by new facts with input-level idempotence. **Supersedes ADR-00029; amends ADR-00026.** Bulk trigger family deferred → COMP-273.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| 2026-07-20 | Proposed | COMP-273 resolved (grilling session): Bulk is **not** a third trigger family — Submission + Review suffice; imported rows (ADR-00025) traverse them as ordinary DRAFT requests. Future distinction is per-row-vs-batch (a follow-on effort), not discovery-vs-verification. Rulings 1 & 5, Related Documents updated accordingly.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| 2026-07-21 | Proposed | COMP-291 resolved, built in COMP-292: **ruling 3 reshaped — *recorder-in-result* retired in favour of enricher-owned `apply` write-back.** `FactRecorder` and the per-kind recorders (`DerivedIdentifierRecorder`, `RegisterFactsRecorder`, `VatValidityRecorder`) deleted; `EnrichmentResult` carries facts + `wasTimedOut` only; `OnboardingEnricher` gains `apply(survivors, request)`; `EvidenceWriter` re-typed onto `AttributeWithEvidence`; a new-fact writer over `OnboardingRequest` takes the identifier attach/overwrite path; each enricher owns its writers (no shared base class), the NL/BE review `apply` internalise the register-extract archival. Core triple is now `enrich → guard.vet → enricher.apply`. Guard-before-write (ruling 2) unchanged — `apply` sees only survivors, so B3 still runs once before persistence (open sub-question 3 resolved). Rulings 1, 2, 4 unchanged.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| 2026-07-22 | Proposed | COMP-304/305: the reusable atom enrichers + registry clients relocated to the marketplace (`org.bdinetwork.marketplace.asr.onboarding.*`), assembled `<Association>*` enrichers stay in `<association>`; the `RegisterExtracts`/`VatValidations`/`EnrichmentRuns` read-model seams rehomed to `org.bdinetwork.asr.spi`. Behaviour-preserving package move; no ruling changed.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| 2026-07-23 | Proposed | COMP-308 resolved, built in COMP-317 (this doc = COMP-318): **ruling 3 reshaped again — write-back pushed DOWN onto the atomic `EnrichmentStep`.** `OnboardingEnricher` becomes **pure composition** (`List<EnrichmentStep> steps()` + `supports(country)` + `getName()` + trigger-family marker); `enrich()`/`enrich(request,timeout)`/`apply(...)` **removed from the enricher SPI** — the core loop drives the steps. Write-back renamed from the enricher's `apply` to **`write(List<EnrichmentFact> survivors, OnboardingRequest request)` on the step**, a **default no-op** on the interface; each step writes only the kinds it emits, so the foreign-kind `default → throw IllegalStateException` is **struck as structurally impossible**. The triple `enrich → guard.vet → write` runs **per step**, nested in a per-enricher outer loop kept only for outcome grouping (run-record layer unchanged, ruling 7); `GuardEvaluator` resolved once by country, `vet` called per step, a later step vetting against the earlier step's just-persisted writes. **Per-step failure isolation (ruling 8b): a throwing step no longer suppresses independent sibling steps while the owning enricher's outcome stays FAILED — this strikes/supersedes the prior "the assembled enricher fails/writes as a whole" framing here, and supersedes ADR-00024's echo of that atomic-assembled framing for the enricher/step path (no edit to ADR-00024).** The COMP-291 "enricher owns its writers" statement is superseded — the `OnboardingRequestWriter`/`EvidenceWriter`/`RegisterExtracts` core seams (`org.bdinetwork.asr.spi`) inject into the **step**; after the COMP-302..305 move the atoms-now-steps carrying `write()` live in `org.bdinetwork.marketplace.asr.onboarding.*` (legal `marketplace → core`). Guard-before-write (ruling 2) unchanged; rulings 1, 4 unchanged in intent. |
| 2026-09-28 | Proposed | COMP-1239: **ruling 4 amended — a guard conflict ends the run** (ADR-00032 §6). The step whose verdict blocks a write writes its survivors, then the run stops; the record reads `CONFLICT` (outranking `FAILED`) naming the step. Per-step outcomes recorded inside each enricher outcome and exposed through `EnrichmentRuns.LatestRun`. |
