---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0047: Frontend i18n for Onboarding Refusal Messages via RFC 9457 URNs

*Date: 2026-08-25*
*Status: Accepted*
*Deciders: Junie*

## Context and Problem Statement

The admin portal displays refusal messages when an onboarding request is blocked by failing checks. To align with our frontend architecture ([ADR-00028](../00028-asr-portal-frontend-stack.md)), we want to manage these translations exclusively in the frontend locale catalogs.

Initially, backend i18n was considered in an earlier revision of this decision, recorded in the reference association's own decision log, but rejected as it introduced duplication and backend complexity. However, moving to the frontend requires a scalable way to map backend exceptions to localized messages without manually updating the frontend for every new error type.

## Considered Options

### Option 1: Generic URN-based derivation (Chosen)
- **Description**: The backend returns a specific RFC 9457 `type` URN (e.g., `urn:asr:problem:approval-blocked`). The frontend extracts the slug (`approval-blocked`) and automatically derives a candidate i18n key: `errors.<slug>.default`.
- **Pros**: Aligns with ADR-00028; zero-config for new errors; decouples frontend and backend logic.
- **Cons**: Requires the backend to provide stable URNs for all relevant exceptions.

### Option 2: Backend i18n (superseded earlier revision)
- **Description**: Translate messages in the backend using `ResourceBundle`.
- **Pros**: Consistent messages for all API clients.
- **Cons**: Duplicates UI copy; complicates the backend; conflicts with ADR-00028.

## Decision Outcome

**Chosen option**: Option 1: Generic URN-based derivation.

### Rationale
This approach fulfills ADR-00028 while keeping the frontend simple. By establishing a convention where the URN slug maps directly to an i18n key, the backend can introduce new error types that the frontend will correctly localize as long as the matching key is present in the JSON catalogs.

### Naming Convention
- **Backend URN**: `urn:asr:problem:<slug>` (where slug is kebab-case).
- **Frontend Key**: `errors.<slug>.default`.
- **Parametric Messages**: For errors like `approval-blocked`, the `{blockers}` parameter is automatically populated by translating individual failing checks via their `messageKey`.

## Implementation Plan

1. **Phase 1**: Migrate all onboarding check translation keys from backend `.properties` to `asr-participant-portal/src/main/webui/src/i18n/locales/*.json`.
2. **Phase 2**: Remove the backend i18n infrastructure (`Translator`, `LocaleFilter`, `CurrentLocale`).
3. **Phase 3**: Update `GlobalExceptionMapper.java` to return standardized URNs for all relevant exceptions.
4. **Phase 4**: Implement `errorMessage(error: unknown)` helper in the frontend to handle the URN-to-key lookup and parameter injection.

## Related Documents

- [ADR-00028](../00028-asr-portal-frontend-stack.md)
- Former revision in the reference association's decision log (superseded by this record)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-25 | Proposed | Initial proposal combining frontend placement and URN derivation |
| 2026-08-25 | Accepted | Finalized following successful implementation and verification |
| 2026-08-27 | Accepted | COMP-858: factual correction — renumbered from TDR-CORE-0044 to TDR-CORE-0047 because two records claimed 0044; citations retargeted. Decision unchanged. |
