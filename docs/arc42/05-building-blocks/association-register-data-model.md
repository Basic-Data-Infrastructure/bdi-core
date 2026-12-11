---
status: Review
lastUpdate: 2026-12-08
---

# ASR Data Model

The data model for the Association Register (ASR) — the authoritative store for an association's participants, their legal identities, identifiers, verifications, endpoints, dataspace roles and onboarding state. This document describes the **target (SOLL) model**: the schema the ASR should converge on, aligned with [ADR-00003 — Separate users and participants](../09-decisions/00003-separate-users-and-participants.md).

> **Target model of June 2026 — not the running schema.** The Liquibase changelog is the authority for tables and columns; an association application's as-built ERD illustrates its assembled schema (25 tables). The implementation has since moved away from this target on several points — most visibly the `verification` table, replaced by evidence and attestations ([ADR-00032](../09-decisions/00032-attributes-evidence-attestations.md)), and typed identifiers, replaced by identifier URIs ([ADR-00011](../09-decisions/00011-uri-based-legal-entity-identifier-scheme.md)). [Section 3.1](#31-target-versus-as-built-2026-11-14) lists the differences table by table. The ownership boundary (section 1) and the meta-field convention (section 2) still hold, with the as-built notes given there.

## 1. Scope and Ownership Boundary

The ASR is **not** the system of record for identities. Per ADR-00003, a strict separation applies: human and machine identities live in **Keycloak**; participant business data lives in the **ASR database**. The two are linked by a single cross-reference — the Keycloak Organization ID on the ASR participant record, and the ASR participant ID carried as the Keycloak Organization `alias`.

| Lives in **Keycloak** (identity) | Lives in **ASR** (participants) |
|---|---|
| User credentials, MFA, sessions | Participant record (legal entity registration) |
| Minimal user profile (email, name) | Business identifiers: KVK / KBO / HRB, EUID, LEI, EORI, VAT |
| User-to-participant **membership** | Verification records and their status |
| Per-participant **user roles** (admin / member / signatory) via Organization Groups | |
| **M2M client credentials** (client secret) | Dataspace **participation roles** (data owner / consumer / provider) |
| Per-participant IdP federation | Onboarding workflow state, evidence, audit trail |
| | A *reference* to each Keycloak system (no secret) |

**Consequence for the model:** the ASR stores no passwords and no client secrets. Where the ASR needs to point at an identity (the participant owner, an application reviewer, a provisioned M2M client) it stores the **Keycloak ID as an opaque reference**, not a foreign key — there is no database-level FK across the system boundary. As built these references are `uuid` columns (`keycloak_organization_id`, `owner_user_id`, `applicant_user_id`, `reviewed_by`, `keycloak_client_id`, `contact.keycloak_user_id`, …).

**As-built notes on the boundary (2026-11-14):**
- The Keycloak Organization `alias` is `participant-<participant UUID>`; Organizations live in the Participant Realm `asr-participant` ([ADR-00033](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md)).
- Per-participant user roles through Organization Groups are not built. Participant users hold the realm role `requestor`; association staff hold `association-admin` in the separate Admin Realm.
- Verified identifier URIs **are** mirrored to Keycloak in one place: the Organization attribute `legal_identifiers`, which feeds the `organization` claim of user tokens ([TDR-CORE-0039](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md)). The ASR remains the authority; for System (M2M) tokens nothing is copied — Keycloak asks the ASR at token-mint time.

## 2. Meta-field Convention (mandatory)

Every ASR table uses **one** audit/meta block. No variants. This replaces the inconsistent mix that existed across earlier prototypes (`dt_created`, `dt_modified`, `created`, `created_on`, `createdAt`, `dt_updated`, `submitted_at`-as-created, mixed `created_by` types, etc.).

| Field | Type | Rule |
|---|---|---|
| `created_at` | `timestamptz` | `NOT NULL DEFAULT now()`; never written by the application after insert |
| `updated_at` | `timestamptz` | `NOT NULL DEFAULT now()`; maintained by an `BEFORE UPDATE` trigger |
| `created_by` | `varchar(100)` | Keycloak user ID, or `system` for automated processes |
| `updated_by` | `varchar(100)` | Keycloak user ID, or `system` |
| `is_deleted` | `boolean` | `NOT NULL DEFAULT false`; soft delete — all reads filter `is_deleted = false` |

**As built (2026-11-14)** the same five columns exist on every table that follows the convention, mapped once in [`MetaEntity`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/persistence/MetaEntity.java), with these differences from the table above:

- `created_at` and `updated_at` are `timestamptz(6)` set by the application (Hibernate `@CreationTimestamp` / `@UpdateTimestamp`); there is no database default and no `BEFORE UPDATE` trigger, and `updated_at` is nullable.
- `created_by` and `updated_by` are nullable `uuid` columns holding the Keycloak user ID; an automated process leaves them empty rather than writing `system`.
- Besides `audit_record`, the tables `background_task` and `document_blob` carry no meta block.

**Exceptions, by design:**
- `audit_record` is an append-only log: it has `created_at` only (no `updated_at`, no `is_deleted`).
- Keycloak entities (`kc_*` in the diagram) are **external**; they are managed by Keycloak and are not subject to this convention. They appear in the diagram only to show the link points.

Domain status fields (e.g. `participant.status`, `verification.status`, `endpoint.lifecycle_status`) are **separate** from `is_deleted` and describe business lifecycle, not record deletion.

## 3. Entity Relationship Diagram

Solid lines are intra-ASR foreign keys (`||` = mandatory, `|o` = nullable). Dashed lines (`..`) are **logical cross-system links** to Keycloak records — resolved by ID at runtime, with no database foreign key.

```mermaid
erDiagram
    participant ||--o{ legal_entity : "has"
    legal_entity ||--o{ legal_entity_identifier : "has"
    legal_entity ||--o{ contact : "has"
    participant ||--o{ endpoint : "registers"
    participant ||--o{ verification : "verified by"
    participant ||--o{ participant_role : "plays (dataspace roles)"
    participant ||--o{ system : "operates via"
    participant |o--o{ onboarding_request : "results in"

    kc_organization ||--o{ kc_user : "members"
    kc_organization ||--o{ kc_organization_group : "has (admin/signatory)"
    kc_organization ||--o{ kc_m2m_client : "has"

    participant ||..|| kc_organization : "org-id link (no DB FK)"
    system ||..|| kc_m2m_client : "client-id link (no DB FK)"
    participant }o..o| kc_user : "owner / initial admin (id ref)"
    onboarding_request }o..o| kc_user : "applicant / reviewed_by (id ref)"

    participant {
        uuid participant_id PK
        varchar keycloak_organization_id UK "link to Keycloak Org (no FK)"
        varchar owner_user_id "Keycloak user id (id ref)"
        varchar status "Prospective|Active|Suspended"
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    legal_entity {
        uuid legal_entity_id PK
        uuid participant_id FK
        varchar primary_legal_name
        varchar address_line1
        varchar postal_code
        varchar city
        varchar country_code
        boolean verified
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    legal_entity_identifier {
        uuid identifier_id PK
        uuid legal_entity_id FK
        varchar identifier_type "KVK|KBO|HRB|HRA|EUID|LEI|EORI|VAT|RSIN|SIREN|SIRET|UID|VESTIGINGSNUMMER|PEPPOL"
        varchar identifier_value
        varchar registry_name
        varchar identifier_scope "ENTITY|ESTABLISHMENT"
        varchar validation_status "Pending|Verified|Rejected"
        varchar validation_source "KvK|KBO|VIES|GLEIF|Handelsregister|OffeneRegister|recherche-entreprises|Zefix"
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    contact {
        uuid contact_id PK
        uuid legal_entity_id FK
        varchar contact_type "PRIMARY|BILLING|TECHNICAL"
        varchar full_name
        varchar email
        varchar phone
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    endpoint {
        uuid endpoint_id PK
        uuid participant_id FK
        varchar endpoint_name
        varchar endpoint_url
        varchar data_category
        varchar endpoint_type
        varchar lifecycle_status "Registered|Validated|Suspended|Retired"
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    verification {
        uuid verification_id PK
        uuid participant_id FK
        varchar type "KvkCheck|LeiCheck|VatCheck|DnsVerification|EmailVerification|EHerkenning|OnboardingApproval"
        varchar category "Admin|Automatic|Organization"
        varchar status "Pending|Approved|Rejected|Revoked"
        timestamptz handled_at
        varchar handled_by
        text evidence
        text reason
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    participant_role {
        uuid role_id PK
        uuid participant_id FK
        varchar role "DataOwner|DataConsumer|DataProvider|ServiceProvider"
        date start_date
        date end_date
        varchar loa
        boolean compliancy_verified
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    system {
        uuid system_id PK
        uuid participant_id FK
        varchar name
        varchar keycloak_client_id UK "link to Keycloak client (no FK)"
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    onboarding_request {
        uuid request_id PK
        uuid participant_id FK "nullable, set on approval"
        varchar applicant_user_id "Keycloak user id (id ref)"
        varchar applicant_email
        varchar applicant_name
        varchar legal_name
        varchar kvk_number
        varchar status "Draft|Submitted|UnderReview|ChangesRequested|Approved|Rejected"
        timestamptz submitted_at
        timestamptz reviewed_at
        varchar reviewed_by "Keycloak user id (id ref)"
        timestamptz created_at
        timestamptz updated_at
        varchar created_by
        varchar updated_by
        boolean is_deleted
    }
    audit_record {
        uuid audit_record_id PK
        varchar entity_type
        varchar entity_key
        varchar action "Added|Modified|Deleted"
        varchar performed_by
        timestamptz created_at
        jsonb payload
    }
    kc_user {
        varchar user_id PK
        varchar email
        varchar given_name
        varchar family_name
    }
    kc_organization {
        varchar org_id PK
        varchar alias "carries participant_id"
        varchar name
    }
    kc_organization_group {
        varchar group_id PK
        varchar org_id FK
        varchar path "/admin, /signatory"
    }
    kc_m2m_client {
        varchar client_id PK
        varchar org_id FK
        varchar client_name
        varchar secret "stored in Keycloak only"
        text scopes
    }
```

### 3.1 Target versus as-built (2026-11-14)

Compared with the Liquibase changelog, illustrated by an association application's as-built ERD:

| Target entity | As built | Difference |
|---|---|---|
| `participant` | Built | Keycloak references are `uuid`. Adds `profile_attributes` (jsonb) and `admitted_at`. Status is `Active` or `Suspended` (`Participant.Status`); the column's CHECK constraint in the base changelog still also admits `Prospective`, which nothing writes because a participant only comes into being on approval ([ADR-00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md)). |
| `legal_entity` | Built | Address is `street`, `house_number`, `addition`, `postal_code`, `city`, `country_code`; there is no `address_line1`. |
| `legal_entity_identifier` | Built differently | Holds only `identifier_uri` and `validation_status` ([ADR-00011](../09-decisions/00011-uri-based-legal-entity-identifier-scheme.md)); no `identifier_type`, `identifier_value`, `registry_name`, `identifier_scope` or `validation_source` columns. It has no FK to `legal_entity`: it is linked to its holder through `participant_legal_entity_identifier` and `onboarding_request_legal_entity_identifier`. |
| `contact` | Built | `contact_type` is `Primary`, `Billing`, `Technical` or `Other` (with `other_contact`); adds `keycloak_user_id` for a contact that is backed by an account. |
| `endpoint` | **Not built** | No table and no entity. |
| `verification` | **Superseded** | No table and no entity. Verification is recorded as `evidence` with `attestation` rows, plus the evidence extensions `register_extract`, `document_evidence` and `eherkenning_evidence` ([ADR-00032](../09-decisions/00032-attributes-evidence-attestations.md)). |
| `participant_role` | **Not built** | No table and no entity. |
| `system` | Built | Adds `note`; `keycloak_client_id` is a `uuid`. Status (active, suspended, archived) is read from the Keycloak client, not stored. |
| `onboarding_request` | Built differently | Status vocabulary is `Created`, `InProgress`, `SentBack`, `NeedsReview`, `Approved`, `Declined`, `Cancelled`, `Archived`. There is no `kvk_number`: identifiers are linked through `onboarding_request_legal_entity_identifier`. Many columns added (address, locale, flagging, reminders, representative, decision timestamps). |
| `audit_record` | Built | Actions are `Added`, `Modified`, `Deleted`, `Suspended`, `Unsuspended`, `Viewed`; adds `reason` and `actor_role`. |

Tables that exist as built and have no counterpart in this target model: `attestation`, `evidence`, `register_extract`, `document`, `document_blob`, `document_evidence`, `eherkenning_evidence`, `enrichment_run`, `onboarding_note`, `onboarding_decision_attribute`, `onboarding_request_decision_attribute`, `participant_decision_attribute`, `participant_legal_entity_identifier`, `onboarding_request_legal_entity_identifier`, `participant_profile_attribute_schema`, `terms_and_conditions`, `terms_and_conditions_signature` and `background_task`.

## 4. Entity Reference

The descriptions below are those of the target model; read them together with section 3.1.

### ASR (PostgreSQL)

| Entity | Purpose | Key relationships |
|---|---|---|
| `participant` | Root entity: a registered participant of the association. Holds lifecycle status, and the **link to its Keycloak Organization**. | Parent of legal entities, endpoints, verifications, roles, M2M references |
| `legal_entity` | The verified legal identity (name, address) behind a participant. Usually 1:1 with `participant`. | FK → `participant` |
| `legal_entity_identifier` | Business identifiers with validation status and enrichment source. **Authoritative here, never in Keycloak.** Carries `identifier_scope` to distinguish **entity-level** identifiers (KVK, KBO, HRB/HRA, SIREN, UID, EUID, LEI, EORI, VAT, RSIN) from **establishment-level** ones (vestigingsnummer, SIRET) — see *Two-Level Identity Model* below. | FK → `legal_entity` |
| `contact` | Business contact persons (primary / billing / technical). **Not** authentication users — those live in Keycloak. | FK → `legal_entity` |
| `endpoint` | Provider API endpoints with lifecycle status (registered → validated → suspended → retired). | FK → `participant` |
| `verification` | One row per verification check, with status, evidence and handler. Replaces scattered `validation_status` flags; gives a full auditable trail. | FK → `participant` |
| `participant_role` | **Dataspace participation roles** (DataOwner / DataConsumer / DataProvider / ServiceProvider) with validity dates and assurance. Distinct from Keycloak user roles. | FK → `participant` |
| `system` | A software system operated by a participant. Correlates with exactly one Keycloak M2M client: name, Keycloak client ID reference. **No secret.** | FK → `participant`; logical link → `kc_m2m_client` |
| `onboarding_request` | Intake/onboarding request; links to the participant once approved. | FK → `participant` (nullable); id-ref → `kc_user` |
| `audit_record` | Append-only change log across all entities (entity type, key, action, actor, payload). | None (standalone) |

#### Two-Level Identity Model (entity vs establishment)

*(Added 2026-06 — from batch-enrichment learnings; the full learnings are in the section "Batch enrichment of existing records" of the archived Identifier Enrichment Architecture, kept in the former monorepo's archive.)*

Business identifiers live at two scopes that must not be conflated:

- **Entity / rechtspersoon** — KVK, HRB/HRA, KBO, SIREN, UID (CHE). The carriers of **LEI, RSIN, VAT, EUID**. One value per legal entity, regardless of how many locations it has.
- **Establishment / vestiging** — a physical location with its own address but no own LEI/VAT, identified by **vestigingsnummer** (NL), **SIRET** (FR), or equivalent.

The target model keeps both on `legal_entity_identifier`, tagged with `identifier_scope` (`ENTITY` | `ESTABLISHMENT`). As built there is no `identifier_scope` column: an identifier is a single URI whose scheme names the register (ADR-00011). DE/CH branches are usually **not** separately numbered (a Zweigniederlassung refers back to the parent HRB/UID); for those, the establishment is distinguished by address (and, in batch enrichment, a geocoded location code). A future refinement could promote establishments to their own `establishment` table (`legal_entity 1 ──< establishment N`) if per-location endpoints/roles are needed.

### Keycloak (external — shown for the link only)

| Entity | Purpose |
|---|---|
| `kc_user` | Human or service identity. Owns credentials and minimal profile. |
| `kc_organization` | One Keycloak Organization per ASR participant. Its `alias` carries the ASR `participant_id`. |
| `kc_organization_group` | Per-participant user roles (`/admin`, `/signatory`) as Organization Groups. |
| `kc_m2m_client` | The M2M client and **its secret** — the credential the ASR provisions but never stores. |

## 5. System Credentials and the Keycloak Link

Client credentials (secrets) are held **exclusively in Keycloak**. The ASR fronts the lifecycle and keeps only a non-secret reference row (`system`) for listing, audit and participant scoping. As built the lifecycle is create, suspend, unsuspend and archive through `/v1/systems`; secret rotation is not built — see [Keycloak M2M Authentication](keycloak-m2m-authentication.md).

The links between the two systems, all by opaque ID (no database FK):

- `participant.keycloak_organization_id` ⇄ `kc_organization.org_id` (and the reverse via the Organization `alias`).
- `system.keycloak_client_id` ⇄ `kc_m2m_client.client_id`.
- `participant.owner_user_id`, `onboarding_request.applicant_user_id` / `reviewed_by` ⇄ `kc_user.user_id`.

**Never stored in the ASR:** client secrets, passwords, MFA state, session/refresh tokens. **Not to be mirrored into Keycloak:** business identifiers as Keycloak attributes (an anti-pattern called out in ADR-00003) — with the one as-built exception noted in section 1, the Organization attribute `legal_identifiers`.

## 6. Reference DDL

A PostgreSQL `CREATE TABLE` script of this target model was written in June 2026. It was archived on 2026-11-14 in the former monorepo's archive: the running schema was not built from it and it is not kept in step with that schema. It contains the ten ASR tables, the shared `updated_at` trigger, `CHECK` constraints for the controlled vocabularies, foreign keys (`ON DELETE CASCADE`, except `onboarding_request` which is `ON DELETE SET NULL`), unique constraints, and indexes — including the partial unique index on `participant.keycloak_organization_id` and `uq_identifier`. The Keycloak entities are intentionally absent: they are not created or owned by this database.

The archived script is a **reference** of the June 2026 target schema only. The running schema is applied through **Liquibase YAML changesets** ([TDR-CORE-0001](../09-decisions/tdr/TDR-CORE-0001-liquibase-owns-schema.md)); an example deployment is an association application's PostgreSQL on Azure. The authoritative DDL is the assembled Liquibase changelog (`db/changelog/`). The baseline changelog was not derived from this script: it covers different tables (section 3.1), and the script's own header still names Flyway, which was replaced by Liquibase before it reached `main`.

## 7. Related Documents

- [ADR-00003 — Separate users and participants](../09-decisions/00003-separate-users-and-participants.md)
- [ADR-00006 — Token Claim Composition](../09-decisions/00006-token-claim-composition.md)
- [TDR-CORE-0107 — Identity Mutation Proxy](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md)
- Association Register — Architecture — kept by each association application (example, not in this repository)
- [Keycloak M2M Authentication](keycloak-m2m-authentication.md)
- [Onboarding Enrichment Seam (as-built)](onboarding-enrichment-seam.md)
- Member Onboarding Workflow — kept by each association application (example, not in this repository)
- [Database Schema Management](database-schema-management-cloud-agnostic.md)
- ASR Data Model — As-Built ERD — kept by each association application, generated from its assembled changelog (not in this repository)
- [ADR-00011 — URI-based legal entity identifier scheme](../09-decisions/00011-uri-based-legal-entity-identifier-scheme.md)
- [ADR-00032 — Attributes, Evidence and Attestations](../09-decisions/00032-attributes-evidence-attestations.md)
- Archived in the former monorepo: the June 2026 ERD-only view and reference DDL of this target model
