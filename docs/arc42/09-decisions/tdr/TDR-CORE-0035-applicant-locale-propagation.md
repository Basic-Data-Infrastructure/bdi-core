---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0035: Applicant Locale Propagation

*Date: 2026-07-28*  
*Status: Proposed*  
*Deciders: Junie*

## Context and Problem Statement

When a new onboarding request is created, the system triggers the provisioning of a Keycloak account for the applicant (TDR-CORE-0110). Currently, the applicant's language preference (locale) is not being propagated from the frontend to the backend intake DTOs, resulting in a `null` locale being passed to Keycloak. Consequently, Keycloak sends system emails (such as the set-password invite) in the default language (English), even when the applicant is using a different language (e.g., German). Additionally, the German locale (`de`) is not enabled in the Keycloak realm's supported locales.

## Considered Options

### Option 1: Implicit Locale Detection
- **Description**: Detect the locale on the backend from the `Accept-Language` header.
- **Pros**: No frontend change needed for basic support.
- **Cons**: Less reliable than explicit selection; doesn't handle admin-initiated requests (bulk import, manual creation) where the admin's header might differ from the applicant's intended locale.

### Option 2: Explicit Locale Propagation (Chosen)
- **Description**: Capture the current frontend locale and include it in the `CreateOnboardingReq` payload. Update Keycloak configuration to support the required locales.
- **Pros**: Explicit and reliable; handles both anonymous intake and admin-side creation; aligns with existing DTO structure which already includes a `locale` field.
- **Cons**: Requires changes in multiple frontend views and the Keycloak realm configuration.

## Decision Outcome

**Chosen option**: Option 2: Explicit Locale Propagation.

### Rationale
Explicitly sending the locale from the frontend ensures that the system respects the user's current choice. The backend DTOs and Keycloak provisioner are already designed to accept a `locale` field, so the fix is primarily about wiring it through and enabling the language in Keycloak.

### Consequences
- **Positive**: Applicants receive emails in their preferred language, improving the onboarding experience.
- **Negative**: Adds a small amount of data to the intake payload.
- **Neutral**: Requires keeping the frontend supported locales and Keycloak supported locales in sync.

## Implementation Plan

1. **Frontend**: Update `RegisterView.vue` (anonymous intake) and `NewRequestView.vue` (admin intake) to include the current `locale` in the creation payload.
2. **Keycloak**: Update the `quarkus-realm.json` configuration to include `de` in `supportedLocales`.
3. **Glossary**: Add `Applicant Locale` to `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` (Completed).

## Related Documents

- [TDR-CORE-0110: Applicant Account Provisioning](TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md)
- The reference association's own decision "Spreadsheet Bulk Import Maps Each Row to One Onboarding Request" — a
  bulk-import example (kept in the association's own repository)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-28 | Proposed | Initial proposal |
