---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0102: Database-Driven Document Types and Document Type Attestations for Categorized Onboarding Evidence

*Date: 2026-12-01*  
*Status: Proposed*  
*Deciders: Builders*

## Context and Problem Statement

Onboarding evidence currently supports only fixed document kinds enumerated in `DocumentType.java` (`RegistryExtract`, `ContractAcceptance`, `TermsAndConditions`, `Other`), enforced by a static PostgreSQL check constraint (`document_type_check`). 

With COMP-1856, onboarding moves from a single mandate-only upload to structured, multi-document categorization (`OrganisationProof`, `IdentityProof`, `SigningAuthorityProof`, `RegistryExtract`) linked to onboarding attributes. In addition, COMP-1943 introduces requested documents uploaded via "Send Back" that begin in an uncategorised state awaiting administrator classification.

Furthermore, upcoming repository unbundling (COMP-2381) extracts `bdi-core` into an independent framework repository. Hardcoding association-specific categories or keeping rigid check constraints in core schema baselines would cause cross-repository coupling and migration churn across downstream deployments.

We need a database schema and domain entity model that:
1. Replaces hardcoded document type check constraints with a data-driven taxonomy (`document_type` and `document_type_attestation`).
2. Supports nullable document types on stored documents to accommodate uncategorised "Send Back" uploads (COMP-1943), eliminating the need for a synthetic catch-all `Other` category.
3. Decouples physical document storage (1 `Document` blob metadata) from attribute evidence attestations (1 `Document` can attest to multiple `Attribute` instances).
4. Establishes a clean, extensible baseline ahead of COMP-2381 without breaking existing intake endpoints.

## Considered Options

### Option 1: Hardcoded Enums in `bdi-core`
- **Description**: Add new enum constants to `DocumentType.java` and expand the `document_type_check` constraint.
- **Pros**: Compile-time exhaustive switches in core code.
- **Cons**: Every new category or association-specific document kind requires core code changes, artifact releases, and database DDL migration patches; fails to decouple core from association requirements.

### Option 2: Database-Driven `document_type` and `document_type_attestation` Tables (Surrogate PK, Natural Code FK)
- **Description**: Store document types and their default attestation mappings in database tables (`document_type`, `document_type_attestation`). Retain a surrogate UUID primary key on `document_type` and `document_type_attestation` (`id` / `@Id public UUID id`) for repository-wide TDR-CORE-0034 compliance, while targeting the natural unique `code` column for foreign key references from dependent tables (`document.document_type_code`, `document_type_attestation.document_type_code`).
- **Pros**: 
  - Allows association-specific taxonomies and attestation mappings without core recompilation.
  - Naturally supports uncategorised uploads (`document_type_code IS NULL`).
  - Upholds repository-wide entity consistency under TDR-CORE-0034 without ad-hoc ArchUnit carve-outs.
  - Foreign key references on `code` provide direct readability in SQL queries, DTOs, and audit logs without joining the taxonomy table.
  - Prepares a clean relational schema baseline prior to COMP-2381 repository separation.
  - Backwards-compatible with existing upload handlers via default seeded types.
- **Cons**: Requires relational lookups and caching instead of pure in-memory enum evaluation.

## Decision Outcome

**Chosen option**: Option 2 (Database-driven `document_type` and `document_type_attestation` tables with surrogate UUID PK, natural `code` foreign keys, and nullable `document_type_code` on `document`).

### Rationale

Moving document types and attestation mappings to database entities delivers clean decoupling between core storage and association intake workflows. A nullable foreign key cleanly represents uncategorised documents without synthetic dummy rows. Multiple `Attestation` rows linked to the same document evidence allow a single uploaded file (e.g. combined Passport + Power of Attorney) to satisfy multiple verification steps.

#### Evidence-Providing vs. Evidence-Evaluating Separation (Why `is_mandatory` is Omitted)

`DocumentTypeAttestation` operates strictly on the **evidence-providing side**:
- It declares what attestation type (e.g. `present`, `signatory`) and target attribute (e.g. `ORGANISATION`, `TERMS_AND_CONDITIONS`) a document of that type supplies when provided.
- Whether a given attestation or attribute is mandatory, optional, or conditional is strictly the domain of the **evidence-evaluating side** (the Onboarding Evaluator and its constituent Check predicates, per ADR-00024, TDR-CORE-0059, and TDR-CORE-0070).
- Including an `is_mandatory` column on `document_type_attestation` would improperly conflate evidence provisioning capability with request-specific evaluation policy and create architectural coupling.

#### Elimination of `Other` Category via Nullable Document Types

With `document.document_type_code` relaxed to a nullable foreign key, documents uploaded in an uncategorised state (e.g. requested documents uploaded via Send Back in COMP-1943 that await administrator review and classification) are stored with `document_type_code IS NULL`.
- This removes the legacy `Other` category from the seeded document type taxonomy and constants.
- Storing `NULL` natively represents "not yet categorized" without relying on synthetic placeholder types that clutter business taxonomies.

#### Entity Naming: `DocumentTypeAttestation` (not `Rule`)

The mapping entity and table are deliberately named `DocumentTypeAttestation` / `document_type_attestation` (rather than `DocumentTypeAttestationRule` / `document_type_attestation_rule`):
- This naming is simpler and directly reflects the core domain vocabulary (`Attestation`, ADR-00032).
- It avoids the misleading implication that this mapping is a business rule engine or validation rule; it is simply a declarative attestation mapping that a document of that type yields.

#### Dual-Identifier Architectural Pattern (Surrogate PK / Natural FK)

1. **Surrogate UUID Primary Key (`id` / `@Id public UUID id`)**:
   - Conforms strictly to TDR-CORE-0034 and the ArchUnit rule `entities_must_have_id_named_id_of_type_uuid` in `PersistenceArchitectureTest`.
   - Preserves uniform entity structure, generic Panache repository contracts, and standard audit tooling across the entire codebase without cognitive fragmentation or framework exceptions.
2. **Natural Key Foreign References (`document_type(code)`)**:
   - Dependent tables (`document.document_type_code`, `document_type_attestation.document_type_code`) reference `document_type(code)` directly.
   - Maximizes query and operational ergonomics: SQL queries, event payloads, DTO projections, and audit logs access human-readable category codes (`RegistryExtract`, `IdentityProof`) immediately without join overhead.
3. **Immutable Business Codes**:
   - Document type `code` values are strictly immutable domain constants once established.
   - Lifecycle modifications (activation/deactivation, soft deletion) are managed via `active` and `is_deleted` flags, avoiding cascading updates across historical documents and audit records.
4. **Persistence & API Ergonomics**:
   - `DocumentTypeRepository` establishes `findByCode(String code)` and `findActiveByCode(String code)` as first-class domain access methods.
   - `Document.documentTypeCode` is stored as a scalar `@Nullable String` property (backed by database foreign key constraints) rather than an ORM `@ManyToOne` entity association, avoiding proxy overhead and N+1 query hazards during batch reads.
5. **Deterministic Migration Seeding**:
   - Seeded baseline document types in Liquibase migrations use fixed, deterministic UUIDs for reproducible environments and predictable test assertions.

### Consequences
- **Positive**:
  - `bdi-core` schema baseline becomes extensible and clean for COMP-2381.
  - Supports COMP-1856 categorization and COMP-1943 uncategorised workflows without further schema alterations.
  - Standard categories (`OrganisationProof`, `IdentityProof`, `SigningAuthorityProof`, `RegistryExtract`) and system types (`ContractAcceptance`, `TermsAndConditions`) are seeded consistently via Liquibase.
  - Preserves clean architectural separation between evidence provisioning (`DocumentTypeAttestation`) and evidence evaluation (`Check` / `Evaluator`).
  - Maintains strict repository-wide entity compliance (TDR-CORE-0034) while delivering zero-join query ergonomics for taxonomy codes.
- **Negative**:
  - Services must query active document types rather than assuming a static closed Java enum.
- **Neutral**:
  - Existing upload endpoints and services maintain backwards compatibility by mapping legacy requests to seeded default types.

## Implementation Plan

1. **Liquibase Migration (`026-document-type-and-attestation-rule.yaml`)**:
   - Create `document_type` table (`document_type_id` UUID PK, `code` VARCHAR(64) UNIQUE, `name`, `expiry_policy`, `active`, `sort_order`, `MetaEntity` audit columns).
   - Create `document_type_attestation` table (`rule_id` UUID PK, `document_type_code` FK referencing `document_type(code)`, `attestation_type`, `target_attribute`, `MetaEntity` audit columns).
   - Drop `document_type_check` constraint from `document`.
   - Rename/update `document.document_type` to nullable `document_type_code` with foreign key to `document_type(code)`.
   - Seed standard onboarding categories (`OrganisationProof`, `IdentityProof`, `SigningAuthorityProof`, `RegistryExtract`) and system types (`ContractAcceptance`, `TermsAndConditions`). Uncategorised uploads are natively supported via `null` document type codes without synthetic `Other` fallback placeholders.
2. **JPA Domain Model**:
   - Introduce `DocumentType` and `DocumentTypeAttestation` entities extending `MetaEntity`.
   - Update `Document` entity to map `documentTypeCode` / `DocumentType` as nullable.
3. **Compatibility**:
   - Update `DocumentService` and related helpers to handle nullable types and resolve attestations from the database repository.

## Related Documents

- [TDR-CORE-0001: Liquibase Owns the Database Schema](TDR-CORE-0001-liquibase-owns-schema.md)
- [TDR-MARKETPLACE-0007: Document Entities Hidden Seam Returns Read Models](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0007-document-entities-hidden-seam-returns-read-models.md) — a Marketplace document-seam example
- [TDR-CORE-0034: Mandate 'id' as Primary Key Name and Type](TDR-CORE-0034-mandate-id-as-primary-key-name-and-type.md)
- [TDR-CORE-0053: An attribute Module Owns Evidence-Carrying Facts](TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md)
- [TDR-CORE-0070: A Check Declares the Attestations It Read](TDR-CORE-0070-check-declares-the-attestations-it-read.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-12-01 | Proposed | Initial proposal for COMP-2437 |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
