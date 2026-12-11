---
owner: CORE
status: Accepted
lastUpdate: 2026-12-07
---

# TDR-CORE-0007: Remove ValidationSource from LegalEntityIdentifier

## Status
Accepted

## Context
The `LegalEntityIdentifier` entity previously contained a `ValidationSource` enum and field. This was intended as a temporary measure (ADR-00011 Phase-3) to track where an identifier's validation originated (e.g., KvK, VIES). 

As the domain model evolved, validation metadata is now fully captured by the `Evidence` system. Each `LegalEntityIdentifier` can have multiple `Evidence` entries, each with its own `type` and `source`. Keeping `validationSource` on the `LegalEntityIdentifier` itself is redundant and inconsistent with the current multi-evidence architecture.

## Decision
We will remove the `ValidationSource` enum and the corresponding `validationSource` field from the `LegalEntityIdentifier` entity.
1. **Code**: Delete the inner enum `ValidationSource` and the field `validationSource` from `org.bdinetwork.asr.model.LegalEntityIdentifier`.
2. **Database**: Drop the `validation_source` column from the `legal_entity_identifier` table and its associated check constraint.
3. **Documentation**: Update `GLOSSARY.md` to reflect that this metadata is now managed via `Evidence`.

## Consequences
- The domain model is cleaner and follows the "one source of truth" principle for validation metadata (Evidence).
- Redundant database storage and constraints are removed.
- Future validation sources are added as `Evidence.Type` entries rather than extending an entity-bound enum.
