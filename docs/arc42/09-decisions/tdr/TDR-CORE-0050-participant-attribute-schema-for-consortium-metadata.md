---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0050: Consortium-Defined Participant Profile Metadata via a Schema-Backed Attribute Table

*Date: 2026-09-04*
*Status: Proposed*
*Deciders: Hartmut Benz*

> **Two of the three example attributes no longer exist.**
> [COMP-1127](https://topsectorlogistiek.atlassian.net/browse/COMP-1127) removed `natureOfOrganisation` and
> `reasonForJoining` from the wizard, the API and the schema table, leaving `website` as the only seeded
> attribute. The decision this record makes — the *mechanism*, schema-backed JSONB attributes on `Participant` —
> is unaffected and stands. The reasoning below is kept verbatim because it is the argument that produced that
> decision, so it still names all three; read it as the state of the world on 2026-09-04, not as a description
> of what the schema holds today. For current state see [`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`](../../12-glossary/GLOSSARY.md).

## Context and Problem Statement

The reference association wants to collect and display additional organisation/participation metadata on the Participant profile —
for example a website, a nature-of-organisation classification, and a reason for joining. These are that association's own
chosen fields[^1]: nothing about them is guaranteed to generalize to a future consortium's needs. Per
[ADR-00009](../00009-layered-source-code-structure.md), it is still the only concrete
implementation of the BDI-core/marketplace/consortium-specific layering, so there is no second data point to
design a generalized field set against yet.

What *does* need a general answer now is the **mechanism**: where and how should this kind of
consortium-defined, potentially-evolving metadata be stored, such that a consortium adding or changing a field
it wants to collect is not, by default, a Java-entity-plus-Liquibase-migration event every time? This is
distinct from core `Participant`/`LegalEntity` domain facts — name, address, `verified`, `participantId` — which
are stable regardless of consortium and are out of scope here; they stay plain typed columns.

## Considered Options

### Option 1: Plain typed column per field
- **Description**: Each new metadata field is a dedicated `@Column` on the entity, added via a hand-written
  Liquibase changeset, DTO field, mapper line, and OpenAPI-generated frontend type.
- **Pros**: Simple, queryable and indexable for free, full type safety, no extra validation layer, no new runtime
  machinery.
- **Cons**: Every field a consortium wants to add or change is a Java+Liquibase+DTO change and a deploy. Couples
  a consortium's own evolving choice of what to collect to a code change, indefinitely.

### Option 2: JSON document column + JSON-schema description
- **Description**: A single `jsonb` column holding one schema-validated document per entity; a schema (JSON
  Schema or similar) describes each field's type and location within the document.
- **Pros**: One column added once; new fields need no migration once the schema mechanism exists.
- **Cons**: The OpenAPI→TypeScript generator (`openapi-typescript`, wired via `asr-participant-portal/src/main/webui/package.json`)
  does not degrade an opaque JSON type gracefully — a `JsonNode`-typed field reflects Jackson's bean getters into a
  garbage generated shape (confirmed against `AuditRecordResp.payload`); a document-shaped blob would need
  deliberate hand-typing to avoid this. No existing precedent in this codebase renders a JSON document as
  user-facing structured data (the three existing `@JdbcTypeCode(SqlTypes.JSON)` uses are all internal/audit
  payloads, never surfaced through a typed contract).

### Option 3: Flat EAV attribute table (Keycloak's actual mechanism)
- **Description**: A generic `key → value` row per attribute per entity (mirrors how Keycloak actually stores
  custom user attributes — not as a JSON document, but as flat rows in a `user_attribute` table, with a separate
  `user-profile` config constraining legal keys/types).
- **Pros**: Per-key querying/filtering is close to free (`WHERE key = 'website'`); clean, obvious typed DTO shape
  (`{ key: string; value: string }[]`) with no OpenAPI-generation pitfall.
- **Cons**: Loses cross-field structure a single document could express; considered but rejected on taste, not a
  hard technical finding — flagged in Related Documents below in case query/index needs later argue for
  reconsidering it.

### Option 4 (chosen shape): JSONB values column, schema in a separate DB-backed table, both on `Participant`
- **Description**: `Participant` gets one `jsonb` column holding its consortium-defined attribute values, plus a
  new `participant_profile_attribute_schema` table (seeded via Liquibase/dev-seed, no admin UI yet) describing
  each legal attribute: key, label, and type ∈ `{string, string[], enum, enum[], number, date}` — for
  `enum`/`enum[]`, a list of allowed values plus an open/closed flag (closed = only listed values accepted; open
  = listed values are suggestions, free text still accepted). This is the JSON option (2), but with the schema
  definition itself DB-backed and admin-editable in principle from day one (an admin UI to edit it is explicitly
  future work), and a narrower, code-reviewed set of primitive value types rather than an arbitrary nested
  document — closer to Keycloak's `user-profile` config in spirit (admin-editable schema, low-ceremony field
  addition) while keeping the value storage as one JSON document per `Participant` rather than Keycloak's
  literal flat table (Option 3, rejected above).

## Decision Outcome

**Chosen option**: Option 4 — schema-backed JSONB attributes on `Participant`.

### Rationale

- **Entity choice — `Participant`, not `LegalEntity`.** `LegalEntity` is the externally verified/verifiable
  organisation record (KVK, CBE, …); it has no "reason for joining" — that is inherently a fact about the
  *participation*, not the organisation. Consortium-chosen collected metadata (website, nature of organisation,
  reason for joining) belongs on `Participant`.
- **Uniform treatment regardless of whether a field currently has a source.** A field like nature-of-organisation
  or reason-for-joining may already have a real source elsewhere in the domain (e.g. captured at onboarding
  intake) while another, like website, may have none yet. Both still go through the same mechanism: what a
  consortium wants collected on a Participant profile is that consortium's own evolving choice, not a stable
  BDI-core domain fact, whether or not a source happens to exist right now. Core `LegalEntity`/`Participant`
  fields that are not consortium-configurable are unaffected and stay plain columns.
- **A consortium's own fields are not a spec for other consortia.** Per ADR-00009, the reference association is still the only concrete
  implementation; whatever fields it wants prove only that it wants them, not what a future consortium would
  want. This TDR commits to the *mechanism* (schema-backed attributes are useful for any consortium's evolving
  metadata), not to a generalized *field set* — a consortium's schema instance is that consortium's own business,
  seeded in its own migrations/dev data, not hard-coded into `org.bdinetwork` core.
- **JSON document over EAV**, on the codebase-fit signal that a garbage-typed opaque blob is the specific failure
  mode to avoid (not JSON itself) — a schema-constrained document with a bounded, code-reviewed primitive-type
  vocabulary avoids it, while EAV's own downside (losing document structure) is not currently needed. This
  preference is acknowledged as weakly justified (taste, not a hard technical finding) and should be revisited if a
  real filter/query requirement on attribute values ever surfaces.
- **Frontend stays hand-coded for now, by design.** No generic/dynamic attribute renderer exists anywhere in
  `asr-frontend` today (every profile row is a hand-mapped TypeScript entry); `asr-frontend` is itself
  association-specific (mirroring the existing country-specific-onboarding precedent), with a white-labeled generic BDI
  frontend planned separately. A consortium's own frontend may keep hand-coding known fields; a schema-driven
  generic renderer is deferred to that future generic frontend, not built here.
- **Scope boundary**: this TDR covers storage and read-side representation only. The admin write/edit path (an
  endpoint plus UI to set attribute values, and to author the schema itself) is explicitly out of scope, left for a
  follow-up ticket.

### Consequences

- **Positive**: Adding or changing a consortium-chosen profile field no longer requires a Java entity change, a
  Liquibase migration, or an OpenAPI/DTO regeneration cycle — only a schema-table row (and, until an admin UI
  exists, a seed/migration entry for that row). Core domain fields keep full type safety and are unaffected.
- **Negative**: Value-level type safety and DB-level query/index support are lost for everything routed through the
  mechanism, until/unless `jsonb` GIN indexing is added later. The schema-table + JSONB pairing is new runtime
  machinery this codebase did not have before, and needs its own validation layer (values must be checked against
  the schema's declared type / enum constraints at write time — write path is future scope, but validation design
  should account for this mechanism when it lands).
- **Neutral**: A field that already had a typed column loses that type safety when moved onto this mechanism; this
  is an accepted cost of uniform treatment, not an oversight.

## Implementation Plan

1. **Phase 1**: Add the `participant_profile_attribute_schema` table and the `jsonb` attribute-values column on
   `Participant`, seeded with a consortium's own field definitions where applicable (schema types: e.g. `string`
   for a website-shaped field, `enum` for a single-select classification, `enum[]` for a multi-select reason
   list). Where a prior, ad hoc field-by-field implementation exists[^1], revert/rework it onto this mechanism.
2. **Phase 2 (future ticket)**: Admin write/edit path — an endpoint and UI to set attribute values against the
   schema, with type/enum validation.
3. **Phase 3 (future, cross-repo)**: Admin UI to author the schema itself (add/remove attributes, change
   enum lists) without a deploy; a schema-driven generic attribute renderer in the planned white-labeled BDI
   frontend.

## Related Documents

- [ADR-00009 — Layered Source Code Structure](../00009-layered-source-code-structure.md)
- Option 3 (flat EAV table) is rejected here on taste rather than a hard finding — reconsider if a real
  query/filter requirement on attribute values emerges.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-04 | Proposed | Initial proposal, from a grilling session on where consortium-defined Participant profile metadata belongs |
| 2026-09-18 | Proposed | Factual correction ([COMP-1127](https://topsectorlogistiek.atlassian.net/browse/COMP-1127)): `natureOfOrganisation` and `reasonForJoining` were removed from the product, so two of the three attributes this record uses as examples no longer exist. Added the note above; the decision, options and reasoning are unchanged |

[^1]: [COMP-985](https://topsectorlogistiek.atlassian.net/browse/COMP-985) added `website`, `natureOfOrganisation`
    and `reasonForJoining` directly as plain `LegalEntity` columns/side-table (`natureOfOrganisation`,
    `reasonForJoining` copied from `OnboardingRequest` at admission time, COMP-646). That surfaced the conflict
    this TDR resolves: [COMP-988](https://topsectorlogistiek.atlassian.net/browse/COMP-988) was opened separately
    because `website` specifically had no data source anywhere in the domain, i.e. a per-field product question
    got conflated with the storage-mechanism question. COMP-985's branch (`feat/COMP-985`, commit
    `8b7fbb5780223542e64df1c89b7787cf9c64e6bd`, pushed, not merged) is the "prior implementation" referenced in
    Implementation Plan Phase 1; `website` itself stays gated on COMP-988's product answer regardless of this
    TDR's mechanism decision.
