---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0095: The Participant Portal's Session Cookie Is SameSite=Lax

*Date: 2026-11-16*  
*Status: Proposed*  
*Deciders: Omar Adham*

## Context and Problem Statement

On acc, an eHerkenning login through the real Signicat broker ends in "too many redirects". This happens on the
main login (`/home`) and on the onboarding step-up ("Verify with eHerkenning", which returns through
`/link/callback` to `/my-requests/apply`). Dev never loops.

The BFF's session cookie (`q_session`) was `SameSite=strict`. When a navigation **starts on another site** and reaches
the portal through redirects alone, the browser treats every hop as cross-site and withholds a strict cookie, even on
the portal's own host. An eHerkenning round trip is exactly that kind of navigation: it starts on the user's
eHerkenning service (`acc-ehlogin.we-id.nl` on acc), then passes through Signicat and `auth.kcsignicat.first8.nl`
before redirecting to Keycloak and the portal.

The HARs captured for COMP-2291 show the sequence:

1. Keycloak redirects to the BFF with a code. The BFF exchanges it, because the state cookie (`q_auth`) uses its own
   `state-cookie-same-site`, which defaults to lax. It then sets `q_session` and redirects to the clean URL.
2. That clean URL is still part of the cross-site navigation, so the browser does not send `q_session`. The BFF sees
   no session and starts a new code flow.
3. Keycloak's SSO session answers silently with a new code, and the loop repeats. No hop ever leaves the original
   navigation, so it never ends.

The request header `Sec-Fetch-Site` reads `cross-site` on every looping request on acc. On dev it reads
`same-site`, because there the eHerkenning simulator realm runs on the same site (`*.<association-domain>`).

A login only escapes this when it stops on a page on the same site that the user submits. The first-broker-login
review-profile form on `id.acc.preview.<association-domain>` is such a page: submitting it starts a new navigation from
the same site. A returning user, and every step-up, have no such page and always loop.

The `link` tenant's cookies (`q_session_link`, `asr-link-request-id`, `asr-link-outcome`) were already lax, so
`/link/callback` itself succeeds. The loop starts on the next redirect, to the step-2 page, which needs the main
session.

## Considered Options

### Option 1: SameSite=lax on the main session cookie
- **Description**: Set `quarkus.oidc.authentication.cookie-same-site=lax`, which is the Quarkus default.
- **Pros**: A one-line change that fixes the main login and the step-up together. Lax still withholds the cookie
  from cross-site POSTs, fetch/XHR, iframes and subresources.
- **Cons**: A cross-site top-level GET navigation now carries the session (see Consequences).

### Option 2: Keep strict, and end the cross-site navigation with a page of our own
- **Description**: Answer the callback with a 200 page that navigates to the destination itself, using a meta
  refresh because the CSP forbids inline script. That new navigation starts on the portal's own site, so the strict
  cookie is sent.
- **Pros**: Keeps the strict cookie.
- **Cons**: Needed on every callback that lands on an authenticated route: the main-tenant callback is handled
  inside quarkus-oidc, not in our code. It is more code, it adds a visible step, and only a real browser on a real
  cross-site chain can prove it works.

### Option 3: Lax, plus a server-side gate that confines cross-site navigations to the landing routes
- **Description**: Refuse a GET with `Sec-Fetch-Site: cross-site` everywhere except the login landing routes.
- **Pros**: Close to strict in effect.
- **Cons**: Extra policy to maintain. Of the routes it would protect, only `/logout` has a real effect (see
  Consequences), and that is better fixed at `/logout` itself.

An allowlist of *sites* is not possible: SameSite has no allowlist, the initiating eHerkenning service differs per
user in production, and its identity does not reliably survive a cross-site redirect chain (`Referer` is trimmed or
dropped).

## Decision Outcome

**Chosen option**: Option 1. The participant portal's session cookie is `SameSite=lax` in every profile.

### Rationale
The loop affects every eHerkenning user whose login does not stop on a page on the same site, which includes every
step-up. Lax is the smallest change that fixes it, and the endpoints it newly exposes have little effect (below).

### Consequences
- **Positive**: eHerkenning logins and step-ups through a real external broker complete.
- **Negative**: Another site can send the user's browser to a portal URL with the session attached. The concrete
  effect is a **forced logout via `GET /logout`**, which expires the session and, where RP-initiated logout is on,
  also ends the Keycloak SSO session. Fixing that belongs at `/logout` and is out of scope here.
  An `/api/**` GET opened this way renders in the user's own tab, where the attacking site cannot read it. An
  authenticated page opened this way shows only what the user would see by typing its URL.
- **Neutral**:
  - Nothing changes for cross-site POST, PUT, PATCH and DELETE: Lax withholds the cookie on them, and
    `CrossSiteRequestFilter` refuses them anyway.
  - Nothing changes for sibling `*.<association-domain>` hosts, which were already same-site under strict.
  - The admin portal keeps `SameSite=strict`: its realm brokers no external identity provider, so its logins always
    finish on a Keycloak form on the same site. If it ever brokers one, it needs this change too.
- A tier-1 test (`SessionCookieSameSiteTest`) fails if the value is changed back to strict or overridden per profile.

## Implementation Plan

1. Set `quarkus.oidc.authentication.cookie-same-site=lax` in `asr-participant-portal`.
2. After the deploy to acc, test an eHerkenning login as a returning user and a step-up from onboarding step 2.
   Neither should loop.

## Related Documents

- [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md): the BFF session pattern this cookie
  belongs to; its Amendment 4 records this change at ADR level.
- [TDR-CORE-0044](TDR-CORE-0044-configure-security-response-headers.md): assumed the strict cookie posture; this record
  changes it for the participant portal.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-11-16 | Proposed | Initial proposal (COMP-2291) |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
