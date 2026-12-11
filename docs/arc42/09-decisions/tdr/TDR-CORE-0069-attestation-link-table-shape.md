---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0069: The Attestation link table — one table, a check-constrained attribute pair

*Date: 2026-09-24*
*Status: Proposed*
*Deciders: build team (COMP-1231)*

## Context and Problem Statement

ADR-00032 §3 links **Evidence** to **Attribute**s n:m through an **Attestation**: one evidence, one attribute, one
Attestation Type, no status of its own. Two attribute kinds carry evidence today — `LegalEntityIdentifier` and
`OnboardingDecisionAttribute` — and until now `evidence` pointed at each through a nullable FK
(`legal_entity_identifier_id`, `terms_and_conditions_signed_id`), an exclusive arc that allowed one evidence to back one
attribute only. This record fixes how the attestation references the two kinds, how a writer decides which Attestation
Types a new evidence attests, and what replaces the one index that hung off the dropped FK.

## Considered Options

### Option 1: One link table per attribute kind

- **Description**: `legal_entity_identifier_attestation` and `onboarding_decision_attribute_attestation`, each with a
  non-null FK to its own attribute table.
- **Pros**: every column is `NOT NULL`; no check constraint; each table's unique key is a plain triple.
- **Cons**: two JPA entities (or a `TABLE_PER_CLASS` hierarchy whose polymorphic reads are `UNION`s) for one concept;
  every "attestations of this evidence" read queries two tables; a third attribute kind means a third table.

### Option 2: One `attestation` table with a check-constrained pair of attribute FKs

- **Description**: `attestation(evidence_id NOT NULL, legal_entity_identifier_id NULL, onboarding_decision_attribute_id
  NULL, attestation_type NOT NULL)`, with `CHECK (num_nonnulls(legal_entity_identifier_id,
  onboarding_decision_attribute_id) = 1)`.
- **Pros**: one entity, `Attestation`, matching the one glossary term; one table to read for an evidence's
  attestations; the FKs keep referential integrity for both kinds.
- **Cons**: the attribute columns are nullable, and uniqueness needs one constraint per kind.

## Decision Outcome

**Chosen option**: Option 2.

### Shape

- `attestation` carries the standard meta columns (`created_at`, `updated_at`, `created_by`, `updated_by`,
  `is_deleted`) and no status: an attestation counts as its evidence's status.
- `attestation_one_attribute_check` holds exactly one attribute column set; `attestation_type_check` holds
  `attestation_type` to the closed TDR-CORE-0067 vocabulary.
- `uq_attestation_legal_entity_identifier (evidence_id, legal_entity_identifier_id, attestation_type)` and
  `uq_attestation_onboarding_decision_attribute (evidence_id, onboarding_decision_attribute_id, attestation_type)` make
  an attestation unique per (evidence, attribute, type). Postgres treats NULLs as distinct in a unique constraint, so
  each binds only the rows of its own kind. Both lead with `evidence_id`, which serves the evidence-to-attestations
  lookup; `idx_attestation_legal_entity_identifier` and `idx_attestation_onboarding_decision_attribute` serve the
  attribute-to-attestations one.
- `evidence` keeps `terms_and_conditions_signature_id`: the signature is the evidence's payload, not an attribute.
- Removing one attestation (`DELETE .../evidence/{evidenceId}/attestations/{attestationId}`) reaches the same attributes
  as the evidence verdict endpoints: the request's identifiers and its non-judgement decision attributes. An
  `AdminJudgement`'s attestation is out of its reach and answers 404; a judgement is retired by expiring it.

### Which types a new evidence attests

The attribute module knows the `EvidenceTypeCatalogue`s but not the request, so a writer asks `AttestationTypeResolver`
with the request's Intake Country and passes the answer to `EvidenceService.record`:

- exactly the types the applicable catalogues declare for a target matching the attribute — an `IdentifierScheme`
  equal to the identifier's scheme or `AnyIdentifierScheme` on an identifier, a `DecisionAttribute` whose id equals
  the attribute's `type` or `AnyDecisionAttribute` on a decision attribute;
- when no declaration targets that attribute, the resolver throws, naming the evidence type and the target. A writer
  that records on an identifier declares the identifiers it can land on. `Mandate` and `EHerkenning` declare
  `AnyIdentifierScheme`: the document API accepts a mandate on any identifier of the request, and a mismatched
  eHerkenning step-up is recorded on the request's KvK number, else on its first identifier, whatever its scheme;
- when no applicable catalogue declares the evidence type at all, the resolver throws: evidence that attests nothing
  would be linked to nothing.

### The live-judgement invariant

At most one live `AdminJudgement` per judgement attribute is held by the database as `uq_evidence_live_judgement`. A
partial unique index cannot span the evidence's status and the attestation's attribute, so a PL/pgSQL function and two
row triggers hold it instead (in the base schema `001-base-schema.yaml`): one on `attestation` for a `judged`
attestation of a decision attribute, one on `evidence` for an `AdminJudgement` whose status, supersession or soft
delete changes. Live means what `OnboardingDecisionAttribute#liveJudgementEvidence` means, and the attestation is not
soft-deleted. The function locks the judgement attribute row before it counts, so two concurrent writers run one after
the other and the second is refused with SQLSTATE 23505 naming the constraint. `OnboardingJudgements` retries that
loser once, and the retry answers the same 409 its own liveness check gives a sequential caller.

### Consequences

- **Positive**: one evidence can back several attributes; `evidence` references no attribute table; readers keep
  `AttributeWithEvidence.getEvidences()`.
- **Negative**: the live-judgement invariant lives in a trigger function rather than in a declarative constraint, so
  it is invisible to `\d evidence` and to schema introspection, and every judgement write pays a row lock on its
  attribute.
- **Neutral**: `addEvidence` takes the Attestation Types it attests; `removeEvidence` deletes the attestation rows
  (`orphanRemoval`) and keeps the evidence.

## Related Documents

- [ADR-00032](../00032-attributes-evidence-attestations.md) — Attributes, Evidence and
  Attestations
- [TDR-CORE-0067](TDR-CORE-0067-attestation-type-vocabulary.md) — the Attestation Type vocabulary and its per-country catalogue
- [TDR-CORE-0001](TDR-CORE-0001-liquibase-owns-schema.md) — the squash that introduced this table, a one-time exception
- [TDR-CORE-0058](TDR-CORE-0058-admin-judgement-recorded-as-evidence.md) — admin judgement recorded as evidence

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-24 | Proposed | Initial proposal (COMP-1231) |
| 2026-09-25 | Proposed | The live-judgement invariant is held by a database trigger (COMP-1265) |
| 2026-09-25 | Proposed | The resolver refuses an undeclared target instead of falling back (COMP-1264) |
| 2026-09-25 | Proposed | Attestation removal does not reach a judgement attribute (COMP-1266) |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
