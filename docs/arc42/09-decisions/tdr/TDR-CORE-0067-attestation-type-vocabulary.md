---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0067: The Attestation Type vocabulary and its per-country catalogue

*Date: 2026-09-24*
*Status: Proposed*
*Deciders: build team (COMP-1232)*

## Context and Problem Statement

The accepted [ADR-00032](../00032-attributes-evidence-attestations.md) introduced the Attestation — evidence linked n:m
to an attribute through an Attestation Type — and the catalogue-in-code approach. Its proposed successor
[ADR-00041](../00041-shared-onboarding-evidence-model-with-association-owned-policy.md) clarifies that evidence
acceptance policy and country catalogues belong to their owners. This record fixes the reusable Core vocabulary and
the shape of the declaration SPI and resolver.

## Considered Options

### Option 1: One catalogue implementation per country, entirely self-contained

- **Description**: each country's catalogue repeats every evidence type it admits, including the ones every country
  shares (`AdminJudgement`, `TermsAndConditionsSignature`, the GLEIF LEI derivation).
- **Pros**: one class to read per country.
- **Cons**: the shared declarations are copied three times and drift the moment one is edited without the others.

### Option 2: A core default catalogue the resolver always includes, plus a per-country catalogue for what differs

- **Description**: see Decision Outcome.
- **Pros**: a shared declaration is written once; a country catalogue states only what is actually its own (which
  identifier scheme its Register Extract reads against).
- **Cons**: reading "what NL admits" needs two files instead of one.

## Decision Outcome

**Chosen option**: Option 2.

> **Core boundary.** Core owns the generic Attestation Type and target vocabulary, the declaration SPI, and the union-resolution behavior. Evidence acceptance policy and per-country catalogues belong to their owners. The reference association's evidence types and `<Association>Nl`/`<Association>Be`/`<Association>De` catalogues below illustrate one composition; Core does not require those catalogues or country rules.

### The Attestation Type vocabulary

A closed set of constants (`AttestationType`), unlike `EvidenceTypes` and a marketplace's own `EVIDENCE_TYPE`
constants, which stay open:

| Constant    | Meaning                                                                             |
|-------------|--------------------------------------------------------------------------------------|
| `identity`  | the evidence identifies a natural person (contact person or signatory)               |
| `signatory` | the evidence establishes that a person is entitled to bind the organization           |
| `accepted`  | the evidence records that a party accepted the thing it evidences (a T&C signature)   |
| `present`   | the evidence establishes that a register entry exists                                |
| `active`    | the evidence establishes that a register entry is not dissolved or struck off         |
| `derived`   | the evidence is itself an enrichment run's output, minted or verified from another already-attested identifier, rather than something the applicant supplied |
| `judged`    | an administrator judged the target directly (`AdminJudgement`)                       |

`identity`, `signatory` and `accepted` are named directly in ADR-00032 §3. `present` and `active` are named in the
same section for a Register Extract. `derived` and `judged` are new: `derived` replaces `Evidence.Source.Automatic`
as the read COMP-1234 moves the three "is this derived" call sites onto (`DerivedIdentifierPolicy.isOverwritable`,
`OnboardingTransitionsImpl.autoVerifyPrimaryAndDerivedIdentifiers`, `EnrichmentProvenance.hasDerivedIdentifierUnder`).
`judged` names what `AdminJudgement` evidence attests to the decision attribute its check id names.

### The target a declaration names

`AttestationTarget` is a sealed type: `IdentifierScheme` (one Legal Entity Identifier scheme), `DecisionAttribute`
(one Onboarding Decision Attribute id), and `AnyDecisionAttribute` — needed only for `AdminJudgement`, whose backed
attribute is whichever check id the row was recorded against, not one the evidence type fixes. `AnyIdentifierScheme`
is its identifier counterpart, for `Mandate` and `EHerkenning`, which are recorded on whichever identifier of the
request the upload names or the step-up lands on, not one scheme the evidence type fixes (TDR-CORE-0069).

### The catalogue SPI and its resolver

`EvidenceTypeCatalogue` (`org.bdinetwork.asr.attribute`) declares `supports(String intakeCountry)`, exactly like
`OnboardingEvaluator`, and `declarationsFor(String evidenceType)`, returning the `(AttestationTarget, AttestationType)`
pairs that type's accepted evidence may attest.

Unlike `OnboardingEvaluations`, which resolves to a single highest-priority evaluator,
`EvidenceTypeCatalogues` (the resolver) **unions** every catalogue whose `supports` matches. `DefaultEvidenceTypeCatalogue`
supplies the Core default declarations for shared evidence concepts; the specific values below describe the current
reference association's composition, not mandatory evidence acceptance policy for every adopter. That association's country catalogues
(`<Association>NlEvidenceTypeCatalogue`, `<Association>BeEvidenceTypeCatalogue`, `<Association>DeEvidenceTypeCatalogue`) declare their Register
Extract schemes (KvK for NL, KBO for BE, EUID for DE) as examples of owner-supplied catalogues.

### Legacy unwritten constants

In the reference association's current implementation, `EvidenceTypes.KVK_CHECK`, `VAT_CHECK`, `DNS_VERIFICATION`, `EMAIL_VERIFICATION` and
`ONBOARDING_APPROVAL` are, by that class's own Javadoc, written by nothing in this repository today. A repository test
requires every constant to resolve in the current monorepo, so `DefaultEvidenceTypeCatalogue` includes provisional
declarations (`KvkCheck`/`VatCheck` present to their scheme, the two verification types identity to
`contact-person-identity`, `OnboardingApproval` judged). These are compatibility examples for this assembly, not
required evidence types or acceptance policy for Core adopters. An owner that uses one of these types supplies or
adopts its declaration as part of its own integration.

### Rationale

- Mirrors the existing `OnboardingEvaluator`/enricher/guard resolution pattern the ticket asked for, so a reader
  already familiar with one SPI recognises the shape of this one.
- A union rather than a pick-first resolution is required because two catalogues legitimately both have something to
  say about the same evidence type (the core default's `AdminJudgement`, a country's own `RegisterExtract`), and
  neither should shadow the other the way a single evaluator would.

### Consequences

- **Positive**: adding a fourth country needs only its own Register Extract scheme, not a repeat of every shared
  declaration.
- **Negative**: a reader checks the Core vocabulary and the applicable owner-supplied catalogue to see a composition.
- **Neutral**: `AttestationType` is closed; a genuinely new kind of claim needs a TDR update here, not just a new
  string constant.

## Related Documents

- [ADR-00041](../00041-shared-onboarding-evidence-model-with-association-owned-policy.md) — proposed owner boundary for the shared evidence model.
- [ADR-00032](../00032-attributes-evidence-attestations.md) — accepted historical model and catalogue-in-code decision.
- [TDR-CORE-0053](TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) — the `attribute` module this catalogue lives
  in.

## Status History

| Date       | Status   | Notes                                    |
|------------|----------|-------------------------------------------|
| 2026-09-24 | Proposed | Initial proposal (COMP-1232)               |
| 2026-09-25 | Proposed | `AnyIdentifierScheme` target (COMP-1264)     |
| 2026-12-08 | Proposed | Clarified that Core owns the vocabulary/resolver, while the reference association's evidence declarations and country catalogues are examples. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
