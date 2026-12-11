---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0005: Audit payload is a mapper-serialized free-form representation, not a typed round-trip

*Date: 2026-07-01*  
*Status: Proposed — "no shared diff idiom" clause partially superseded by [TDR-CORE-0080](TDR-CORE-0080-audit-record-carries-reason-role-and-standard-diff.md)*<br>
*Deciders: Hartmut Benz*

## Context and Problem Statement

`AuditRecord.payload` (COMP-146) has moved from `String` to `JsonNode`
(`@JdbcTypeCode(SqlTypes.JSON)`). Two call sites build it by hand today:

- `VerificationStatusService.auditOf` → `{"field":"status","from":…,"to":…}`
- `DocumentService.correctionAudit` → `{"documentType":{"from":…,"to":…},"expiryDate":{"from":…,"to":…}}`

We want a convenience path to set the payload *from an object* rather than
assembling `ObjectNode`s by hand, and asked whether the record should also
**hint at a Java class** so a reader can deserialize the payload back into that
type.

The anticipated motivator for audit logging is a forensic query — *"what
happened to object X over the last three weeks"* — yielding a change list that
"shows the payload somehow". The working mental model is Keycloak's admin event
viewer with **include representation**: the payload is a free-form snapshot,
sometimes a field-level diff, sometimes a full point-in-time representation of
the entity, rendered by a generic JSON pretty-printer.

Two builder-level decisions fall out of this and are hard to reverse once rows
exist:

1. Do we store a **class hint** and support typed deserialization?
2. **Which `ObjectMapper`** serializes the object — because that mapper's
   date/format config is *baked into every row at write time* and cannot be
   re-formatted later. This interacts directly with the existing
   `quarkus.hibernate-orm.mapping.format.global=ignore` setting, whose comment
   currently asserts the payload has "no date-format contract".

## Considered Options

### Option 1: Store a class hint and support typed round-trip
- **Description**: Persist a discriminator (embedded `@JsonTypeInfo` or a
  separate `payload_type` column) so readers deserialize the payload back into
  the original Java class.
- **Pros**: A reader can rehydrate a typed object and call behavior on it.
- **Cons**: The forensic motivator is a *generic-render* problem — a change list
  draws `field | from → to | when | who` (or pretty-prints a representation) by
  walking the JSON tree; it never needs to reconstruct `NewDocument` /
  `Verification` and invoke methods. Storing fully-qualified Java class names
  couples the append-only audit table to code that gets **renamed/moved**; a
  stored `@class` in an old row silently rots and breaks deserialization years
  later. Pure speculation today — no reader round-trips the payload.

### Option 2: Free-form representation, mapper-serialized, no class hint (chosen)
- **Description**: Payload stays opaque structural JSON, writer's choice of shape
  (diff or full representation), rendered generically. A CDI helper
  `AuditPayloads` injects the **application default `ObjectMapper`** and exposes
  a pure serializer `JsonNode of(Object)` (`of(null)` → Java `null` = SQL NULL).
  Both existing call sites migrate to serialize a typed *local* record via
  `of(…)`. No discriminator stored.
- **Pros**: Matches the Keycloak include-representation model; the generic
  renderer needs no type; no coupling to Java class names, so refactors can't rot
  old rows; one project-wide mapper gives a consistent, greppable date format
  across all representations. Services keep owning *what* they audit
  (`entityType`/`action`/`entityKey`); the helper owns only serialization.
- **Cons**: A future reader that genuinely needs a typed object must deserialize
  against a versioned DTO *it* owns, keyed off `entityType` + `action` — not off
  a stored class name. The "no date-format contract" claim in
  `application.properties` becomes false and must be rewritten.

## Decision Outcome

**Chosen option**: Option 2 — payload is a free-form, mapper-serialized
representation with no class hint.

### Rationale

The class hint fails its own motivator (generic render needs no type) and buys a
durable liability (class-name rot in an append-only table). Deserialization, if
ever needed, belongs to the reader against a DTO it versions, dispatched on the
`entityType`/`action` columns we already store. The remaining real decision is
the serializing mapper: `AuditPayloads` injects the **CDI default
`ObjectMapper`** so every representation shares one date format (ISO-8601),
rather than `new ObjectMapper()` or ad-hoc `JsonNodeFactory` assembly. Hibernate
then only ever re-serializes an already-baked tree, so its own mapper's format
stays irrelevant — which is still a valid reason to keep `format.global=ignore`,
now for a sharper reason than "no date contract".

`AuditPayloads` stays a **pure serializer**: no diff-builder helpers. The two
call sites' `{from,to}` idiom is a coincidence with *different* shapes, not a
duplication worth hoisting under the free-form model; a shared diff idiom would
re-introduce the canonical-shape coupling we explicitly rejected.

### Consequences
- **Positive**: Forensic change-history renders generically; no class-name
  coupling; consistent ISO date format across payloads; audit semantics stay in
  the services, serialization in one helper.
- **Negative**: The payload acquires a date-format contract (app default mapper,
  ISO-8601) the moment a representation with date fields is written — baked per
  row, unreformattable. The `application.properties` comment must be corrected.
  Payload shape depends on the app mapper's null policy (Jackson default includes
  nulls); a future global `Include.NON_NULL` would drop `from`/`to:null` keys and
  shift the shape.
- **Neutral**: Typed reads remain possible later via reader-owned versioned DTOs
  dispatched on `entityType`/`action`; this TDR does not preclude them, it just
  keeps the write path type-agnostic.

## Implementation Plan

1. **Phase 1**: Add `AuditPayloads` (`@ApplicationScoped`, injected default
   `ObjectMapper`, `JsonNode of(Object)`, null → null). Migrate
   `VerificationStatusService` (`StatusChange` record → `{field,from,to}`) and
   `DocumentService` (`Correction`/`Change` records → nested shape). Preserve the
   exact JSON shapes the tests assert.
2. **Phase 2**: Rewrite the `application.properties` payload comment: contract is
   *serialized by the application default mapper, ISO-8601 dates*; Hibernate's
   mapper only re-serializes the baked tree, so `format.global=ignore` stays for
   that reason. Note the null-policy dependency.
3. **Phase 3 (future, not this branch)**: If a reader needs typed payloads, add a
   reader-owned versioned DTO dispatched on `entityType`/`action`; do **not**
   introduce a stored class hint.

## Related Documents

- [ADR-00016](../00016-language-support-and-documentation-policy.md)
  — attestation write-once / status-lifecycle split whose status history lands in
  `audit_record`.
- [ADR-00021](../00021-document-store-objectstorageprovider-seam.md)
  — document store; `DocumentService.correct` is one of the two migrated call
  sites.
- [TDR-CORE-0001](TDR-CORE-0001-liquibase-owns-schema.md) — Liquibase owns the schema,
  including the `audit_record.payload` JSON column.
- `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — "Audit Payload" glossary candidate.

## Status History

| Date       | Status   | Notes            |
|------------|----------|------------------|
| 2026-07-01 | Proposed | Initial proposal |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
