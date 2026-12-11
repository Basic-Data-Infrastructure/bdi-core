---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00026: Onboarding Enricher Seam

*Date: 2026-07-09*
*Status: Proposed*
*Deciders: Hartmut Benz*

> **Numbering / merge order.** This ADR builds directly on the Onboarding
> Evaluator ADR (**ADR-00024**) and the bulk-import ADR (**ADR-00025**), which are
> still on PR #187 and **not yet on `main`**. This record is deliberately numbered
> **above** them and authored on a branch off `main`; it **must merge after PR
> #187** so its `ADR-00024` cross-references resolve. Until then the `00024`/`00025`
> slots are an intentional gap on this branch. (The trio `00023→00024`,
> `00024→00025` renumber on PR #187 deconflicts with `main`'s newly-merged
> `ADR-00023 — Test Strategy`.)

## Context and Problem Statement

ADR-00024 made the Onboarding Evaluator a **pure judge**: `getAttributeRequirements()` derives an Evaluation from an
Onboarding Request and its evidence, side-effect free, so the same judgement can serve an anonymous checklist read, the
admin stoplight, the approve gate and enrichment-delta reporting without any of those reads mutating state or firing a
paid call. That purity is a load-bearing invariant.

But COMP-19 ("Automatische controle en verrijking") requires **automatic enrichment** — the system, not the requestor,
adding or deriving admission data:

- a **free, deterministic** derivation such as minting the company's **EUID** from the ISO 6523 national identifier
  already held (`NLNHR.`+KvK, `BEKBOBCE.`+KBO grouped 4-3-3 with dots); the research asset
  `docs/ai/research/euid-transformation.md` establishes NL/BE as pure offline string transforms and DE as an offline
  table lookup;
- a **paid, external** derivation such as a KvK / VIES / GLEIF register poll for an RSIN, VAT number or LEI — network
  calls with credentials, rate limits and cost.

Before COMP-170 the two concerns were tangled: the misnamed
`OnboardingEnrichmentPolicy` evaluated completeness *and* implied enrichment, guarding only resubmit and failing open.
COMP-170 removed that tangle by retiring the policy into the pure Evaluator. The open question this record closes:
**where does automatic enrichment now live**, such that

1. the Evaluator stays pure — an anonymous intake or a checklist read must **never**
   trigger a paid register call;
2. free-offline and paid-external enrichment share one shape but differ in *when*
   they run;
3. an enrichment run is **observable** as a before/after judgement change (the
   `EvaluationDelta.between()` bracket ADR-00024 Phase 3 already anticipates);
4. enrichment can **never silently overwrite** an identifier already in a verified state.

This ADR records the **shape** of that seam and both cost tiers. The **build** of the paid external tier (register/API
integration) is out of scope here — the ADR specifies its shape only; only the free tier is built in this effort
(COMP-187).

> **Core boundary.** The SPI, cost tiers, trigger orchestration, evaluation delta, and verified-state write guard are the reusable Core contract. Country providers, register clients, DTOs, and admission checks described below illustrate one association's composition; Core does not require any specific provider, country package, or Marketplace check.

## Considered Options

### Option 1: Re-impurify the Evaluator — enrichment as a side-effect of `getAttributeRequirements()`

- **Description**: let `getAttributeRequirements()` trigger enrichment when it finds derivable data missing, restoring
  the pre-COMP-170 coupling in a controlled form.
- **Pros**: no new seam; one entry point; enrichment happens exactly where the gap is detected.
- **Cons**: destroys the pure-judge invariant four consumers depend on; an anonymous intake read or an admin-list page
  rendering N evaluations would fire N paid EXTERNAL calls (a cost and scrape vector, the very thing Intake avoids);
  read and write conflated; the judge becomes untestable without stubbing the world.

### Option 2: Fold enrichment into the Claim Verification Provider seam (ADR-00014)

- **Description**: reuse the existing `EvidenceVerificationProvider` / Claim Verification Provider — enrichment output
  is Evidence anyway, so treat "derive an EUID" or "poll KvK" as just another verification.
- **Pros**: reuses a proven producer seam; the output already lands as Evidence.
- **Cons**: that seam answers *"verify this claim about this subject"* — a pull keyed on a subject, attesting a value
  that is **already present**. Enrichment *produces a value that is absent* (a new additional identifier) and is
  **cost-tiered and trigger-driven** (free-offline vs paid, submit vs In-Review). Overloading the verifier hides the
  cost-tier and trigger policy inside it, gives the free deterministic transforms no natural home, and blurs *verify*
  (attest an existing value) against *enrich* (derive a new one) — two glossary concepts ADR-00014 and this record
  deliberately keep apart.

### Option 3: A separate `OnboardingEnricher` SPI, country-resolved and cost-tiered (chosen)

- **Description**: a per-country producer SPI discovered via CDI and resolved by Intake Country (the ADR-00014
  `supports()` idiom), self-declaring a **Cost Tier**. The Evaluator stays pure; the transitions/service layer
  **orchestrates** an **Enrichment Run** on chosen lifecycle triggers, bracketing it with
  evaluate-before/evaluate-after and diffing via `EvaluationDelta.between()`. Enricher
  outputs persist as **Evidence** (ADR-00022 evidence module), and the Evidence write path is the single gatekeeper
  enforcing the verified-identifier lock.
- **Pros**: keeps the pure-judge invariant intact; one seam shape spans both tiers, with *when to run which tier* owned
  by the orchestrator, not the judge; free and paid enrichment are the same interface with different `costTier`; mirrors
  the proven country-resolution idiom; enrichment is observable for free via the already-built `EvaluationDelta`.
- **Cons**: a new SPI plus an orchestration point on the transition path; the trigger→tier policy lives in the
  orchestrator and must be kept honest (a FREE trigger must never admit an EXTERNAL enricher).

## Decision Outcome

**Chosen option**: Option 3 — a separate `OnboardingEnricher` seam, country-resolved, cost-tiered, orchestrated by the
transitions/service layer, with the Evaluator left pure.

Shape of the seam (illustrative — the build is COMP-186; signatures mirror
`OnboardingEvaluator`):

```java
/// Per-country producer that derives additional admission data for an onboarding
/// request (e.g. an EUID from the stored national identifier, or a register poll).
/// Discovered via CDI and resolved by Intake Country (the ADR-00014 `supports()`
/// idiom). Unlike the pure `OnboardingEvaluator`, an enricher is orchestrated —
/// never called from `getAttributeRequirements()` — so anonymous/checklist reads never trigger it.
public interface OnboardingEnricher {

    /// @param intakeCountry ISO 3166-1 alpha-2 Intake Country (canonical upper case)
    boolean supports(String intakeCountry);

    /// The cost class the orchestrator uses to decide whether a given trigger may
    /// run this enricher. FREE = deterministic/offline; EXTERNAL = paid/networked.
    CostTier costTier();

    /// Derives what it can from the request and its evidence and returns the facts
    /// to persist. Persistence and the verified-identifier lock are the caller's
    /// (Evidence write path's) job, not the enricher's.
    EnrichmentResult enrich(OnboardingRequest request);
}

enum CostTier { FREE, EXTERNAL }
```

Key rulings inside the decision:

- **The Evaluator stays pure; enrichment is orchestrated** — `getAttributeRequirements()` never calls an enricher. The
  transitions/service layer owns each **Enrichment Run** and brackets it
  `evaluate → enrich → evaluate`, reporting the outcome changes with the already-built
  `EvaluationDelta.between()` (ADR-00024 Phase 3). This is why an anonymous intake or a per-page checklist read is
  guaranteed cost-free.
- **Cost Tier is self-declared; the orchestrator owns the trigger→tier policy** — an enricher declares `FREE`
  (deterministic, offline, no external cost) or `EXTERNAL`
  (paid/networked register or API). A trigger admits only the tiers its policy permits; the enricher does not decide
  when it runs. Because `getAttributeRequirements()` is pure, no read path can smuggle an EXTERNAL call in.
- **Triggers** — **FREE** enrichment runs **synchronously on submit and resubmit**
  (cheap, deterministic, keeps the requestor's just-submitted view current). **EXTERNAL** enrichment runs
  **asynchronously when the admin starts review**
  (`startReview`, Submitted/ChangesRequested → UnderReview) — paid calls stay off the intake hot path and fire only once
  an admin commits to reviewing a request. **MANUAL** enrichment (the admin "Enrich now" button, COMP-189) admits **both
  tiers (FREE + EXTERNAL)** and runs **synchronously on admin demand for a request in any status** — the admin
  explicitly asked and waits for the returned `EvaluationDelta`
  (sync-vs-async to be revisited once a real networked EXTERNAL enricher lands).
- **Country resolution mirrors ADR-00014** — enrichers are discovered via CDI and filtered by `supports(intakeCountry)`.
  Where the Evaluator takes the single first-supporting match (one judge per country), enrichment runs **the set of
  supporting enrichers the active trigger's tier admits** — a country may carry a FREE enricher and an EXTERNAL one, run
  at different triggers.
- **The verified-identifier lock lives in the Evidence write path** — enrichment must **not overwrite** an identifier
  whose state is `Verified`. This is enforced once, in the Evidence write path, as a **single gatekeeper** —
  not re-implemented per enricher. The FREE EUID case adds an **additional** identifier under a *new* scheme
  (`urn:bdi:legal-id:euid`), so it never collides with the verified national identifier; the lock therefore chiefly
  guards **EXTERNAL**
  overwrites of an already-verified value.
- **Outputs persist as Evidence, nothing new at the Evaluator** — an enrichment result is recorded through the evidence
  module (ADR-00022, `source = Automatic`); the Evaluator persists nothing and re-derives on demand. Onboarding history
  already lives at the Evidence level, so an Enrichment Run needs no snapshot of its own.

Homes (following ADR-00022 zones, mirroring ADR-00024; package layout refreshed by COMP-1035): the
`OnboardingEnricher` SPI, `CostTier` and result type in `org.bdinetwork.asr.onboarding`; the run orchestration
and the verified-identifier gatekeeper in
`org.bdinetwork.asr.onboarding.internal`; the current association's country enrichers are in `<association>.asr.onboarding.nl/.be/.de`.

> **Amended (COMP-304):** the reusable atomic enrichers and their registry-client
> adapters — VIES, GLEIF, KVK, KBO and the EUID/VAT identifier atoms — moved out of
> `<association>.asr.onboarding.*` into the marketplace under
> `org.bdinetwork.marketplace.asr.onboarding.*` (`.vies`, `.gleif`, `.kvk`, `.kbo`,
> plus the EUID/VAT atoms in the package root). Only the assembled `<Association>*` submission/
> review compositions remain in `<association>.asr.onboarding.*`; every `getName()` and the
> converged `apply(survivors, request)` seam (COMP-291) are unchanged.

### The FREE slice (built in this effort — COMP-187)

The zero-cost demonstrator, built end-to-end:

- a NL and a BE enricher deriving the **EUID** as an **additional** Identifier URI from the stored ISO 6523 national
  identifier — `"NLNHR." + kvkNumber` and
  `"BEKBOBCE." + kboNumber` with the 10-digit KBO number grouped 4-3-3 with dots (`BEKBOBCE.0108.000.986`; research
  asset §2), pure offline formatting; a stored `0208` value that is not exactly 10 digits starting with 0 or 1 derives
  no EUID;
- the derived EUID recorded as **Evidence** (`source = Automatic`);
- a new reusable Check **`identifier.euid-present`**, composed into the NL and BE admission requirements, so an
  Enrichment Run's effect is visible in the Evaluation (and hence in the `EvaluationDelta`);
- wired on the **FREE** trigger (submit + resubmit).

### Rationale

- **Business alignment**: COMP-19 asks for automatic verrijking across a free tier (derive what we can offline) and a
  paid tier (external registers). Modelling both as one cost-tiered seam, with *when* owned by the orchestrator, lets
  the free tier ship now and the paid tier slot in later without reshaping the seam.
- **Technical considerations**: reuses the ADR-00014 country-resolution idiom and the ADR-00024 pure-judge +
  `EvaluationDelta` machinery already in the tree; enrichment output reuses the ADR-00022 evidence module. The only
  genuinely new surface is the SPI and one orchestration point.
- **Risk assessment**: the dominant risk is a read path accidentally triggering a paid call. The pure-Evaluator
  invariant plus the rule that only the orchestrator invokes enrichers removes that risk structurally rather than by
  convention. Secondary risk — an EXTERNAL run clobbering a verified identifier — is contained by the single
  Evidence-write-path gatekeeper.
- **Cost/benefit**: one SPI + one orchestration point + one gatekeeper, against a clean split between the pure judge and
  cost-tiered production, and a demonstrable free EUID slice that needs no credentials or infrastructure.

### Consequences

- **Positive**: automatic enrichment re-enters the architecture without reintroducing the completeness/enrichment tangle
  COMP-170 removed; the free EUID slice is demonstrable offline today; the paid tier has a ready-made slot; enrichment
  effects are observable for free via `EvaluationDelta`.
- **Negative**: the trigger→tier policy is orchestrator-owned configuration that must be kept honest (a FREE trigger
  must never admit an EXTERNAL enricher); an async EXTERNAL run introduces eventual consistency between `startReview`
  and the updated Evaluation (acceptable — the admin sees the delta when it lands).
- **Neutral**: the EXTERNAL tier's **build** is deferred (shape only here). The **DE EUID** enricher is offline-feasible
  via the already-bundled 116-court
  `BrisCourtCodes` table (research asset §3) but is excluded from the demo slice on coverage grounds — a small later
  follow-on, not built now. Glossary terms *Enricher*, *Cost Tier* and *Enrichment Run* are added to
  `bdi-core/docs/arc42/12-glossary/GLOSSARY.md`
  (`[candidate]`).

### Known open questions (not resolved here — carried by the map's fog)

These bite only the **EXTERNAL** tier, whose build is out of scope; they are recorded so the later external effort picks
them up (COMP-183 fog):

- the concrete **mechanism** of the verified-identifier write-guard (the rule is fixed; the gatekeeper implementation
  lands with the seam build, COMP-186);
- **on-collision behaviour** when an EXTERNAL value differs from an admin-accepted one (silent-skip vs
  surface-to-admin);
- whether a **general per-field acceptance lock** is ever needed beyond
  `identifier.verified`.

## Implementation Plan

1. **Phase 1 (COMP-186)**: the `OnboardingEnricher` SPI + `CostTier` + result type; the transitions/service-layer
   orchestration (evaluate→enrich→evaluate with
   `EvaluationDelta`); the verified-identifier gatekeeper in the Evidence write path; trigger wiring (FREE on
   submit/resubmit, EXTERNAL async on `startReview`).
2. **Phase 2 (COMP-187, this effort)**: the FREE NL+BE EUID enrichers; the
   `identifier.euid-present` check composed into the NL/BE admission requirements; Evidence output; FREE-trigger wiring;
   TDD end-to-end.
3. **Phase 3 (out of scope, later effort)**: the EXTERNAL register/API build (KvK / VIES / GLEIF for RSIN/VAT/LEI) —
   credentials, async infrastructure, collision surfacing; and the DE EUID offline follow-on via `BrisCourtCodes`.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00024](00024-onboarding-evaluator-seam.md) — the pure Onboarding Evaluator this seam complements;
  `EvaluationDelta` bracket *(arrives via PR #187; merge this ADR after)*
- [ADR-00025](00025-bulk-import-all-or-nothing-intake-grade-gate.md) — sibling onboarding ADR renumbered alongside the
  evaluator on PR #187 *(arrives via PR #187)*
- [ADR-00014](00014-claim-verification-provider-seam-and-eherkenning.md) — country-resolution SPI idiom mirrored; the
  *verification* seam this *enrichment* seam is deliberately kept distinct from
- [ADR-00011](00011-uri-based-legal-entity-identifier-scheme.md) — Identifier URI / scheme the EUID slice mints under
  (`urn:bdi:legal-id:euid`)
- [ADR-00022](00022-module-seam-pattern.md) — package zones the homes follow; evidence module the outputs persist
  through
- `docs/ai/research/euid-transformation.md` — per-country EUID feasibility (COMP-184); NL/BE free concat, DE offline
  table *(arrives via PR #187 / COMP-184)*
- COMP-19 (parent story), COMP-183 (map), COMP-185 (this ADR), COMP-186 (seam build), COMP-187 (FREE slice), COMP-184
  (research) — Jira
- Glossary: `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — *Enricher*, *Cost Tier*, *Enrichment Run*

## Status History

| Date       | Status             | Notes                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
|------------|--------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-07-09 | Proposed           | Initial proposal recording the COMP-183 charting-session design: separate `OnboardingEnricher` seam, cost tiers, triggers, verified-identifier lock; FREE EUID slice specified, EXTERNAL build shape-only. Authored as ADR-00026 on a branch off `main` (numbered above the still-unmerged evaluator/bulk ADRs on PR #187, which renumber to 00024/00025); merges after #187.                                                                                                                                                                 |
| 2026-07-10 | Proposed           | Amendment (COMP-189): added the **MANUAL** trigger (admin "Enrich now") to the Triggers ruling — admits both tiers (FREE + EXTERNAL), synchronous, admin-initiated for a request in any status, returning the `EvaluationDelta`.                                                                                                                                                                                                                                                                                                              |
| 2026-07-19 | Proposed           | The result type this record left "illustrative" is decided in [ADR-00029](00029-enrichment-fact-open-recorder-seam.md) (COMP-250): open `EnrichmentFact` kinds, recorder seam, `GuardedEvidenceWriter`. All rulings here stay in force.                                                                                                                                                                                                                                                                                                       |
| 2026-07-20 | Proposed (amended) | Amended by [ADR-00030](00030-assembled-enricher-guard-recorder-in-result.md) (COMP-274, convergence sessions COMP-269/270/271/272): `CostTier {FREE, EXTERNAL}` is removed — the **trigger family** (`SubmissionEnricher`/`ReviewEnricher`) is the axis instead; enrichers become assembled per-(country × trigger) classes; and the single write-gatekeeper is reshaped from a guarding writer into an explicit `GuardEvaluator` step. Evaluator purity, country resolution, evidence output and the *single* write-guard all stay in force. |
| 2026-07-22 | Proposed           | Amended (COMP-304): the reusable atom enrichers (VIES/GLEIF/KVK/KBO + EUID/VAT) and their registry clients relocated from `<association>.asr.onboarding.*` to the marketplace (`org.bdinetwork.marketplace.asr.onboarding.*`); assembled `<Association>*` compositions stay in `<association>`. Behaviour-preserving; `getName()` values and the `apply(survivors, request)` seam unchanged.                                                                                                                                                                          |

> **Forward note (COMP-1671; downstream association implementation):** the `identifier.euid-present` check named above was removed from the association's admin review; see that association's own decision on removing admin-review checks and RSIN (in its repository).
