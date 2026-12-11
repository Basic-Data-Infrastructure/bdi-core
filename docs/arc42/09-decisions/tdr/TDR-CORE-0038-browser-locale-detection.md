---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0038: Browser Locale Detection

*Date: 2026-08-03*  
*Status: Accepted*  
*Deciders: Junie (AI Agent), Arjan (User)*

## Context and Problem Statement

The `asr-frontend` supports multiple locales (`en-GB`, `nl-NL`, `de-DE`), but it currently defaults to `en-GB` regardless of the user's browser settings. While `TDR-CORE-0037` handles locale synchronization for authenticated users via Keycloak, anonymous users and first-time users should have their preferred language detected automatically to improve user experience.

The goal is to implement locale detection that respects the user's browser preferences and maps them to the supported locales in the Association Register portal.

## Considered Options

### Option 1: Server-side Detection (Accept-Language header)
- **Description**: The Quarkus BFF detects the `Accept-Language` header and communicates the preferred locale to the SPA via a cookie or a lightweight config endpoint.
- **Pros**: Strictly follows the HTTP specification; consistent with server-side logging/logic.
- **Cons**: Requires backend changes; adds a round-trip or cookie management complexity.

### Option 2: Client-side Detection (navigator.languages) (Chosen)
- **Description**: The Vue SPA uses `navigator.languages` to detect the preferred locale and matches it against `SUPPORTED_LOCALES` during initialization.
- **Pros**: Simple to implement in the frontend; no backend changes required; sufficient for SPA needs.
- **Cons**: Does not literally use the `Accept-Language` header (though results are typically identical); logic is repeated if multiple frontends exist.

## Decision Outcome

**Chosen option**: Option 2: Client-side Detection (navigator.languages).

### Rationale
Client-side detection is the most straightforward approach for a Single Page Application. It provides the same user experience as server-side detection for the UI without requiring additional backend endpoints or cookie-handling logic in the BFF.

### Consequences
- **Positive**: Improved user experience for anonymous and first-time users.
- **Positive**: Low implementation and maintenance overhead.
- **Negative**: Detection logic resides only in the browser; not available to the server for initial `index.html` generation (but acceptable for a client-side rendered SPA).
- **Neutral**: No persistence for anonymous users; re-detects on every load.

## Implementation Plan

1. **Frontend (asr-frontend)**:
    - Implement a utility to detect the best matching locale from `navigator.languages`.
    - Use fuzzy matching (base language) to map browser tags (e.g., `nl-BE`) to supported regional variants (e.g., `nl-NL`).
    - Update `i18n/index.ts` to use the detected locale as the initial value.
    - Ensure the `auth` store's authenticated sync (TDR-CORE-0037) still takes precedence once the user is logged in.

## Related Documents

- [TDR-CORE-0037: Bidirectional Locale Synchronization](TDR-CORE-0037-locale-synchronization.md)
- [ADR-00016: Language Support and Documentation Policy](../00016-language-support-and-documentation-policy.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-03 | Accepted | Initial proposal and decision |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
