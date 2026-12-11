---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00024: Onboarding Evaluator Seam

*Date: 2026-07-08*
*Status: Proposed*
*Deciders: Hartmut Benz*

## Context and Problem Statement

Approving an Onboarding Request (OBR) into a Participant must be gated by consortium/country admission requirements
(COMP-140), which differ strongly per country (COMP-20 "landprofiel") and combine automatic register verification
(COMP-19) with manually supplied evidence (COMP-18). Four consumers need the *same* judgement:

1. the applicant — what is still missing (and, for some items, being blocked from submitting at all);
2. change detection around automatic enrichment runs — what did a COMP-19 run improve;
3. the admin overview — a per-request stoplight ("which can I pick up now");
4. the admin approve screen — a per-check checklist with the option to explicitly override non-good items at her
   discretion.

Today the codebase has fragments of this, inconsistently:

- `org.bdinetwork.asr.spi.OnboardingEnrichmentPolicy` is a misnamed *evaluation*
  (a boolean `isComplete`) guarding only **resubmit**, failing **open** when no policy matches the intake country;
- **approve** is entirely unguarded in code, while the glossary claimed a
  "Validity" axis (`COMPLETE`/`INCOMPLETE`) guarding it — an axis that was never implemented;
- the checklist requirements of COMP-140 (per-field ACK/NACK, manual approval, override with reason) have no home at
  all.

The problem: define **one seam** that produces a structured, reusable judgement of an OBR, per country, serving all four
consumers, without duplicating the
"is this OBR complete enough for X" question across multiple mechanisms.

## Considered Options

### Option 1: Extend `OnboardingEnrichmentPolicy` in place

- **Description**: widen the existing boolean SPI to return richer results; keep it as the single completeness
  mechanism.
- **Pros**: no new seam; existing CDI discovery and call site reused.
- **Cons**: the name is wrong (it evaluates, it does not enrich) and collides with the glossary term *Enrichment* (the
  requestor's data update); a boolean history invites boolean thinking; the seam guards only resubmit — approve, admin
  views and bulk import would still need new wiring anyway.

### Option 2: Separate evaluators per consumer (submit gate, approve gate, admin view)

- **Description**: keep the resubmit gate as-is; add a distinct approve-gate SPI and a distinct admin-checklist
  provider.
- **Pros**: each consumer gets a tailored, minimal contract; the submit gate can stay deliberately narrower than the
  approve gate.
- **Cons**: three per-country "is it complete enough" mechanisms drift apart; the narrower-submit-gate argument is fully
  expressible as per-check severity inside one mechanism; N countries × M consumers implementation matrix.

### Option 3: One **Onboarding Evaluator** SPI producing a structured Evaluation (chosen)

- **Description**: a per-country SPI (`supports(intakeCountry)`, CDI `@All`
  first-match — the ADR-00014 idiom) returning an **Evaluation**: a list of **Check** results, each with a stable check
  id, a **Check Outcome**
  (`SATISFIED`/`MISSING`/`FAILED`/`PENDING`/`AWAITING_JUDGEMENT`/`NOT_APPLICABLE`), a country-assigned **Severity**
  (`BLOCKS_SUBMIT` > `BLOCKS_APPROVAL_HARD` >
  `BLOCKS_APPROVAL` (admin-overridable) > `ADVISORY`, a strict hierarchy) and a message key + default message. Checks
  are reusable severity-blind beans composed explicitly per country. Absorbs and retires
  `OnboardingEnrichmentPolicy`; replaces the never-built "Validity" axis.
- **Pros**: one judgement, many projections (gates, stoplight, checklist, enrichment delta); severity-in-requirement
  expresses per-country strictness (COMP-20) without new seams; a future configuration-driven evaluator is just one more
  implementation.
- **Cons**: a richer contract than any single consumer needs; result-shape changes touch all consumers; behaviour
  tightening (closing the fail-open hole) must be managed deliberately.

## Decision Outcome

**Chosen option**: Option 3 — one Onboarding Evaluator seam.

Key rulings inside the decision:

- **Absorb, don't coexist** — `OnboardingEnrichmentPolicy` (and its
  `Permissive…`/`<Association>Nl…` implementations) retire into the Evaluator. Enrichment *activities* (register lookups, evidence
  verification) remain with the
  `EvidenceVerificationProvider` seam (ADR-00014); the Evaluator is a **reader**.
- **Severity is country-assigned, hierarchical** — a Check computes only its outcome; the country evaluator assigns what
  that outcome *means*. Invariant:
  approve requires no failing check above `ADVISORY`; overrides apply only to exactly `BLOCKS_APPROVAL`. No check pins
  its own severity floor (a consortium may later deliberately soften a check). **Superseded by the COMP-923 amendment
  below**: one ordered `Severity` cannot carry both "when does this gate" and "is this overridable" without a carve-out
  for every check that needs to answer both; a requirement now states two independent `Severity` observations instead.
- **Overrides ride the approve verb** — the admin submits per-check overrides (check id + reason) *with* approve; they
  are judged atomically against the live Evaluation and persist only in the decision's audit record. No standing
  override state, hence no staleness/invalidation rules. Distinct from *resolving* a `PENDING` item by manually
  accepting proof (which generates Evidence and turns the check `SATISFIED`).
- **Selection is total** — a core-owned **Default Evaluator**
  (`supports() → true`, lowest priority) provides the universal floor (identifier present at `BLOCKS_SUBMIT`, identifier
  not held by an active Participant at `BLOCKS_APPROVAL_HARD`, register-specific matters
  `AWAITING_JUDGEMENT` — the admin must judge). This closes the current fail-open hole: a country without its own
  evaluator gets the "mostly manual"
  route (COMP-20 non-EU row), not a free pass. **Superseded by the COMP-305 amendment below**: core provides *no* floor
  and resolution fails open; the floor is now a consortium-shipped marketplace plugin.
- **Evaluation is derived, never stored** — recomputed on demand; change detection around a COMP-19 enrichment run is
  evaluate-before/evaluate-after and diff (stable check ids are the diff key). No
  snapshot persistence; history already lives at the Evidence level.
- **Rollup is a who-acts-next projection; `PENDING` splits** — the admin-list stoplight collapses an Evaluation to one
  of `GREEN` (approvable now) /
  `ATTENTION` (the admin herself must judge) / `WAITING` (a machine or the applicant must act first) / `RED` (hard,
  non-overridable block). Because that projection turns on *who resolves each blocking check*, `Check Outcome.PENDING`
  is split into `PENDING` (verification in flight — a machine resolves it → WAITING) and `AWAITING_JUDGEMENT` (the admin
  must decide → ATTENTION). Which one a Check emits is **designed intent**, not runtime wiring: a Check emits
  `PENDING` where automated verification is its designed resolution path (e.g.
  `identifier.verified`) and `AWAITING_JUDGEMENT` where a human must decide (e.g.
  `register.manual-judgement`, the `terms.*` placeholders); per-country resolvability is carried by *which Checks an
  evaluator composes*, not by whether a verifier happens to be deployed. Mapping is worst-first with **WAITING-wins**:
  `ATTENTION` only when every non-hard blocking Check is `AWAITING_JUDGEMENT` (the admin cannot sensibly judge while a
  machine or the applicant still owes data).
- **Explicit composition** — an evaluator's admission requirements are a literal ordered list of *(check bean,
  severity)* pairs; adding a check is one bean plus one line per country that wants it. Auto-discovery of checks is
  deliberately rejected (composition is exactly what differs per country). A future config-driven evaluator builds the
  same pair list from configuration without SPI change.

Homes (as amended by COMP-302..305 — see the amendment below; package layout refreshed by COMP-1034/COMP-1035): the
onboarding-owned SPI types and read-model seam `EnrichmentRuns` in `org.bdinetwork.asr.onboarding`; the
evidence-owned read-model seams `RegisterExtracts` and `VatValidations` in `org.bdinetwork.asr.attribute`; the
resolver and gate wiring in
`org.bdinetwork.asr.onboarding.internal`; the Default Evaluator and every concrete check (`identifier.*`, `register.*`,
the `terms.*` placeholders) in the **marketplace** (`org.bdinetwork.marketplace.asr.onboarding` /
`org.bdinetwork.marketplace.asr.checks`) — core carries no concrete checks or evaluators (enforced by
`ArchitectureTest`); country evaluators in
`<association>.asr.onboarding.nl/.be/.de`.

## Amendment (COMP-305, 2026-07-22): core provides no floor; resolution fails open

The original **"Selection is total"** ruling put a core-owned Default Evaluator last so every country met a universal
floor. COMP-302..305 relocate all composition material to the marketplace, leaving core as pure SPI. As a consequence
the guarantee is deliberately reversed:

- **Core provides no floor.** A request whose Intake Country no discovered evaluator supports now **fails open** to an
  empty `Evaluation` (no requirements, everything passes) — `OnboardingEvaluations.evaluate` returns
  `new Evaluation(List.of())` instead of throwing.
- **The floor is a consortium-shipped plugin.** The universal floor still exists as
  `org.bdinetwork.marketplace.asr.onboarding.DefaultOnboardingEvaluator`
  (`supports() → true`, `@Priority(Integer.MIN_VALUE)`), discovered via the CDI
  `@All` list exactly as before; a deployment that ships it restores the
  "mostly manual" route for otherwise-unclaimed countries. A deployment that ships no floor plugin accepts fail-open by
  choice.
- **Rationale.** The floor is deployment policy, not a core invariant; keeping it in core forced core to carry concrete
  checks and an evaluator, which contradicts the seam-only role core should play. Fail-open is the safe default for a
  pure-SPI core because a consortium always ships its own country evaluators plus (optionally) the floor plugin.

## Amendment (COMP-923, 2026-09-02): two independent severity axes replace the single ordered hierarchy

COMP-913 needed one checkId to gate Submit non-overridably *and* gate Approve overridably at the same time
(`terms.signed`: a real signature nothing downstream can supply, but one an admin may judge sufficient after the fact).
The single ordered `Severity` (`BLOCKS_SUBMIT` > `BLOCKS_APPROVAL_HARD` > `BLOCKS_APPROVAL` > `ADVISORY`) cannot express
that in one value, so COMP-913 added `DUAL_REGISTRATION`: the same checkId composed twice, at two severities, with
`Evaluation.evaluate` collapsing the pair back to one `CheckResult` for the rollup and reconstructing which half was
overridable via `overridableAtApproval`. That carve-out contradicted this record's own invariant ("overrides apply only
to exactly `BLOCKS_APPROVAL`") without amending it — COMP-923 is the ticket that found the disagreement. This amendment
resolves it by replacing the model that made a carve-out necessary, rather than re-asserting the old invariant or
reverting COMP-913.

- **One `Severity` enum, two independent observations per requirement.** `Severity` becomes
  `ADVISORY < BLOCKS < BLOCKS_TECHNICAL` (dropping `BLOCKS_SUBMIT`/`BLOCKS_APPROVAL_HARD`/`BLOCKS_APPROVAL`, and their
  submit/approve meaning with them). `OnboardingRequirement` becomes `(check, submitObs: Severity, acceptObs: Severity)`
  — one requirement, two severities, no second list entry for the same check. `DUAL_REGISTRATION`, `canonical()`'s
  collapse-and-hide, and `overridableAtApproval`'s reconstruction from the requirement list are all removed;
  `acceptObs` is a directly visible field on the result, nothing needs recomputing from it.
- **Submit gate is fixed, not severity-configurable.** `submitObs >= BLOCKS` refuses Submit, unconditionally, for every
  country. There is no admin at Submit time to exercise an override, so an override *ceiling* on this axis is a concept
  with nothing to attach to; a per-country submit ceiling is deliberately not built until a real need for one appears
  (YAGNI). This is the one honest simplification the two-axis split buys over the model discussed at COMP-913 time: the
  axis with no actor never needed configurability, only the accept axis does.
- **Accept gate is a per-country configurable ceiling.** `OnboardingEvaluator` gains one method,
  `approvalOverrideCeiling(): Severity`, defaulting to `ADVISORY`. A failing check's `acceptObs` may be overridden by
  the admin, with a reason, exactly when `acceptObs <= approvalOverrideCeiling()`; `BLOCKS_TECHNICAL` is an absolute
  floor and is never overridable regardless of the ceiling. The reference association's NL evaluator overrides the ceiling to `BLOCKS`; every other
  country evaluator inherits the strict default. The ceiling is uniform per country, not per check — a country that
  wants a stricter (or looser) answer for one specific check states that directly in the check's `acceptObs`, the same
  way `<Association>DeOnboardingEvaluator` already states `identifier.verified` at what is now `BLOCKS_TECHNICAL` where NL states
  `BLOCKS`. That divergence predates this amendment (flagged in the COMP-923 investigation) and is not resolved by it —
  it becomes a policy question for whoever owns DE's requirements, tracked separately from this record.
- **The override reason becomes mandatory, unconditionally.** With one overridable tier left (`BLOCKS`, when the
  country's ceiling permits it), the earlier idea of a reason mandatory only for an "are you REALLY sure" tier no
  longer has a second tier to be conditional about. `CheckOverrideReq.reason` drops `@Nullable` for `@NotBlank`,
  matching the pattern already used on sibling request DTOs (`FlagOnboardingReq`, `EditOnboardingReq`,
  `RejectOnboardingReq`). The frontend already enforces this in the UI (`DecisionPanel.vue`'s single shared note field
  disables Confirm while blank); this closes the matching server-side gap.
- **The "are you sure?" escalation needs no new field.** `BLOCKS_TECHNICAL` can never be overridden, so it never reaches
  an override confirmation; `ADVISORY` never blocks, so it never needs one either. Every override the admin can make is
  therefore of a `BLOCKS` check, by construction — "confirm before overriding" is a constant frontend rule keyed on
  severity, not a per-check flag composed server-side. If a future tier needs a different confirmation, it is a new
  comparison against the existing enum, not new state.

Wiring: `GET /v1/onboarding-requests/{id}/evaluation` (full checklist); a server-derived 4-value rollup on the admin
list (`GREEN` / `ATTENTION` (admin judgement awaited) / `WAITING` (automation or applicant) / `RED`); guards on
**resubmit** and **approve** (approve gains a body: reason + overrides); bracketing of enrichment runs. Intake creation
keeps its own synchronous form validation and is *not* wired; **bulk import is likewise not wired** — its gate is
intake-grade validation (ADR-00025, which also retired the Invitation action).

### Rationale

- **Business alignment**: COMP-140's checklist + override, COMP-20's per-country strictness and COMP-19's enrichment
  feedback are all projections of one judgement; modelling them as one seam prevents contradictory answers.
- **Technical considerations**: mirrors the proven ADR-00014 SPI idiom (CDI
  `@All`, first-match `supports`); replaces the documented-but-unbuilt Validity axis with something implementable and
  richer.
- **Risk assessment**: main risk is behaviour tightening (resubmit newly guarded everywhere via the Default Evaluator);
  mitigated by carrying the sole existing rule (NL `addressLine1` non-blank) over as a composed check,
  behaviour-preserving.
- **Cost/benefit**: one new SPI + result model vs. eliminating a misnamed seam, an unimplemented glossary axis and three
  would-be parallel mechanisms.

### Consequences

- **Positive**: approve is finally gated in code; countries without their own evaluator get a principled manual route;
  "easy to add a check" is one bean + one requirement line; the config-driven consortium evaluator has a ready-made
  slot.
- **Negative**: the Evaluation contract serves four consumers — changes to it ripple; admin list views compute N
  evaluations per page (acceptable at current volumes, no caching until measured).
- **Neutral**: bulk import stays outside the evaluator — its all-or-nothing gate is intake-grade validation (recorded in
  ADR-00025); the glossary terms *Onboarding Evaluator*, *Evaluation*, *Check*, *Check Outcome*, *Severity* replace
  *Validity* (`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`, `[candidate]`).

## Implementation Plan

1. **Phase 1**: SPI types + Default Evaluator + resolver; wire resubmit/approve guards; retire
   `OnboardingEnrichmentPolicy` (carry NL address rule over).
2. **Phase 2**: basic checks (`identifier.present`, `identifier.available`,
   `identifier.verified`, `terms.signed`, `terms.signatory-authorized`); NL/BE/DE evaluators; evaluation endpoint +
   admin list rollup; approve body with overrides (audit-recorded).
3. **Phase 3**: enrichment-run delta reporting; later: configuration-driven evaluator, i18n via message keys.
   (Bulk-import pre-commit evaluation was withdrawn — ADR-00025 gates bulk with intake-grade validation instead.)

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00012](00012-onboarding-request-lifecycle-transition-seam.md) — lifecycle verbs this seam guards
- [ADR-00014](00014-claim-verification-provider-seam-and-eherkenning.md) — SPI idiom mirrored; the *producer* side
  (enrichment activities)
- [ADR-00022](00022-module-seam-pattern.md) — package zones the homes follow
- [ADR-00025](00025-bulk-import-all-or-nothing-intake-grade-gate.md) — bulk import gates on intake-grade validation, not
  the evaluator (withdrew this record's Phase-3 bulk item)
- TDR-MARKETPLACE-0056 — Marketplace implementation example: per-scheme legal entity identifier verification checks
- COMP-140, COMP-20, COMP-19, COMP-18, COMP-913, COMP-923, COMP-924 (Jira)
- Glossary: `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — *Onboarding Evaluator*, *Evaluation*, *Check*, *Check Outcome*, *Severity*

## Status History

| Date       | Status   | Notes                                                                                                                                                                                                                                                                                                                                         |
|------------|----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-07-08 | Proposed | Initial proposal from COMP-140 grilling session                                                                                                                                                                                                                                                                                               |
| 2026-07-09 | Proposed | Resolved the ATTENTION/WAITING modelling gap: split `PENDING` into `PENDING` (machine, in-flight → WAITING) and `AWAITING_JUDGEMENT` (admin → ATTENTION); emit by designed intent; rollup WAITING-wins. Grilling session.                                                                                                                     |
| 2026-07-22 | Proposed | Amended (COMP-305): superseded the "Selection is total" ruling — core provides no floor, a no-evaluator country fails open to an empty Evaluation, and the floor is a consortium-shipped marketplace plugin. Checks, Default Evaluator and enricher atoms relocated to the marketplace; read-model seams rehomed to `org.bdinetwork.asr.spi`. |
| 2026-09-02 | Proposed | Amended (COMP-923): superseded the "Severity is country-assigned, hierarchical" ruling — the single ordered `Severity` and the `DUAL_REGISTRATION` carve-out it forced are replaced by two independent per-requirement observations (`submitObs`, `acceptObs`), a fixed non-overridable submit gate, and a per-country `approvalOverrideCeiling()` on the accept gate. Override `reason` becomes mandatory. |
