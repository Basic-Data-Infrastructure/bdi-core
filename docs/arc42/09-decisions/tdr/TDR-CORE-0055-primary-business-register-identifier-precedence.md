---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0055: Primary Business Register Identifier Precedence and Wire Exposure

*Date: 2026-09-17*  
*Status: Proposed*  
*Deciders: Arjan Lamers, Junie*

## Context and Problem Statement

In the Association Register (ASR), onboarding requests and participants can carry multiple legal entity identifiers
(e.g., national business register numbers like KvK or KBO, derived European Unique Identifiers (EUID), VAT numbers, and
LEI). These identifiers are stored in a relational `Set<LegalEntityIdentifier>` association on the entity. Because
PostgreSQL relations and Java sets are inherently unordered, serialising the entity to JSON previously produced an
unpredictable array ordering in the API response.

Frontend views displaying a single "Business register number" (such as the Company Details card and header subtitle in
`/admin/requests/{uuid}`, the applicant portal's `/applicant/requests/{uuid}`, and participant profile views) relied on
indexing `identifiers[0]`. As a result, the displayed identifier fluctuated arbitrarily between the applicant's entered
national register number, an enriched EUID, or a secondary identifier whenever data changed or the database executed a
different scan plan.

Furthermore, while derived identifiers such as EUID provide cross-border interoperability across the EU, the national
identifier entered during intake (KvK for NL, KBO for BE, and Handelsregister/EUID for DE) represents the authoritative,
familiar legal identifier for national administrators and applicants alike.

We need a consistent, deterministic mechanism to identify, order, and expose the primary business register identifier
across API responses and user interfaces.

## Considered Options

### Option 1: Frontend-Only Identification via Hardcoded Country Rules
- **Description**: Leave the backend API responses unordered and unchanged. Implement client-side helper functions in
  Vue/TypeScript to inspect `request.intakeCountry` or `countryCode` and find the matching identifier scheme.
- **Pros**: Zero backend DTO or database changes.
- **Cons**: Duplicates country-to-scheme business rules across frontend views; breaks encapsulation when new countries
  are added; does not fix the contract for external API consumers or mobile clients; leaves array ordering
  non-deterministic in API responses.

### Option 2: Dedicated Single-Valued `primaryIdentifier` Field on Request DTOs
- **Description**: Add a separate top-level field `primaryIdentifier: IdentifierResp` to `AdminOnboardingReqResp` and
  `OnboardingReqResp`, alongside the `identifiers` list.
- **Pros**: Completely explicit for views requiring a single identifier.
- **Cons**: Redundant data in the payload; clients must handle two fields that represent the same entity; does not solve
  the non-deterministic ordering of the `identifiers` list itself.

### Option 3: Backend Identification via `OrganizationAliasSchemes` with `primary` Flag and Deterministic Sorting
- **Description**: Leverage the existing `OrganizationAliasSchemes` configuration (which already defines the canonical
  business register scheme per country: KvK `urn:iso6523:0106` for NL, KBO `urn:iso6523:0208` for BE, EUID
  `urn:bdi:legal-id:euid` for DE). Add a boolean `primary` flag to `IdentifierResp`, mark matching identifiers as
  `primary: true`, and deterministically sort the `identifiers` array such that primary identifiers appear first, with
  stable secondary sorting by URI.
- **Pros**: Provides a single source of truth; preserves backward compatibility; guarantees that `identifiers[0]` is
  always the primary identifier while explicitly signalling `primary: true`; automatically benefits all consumers
  without frontend logic duplication.
- **Cons**: Requires injecting `OrganizationAliasSchemes` into read and assembler paths in `asr-service`.

## Decision Outcome

**Chosen option**: Option 3 — Backend Identification via `OrganizationAliasSchemes` with `primary` Flag and
Deterministic Sorting.

### Rationale

`OrganizationAliasSchemes` already serves as the deployment-wide authority for the primary registration scheme per
country, used by `AliasSchemeIdentifierCheck` and participant admission ([TDR-CORE-0054](TDR-CORE-0054-stable-organization-mapping.md)).
Reusing this configuration guarantees alignment between intake rules, evaluation gates, and presentation without
introducing disparate configuration sources.

Sorting the `identifiers` collection deterministically in API responses ensures backward compatibility for callers that
read `identifiers[0]`, while adding the explicit `primary` boolean field to `IdentifierResp` provides declarative
clarity for modern UI components and OpenAPI client generation.

### Rules and Precedence

1. **Primary Identification**:
   - For an onboarding request, the applicant's `intakeCountry` (or legal entity `countryCode`) is matched against
     `OrganizationAliasSchemes`.
   - An identifier whose `identifierUri.scheme` matches the configured scheme for that country is flagged as
     `primary: true`.
   - If no configured scheme exists for the country, or if no identifier matches the primary scheme, all identifiers
     default to `primary: false`.
2. **Deterministic List Ordering**:
   - Primary identifiers appear first (`primary == true` ahead of `primary == false`).
   - Secondary ordering is alphabetical by canonical `identifierUri` string to eliminate nondeterministic database heap
     order.
3. **Frontend Standardisation**:
   - Frontend views requiring a primary identifier select `identifiers.find(i => i.primary) ?? identifiers[0]`.
   - Applied uniformly across `/admin/requests/{uuid}` (details card and header subtitle), `/applicant/requests/{uuid}`,
     and participant detail views.

## Consequences

- **Positive**:
  - The business register number field in `/admin/requests/{uuid}` and all other views remains stable across reloads and
    enrichment runs.
  - National intake numbers (KvK for NL, KBO for BE) remain the focal primary identifier even after EUID or VAT
    enrichment.
  - API consumers receive a stable, predictable identifier list with explicit metadata.
- **Negative**:
  - `OrganizationAliasSchemes` must be passed into response mapping assemblies in `asr-service`.
- **Neutral**:
  - Existing clients that read `identifiers[0]` receive the intended primary identifier automatically without code
    updates.

## Implementation Plan

1. **Phase 1 (Backend Contract)**: Update `IdentifierResp` to include `boolean primary`. Update `AdminOnboardingReqResp`
   and `OnboardingReqResp` to sort identifiers primary-first and populate `primary`.
2. **Phase 2 (Service Integration)**: Inject `OrganizationAliasSchemes` into `OnboardingRequestServiceImpl`,
   `OnboardingRequestResource`, and `ParticipantProfileAssembler`.
3. **Phase 3 (Frontend Adoption)**: Update `openapi.json` and regenerate API types. Update `RequestDetailsView.vue`,
   `MyRequestDetailsView.vue`, and participant views to resolve the primary identifier explicitly.
4. **Phase 4 (Documentation)**: Record `TDR-CORE-0055` in the TDR index and add `Primary Business Register Identifier` as a
   candidate term in `bdi-core/docs/arc42/12-glossary/GLOSSARY.md`.

## Related Documents

- [TDR-CORE-0002: Onboarding stores registry identifier as identifier URI](TDR-CORE-0002-onboarding-stores-registry-identifier-as-identifier-uri.md)
- [TDR-CORE-0054: Stable Mapping of Participants to Keycloak 26 Organizations](TDR-CORE-0054-stable-organization-mapping.md)
- [ADR-00011: URI-based legal entity identifier scheme](../00011-uri-based-legal-entity-identifier-scheme.md)
- [ADR-00024: Onboarding evaluator seam](../00024-onboarding-evaluator-seam.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-17 | Proposed | Initial proposal clarifying primary identifier precedence and wire exposure |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
