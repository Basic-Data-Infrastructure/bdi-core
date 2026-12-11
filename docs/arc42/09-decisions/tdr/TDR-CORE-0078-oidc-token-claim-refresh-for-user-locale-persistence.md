---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0078: OIDC Token Claim Refresh and User Locale Persistence Across Reloads

*Date: 2026-10-13*  
*Status: Accepted*  
*Deciders: Arjan Lamers*

## Context and Problem Statement

When an authenticated user selects a new language in the portal UI, `PUT /api/v1/me/locale` updates the `locale` attribute on their Keycloak account (TDR-CORE-0037). However, the existing OIDC session token held by the Quarkus BFF retains the immutable claims issued at sign-in.

On page reload or deep-link navigation, `useAuthStore().ensureLoaded()` queries `GET /api/me`, which extracts the stale `locale` claim from the existing JWT. This reverted the UI language back to the sign-in locale until the user explicitly signed out and signed back in. Furthermore, re-applying the stale locale on page reload previously triggered an echo write back to Keycloak.

### End-to-End Architecture: The 4-Layer Locale Lifecycle

The complete locale lifecycle spans four layers:

```
┌────────────────┐     PUT /api/v1/me/locale      ┌─────────────┐     PUT /v1/me/locale     ┌─────────────┐     Update User     ┌──────────┐
│ Vue SPA        │ ─────────────────────────────> │ Quarkus BFF │ ────────────────────────> │ asr-service │ ──────────────────> │ Keycloak │
│ (Pinia & i18n) │ <───────────────────────────── │ (Proxy/OIDC)│ <──────────────────────── │ (Admin API) │ <────────────────── │ (Profile)│
└────────────────┘   204 + Set-Cookie (q_session) └─────────────┘       204 No Content      └─────────────┘       Success (204)   └──────────┘
```

1. **Anonymous Entry ([TDR-CORE-0038](TDR-CORE-0038-browser-locale-detection.md))**:
   - At boot, `i18n` resolves locale via `detectLocale()` from `navigator.languages`.
   - Fallback order: exact tag match (`nl-NL`, `de-DE`, `en-GB`) → base language (`nl`, `de`, `en`) → default `en-GB`.
2. **Authenticated Bootstrap ([TDR-CORE-0037](TDR-CORE-0037-locale-synchronization.md), COMP-667)**:
   - `ensureLoaded()` invokes `GET /api/me`.
   - The BFF's `MeResource` extracts the `locale` claim from the active JWT.
   - If present, `resolveLocale(state.locale)` applies it to `i18n.global.locale.value`. The `isApplyingBackendLocale` flag prevents triggering a redundant echo update to the backend.
3. **User-Initiated Mutation (COMP-1532, TDR-CORE-0078)**:
   - When the user selects a language in the UI menu, `i18n.global.locale.value` changes.
   - The watcher fires and triggers `updateLocale(newLocale)` (`PUT /api/v1/me/locale`).
   - `asr-service` updates the Keycloak user account representation with `singleAttribute("locale", newLocale)`.
   - The BFF intercepts the `204` response, executes an OIDC token refresh, and sets the updated encrypted `q_session_*` cookie on the response.
   - In-memory store updates `user.value.locale` optimistically.

## Considered Options

### Option 1: Browser `localStorage` Precedence (Client-Only Override)
- **Description**: Store language selection in browser `localStorage` and prioritize it over the token claim during resolution.
- **Pros**: Instant client-side persistence with zero network overhead.
- **Cons**: Bypasses backend authority; risks state drift across multiple devices or stale state when accounts switch on shared browsers.

### Option 2: Live Attribute Query in BFF `GET /api/me`
- **Description**: Modify `MeResource` to query Keycloak directly for live attributes on every call.
- **Pros**: Always fresh data.
- **Cons**: Violates [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) (only `asr-service` communicates with Keycloak Admin API; BFF only reads session tokens), adds latency to every page load probe.

### Option 3: Synchronous BFF OIDC Token Refresh on Mutation and Echo Suppression (Chosen)
- **Description**: Symmetrically across both portals (`asr-admin-portal` and `asr-participant-portal`), intercept successful `204 No Content` responses from `PUT /api/v1/me/locale` in `ApiProxyResource`. Use a dedicated `SessionTokenRefresher` to trigger an OIDC `refresh_token` exchange with Keycloak, re-encrypt the confidential session state, and issue updated `q_session_*` cookie headers on the response. Suppress echo writes in the frontend store when applying backend claims.
- **Pros**: Preserves [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) boundaries; maintains Keycloak as the sole source of truth; token claims remain accurate across reloads without browser caching hacks; transparent to the frontend; eliminates echo write feedback loops.
- **Cons**: Requires invoking Quarkus OIDC runtime SPIs to programmatically rotate web-app session tokens without a browser redirect.

## Decision Outcome

**Chosen option**: Option 3 — Synchronous BFF OIDC Token Refresh on Mutation and Echo Suppression.

### Rationale
Maintaining Keycloak as the single authoritative source of truth while ensuring the session cookies and frontend store reflect updated claims across page reloads maximizes utility and eliminates user experience regressions without compromising security architecture.

### Consequences
- **Positive**: Language choice persists reliably across page reloads and direct URL navigations.
- **Positive**: Strict adherence to [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) without introducing client-side storage discrepancies.
- **Positive**: Echo writes back to Keycloak are eliminated when `ensureLoaded()` resolves the current user.
- **Negative / Technical Debt**: `SessionTokenRefresher` binds directly to Quarkus OIDC runtime SPI classes (`io.quarkus.oidc.runtime.*`, including `DefaultTenantConfigResolver`, `TenantConfigContext`, `OidcUtils`, and `CodeAuthenticationMechanism`). While Quarkus currently lacks a public high-level `OidcSession.refresh()` API for confidential cookie-backed web-app sessions, this introduces a dependency on Quarkus internal runtime signatures that serves as an upgrade checkpoint during future Quarkus framework bumps.
- **Neutral**: Fallback to browser preference remains intact for anonymous sessions.

## Implementation Plan

1. **BFF Session Refresher (`org.bdinetwork.portal.bff.SessionTokenRefresher`)**:
   - Programmatically executes `grant_type=refresh_token` against the configured OIDC provider using `TenantConfigContext.provider().refreshTokens()`. Keycloak's token endpoint evaluates protocol mappers for the user attributes (`locale` mapped via the standard `profile` scope) on refresh grants, producing an updated ID token.
   - Re-encrypts token state and attaches new `q_session` or `q_session_chunk_*` cookies to the Vert.x `RoutingContext`.
   - Actively clears obsolete cookies across transitions (single cookie removed when expanding to chunks, chunk cookies cleared when shrinking to a single cookie, and leftover higher-index chunks pruned).
   - Fails gracefully (logs warning and retains existing response) if the identity provider is unreachable.
2. **BFF Reverse Proxy (`ApiProxyResource`)**:
   - Symmetrically in `asr-admin-portal` and `asr-participant-portal`, intercept `204 No Content` from `PUT /api/v1/me/locale` and invoke `SessionTokenRefresher.refreshSession()`.
   - Admin and participant portal source parity is maintained byte-for-byte and verified by `SharedBffSourcesTest`.
3. **Frontend (`bdi-core/portal-shared/src/stores/auth.ts`)**:
   - Guard the locale watcher with synchronous flush and `isApplyingBackendLocale` flag to suppress echo writes when `ensureLoaded()` populates `i18n.global.locale`.
   - Update in-memory user state (`user.value.locale`) upon successful locale update.
4. **Verification**:
   - Unit tests in `SessionTokenRefresherTest` covering token refresh, token state cookie encryption, named/default tenant resolution, cookie chunking transitions and stale cookie pruning, and graceful degradation on provider failures.
   - Integration tests in `AuthenticatedApiProxyRelayTest` validating reverse proxy upstream relaying of the bearer token to `asr-service`.
   - Cross-module parity tests in `SharedBffSourcesTest` guaranteeing identical BFF code across `asr-admin-portal` and `asr-participant-portal`.
   - Frontend tests in `auth.spec.ts` asserting that applying identity locale on initial load does not trigger redundant `PUT /api/v1/me/locale`.

## Related Documents

- [TDR-CORE-0037: Bidirectional Locale Synchronization](TDR-CORE-0037-locale-synchronization.md)
- [TDR-CORE-0038: Browser Locale Detection](TDR-CORE-0038-browser-locale-detection.md)
- [ADR-00027: Frontend Auth BFF via Quarkus OIDC](../00027-frontend-auth-bff-via-quarkus-oidc.md)
- [ADR-00033: Split the Admin Portal and Participant Portal into separate deployables and separate Keycloak realms](../00033-split-admin-and-participant-portals-and-realms.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-13 | Accepted | Initial proposal drafted and accepted |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
