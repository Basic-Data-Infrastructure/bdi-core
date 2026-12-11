---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0036: Keycloak User Locale Visibility

*Date: 2026-07-28*  
*Status: Proposed*  
*Deciders: Junie (AI Agent), Arjan (User)*

## Context and Problem Statement

When creating or updating a user in Keycloak during onboarding, the locale is set as a custom attribute (`attributes["locale"]`). While this is correctly used by Keycloak's email system for localized emails, the "Locale" field in the Keycloak Admin UI (Details tab) appeared empty.

> **Core boundary.** The reusable contract is that a deployment using Keycloak's Declarative User Profile exposes the configured `locale` attribute with appropriate visibility. The realm JSON paths below describe the reference association's current setup and are implementation examples, not Core-owned files.

Investigation revealed that the realm uses "Declarative User Profile", which controls attribute visibility in the UI. The `locale` attribute was missing from the `kc.user.profile.config` in the realm configuration, causing it to be hidden from the administrator's view.

## Considered Options

### Option 1: Use only the `locale` attribute (as-is)
- **Description**: Keep the current implementation.
- **Pros**: Works for email localization.
- **Cons**: Admin UI shows an empty "Locale" field, causing confusion for administrators.

### Option 2: Add `locale` to User Profile configuration (Chosen)
- **Description**: Explicitly add the `locale` attribute to the `declarative-user-profile` configuration in the realm JSON.
- **Pros**: Makes the attribute visible and manageable in the Keycloak Admin UI; follows the security/policy model of the realm.
- **Cons**: Requires updating realm configuration files.

### Option 3: Use first-class `locale` property in code
- **Description**: Use `user.setLocale(locale)` in the Keycloak client.
- **Pros**: More direct.
- **Cons**: Not available in the current `keycloak-admin-client` version (26.0.9) used in the project.

## Decision Outcome

**Chosen option**: Option 2: Add `locale` to the User Profile configuration for realms using Declarative User Profile.

### Rationale
Adding `locale` to the User Profile configuration is the correct way to make this attribute visible in the Admin UI when "Declarative User Profile" is enabled. This resolves the user's issue of the field appearing empty while staying within the capabilities of the current Keycloak client.

### Consequences
- **Positive**: Locale setting is now visible and editable in the Keycloak Admin UI.
- **Positive**: Email localization continues to work.
- **Neutral**: The code continues to use `singleAttribute("locale", locale)`.

## Implementation Plan

1. **Phase 1**: Each realm owner includes `locale` in its `kc.user.profile.config` attributes list. The reference association's current implementation updates `asr-service/src/dev-services/keycloak/` and `infrastructure/azure-cluster/keycloak/realms/` as an example.
2. **Phase 2**: Each realm owner configures the `locale` attribute with appropriate view/edit permissions for its administrator and user roles.

## Related Documents

- [TDR-CORE-0110](TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md)
- [TDR-CORE-0115](TDR-CORE-0115-owner-supplied-email-provider-implementations.md) — proposed provider-neutral email contract.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-28 | Proposed | Initial proposal |
| 2026-12-08 | Proposed | Clarified that named realm files are reference-association implementation examples; updated the email-provider reference to the proposed successor. |
