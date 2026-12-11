---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by ADR-00030
---

# ADR-00029: Enrichment Fact — Open Fact Kinds, Recorder Seam, Guarded Evidence Writer

*Date: 2026-07-19*
*Status: Superseded by ADR-00030*
*Deciders: Hartmut Benz*

> **Superseded by [ADR-00030](00030-assembled-enricher-guard-recorder-in-result.md)**
> (2026-07-20). The open-fact-kinds *intent* of this record survives; its central
> mechanism does not: the per-fact-type `EnrichmentFactRecorder<F>`, the
> `EnrichmentFactDispatcher` + fact-type registry, and the "guard-becomes-the-writer"
> `GuardedEvidenceWriter` are replaced by recorder-in-result plus an explicit
> `GuardEvaluator` step. See ADR-00030 for the shape now in force.

> **Relationship to ADR-00026.** The Onboarding Enricher seam (ADR-00026) fixed the
> `OnboardingEnricher` SPI, cost tiers, triggers, evaluator purity and the single
> write-gatekeeper — all of which stay in force. It deliberately left its result type
> "illustrative". This record decides that result type's shape. It **refines**
> ADR-00026; it supersedes nothing.

## Context and Problem Statement

`EnrichmentResult` grew three parallel arms — `List<DerivedIdentifier>`,
`@Nullable RegisterFacts`, `@Nullable VatValidity` — each bolted on by the effort that
needed it (COMP-186, TDR-CORE-0113, COMP-195), each with its own convenience constructor,
its own clause in `isEmpty()`, and its own branch in the
`VerifiedIdentifierGatekeeper`. The name "derived identifier" no longer covers what
enrichment produces: register snapshots and validity verdicts are not identifiers, and
upcoming facts (e.g. a register-sourced legal-entity address as a verified attribute)
will not be either.

Two forces shape the fix:

1. **Every new fact kind currently widens the interface** — a fourth nullable arm, a
   fifth constructor, another gatekeeper branch, another leak of an inner type across
   a seam (`checks.RegisterExtracts` imports `EnrichmentResult.RegisterFacts`).
2. **Multi-association extensibility is a firm product direction**: associations will
   ship their own fact kinds — data they want to validate or carry along with their
   participants — in their own modules, without touching the ASR core.

The constraint that must survive any reshape is ADR-00026's write-guard ruling: the
verified-identifier lock (TDR-CORE-0113 B3 collision semantics + trust inheritance) is
enforced **once**, structurally, never re-implemented per enricher — and now, never
bypassable per association.

## Considered Options

### Option 1: Closed sealed hierarchy — `sealed interface EnrichmentFact`, exhaustive gatekeeper switch
- **Description**: the three arms become cases of a sealed type; the gatekeeper
  switches exhaustively; adding a kind is a compile-visible core change.
- **Pros**: strongest locality — every write semantic in one module; compiler-checked
  exhaustiveness; smallest surface.
- **Cons**: associations cannot add kinds without patching the core — incompatible
  with the multi-association commitment. Rejected on that ground alone.

### Option 2: Generic data-shaped fact — keep the set closed, add one `(attribute, evidenceType, value, note)` kind
- **Description**: custom needs are expressed as data through one generic fact kind.
- **Pros**: cheap; no new seam.
- **Cons**: the existing kinds prove it insufficient — `RegisterFacts` needed a
  satellite entity plus the `RegisterExtracts` read seam, `VatValidity` needed
  status-carrying evidence semantics. Real association facts need code, not just data.

### Option 3: Open fact kinds + recorder seam + guarded writer (chosen)
- **Description**: `EnrichmentFact` is a plain interface; recording resolves through a
  CDI-discovered `EnrichmentFactRecorder<F>`; recorders receive only a
  `GuardedEvidenceWriter` whose identifier-write operation *is* the B3 guard.
- **Pros**: associations add kinds in their own modules; the guard moves from "the
  only switch" into "the only pen" — structurally unavoidable for core and custom
  kinds alike; the recorder seam is real on day one (three core adapters, association
  adapters the stated use case).
- **Cons**: exhaustiveness is no longer compiler-checked — mitigated by fail-loud
  dispatch (below); one more SPI seam to document.

## Decision Outcome

**Chosen option**: Option 3.

Shape (validated by a runnable prototype, see Related Documents):

```java
// org.bdinetwork.asr.spi — the container: kind-agnostic
public record EnrichmentResult(List<EnrichmentFact> facts) {
    public boolean isEmpty();                  // drives the NOTHING_TO_RUN outcome
    public static EnrichmentResult empty();
}

/// The open seam: one unit of admission data an Enricher derived.
public interface EnrichmentFact { }

// today's arms become three top-level peer kinds (same package):
//   DerivedIdentifier(identifier, source, evidenceType, note)
//   RegisterFacts(source, officialName, address, registrationEndDate, alternativeNames)
//   VatValidity(source, valid, name, consultationNumber)

/// Open recorder seam, CDI-discovered; core ships three, an association ships one per kind.
public interface EnrichmentFactRecorder<F extends EnrichmentFact> {
    Class<F> factType();
    void record(OnboardingRequest request, F fact, GuardedEvidenceWriter writer);
}

/// The ONLY write vocabulary a recorder receives. Fact-agnostic parameters by design:
/// operations name the write target, never a fact kind.
public interface GuardedEvidenceWriter {
    /// B3-guarded: attach, overwrite an unverified earlier derivation, or block.
    /// Trust inherited from source. Blocked writes accumulate inside the writer.
    void writeIdentifier(IdentifierUri identifier, IdentifierUri source,
            String evidenceType, @Nullable String note);
    /// Append-only Automatic Evidence on an attribute the request already holds.
    /// Returns the row so a recorder can hang a satellite on it (register extract does).
    Evidence appendEvidence(IdentifierUri on, NewEvidence evidence);
}
```

Key rulings:

- **Fact-level polymorphism, not result-level** — a result is a mixed bag (the KVK
  enricher emits a derived RSIN *and* register facts from one paid call); the wrapper
  `EnrichmentResult` survives only as the named container (`isEmpty()` →
  `NOTHING_TO_RUN`, COMP-192). List order is processing order: a later fact may
  reference an identifier an earlier fact created.
- **The guard becomes the writer** — recorders never see `EvidenceService` or
  repositories. `writeIdentifier` carries the full B3 semantics (same value → no-op;
  differ vs Verified/intake → blocked + reported; differ vs unverified derivation →
  overwrite in place) plus status inheritance from `source`. Blocked writes accumulate
  in the writer and are drained by the dispatcher — a recorder cannot forget to
  propagate them.
- **Dispatch integrity, fail-loud** — a fact kind with no recorder makes that
  enricher's outcome `FAILED` ("no recorder for kind X"); the run continues, the
  report shows it, nothing is silently dropped. Two recorders claiming the same
  `factType()` refuse startup (CDI-time validation) — ambiguous dispatch in an
  evidence write path is a deployment error, not a priority puzzle.
- **Names and homes** — SPI types (`EnrichmentFact`, the three kinds,
  `EnrichmentFactRecorder`, `GuardedEvidenceWriter`) in `org.bdinetwork.asr.spi`.
  `VerifiedIdentifierGatekeeper` survives as the adapter implementing
  `GuardedEvidenceWriter` — ADR-00026's "single gatekeeper" stays literally true — and
  a new package-private `EnrichmentFactDispatcher` (recorder resolution +
  blocked-write draining) sits beside it in `org.bdinetwork.asr.onboarding.internal`.
- **`RegisterExtracts` unleaked as a side effect** — its
  `record(Evidence, RegisterFacts)` signature is unchanged; the import moves to the
  now top-level `spi.RegisterFacts`. A first-class SPI type is legitimate shared
  vocabulary; the smell was the nesting.

### Rationale

- **Business alignment**: associations bringing their own participant facts is a firm
  product commitment; this is the smallest shape that admits it without weakening the
  write-guard.
- **Technical considerations**: mirrors the CDI-discovery idiom of `OnboardingEnricher`
  itself (ADR-00014 lineage); the recorder seam passes the two-adapter test
  immediately (three core recorders; association recorders are the stated use case).
- **Risk assessment**: dominant risk is a custom kind bypassing B3 — removed
  structurally, because the raw write path is not in any recorder's scope (validated
  in the prototype: a custom kind colliding with a Verified identifier is blocked
  exactly like a core kind). Residual risk of a silently unhandled kind is converted
  to a loud per-enricher failure.
- **Cost/benefit**: one new SPI seam and a mechanical, compiler-guided migration of
  seven enrichers, against: kind-agnostic core, association extensibility, the
  candidate-3 leak gone, and enrichers/tests that no longer grow with every fact kind.

### Consequences

- **Positive**: `EnrichmentResult` stops widening; "derived identifier" shrinks back
  to the one kind it correctly names; associations extend enrichment without core
  patches; every identifier write — core or custom — passes B3 by construction.
- **Negative**: no compile-time exhaustiveness over fact kinds (traded for the open
  set; fail-loud dispatch is the mitigation); recorder resolution adds one indirection
  on the enrichment write path.
- **Neutral**: a new fact kind still needs an evidence type constant of its own; this
  no longer requires a core enum change or a migration, since the evidence type
  widened from a closed enum to a free-form String and each module now declares its
  own constants (`EvidenceTypes` in core, `MarketplaceEvidenceTypes` in the
  marketplace layer). Fact kinds that pure checks must judge offline still need their
  own read-model seam + check (the `RegisterExtracts`/`VatValidations`/`EnrichmentRuns`
  pattern) — deliberately untouched here, revisit when a fourth kind arrives.
- **Deferred**: when legal name/address are promoted to `AttributeWithEvidence`
  (the standing `// TODO` on `OnboardingRequest.legalName`), `GuardedEvidenceWriter`
  grows a third operation for non-identifier attributes — an extension, not a reshape.

## Implementation Plan

One effort (COMP-250), on the PR train (branch off the current tip; not waiting for
`main` — the enrichment stack #187..#208 is still in review and this reshape must not
churn it):

1. Reshape the SPI types; promote the three kinds to top-level.
2. Split the gatekeeper: `VerifiedIdentifierGatekeeper implements GuardedEvidenceWriter`
   + `EnrichmentFactDispatcher`; add the three core recorders; startup uniqueness check.
3. Migrate the seven enrichers and the sentinel test enrichers (compiler-guided).
4. Split `VerifiedIdentifierGatekeeperTest` into writer-guard tests and dispatcher
   tests (resolution, fail-loud, duplicate refusal); `EnrichmentRunTest` semantics
   unchanged (`isEmpty()` contract preserved).

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00026](00026-onboarding-enricher-seam.md) — the enricher seam this record refines; all its rulings stay in force
- [ADR-00022](00022-module-seam-pattern.md) — package zones the homes follow
- [ADR-00014](00014-claim-verification-provider-seam-and-eherkenning.md) — CDI-discovery SPI idiom
- TDR-CORE-0113 (`asr-service/docs/ai/adrs/`) — B3 collision semantics the guarded writer carries unchanged
- Prototype (primary source): branch `proto/enrichment-fact-reshape`, `asr-service/prototypes/EnrichmentFactPrototype.java` — runnable TUI + scripted scenarios proving mixed-kind results, idempotency, overwrite-vs-block, association-custom kind through the same guard, fail-loud orphan kind
- Glossary: `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — *Enrichment Fact*, *Fact Recorder*, *Guarded Evidence Writer*
- COMP-19 (parent story), COMP-250 (this reshape) — Jira

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-19 | Proposed | Initial record of the 2026-07-19 design session: open `EnrichmentFact` kinds, `EnrichmentFactRecorder` seam, `GuardedEvidenceWriter` as the only write vocabulary; shape validated by prototype. Refines ADR-00026. |
| 2026-07-20 | Superseded by ADR-00030 | The 2026-07-20 convergence sessions (COMP-269/270/271/272, map COMP-275) replace the recorder-dispatcher mechanism with recorder-in-result and extract the B3 guard out of the writer into an explicit `GuardEvaluator` step. Open fact kinds survive; the resolution apparatus does not. See [ADR-00030](00030-assembled-enricher-guard-recorder-in-result.md). |
| 2026-10-16 | Superseded by ADR-00030 | Factual correction (COMP-1666): the condensed glossary file `CONTEXT.md` was renamed to `GLOSSARY.md` to follow mattpocock-skills 1.3; path updated, decision unchanged. |
| 2026-12-07 | Superseded by ADR-00030 | Factual correction (COMP-333): glossary path updated to the Core canonical home; decision unchanged. |
