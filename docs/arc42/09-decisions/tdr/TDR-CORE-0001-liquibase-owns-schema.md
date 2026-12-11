---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0001: Liquibase Owns the Database Schema

*Date: 2026-06-10 (revised 2026-06-11 while still Proposed: Flyway → Liquibase)*
*Status: Proposed*
*Deciders: TODO*

## Context and Problem Statement

The ASR persisted its schema only in dev and test, where Hibernate ran with
`schema-management.strategy=drop-and-create` and an `import.sql` script added a
partial unique index (`uq_onboarding_open_kvk`). **Production had no schema
management at all**: the schema — and that index — did not exist there, leaving
the one-open-application-per-KvK rule's concurrent-insert backstop unguarded in
prod (only the service's sequential read-check held).

We need a schema that exists and evolves identically in dev, test and prod, with
a single source of truth for DDL (including the index), and a path to detecting
drift between the entities and the actual schema.

A second driver arrived after the first proposal of this ADR: the dataspace
model is federated, and federated operators are expected — much later — to run
their own ASR instances on the DBMS of their choice. Schema tooling adopted now
must therefore not lock the migration history to PostgreSQL dialect. Only
PostgreSQL is supported and CI-tested today; the supported-DBMS matrix is
extended (and only then CI-tested) when a concrete second DBMS is named by an
actual operator.

A complication: ten entities are mapped in code, but only four are persisted by
the current code and test suite (`participant`, `legal_entity`,
`legal_entity_identifier`, `onboarding_request`). The other six
(`verification`, `contact`, `audit_record`, `m2m_client_ref`, `endpoint`,
`participant_role`) are mapped but unexercised.

## Considered Options

### Option 1: Liquibase owns the schema, YAML changesets, partial baseline, Hibernate `strategy=none`
- **Description**: Add `quarkus-liquibase`; a baseline changelog creates only the
  four tables the code/tests touch plus the partial index, authored as YAML
  changesets; Hibernate neither creates nor validates (`strategy=none`) in every
  profile.
- **Pros**: One DDL source of truth across all profiles, exercised in CI
  (Testcontainers run the real changelog); prod gets the schema and the index;
  YAML changesets translate portable constructs per DBMS dialect, so the
  migration history does not have to be rewritten when a second DBMS joins the
  matrix; non-portable constructs are isolated in `dbms`-scoped changesets, so
  the future port surface is enumerable.
- **Cons**: YAML is more verbose and one abstraction further from the database
  than plain SQL; portability is a discipline, not a property — every changeset
  must stick to the portable subset or be explicitly dbms-scoped; no boot-time
  drift detection yet (`strategy=none`).

### Option 2: Flyway owns the schema, plain-SQL migrations (the original proposal)
- **Description**: `quarkus-flyway` with versioned plain-SQL migrations
  (`V1__baseline_onboarding.sql`), otherwise identical ownership model.
- **Pros**: SQL is the most transparent representation of DDL; simplest tooling;
  briefly ran on a feature branch, proven to work.
- **Cons**: Every migration is PostgreSQL dialect throughout; supporting a second
  DBMS means a parallel migration history per dialect (Flyway vendor folders) —
  the whole history rewritten at porting time, under an operator's deadline.
  Rejected because the federated multi-DBMS requirement makes dialect-neutral
  migrations the deciding criterion.

### Option 3: Hibernate owns the schema (`drop-and-create`/`update` + `import.sql`)
- **Description**: Keep dev/test on Hibernate schema-gen; prod gets nothing or a
  migration tool bolted on for prod only.
- **Cons**: Two DDL sources that drift; the index name the race-handling keys on
  lives outside versioned DDL; prod runs DDL that CI never ran. Rejected — this
  is the status quo whose gaps motivated the ADR.

## Decision Outcome

**Chosen option**: Option 1 — Liquibase owns the schema in dev, test and prod,
with YAML changesets, a deliberately partial baseline and Hibernate
`strategy=none`.

### Rationale
- **Single source of truth, exercised in CI**: dev, test and prod all run the
  same changelog; the test suite runs against the migrated schema on
  Testcontainers, so the DDL prod runs is the DDL CI ran.
- **Portability where it is free, isolation where it is not**: portable
  constructs are written once in YAML and rendered per dialect; PostgreSQL-only
  constructs sit in raw-`sql` changesets scoped `dbms: postgresql`, so a future
  port adds sibling changesets instead of rewriting history.
- **Prod parity for the index**: the partial unique index moves into the
  baseline changelog, closing the unguarded concurrent-insert race in prod.
- **No drift, by design but bounded**: a full baseline + `validate` would force
  six unexercised entities into hardened DDL prematurely. A partial baseline
  keeps the changelog honest about what the code actually uses; the cost is
  deferred drift detection, accepted explicitly.
- **No-drift fidelity for the four**: rendered PostgreSQL DDL (types, check
  constraints, `timestamp(6) with time zone`) mirrors what Hibernate generates
  from the entities, so the eventual graduation to `validate` passes without
  rewriting the baseline.

### Design rules (binding for every future changeset)
- **Layout**: `db/changelog/changelog-master.yaml` lists explicit `include`
  entries in execution order; one YAML file per migration unit, multiple
  changesets inside (one per table/index/logical change). Applied changesets are
  never edited. **One-time exception (issue #138, 2026-06-29)**: the schema
  history (changesets `003`–`016`) was squashed into a single end-state baseline
  (`001-baseline-onboarding.yaml`). This is permitted *only* because no system
  with a database is rolled out — there is no `DATABASECHANGELOG` history anywhere
  whose checksums a rewrite would break. The rule stands for all future
  changesets; a second squash would require the same "no rolled-out DB" precondition.
  **Second one-time exception (COMP-1231, 2026-09-24)**: changesets `001`–`014`
  were squashed again into `001-base-schema.yaml`, which also introduces the
  `attestation` link table and drops the attribute FKs from `evidence`. The only
  deployed database is the disposable preview environment; it is **recreated**
  on the next deploy rather than migrated, and no existing data is carried over.
  Verified by a `pg_dump --schema-only` characterization diff against the
  pre-squash changelog.
- **Types — hybrid rule**: use Liquibase logical types where the dialect mapping
  is trustworthy (`uuid`, `boolean`, `timestamp(6) with time zone`); keep
  verbatim `text` (avoids the `clob`→`oid` ambiguity on PostgreSQL).

  | Write in the changeset | Renders on PostgreSQL | Renders on e.g. MSSQL | Why |
  |---|---|---|---|
  | `uuid` (logical) | `uuid` | `uniqueidentifier` | Trustworthy mapping |
  | `boolean` (logical) | `boolean` | `bit` | Trustworthy mapping |
  | `timestamp(6) with time zone` (logical) | `timestamptz(6)` | `datetimeoffset` | Trustworthy mapping; precision preserved |
  | `text` (verbatim) | `text` | *(decide at port time)* | Deliberately **not** `clob`: Liquibase's `clob` can render as `oid`/LOB on PostgreSQL, breaking Hibernate mapping parity |

- **Non-portable DDL**: raw-`sql` changeset with an explicit `dbms:` attribute.
  First case: the partial unique index `uq_onboarding_open_kvk`
  (`dbms: postgresql`); a future DBMS adds a sibling changeset (e.g. an MSSQL
  filtered index) **with the same index name**, because
  `OnboardingRequestService` matches that name when classifying constraint
  violations.
- **Contexts are always explicit**: Liquibase runs context-tagged changesets
  when *no* runtime context is given, so every profile pins one —
  `%dev`→`dev`, `%test`→`test`, `%prod`→`prod`. The dev demo seed is a
  `context: dev`, `runOnChange: true` `sqlFile` changeset (replacing Flyway's
  `R__` + `%dev` locations mechanism) and therefore runs only in dev.
- **Roll-forward only**: no `rollback` blocks are authored; a bad migration is
  corrected by a new forward changeset (policy unchanged from the deployment
  procedures doc).

### Migration application per environment
- **Core contract**: apply migrations before serving application traffic, with deployment-specific ordering and credentials.
- **Current reference-association example — dev/test**: `quarkus.liquibase.migrate-at-start=true` — the app migrates its
  ephemeral database at boot (dev services, Testcontainers).
- **Current reference-association example — prod (Kubernetes)**: the application process never migrates
  (`%prod.quarkus.liquibase.migrate-at-start=false`). An **init container**
  runs the same backend image (same tag) in Quarkus init-and-exit mode with
  `migrate-at-start=true` and the `prod` context.
  Concurrent replicas serialize on `DATABASECHANGELOGLOCK`; already-applied
  changesets no-op. This permits a privilege split: the init container uses a
  DDL-capable database role, the application role stays DML-only.

### Consequences
- **Positive**: the reference association's current production deployment has a real, versioned schema and the KvK index; one DDL
  source; migrations covered by the existing test run; the porting surface for
  a future second DBMS is `grep dbms:` away; its serving process runs without DDL
  privileges.
- **Negative**: YAML changesets are more verbose than SQL and the hybrid type
  rule must be enforced in review; until the baseline covers all ten entities,
  `strategy=none` gives no boot-time drift detection; a second container image
  (migrations) must be built and version-pinned alongside the app.
- **Neutral**: the short-lived Flyway artifacts (`quarkus-flyway`,
  `V1__baseline_onboarding.sql`, `R__onboarding_demo_data.sql`, flyway config)
  are removed wholesale — Flyway never reached `main` and no durable
  `flyway_schema_history` exists anywhere, so no state migration is needed. New
  entities require a changeset before they can be persisted.

## Implementation Plan

1. **Phase 1 (this ADR)**: replace `quarkus-flyway` with `quarkus-liquibase`;
   convert the baseline to `db/changelog/` YAML per the design rules (tables as
   portable changesets, partial index as a `dbms: postgresql` sql changeset,
   seed as `context: dev` sqlFile); set explicit contexts per profile;
   `migrate-at-start` true in dev/test, false in prod; update the
   schema-management and deployment-procedures docs (Flyway → Liquibase,
   type table, init-container mechanism).
2. **Phase 2**: as each of the six remaining entities gains code/tests, add a
   changeset creating its table (and the real FKs into it).
3. **Phase 3**: once the baseline covers every mapped entity, graduate Hibernate
   to `schema-management.strategy=validate` to gain boot-time drift detection.
4. **When a second DBMS is named**: add it to the CI matrix (Testcontainers),
   add sibling `dbms`-scoped changesets for the non-portable set, and only then
   claim support.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [x] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00002](../00002-define-a-preferred-stack.md) — preferred technology stack
- The reference association's member onboarding workflow — an example of an onboarding-request flow this schema
  backs (kept in the association's own repository)
- [Database schema management — principles](../../05-building-blocks/database-schema-management-cloud-agnostic.md)
- Database schema management on Azure — the reference association's deployment example (kept in the association's own repository)
- `asr-service/src/main/resources/db/changelog/changelog-master.yaml`

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-06-10 | Proposed | Initial proposal (Flyway, plain SQL) |
| 2026-06-11 | Proposed | Revised while Proposed: Liquibase YAML changesets, driven by federated multi-DBMS requirement; prod apply via init container |
| 2026-06-29 | Proposed | Schema history (changesets `003`–`016`) squashed into a single end-state baseline (`001`), issue #138 — a one-time exception to the never-edit/roll-forward-only rule, permitted only because no system with a database is rolled out (no `DATABASECHANGELOG` history to break) |
| 2026-09-24 | Proposed | Changesets `001`–`014` squashed into `001-base-schema.yaml` together with the Attestation schema change (COMP-1231) — a second one-time exception to roll-forward-only; the preview database is recreated on the next deploy instead of migrated |
| 2026-11-12 | Proposed | Prod apply moved from a separate Liquibase-CLI migrations image to the backend image run in Quarkus init-and-exit mode (COMP-2201); the decision that Liquibase owns the schema and applies it from an init container is unchanged |
| 2026-12-07 | Proposed | COMP-333 moved the existing hybrid type table here from the reference association's deployment guide; the rule is unchanged. |
| 2026-12-08 | Proposed | Clarified that the Kubernetes init-container migration path is the reference association's current implementation, not a universal Core deployment requirement. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
