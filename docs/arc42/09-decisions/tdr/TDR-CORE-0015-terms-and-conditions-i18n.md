---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0015: Terms and Conditions i18n

*Date: 2026-07-30*  
*Status: Accepted*  
*Deciders: Junie, User*

## Context and Problem Statement

The Terms and Conditions (T&C) need to be available in multiple languages (EN, NL, DE). Each language version must be updateable independently and have its own "current" version. The frontend determines the desired locale (e.g., from the Keycloak user profile) and requests it from the API.

## Considered Options

### Option 1: Translation Table
- **Description**: Use a separate `terms_and_conditions_translation` table to link one version to multiple localized documents.
- **Pros**: Clean separation of versioning and localization.
- **Cons**: Does not support independent versioning per language (all languages share the same version number and "current" flag).

### Option 2: Scoped Versioning (Locale Column on Main Table)
- **Description**: Add a `locale` column to the `terms_and_conditions` table. Each row represents a version-locale pair.
- **Pros**: Supports independent versioning and "current" status per language. Simple schema change.
- **Cons**: `version` string is no longer unique across all records.

## Decision Outcome

**Chosen option**: Option 2: Scoped Versioning.

### Rationale
This approach directly satisfies the requirement that each language should have its own independent versioning and "current" version. It allows the Dutch and English terms to be updated at different times with different version numbers if necessary.

### Consequences
- **Positive**: High flexibility in managing localized terms.
- **Negative**: The API and database constraints must now explicitly account for `locale`.
- **Neutral**: The `TermsAndConditionsSignature` still links to a single `TermsAndConditions` record, which now implicitly includes the locale.

## Implementation Plan

1. **Schema Update**: Add `locale` column to `terms_and_conditions` and update the unique index for `is_current`.
2. **Entity Update**: Update `TermsAndConditions` Java entity to include the `locale` field.
3. **Service Update**: Update `TermsAndConditionsService` to filter by locale and implement fallback to English.
4. **Resource Update**: Update `TermsAndConditionsResource` to accept a `lang` query parameter.
5. **Data Seeding**: Add localized dummy PDFs to the dev-seed data.

## Related Documents

- [TDR-CORE-0105-terms-and-conditions-entity.md](TDR-CORE-0105-terms-and-conditions-entity.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-30 | Proposed | Initial proposal |
| 2026-07-30 | Accepted | Approved by user |
