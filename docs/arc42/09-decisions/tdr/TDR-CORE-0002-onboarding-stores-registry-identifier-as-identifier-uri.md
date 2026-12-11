---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0002: Onboarding Stores the Business Register Identifier as an Identifier URI

*Date: 2026-06-13*
*Status: Proposed*
*Deciders: TODO*

## Context and Problem Statement

Onboarding intake stores a prospective participant's business register identifier as a bare 8-digit Dutch KvK number:
`OnboardingRequest.kvkNumber` (text), the canonical `CreateOnboardingReq.kvkNumber` (`@Pattern \d{8}`), a one-open-request
-per-KvK duplicate rule, and a `kvkNumber`-named wire/read contract. ADR-00011 has since established the self-describing
**Identifier URI** (`urn:iso6523:0106:68750110`) as the model's representation of a business register identifier, with
`IdentifierUri`/`SchemeUri` value objects and an auto-applied JPA converter already built; `LegalEntityIdentifier`
already persists one. Onboarding is the last place still holding a bare, NL-only number.

Two pressures force the change now:

1. **Cross-border intake.** The reference association runs per-country onboarding wizards (NL/DE/BE, TDR-CORE-0109). A "KvK number" is meaningless
   for a German or Belgian applicant. The per-country intake DTOs (refactored to each own their package and DTO) were
   created precisely so each wizard can carry its country-native business register identifier.
2. **One representation.** A bare number is not self-describing — the same 8 digits mean different things per register.
   The Identifier URI carries its scheme, so storage, duplicate detection, and display all key off one value.

The driving question: how does onboarding stop storing a bare `kvkNumber` and instead store the business register identifier as
an Identifier URI, across multiple country-specific intake flows, without over-building?

> **Core boundary.** Core owns the canonical Identifier URI value and provider-neutral scheme/display contract. Country DTOs, register names, country formats, and the `<Association>CountryOnboardingProvider` described below are the reference association's current implementation example; Core requires no particular country set, DTO, or provider package.

## Considered Options

### Option 1: Move the full URI onto the wire

- **Description**: The API accepts a full Identifier URI (or scheme+value pair); frontend forms post it.
- **Pros**: Self-describing end to end; no server-side scheme decision.
- **Cons**: Pushes URI grammar onto every `join-*.html` form and the applicant; ripples into `join.js`, `admin.html`,
  and field-name assertions; an anonymous applicant should type their *KvK number*, not a URN. Rejected.

### Option 2: One central country→scheme translator

- **Description**: A single backend `Translator` maps any country's number to/from an Identifier URI and a display
  label, behind one switch over country.
- **Pros**: One home for all mapping logic.
- **Cons**: Re-centralises exactly what the per-country-DTO refactor decentralised; a country switch is the seam the DTOs
  removed. Conflates three directions (intake→URI, URI→label, URI→native) that have different owners and lifetimes.
  Rejected.

### Option 3: Split by direction; per-country DTO owns its scheme; core owns scheme display *(chosen)*

- **Description**: Keep country-native fields on each wizard's DTO; each DTO maps its validated value to the canonical
  `IdentifierUri` in `toCreateOnboardingReq()`. A core, scheme-keyed helper renders the URI back to a human-friendly
  label. No URI→native reverse direction is built.
- **Pros**: Preserves the per-country divergence seam; no central country switch; the canonical core DTO/entity become
  country-agnostic; reuses the existing `IdentifierUri` value object; reverse-display is the first concrete slice of
  ADR-00011 phase-2 scheme metadata.
- **Cons**: Per-scheme value validation stays duplicated at each DTO's `@Pattern` (acceptable — see Phase 2).

## Decision Outcome

**Chosen option**: Option 3 — split the "translation" by direction; each owner-supplied country intake adapter maps its
validated native value to the canonical URI, while Core owns scheme-keyed display.

### Three directions, three owners

- **Intake value → Identifier URI** (forward): each country intake adapter owns its `SchemeUri` and builds
  `new IdentifierUri(SCHEME, normalisedValue)` in `toCreateOnboardingReq()`. There is **no** central country→scheme
  switch — that is the divergence the per-country DTOs exist to allow.
- **Identifier URI → human-friendly label** (reverse display): a core, **scheme-keyed** helper
  (`urn:iso6523:0106:68750110` → "KvK 68750110"). Keyed by `SchemeUri`, not by country, so it lives in core beside
  `SchemeUri` as the first concrete piece of ADR-00011 **phase-2 scheme metadata** (display name per scheme). Designed
  as a **potential SPI** — scheme metadata can be contributed by owner-supplied extensions, such as a Marketplace
  implementation; this is an extension example, not a Core dependency.
- **Identifier URI → country-native value** (reverse parse): **not built.** Nothing edits a stored intake number today;
  YAGNI until an applicant-edit page exists.

### Per-country mapping

| Country | Intake field(s)                              | DTO validation                            | Identifier URI                                   |
|---------|----------------------------------------------|-------------------------------------------|--------------------------------------------------|
| NL      | `kvkNumber`                                  | `\d{8}`                                    | `urn:iso6523:0106:<kvk>`                          |
| BE      | `enterpriseNumber`                           | 10 digits, optional dots → strip          | `urn:iso6523:0208:<digits>`                       |
| DE      | `registerCourt`, `registerType`, `registerNumber` | type ∈ {HRA,HRB,GnR,PR,VR,GsR,…}; number `\d+` | `urn:bdi:legal-id:euid:DE<court>.<type><number>` |

- **NL** (`0106`) and **BE** (`0208`) are clean single-field ISO 6523 schemes.
- **DE** has **no ISO 6523 ICD**; per ADR-00011 a German register entry is an **EUID**
  (`urn:bdi:legal-id:euid:DEK1101R.HRB116737`), which needs the register court because a bare HRB number is ambiguous
  across Amtsgerichte. The DE form therefore collects court + type + number (its final, honest shape), but the
  human-court-name → **BRIS court code** lookup table does not exist yet, so the court code is **hard-coded `K1101R`**
  (Hamburg) regardless of the entered court, with a clearly marked TODO. The DE EUID is structurally real and partially stubbed; no fake `0106` URI is
  ever minted for a German company.

### Value validation boundary

Per-scheme value validation (8 digits, 10 digits, register-type set) stays at each per-country DTO's `@Pattern` — this is
"validation where possible, at the country boundary." The canonical `CreateOnboardingReq` field becomes
`IdentifierUri identifierUri` with only `@NotNull`; by the time a value reaches the core DTO it is an already-validated,
well-formed URI, and the core DTO knows nothing country-specific. `IdentifierUri`/`SchemeUri` grammar is the last-resort
guard. ADR-00011 phase-2 per-scheme value *validators* are **not** pulled forward.

### One identifier per intake; multiplicity lives on the Legal Entity

An Onboarding Request is anonymous pre-approval intake and holds **exactly one** `identifier_uri` (the one the applicant
applied with), `NOT NULL`. The anticipated future of a company holding **multiple** business register identifiers (EU-wide / EUID)
already has its home: `LegalEntityIdentifier` is a separate table, many rows per `LegalEntity`, created post-approval.
The intake is deliberately *not* a `LegalEntity` and is not made 1-to-many. Nothing is foreclosed.

### Intake country folded into the canonical request

The onboarding SPI currently passes the intake country as a second `save(request, intakeCountry)` parameter. Since the
canonical `CreateOnboardingReq` is being reshaped anyway, the intake country moves **into** it, collapsing the SPI to
`save(CreateOnboardingReq)`. It stays **provider-stamped, never client-supplied**: the per-country wire DTOs do *not*
carry `intakeCountry`; the reference association's current `<Association>CountryOnboardingProvider.submit(...)` stamps its country onto the canonical
request (a wither, `withIntakeCountry`, since the record is immutable) before calling `save`. This is one implementation
of the generic provider-stamping contract. It removes the loose
second parameter without weakening the "the applicant chooses a flow, the flow knows its country" guarantee (the *Intake
Country* glossary term is unchanged).

### Duplicate semantics

One open request per **Identifier URI** (partial unique index `uq_onboarding_open_identifier`, predicate unchanged:
`is_deleted = false AND status IN ('Submitted','UnderReview')`). The URI is scheme-aware, so the same digits under
different ICDs are distinct requests. Cross-identifier dedup (one company applying as both KvK and VAT) is impossible for
*anonymous* intake — you cannot know two identifiers denote one entity without verification — so per-URI is the only
honest rule at intake.

### Rationale

- **Business alignment**: cross-border onboarding needs country-native intake and one canonical stored identifier; this
  delivers both while reusing the ADR-00011 value object and the per-country-DTO seam already in place.
- **Risk assessment**: the DE court code is knowingly stubbed; the EUID is otherwise well-formed and isolated to one
  hard-coded segment, easy to replace when the court-code table lands. No wrong-scheme URIs are minted.
- **Cost/benefit**: reverse-parse (URI→native) and phase-2 value validators are deliberately *not* built; the work is
  scoped to what intake and the admin UI need today.

### Consequences

- **Positive**:
    - Storage, duplicate detection, and display all key off one self-describing value across all three countries.
    - Core onboarding DTO and entity become country-agnostic; per-country knowledge stays in per-country DTOs.
    - First concrete slice of ADR-00011 phase-2 scheme metadata (scheme display names), shaped as a future SPI.
- **Negative**:
    - DE EUIDs carry a hard-coded court code until the BRIS court-code table exists; a real München-only deployment is
      fine, anything else is wrong until then (tracked TODO).
    - Per-scheme value rules are duplicated across DTOs (`@Pattern`) until phase-2 validators arrive.
- **Neutral**:
    - `kvkNumber` disappears from the read DTO and admin UI, replaced by `identifierUri` + a computed `identifierLabel`;
      the only consumer is the demo frontend, so a clean cut is taken (no alias).
    - The baseline migration is edited in place rather than rolled forward — permitted only because all databases are
      dev databases that start from scratch (see Implementation Plan).

## Implementation Plan

1. **Phase 1 — this TDR**:
    - Core: add the scheme-keyed display helper (`SchemeUri` → display name → `identifierLabel`); shape it as a candidate
      SPI. Canonical `CreateOnboardingReq.kvkNumber` → `IdentifierUri identifierUri` (`@NotNull`).
    - Entity `OnboardingRequest.kvkNumber` → `IdentifierUri identifierUri` (auto-applied `IdentifierUriConverter`),
      `NOT NULL`.
    - Service: dedup on the URI; constant `OPEN_KVK_INDEX` → `OPEN_IDENTIFIER_INDEX`
      (`uq_onboarding_open_identifier`); `hasOpenRequest`/`isOpen*Violation`/`duplicate` take `IdentifierUri`.
    - SPI: `OnboardingCallback.save(CreateOnboardingReq, intakeCountry)` → `save(CreateOnboardingReq)`; intake country
      moves into the canonical DTO, stamped by the reference association's current provider via `withIntakeCountry` as an example.
    - Per-country DTOs: NL keeps `kvkNumber`; BE gains `enterpriseNumber`; DE gains `registerCourt`/`registerType`/
      `registerNumber`. Each `toCreateOnboardingReq()` normalises + builds the `IdentifierUri`.
    - Read DTO `OnboardingReqResp`: drop `kvkNumber`; add `identifierUri` + computed `identifierLabel`.
    - Frontend: `join-be.html`/`join-de.html` field names + validation; `admin.html` "KvK number" → "Registry
      identifier" (label). `join.js` is generic — unchanged.
    - DB: **edit the `001` baseline** (`identifier_uri text NOT NULL`; index `uq_onboarding_open_identifier` on
      `identifier_uri`); rewrite the dev seed (NL→`0106`, BE row→real 10-digit `0208`, add a DE EUID row); update
      `DevSeedFixture` in lockstep. No forward changeset and no backfill — justified solely because every database is a
      throwaway dev database (an exception to TDR-CORE-0001's roll-forward rule, valid only pre-deployment).
    - SPI javadoc (`OnboardingCallback`) and tests: re-term "KvK number" → "business register identifier"; provider tests assert
      their own per-country field names.
2. **Phase 2** (ADR-00011 phase-2, not here): per-scheme value validators (move the `@Pattern` rules into scheme
   metadata); the BRIS court-code table replacing the DE `K1101R` stub; promote the display helper to a real SPI.
3. **Phase 3**: when verification exists, reconcile an intake's single identifier with the Legal Entity's multiple
   identifiers.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00011](../00011-uri-based-legal-entity-identifier-scheme.md) — the Identifier
  URI scheme this realises for onboarding; phase-2 scheme metadata
- [TDR-CORE-0109](TDR-CORE-0109-evolving-to-quarkus-extensions.md) — the onboarding SPI and
  per-country providers
- [TDR-CORE-0001](TDR-CORE-0001-liquibase-owns-schema.md) — roll-forward rule; this decision takes a pre-deployment
  exception
- [ADR-00004](../00004-naming-follows-glossary.md) — "business register identifier" terminology
- [EUID structure (BRIS)](https://e-justice.europa.eu/489/EN/business_registers__search_for_a_company_in_the_eu) — court
  + register + number

## Status History

| Date       | Status   | Notes            |
|------------|----------|------------------|
| 2026-06-13 | Proposed | Initial proposal |
| 2026-12-08 | Proposed | Clarified that the reference association's country DTOs and providers illustrate the generic URI and country-stamping contracts. |
