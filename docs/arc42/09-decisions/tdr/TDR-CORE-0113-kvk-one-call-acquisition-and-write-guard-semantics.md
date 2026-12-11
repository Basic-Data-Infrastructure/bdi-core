---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0113: Register Acquisition, Pure Judgement, and Verified-Identifier Write-Guard Semantics

*Date: 2026-07-11*
*Status: Proposed*
*Deciders: Hartmut Benz*

## Context and Problem Statement

> **Scope:** The acquisition/judgement split and write-guard semantics are reusable Core concerns. The KvK Basisprofiel API, Dutch identifiers and related specifics below are downstream examples, not requirements for every association. This record was formerly Marketplace 0008; the owner move does not change the proposal or its approval status.

[ADR-00026](../00026-onboarding-enricher-seam.md) fixed the shape of the
`OnboardingEnricher` seam and deferred the **EXTERNAL** Cost Tier's build. That build now starts:
the first EXTERNAL Enricher polls the **KVK Basisprofiel API** (paid, EUR 0.02/query) for a Dutch onboarding request and
lands the register facts — RSIN, official name, hoofdvestiging address, active-registration status — so the admin's
review can compare them against the intake claims.

Two builder-level questions were left open by the ADR (its recorded "known open questions") and must be pinned before
code exists, because both shape every future external register integration (BE KBO, DE, VIES, GLEIF), not just KVK:

1. **Where does judgement live relative to the paid call?** Naively, "verify the name against the register" reads as a
   check that calls KVK. But the Onboarding Evaluator is a **pure judge**
   (ADR-00024): `getAttributeRequirements()` runs on anonymous checklist reads, admin list pages and the approve gate —
   any of which would then fire paid calls per page view.
2. **What exactly does the verified-identifier gatekeeper do on a collision?** ADR-00026 fixes the *rule* (enrichment
   never silently overwrites a verified value) but not the *semantics*: what happens on an identical value, on a
   conflicting value against a verified identifier, and on a conflicting value against an earlier unverified derivation.

## Considered Options

### Decision A — how register facts become judgements

#### Option A1: Register-calling verification — checks (or a Claim Verification Provider) poll KVK at evaluation time

- **Description**: each register judgement (`name-match`, `active`) fetches the Basisprofiel when evaluated, possibly
  behind a response cache.
- **Pros**: judgement always reflects the register's *current* state; no persisted register snapshot to manage.
- **Cons**: breaks the pure-judge invariant — every checklist read risks a paid, networked call (cost and scrape
  vector); demands a caching layer with TTL/invalidation policy purely to defuse that; couples evaluation availability
  to KVK availability; N checks naively means N calls.

#### Option A2: Separate acquisition from pure-check judgement (chosen)

- **Description**: **acquisition and judgement are split.** An EXTERNAL Enricher acquires provider facts during an
  Enrichment Run and persists them as **Evidence** (`source = Automatic`). Pure checks judge **offline** from that
  persisted Evidence — *evaluation never calls an external register*. The reference association's current KVK implementation uses one
  Basisprofiel call per run; request count and fact mapping belong to each provider integration.
  While no register Evidence exists yet (an unenriched request), the register checks report **pending /
  not-yet-determined**, never failed.
- **Pros**: the pure-judge invariant survives contact with the first paid integration; evaluation stays deterministic,
  offline-testable and free; one call per run is the cost model, so no response cache is needed (the trigger policy is
  the spend control); the persisted Evidence is the audit trail of *what the register said when we asked*; the split is
  a template for later register integrations without prescribing their endpoints or request counts.
- **Cons**: judgement reflects the register *as of the last Enrichment Run*, not live — staleness is bounded by the
  admin's ability to re-trigger via the manual "Enrich now" trigger (COMP-189); register facts need an Evidence
  representation beyond derived identifiers.

### Decision B — verified-identifier write-guard semantics on collision

#### Option B1: Silent skip on any conflict

- **Description**: the gatekeeper drops any enrichment write that collides with an existing value and says nothing.
- **Pros**: trivially safe; no new surfaces.
- **Cons**: the admin never learns the register disagrees with an accepted value — the single most review-relevant fact
  the paid call can produce is discarded invisibly.

#### Option B2: Fail the Enrichment Run on conflict

- **Description**: a collision aborts the run with an error.
- **Pros**: impossible to miss.
- **Cons**: one contested field poisons the whole run — the non-conflicting facts (address, active status) are lost too;
  a data *discrepancy* is not a run *failure*, and conflating them corrupts the run-report signal the admin uses to spot
  real (network/auth) failures.

#### Option B3: Three-way gatekeeper semantics, discrepancies surfaced (chosen)

- **Description**: the single gatekeeper in the Evidence write path applies, per written value:
    - **same value** as the existing one → **idempotent no-op** (re-running enrichment is always safe);
    - **differing value** against a **verified or admin-accepted** identifier → **skip the write**, record the blocked
      write in the Enrichment Run report, and **raise a checklist item** so the discrepancy is an explicit admin
      decision;
    - **differing value** against an **unverified, previously-derived** identifier → **overwrite**
      (the latest derivation wins; an earlier automatic guess enjoys no tenure).
- **Pros**: verified data is never clobbered *and* never silently contradicted; re-runs are idempotent; stale automatic
  derivations self-correct; matches the spec-wide discrepancy policy (everything surfaces to the admin as checklist
  items, nothing auto-rejects, nothing overwrites intake values).
- **Cons**: three branches to test instead of one; the run report and checklist gain a new item kind.

## Decision Outcome

**Chosen options**: A2 + B3 — provider facts are acquired during an Enrichment Run and persisted as Evidence, judged only
by pure offline checks; a single Evidence-write-path gatekeeper with idempotent-same / skip-and-surface-verified /
overwrite-unverified-derived semantics.

### Rationale

Both decisions are the EXTERNAL-tier instantiation of ADR-00026's load-bearing invariants: the Evaluator stays pure (so
acquisition must be a separate, orchestrated, once-per-run act) and the verified-identifier lock lives in **one**
gatekeeper (so its semantics must be written down once, here, not re-invented per enricher). B3's surface-don't-decide
branch also closes ADR-00026's open "on-collision behaviour" question in favour of *surface to admin*.

### Consequences

- **Positive**: pure judgement does not incur network calls; provider acquisition is controlled by its trigger policy;
  register judgements are testable with no network; each register integration can reuse a settled
  acquisition/judgement split and gatekeeper contract.
- **Negative**: register Evidence can go stale between runs (mitigated by the manual trigger);
  `EnrichmentResult` must grow beyond derived identifiers to carry register facts as Evidence.
- **Neutral**: the reference association's current checks use a `register.*` namespace as an implementation example; each integration owns
  its provider-specific facts and checks.

## Implementation Plan

1. **Phase 1**: implement the generic acquisition-to-Evidence seam and B3 write-guard semantics. The reference association's KVK
   Basisprofiel integration is one provider-specific example; `identifier.rsin-present` was removed by the 2026-10-16
   amendment, while the current `register.name-match` and `register.active` checks remain implementation details.
2. **Phase 2**: other provider owners may reuse the acquisition/judgement split and write-guard contract; no specific
   register, country, or provider sequence is required by Core.
3. **Future**: if a general per-field acceptance lock (beyond `identifier.verified`) ever materialises (ADR-00026's
   third open question), it extends the same gatekeeper.

## Related Documents

- [ADR-00026 — Onboarding Enricher Seam](../00026-onboarding-enricher-seam.md) — the seam this TDR
  fills in (EXTERNAL tier; open questions closed here)
- [ADR-00024 — Onboarding Evaluator Seam](../00024-onboarding-evaluator-seam.md) — the pure-judge
  invariant Decision A protects
- [ADR-00022 — Module Seam Pattern](../00022-module-seam-pattern.md) — the Evidence module the
  facts persist through
- [TDR-CORE-0002](TDR-CORE-0002-onboarding-stores-registry-identifier-as-identifier-uri.md) — Identifier URI form the derived RSIN
  lands under
- [Onboarding Enrichment Seam (as-built)](../../05-building-blocks/onboarding-enrichment-seam.md) — living doc
  to update when the EXTERNAL tier goes ⚪→✅
- `docs/ai/research/kvk-api-research.md` — KVK Basisprofiel API facts (endpoint, auth, pricing, TLS, test environment)

## Status History

| Date       | Status   | Notes                                                                                                                                            |
|------------|----------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-07-11 | Proposed | Initial proposal, authored with the NL KVK Enricher spec; closes ADR-00026's open questions on write-guard mechanism and on-collision behaviour. |
| 2026-10-16 | Proposed | COMP-1671 (the association's own RSIN decision): `identifier.rsin-present` is removed and no RSIN is derived; the check named above is no longer composed |
| 2026-12-07 | Proposed | Factual correction (COMP-333): moved the record from Marketplace series 0008 into the Core owner series as TDR-CORE-0113; status and decision unchanged. |
| 2026-12-08 | Proposed | Clarified the generic acquisition/evidence contract and write guard; KVK request details remain an association implementation example. |
