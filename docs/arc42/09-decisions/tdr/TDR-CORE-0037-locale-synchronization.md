---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0037: Bidirectional Locale Synchronization

*Date: 2026-07-28*  
*Status: Accepted*
*Deciders: Junie (AI Agent), Arjan (User)*

## Context and Problem Statement

The Association Register (ASR) portal needs to keep the user's locale in sync between the frontend UI and the Keycloak user profile. Currently:
- The `locale` attribute is set during account provisioning (TDR-CORE-0035).
- Logged-in users may change their locale in the UI, but this change is not persisted in Keycloak.
- When returning from Keycloak (e.g., after login or password reset), the frontend should respect the locale stored in Keycloak.

The goal is to ensure a consistent localized experience across sessions and devices.

## Considered Options

### Option 1: Client-side storage only (Local Storage)
- **Description**: Store the selected locale in the browser's local storage.
- **Pros**: Simple to implement; works offline.
- **Cons**: Does not sync across devices; lost when clearing cache; Keycloak emails (invites, resets) won't reflect the user's choice.

### Option 2: Bidirectional Sync via BFF (Chosen)
- **Description**: Use the Keycloak `locale` attribute as the source of truth. The BFF (`asr-frontend`) includes the locale in the `CurrentUser` response and provides a `PUT` endpoint to update it in Keycloak using the Admin Client.
- **Pros**: Syncs across devices; ensures Keycloak system emails use the correct language; fits the BFF/SPA architecture.
- **Cons**: Requires additional backend dependency (`quarkus-keycloak-admin-client`); adds network overhead for locale changes.

## Decision Outcome

**Chosen option**: Option 2: Bidirectional Sync via BFF.

### Rationale
Keycloak already supports a `locale` attribute which is used for its own localization. By syncing the frontend locale with this attribute, we leverage a single source of truth that is available both to the portal UI and the identity provider's system emails.

### Consequences
- **Positive**: Consistent language experience across devices.
- **Positive**: Localized Keycloak system emails.
- **Negative**: Increased complexity in the BFF to manage Keycloak user updates.
- **Neutral**: Requires `quarkus-keycloak-admin-client` in `asr-frontend`.

## Implementation Plan

1. **Backend (asr-frontend)**:
    - Add `quarkus-keycloak-admin-rest-client` dependency.
    - Update `MeResource.java` to include the `locale` claim (mapped from the token) in `CurrentUser`.
    - Add `PUT /api/me/locale` to update the `locale` attribute in Keycloak.
2. **Frontend**:
    - Update `auth` store to apply the locale from `CurrentUser` on login.
    - Trigger a background update to the BFF when the UI locale is changed by an authenticated user.
    - Handle fallback for unsupported locale tags.
3. **Keycloak**:
    - Ensure the `locale` attribute is visible in the User Profile configuration (TDR-CORE-0036).

## Related Documents

- [TDR-CORE-0035: Applicant Locale Propagation](TDR-CORE-0035-applicant-locale-propagation.md)
- [TDR-CORE-0036: Keycloak User Locale Visibility](TDR-CORE-0036-keycloak-user-locale-visibility.md)
- [ADR-00027: Frontend Auth BFF via Quarkus OIDC](../00027-frontend-auth-bff-via-quarkus-oidc.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-28 | Proposed | Initial proposal |
