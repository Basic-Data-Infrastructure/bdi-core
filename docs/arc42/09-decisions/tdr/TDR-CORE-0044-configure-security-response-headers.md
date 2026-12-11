---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0044: Enforce Standard Security Response Headers in asr-frontend BFF

*Date: 2026-08-31*  
*Status: Proposed*  
*Deciders: Junie*

## Context and Problem Statement

The `asr-frontend` BFF serves the Vue 3 SPA but currently lacks standard security response headers. This leaves the portal vulnerable to common web attacks such as clickjacking, MIME-sniffing, and Cross-Site Scripting (XSS). Specifically, the following headers are missing:

- `Content-Security-Policy` (CSP)
- `Strict-Transport-Security` (HSTS)
- `X-Frame-Options` (XFO)
- `X-Content-Type-Options` (XCTO)

Existing security tests (ported from the prototype) were failing because of this gap. The cookie posture (SameSite=Strict) is already sound and must not be disturbed. (Since changed for the participant portal: [TDR-CORE-0095](TDR-CORE-0095-participant-session-cookie-samesite-lax.md) makes its session cookie SameSite=Lax.)

## Considered Options

### Option 1: Configure Headers via Quarkus Properties

- **Description**: Use `quarkus.http.header.*` properties in `application.properties` to set the required headers.
- **Pros**: Declarative, easy to maintain, fits the existing Quarkus configuration style.
- **Cons**: CSP can become long and hard to read in a properties file.

### Option 2: Implement a JAX-RS ContainerResponseFilter

- **Description**: Write a Java filter that adds these headers to every response.
- **Pros**: Programmatic control over header values (e.g., dynamic CSP).
- **Cons**: More code to maintain, redundant if Quarkus properties suffice.

## Decision Outcome

**Chosen option**: **Option 1**, because it is the standard Quarkus way to configure static response headers and requires no additional code.

### Rationale

The requirements for `asr-frontend` are static and well-defined. A declarative configuration in `application.properties` is sufficient and follows the project's preference for minimal custom code where platform features exist.

### Header Values

| Header | Value | Rationale |
|--------|-------|-----------|
| `Content-Security-Policy` | `default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; frame-src 'self' blob:; frame-ancestors 'none'; base-uri 'self'; form-action 'self';` | `'self'` covers the BFF and its proxied API. `'unsafe-inline'` for styles is required by PrimeVue. `frame-src 'self' blob:` allows viewing PDF documents (T&C, evidence) which are loaded as blob URLs in an iframe. `frame-ancestors 'none'` prevents framing. |
| `Strict-Transport-Security` | `max-age=31536000; includeSubDomains` | Standard HSTS policy (1 year). |
| `X-Frame-Options` | `DENY` | Prevents framing (redundant but safe alongside CSP `frame-ancestors`). |
| `X-Content-Type-Options` | `nosniff` | Prevents MIME-sniffing. |

### Consequences

- **Positive**: Improved security posture, compliance with standard web security practices, and passing automated tests.
- **Negative**: The CSP `style-src 'unsafe-inline'` is a known trade-off required by the PrimeVue styled-mode implementation used in this project.
- **Neutral**: The CSP assumes all external communication (API, OIDC) is either handled via BFF proxy (`'self'`) or full-page navigation.

## Implementation Plan

1. **Phase 1**: Update `asr-participant-portal/src/main/resources/application.properties` with the new `quarkus.http.header.*` properties.
2. **Phase 2**: Add the security headers test in `test-automation/tests/00_testAutomation/api/01_securityHeaders.test.ts`.
3. **Phase 3**: Update `docs/ai/adrs/README.md` to index this TDR.

## Related Documents

- [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md): Frontend Auth BFF via Quarkus OIDC
- [ADR-00028](../00028-asr-portal-frontend-stack.md): ASR Portal Frontend Stack

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-25 | Proposed | Initial proposal (COMP-447) |
| 2026-08-31 | Proposed | Allow `frame-src 'self' blob:` for PDF previews (COMP-900) |
| 2026-11-16 | Proposed | Pointer to TDR-CORE-0095: the participant session cookie is now SameSite=Lax (COMP-2291) |
