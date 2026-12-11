---
owner: CORE
status: Accepted
lastUpdate: 2026-12-07
---

# TDR-CORE-0008: Move Validation Status to AttributeWithEvidence

## Status
Accepted

## Context
Validation status (Pending, Verified, Rejected) was previously tied to the `LegalEntityIdentifier` entity. However, as the domain model evolves to include other types of attributes that also require evidence-based validation, this state is generic and should be shared.

The `AttributeWithEvidence` interface defines the contract for any attribute that can be validated via associated `Evidence`.

## Decision
We will move the `Status` enum from `LegalEntityIdentifier` to the `AttributeWithEvidence` interface and add standardized getter/setter methods to the interface.

1. **Interface**: Move `LegalEntityIdentifier.Status` to `AttributeWithEvidence.Status`.
2. **Contract**: Add `getValidationStatus()` and `setValidationStatus(Status status)` to `AttributeWithEvidence`.
3. **Implementation**: Update `LegalEntityIdentifier` to implement the new contract and use the generic enum.
4. **Codebase**: Update all references to use `AttributeWithEvidence.Status`.

## Consequences
- New attribute types can easily adopt the standardized validation lifecycle by implementing `AttributeWithEvidence`.
- Domain logic that operates on validated attributes can be written against the interface rather than specific entity types.
- Improved consistency across the domain model for all attributes requiring validation.
