---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0016: OnboardingDecision: per-country admin-acceptance grouping replaces Acceptance Criterion tagging

*Date: 2026-08-19*
*Status: Accepted*
*Deciders: Hartmut Benz*

## Context and Problem Statement

COMP-418 gave each `OnboardingRequirement` a country-assigned `Criterion` tag (`org.bdinetwork.asr.spi.Criterion` — id,
labelKey, defaultLabel), copied onto the resulting `CheckResult`. The frontend groups a request's `CheckResult`s by that
tag to render the admin's per-topic criteria cards (COMP-419/COMP-421). Each
`OnboardingEvaluator` also declares its full `Criterion` set as a separate static list, independent of which checks
reference it (a criterion may have zero checks).

A backend change now requires a small set of **admin-facing acceptance attributes** per country — things the admin must
explicitly agree to before approving (e.g. for NL: "Valid, registered company", "Right fit for the register", "Contact
person's identity", "Authorised to sign"; other countries may declare a different set). Arjan's review of the COMP-410
GUI stack (PR #322) flagged that the existing `Criterion` tag has the ownership backwards for this: a check declares the
criterion it satisfies, when the country's
`OnboardingEvaluator` should instead be the one composing evidence into each top-level attribute (COMP-582).

Two things the existing `Criterion` shape cannot express once this lands:

- A single `OnboardingRequirement` can be evidence toward **more than one**
  top-level attribute at once (e.g. one KVK check backing both "valid registered company" and "right fit for the
  register"). `Criterion` is a single-valued tag per requirement — no way to say "this requirement feeds two groups".
- The grouping used by today's frontend rollup (`criterionRollup.ts`) is reconstructed client-side from a flat, tagged
  list. Reconstructing an admin-facing *decision* the same way (tag-then-regroup) risks a
  `Criterion`/requirement drift the compiler cannot catch: a static
  `Criterion` list entry with no requirement ever referencing it, or vice versa.

## Considered Options

### Option 1: Add an aggregating check type on top of the existing Criterion tag

- **Description**: keep `Criterion` as-is; introduce a new SPI check kind that reads all `CheckResult`s sharing a
  `Criterion` tag and rolls them up into a synthetic `OnboardingRequirement` for the new top-level attribute.
- **Pros**: additive, no existing field removed.
- **Cons**: two parallel grouping mechanisms (the old tag, the new aggregator)
  that must be kept in sync by hand; does not solve the one-requirement/many- attributes case, since the aggregator
  still reads a single-valued tag; touches the marketplace SPI seam (COMP-302..305) for a mechanism that is redundant
  with what `OnboardingEvaluator` already does explicitly elsewhere (composing its requirement list per country).

### Option 2: Retire Criterion; OnboardingEvaluator declares OnboardingDecisions with pre-grouped evidence (chosen)

- **Description**: `Criterion` and `CheckResult.criterion` are removed, along with each evaluator's static criteria
  list. `OnboardingEvaluator.getAttributeRequirements()`
  instead returns a per-country list of **OnboardingDecision** groups, each pairing one admin-facing acceptance
  attribute with the
  `List<OnboardingRequirement>` that is its evidence:

  ```java
  record OnboardingDecision(String id, String labelKey, String defaultLabel) { }
  record DecisionEvidence(OnboardingDecision decision, List<OnboardingRequirement> requirements) { }
  // OnboardingEvaluator.getAttributeRequirements(...) returns List<AttributeRequirement>
  ```

  The same `OnboardingRequirement` instance may appear in more than one
  `DecisionEvidence.requirements()` list — evidence-to-decision is genuinely many-to-many, expressed by the evaluator
  explicitly rather than reconstructed from a tag. A suggested outcome per `BooleanAttributeId` is computed the same way
  the existing global rollup is computed today — worst-of-severity over that group's requirements — and is advisory
  only: the admin still explicitly accepts or overrides each decision (persistence shape decided separately in
  COMP-530).
- **Pros**: one mechanism, not two; the evaluator — which already owns explicit composition for its requirement list
  (ADR-00024, "Explicit composition") — extends that same style to the new attribute; many-to-many evidence is a plain
  list membership, no schema change needed to add a second group; no new SPI check type, so the COMP-302..305
  marketplace seam is untouched.
- **Cons**: `List<DecisionEvidence>` replaces the current
  `(requirements, criteria)` pair returned by every `OnboardingEvaluator`
  implementation — every country evaluator (NL/BE/DE) and the frontend rollup consuming the old shape must change
  together; COMP-418/419/421's behaviour (per-check `Criterion`, criteria cards driven by tag-grouping) is superseded.

## Decision Outcome

**Chosen option**: Option 2 — retire `Criterion`; `OnboardingEvaluator` declares
`BooleanAttributeId`s with pre-grouped evidence.

Key rulings inside the decision:

- **`Criterion` is deleted**, not deprecated alongside the new type —
  `Criterion.java`, `CheckResult.criterion`, and each evaluator's static criteria list are removed. There is no
  dual-running period; COMP-418/419/421 behaviour is fully superseded.
- **`BooleanAttributeId` is the new admin-facing, per-country acceptance attribute** (id, labelKey, defaultLabel — same
  shape `Criterion` had, since the label/i18n need is identical). The name signals what it is: an onboarding acceptance
  decision, made by a human admin as far as this design sees today.
- **Grouping is explicit, not tag-reconstructed.** The evaluator returns
  `List<DecisionEvidence>` pairing each `BooleanAttributeId` with its backing
  `List<OnboardingRequirement>` directly — no positional/parallel-list coupling, no regrouping step downstream.
- **Evidence is many-to-many.** The same `OnboardingRequirement` may be listed under more than one `BooleanAttributeId`;
  this is expected, not an edge case (e.g. a KVK-registration check backing both "valid registered company" and
  "right fit for the register").
- **The suggested rollup is advisory only.** Worst-of-severity per
  `BooleanAttributeId`, reusing the existing `Rollup` computation — it feeds the admin's review-panel suggestion; it is
  not itself the accepted decision. Whether/how the admin's actual click is persisted is COMP-530's question, not this
  one.
- **No new SPI check type.** The aggregation is a projection computed from already-produced `CheckResult`s grouped by
  the evaluator's own
  `AttributeRequirement` structure — not a new kind of pluggable check. The COMP-302..305 marketplace seam is
  unaffected.

## Rationale

- **Technical considerations**: mirrors ADR-00024's existing "Explicit composition" ruling (an evaluator's requirement
  list is a literal ordered list per country, not auto-discovered) — this extends the same explicitness to the new
  attribute-to-evidence grouping instead of introducing a second, tag-based mechanism.
- **Risk assessment**: the breaking change is contained to
  `OnboardingEvaluator` implementations (NL/BE/DE), `Evaluation.java`, and the frontend rollup/criteria-card rendering —
  all known call sites, no silent behavioural drift, since `Criterion` is removed rather than left running alongside the
  new shape.
- **Cost/benefit**: one SPI shape change across a small, known set of implementers vs. carrying two parallel grouping
  mechanisms (tag + aggregator)
  indefinitely.

### Consequences

- **Positive**: many-to-many evidence-to-decision is expressible without a schema change; one composition mechanism
  instead of two; no new SPI check type, so the marketplace seam stays untouched; the admin-facing review panel can be
  built directly against `AttributeRequirement` without a client-side regrouping step.
- **Negative**: every `OnboardingEvaluator` implementation (NL/BE/DE) and the frontend's `criterionRollup.ts`/
  `CriterionLight.vue` must be rewritten together; COMP-419/COMP-421's built behaviour is superseded, not extended.
- **Neutral**: the glossary term *Acceptance Criterion* (`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`,
  `[candidate]`) is replaced by *OnboardingDecision*; COMP-140's "Vellen oordeel ASR admin" ubiquitous language (
  "oordeel" — judgement/decision) is the naming precedent for calling it a *decision*, not an *attribute* or
  *criterion*.

## Implementation Plan

1. **Phase 1**: SPI shape — add `BooleanAttributeId` and `AttributeRequirement`
   records; change `OnboardingEvaluator.getAttributeRequirements()` to return
   `List<DecisionEvidence>`; remove `Criterion`, `CheckResult.criterion`, and each evaluator's static criteria list.
2. **Phase 2**: update NL/BE/DE `OnboardingEvaluator` implementations to declare their `BooleanAttributeId`s and wire
   existing requirements into the matching `AttributeRequirement` groups (a requirement may join more than one). Update
   `Evaluation.java`'s rollup to compute a suggested outcome per
   `AttributeRequirement` as well as the existing global rollup.
3. **Phase 3**: frontend — replace `criterionRollup.ts`/`CriterionLight.vue`'s tag-based regrouping with direct
   consumption of `AttributeRequirement`; this is also the backend precondition for the admin review-panel rework
   (COMP-642). **Done (COMP-656):** `criterionRollup.ts`, `criteriaRollup.ts` and
   `CriterionLight.vue` are all gone; the admin screens read `AttributeRequirement`
   off `EvaluationResp`.

## Related Documents

- [ADR-00024](../00024-onboarding-evaluator-seam.md) — the Onboarding Evaluator seam
  this record amends (Explicit composition, Rollup rulings)
- The marketplace layer's decision on per-scheme legal entity identifier verification checks — downstream
  implementation example (kept outside this repository)
- COMP-582 (Jira) — the review comment that started this decision
- COMP-530 (Jira) — how the admin's acceptance click is persisted (separate, related question)
- COMP-418, COMP-419, COMP-421 (Jira) — the superseded Criterion-tag behaviour
- COMP-642 (Jira) — admin review-panel rework, blocked on this decision
- Glossary: `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — *Acceptance Criterion* entry to be replaced by *OnboardingDecision*

## Status History

| Date       | Status   | Notes                                                                                                                                             |
|------------|----------|---------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-08-19 | Proposed | Resolved live with Hartmut Benz while working COMP-582; naming ("OnboardingDecision") chosen over AdminJudgement/AdminVerdict/AcceptanceDecision. |
| 2026-08-19 | Accepted | COMP-582 closed on this decision; COMP-654/655/656 carry the three implementation phases.                                                         |
| 2026-09-18 | Accepted | COMP-1145: terminology note — `DecisionEvidence` shipped as `AttributeRequirement`, and "evidence" throughout this record means the backing checks, not the [`Evidence`](../../12-glossary/bdi-glossary.md) entity. Left as the historical record. |
| 2026-10-16 | Accepted | Factual correction (COMP-1666): the condensed glossary file `CONTEXT.md` was renamed to `GLOSSARY.md` to follow mattpocock-skills 1.3; path updated, decision unchanged. |
| 2026-12-07 | Accepted | Factual correction (COMP-333): labeled the related Marketplace record as a downstream implementation example; decision unchanged. |
