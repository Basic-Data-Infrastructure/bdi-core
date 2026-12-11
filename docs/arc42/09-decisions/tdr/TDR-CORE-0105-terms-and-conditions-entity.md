---
owner: CORE
status: Accepted
lastUpdate: 2026-12-07
---

# TDR-CORE-0105: Terms and Conditions Entity

## Status
Accepted

## Context
The system needs to manage different versions of Terms and Conditions (T&C) that participants must accept. Each T&C version consists of a version string, a status indicating if it is the current version, and a reference to a PDF document containing the full text.

## Decision
We will introduce a new `TermsAndConditions` entity to store this metadata.

1.  **Entity Design**: Create `TermsAndConditions` extending `MetaEntity`.
    - `version`: `String` (nullable=false) - The version identifier (e.g., "1.0.0").
    - `isCurrent`: `boolean` (nullable=false) - Flag indicating if this is the active version for new acceptances.
    - `document`: `Document` (ManyToOne, nullable=false) - Foreign key to the `document` table.
2.  **Naming Convention**:
    - Table: `terms_and_conditions`
    - Primary Key: `terms_and_conditions_id` (UUID)
3.  **Enforcement**: A partial unique index will be added at the database level to ensure that at most one non-deleted T&C record is marked as `is_current = true`.
4.  **Document Type**: A new `TermsAndConditions` constant will be added to the `DocumentType` enum to categorize these documents.
5.  **Seeding**: The dev/test environment will be seeded with two versions of T&C (version 1 and version 2) using the provided dummy PDF files.

## Consequences
- The system can track T&C versions over time.
- Data integrity for the "current" version is guaranteed by the database.
- T&C documents are managed within the existing `Document` store infrastructure.

## Status History

| Date | Status | Notes |
|---|---|---|
| 2026-12-07 | Accepted | Corrected the heading ID to match the migrated record identity. |
