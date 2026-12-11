---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0051: Descriptive Audit Log with Actor Resolution and Specific Reminder Types

*Date: 2026-09-07*  
*Status: Proposed*  
*Deciders: Junie*

## Context and Problem Statement

The onboarding request activity feed (audit log) is currently unhelpful in several ways:
1. **Actor Visibility**: It displays the actor's Keycloak `sub` (UUID) instead of a human-readable name (e.g., "By 550e8400..." instead of "By John Doe").
2. **Generic Descriptions**: Many activities default to "Activity recorded" because the frontend i18n keys are missing or use a different casing convention than the backend-supplied `kind`.
3. **Vague Reminders**: Manual reminders sent by admins are logged as "Reminder sent" without specifying which reminder was sent (e.g., "Account activation" vs "Application completion").
4. **Missing Decision History**: When an admin answers an acceptance decision, the activity is recorded but not descriptive in the UI.

## Considered Options

### Option 1: Client-side resolution
- **Description**: The frontend resolves actor names by calling Keycloak directly for each UUID in the feed.
- **Pros**: Backend stays simple.
- **Cons**: Significant N+1 problem on the frontend; requires the frontend to have broad user-lookup permissions.

### Option 2: Backend-side resolution (Chosen)
- **Description**: The backend resolves actor names during DTO mapping using a shared `IdentityResolver` and includes them in the response.
- **Pros**: Efficient (can be cached); no extra permissions for the frontend; consistent with the existing "BFF provides ready-to-render data" philosophy (TDR-CORE-0010).
- **Cons**: Adds a dependency on Keycloak (or a cache) to the activity read path.

## Decision Outcome

**Chosen option**: Option 2 — Backend-side resolution.

### Rationale
Resolving identities at the BFF layer ensures that the UI remains a "thin" renderer of prepared data. It centralizes the complexity of interacting with the identity provider (Keycloak) and allows for future optimizations like local caching or resolving system-account names (e.g., "System" for automated tasks).

### Consequences
- **Positive**:
    - Admins can immediately see who performed an action by name.
    - The activity feed is more descriptive and professional.
    - Specific reminder types are now part of the audit trail.
- **Negative**:
    - The activity feed read now depends on Keycloak's availability (or a cache).
- **Neutral**:
    - DTOs grow slightly to carry the `actorName`.

## Implementation Plan

1. **Backend - Core**:
    - Introduce `IdentityResolver` interface and `KeycloakIdentityResolver` implementation.
    - Introduce `OnboardingReminderType` enum.
    - Update `OnboardingReminderSentEvent` to carry the `reminderType`.
2. **Backend - Audit**:
    - Update `AuditingOnboardingRequestListener` to record the `reminderType` in the audit payload.
    - Update `OnboardingActivityImpl` to use `IdentityResolver` for name resolution and extract reminder types.
3. **Backend - DTO**:
    - Add `actorName` to `OnboardingActivityResp` and `RecentActivityResp`.
4. **Frontend**:
    - Add `decision-verified` and `decision-rejected` to `ACTIVITY_KIND` in `activityPresentation.ts`.
    - Update `en-GB.json` with descriptive labels for decision activities and the specific reminder template.

## Related Documents

- [ADR-00012: OnboardingRequest Lifecycle Transition Seam](../00012-onboarding-request-lifecycle-transition-seam.md)
- [TDR-CORE-0005: Audit Payload is a Mapper-Serialized Free-Form Representation](TDR-CORE-0005-audit-payload-is-mapper-serialized-free-form-representation.md)
- [TDR-CORE-0010: Frontend Builds Screens Against a Contract-Typed Mock Seam](TDR-CORE-0010-frontend-contract-typed-mock-seam.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-07 | Proposed | Initial proposal |
