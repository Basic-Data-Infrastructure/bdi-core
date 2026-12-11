---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00027: Frontend authentication via BFF (Quarkus OIDC web-app flow), no browser-held tokens

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-07-16 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Pending | — |
| BDI Framework Team | Pending | — |

## Context and Problem Statement

The portal frontend (a Vue SPA in `asr-participant-portal/`) needs an authentication architecture
against Keycloak. This was a greenfield decision — no auth code existed in the frontend when
it was made, so every direction was still open.

> **Hosting note (aligned with [ADR-00028](00028-asr-portal-frontend-stack.md), 2026-07-18).**
> This ADR originally assumed `asr-service` itself would be the web-app OIDC client. ADR-00028
> made the portal a separate `asr-frontend` deployable, and the BFF role lives THERE:
> `asr-frontend` is the confidential `web-app` client and proxies `/api/*` to `asr-service`
> with bearer propagation, while `asr-service` stays a headless resource server
> (`application-type=service` — it has M2M consumers). The pattern decided here (BFF, no
> browser-held tokens) is unchanged; read "the BFF" below as `asr-frontend`.

The core question: does the SPA obtain and hold OAuth/OIDC tokens itself in the browser
(public client, e.g. keycloak-js), or does a Backend-For-Frontend (BFF) keep all tokens
server-side and give the browser only a session cookie?

A counter-argument was raised against BFF: *"BFF is unnecessary overhead and extends the attack
surface — now there is both a session and a JWT."* This ADR addresses that argument explicitly.

The application handles legal-entity and personal data (onboarding registry). The IETF
browser-based-apps BCP "strongly recommends" the BFF pattern precisely "for business
applications, sensitive applications, and applications that handle personal data" (§6.1.4.3).

Full source survey with claim-by-claim citations: the research note
`spa-auth-bff-vs-browser-jwt-2026.md` in the former monorepo.

## Considered Options

### Option 1: BFF via `quarkus-oidc` web-app flow (chosen)
- **Description**: the portal's Quarkus backend (`asr-frontend`, per ADR-00028) acts as a
  confidential OIDC client
  (`quarkus.oidc.application-type=web-app`, Authorization Code + PKCE). Login and code
  exchange happen server-side. Quarkus' `DefaultTokenStateManager` encrypts ID/access/refresh
  tokens into a single `HttpOnly`, `SameSite=Strict` session cookie (`Lax` on the participant portal, see
  Amendment 4), host-only (no `Domain`)
  on `Path=/` and `Secure` over TLS — without the `__Host-` name prefix (see Amendment 3). The Vue SPA
  is served same-origin, calls `/api/**` with that cookie, and never touches a token. Token
  refresh happens server-side (`quarkus.oidc.token.refresh-expired=true`).
- **Pros**:
  - Top-ranked architecture in the IETF browser-based-apps BCP (IESG-approved BCP, v27).
  - No exfiltratable token in the browser: XSS is downgraded from portable-token theft to
    live-only session riding behind `SameSite`/CSRF defenses.
  - Nearly free on this stack: `quarkus-oidc` is already a dependency; the BFF is
    `application-type=web-app` plus cookie hardening, not a new service.
  - Stateless: the encrypted-cookie token-state strategy needs no server-side session store.
    (Optional `quarkus-oidc-db/redis-token-state-manager` upgrades to a server-side store if
    active revocation is ever required.)
  - Same-origin: no CORS configuration, no Keycloak JS adapter, no silent-refresh iframes.
- **Cons**:
  - One extra proxy hop for API calls (same-origin, co-located — negligible).
  - Cookie-based auth puts CSRF and session fixation in scope (mitigated by
    `SameSite=Strict`, host-only cookies, session regeneration — long-solved, platform-defended).
  - Logout needs RP-initiated-logout wiring to Keycloak.

### Option 2: Pure SPA public client (keycloak-js, browser-held tokens)
- **Description**: Keycloak public client; keycloak-js runs Authorization Code + PKCE
  (`pkceMethod:'S256'`) in the browser; tokens held in memory only; the SPA calls
  `asr-service` (bearer mode, `application-type=service`) directly, with full CORS
  configuration.
- **Pros**:
  - No server-side auth involvement beyond bearer validation; frontend fully decoupled from
    backend origin.
  - Widely used, familiar model; keycloak-js handles the protocol details.
- **Cons**:
  - Lowest-ranked architecture in the IETF BCP (§6.3). The BCP is explicit that **no**
    browser-token scheme survives XSS — not in-memory storage, not short lifetimes, not
    refresh-token rotation, not DPoP — because an XSS attacker can silently mint fresh tokens
    via a hidden-iframe code flow, for which "there are no practical security mechanisms"
    (§5.1.3). Strict CSP + Trusted Types become the *only* real mitigation.
  - keycloak-js' silent-SSO refresh iframe is being broken by browsers' third-party-cookie
    clampdown (Safari 13.1+, spreading), eroding seamless refresh in this model.
  - More to hand-build: in-memory token lifecycle, `updateToken()` discipline, refresh
    strategy as silent SSO dies, CORS on every API.

### Option 3: Token-mediating backend (middle ground)
- **Description**: A confidential backend acquires tokens (BCP §6.2) but hands the access
  token to the SPA, which calls resource servers directly.
- **Pros**: Confidential client; refresh token stays server-side.
- **Cons**: The access token is still browser-held, so the §5.1 XSS token-theft capabilities
  still apply; sender-constraining it is "not trivial … out of scope" per the BCP. Inherits
  most SPA cons while still requiring the backend component — worst of both here, where the
  BFF costs nothing extra.

## Decision Outcome

**Chosen option: Option 1 — BFF via the `quarkus-oidc` web-app flow.** The browser holds one
opaque, encrypted, `HttpOnly` session cookie; JWTs exist only inside it or server-side; the
Vue SPA holds no token, ever.

### The "extra attack surface (session AND JWT)" argument, addressed

1. **It is not two browser-side secrets.** With the encrypted-cookie `TokenStateManager`
   there is exactly one credential in the browser — the opaque `HttpOnly` cookie — and the
   JWTs live inside it, unreadable by JavaScript. The premise "now there is both a session
   and a JWT" describes the server's internals, not the attack surface exposed to the browser.
2. **The two surfaces are not equivalent.** Cookie sessions are an old, well-understood
   surface with first-class *platform* defenses enforced by the browser (`HttpOnly`,
   `Secure`, `SameSite`). A browser-held JWT has **no** platform defense against
   XSS at all, and the governing IETF BCP states the silent token-acquisition attack cannot
   be countered by any frontend mechanism (§5.1.3). The BFF therefore trades an undefendable
   risk for a well-defended one — a strictly smaller effective surface, not a larger one.
3. **The overhead is near zero on this stack.** No new service, no session store, no CORS:
   `application-type=web-app`, `token.refresh-expired=true`, cookie hardening. Done.

### Consequences
- **Positive**: tokens never reach JavaScript; XSS impact bounded to live session riding;
  refresh handled server-side (immune to third-party-cookie clampdown); no CORS surface; no
  Keycloak JS adapter dependency; stateless by default with an upgrade path to revocable
  server-side sessions.
- **Negative**: Vue app must be served same-origin by the BFF (`asr-frontend`, which Quinoa
  makes the natural arrangement); CSRF discipline required if any endpoint relaxes
  `SameSite=Strict` to `Lax`; logout wiring (RP-initiated logout) to implement.
- **Neutral**: Keycloak client becomes confidential (client secret in server config);
  API-first/machine clients keep using bearer mode unaffected (multi-tenant OIDC config).

## Implementation Plan

1. **Phase 1**: Keycloak confidential client (standard flow, app-origin redirect URIs);
   `quarkus.oidc.application-type=web-app`; encrypted-cookie token state
   (`token-state-manager.encryption-secret` ≥ 32 chars); `token.refresh-expired=true`;
   session cookie attributes as in Amendment 3, item 3; RP-initiated logout endpoint.
2. **Phase 2**: Serve Vue build same-origin (Quinoa or reverse proxy); SPA calls `/api/**`
   with `credentials: 'same-origin'`; CSP + Trusted Types as defense-in-depth (still worth
   having, no longer load-bearing).
3. **Phase 3**: Revisit token-state storage (`quarkus-oidc-db-token-state-manager` /
   Redis) only if active server-side revocation becomes a requirement.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Amendment 1 (2026-08-03, COMP-249): applicant session

*Records decisions [D1] COMP-244 and [D4] COMP-247, graduated from map COMP-243.*

As first written, this ADR described a portal where every page and every API call requires a
login — a register-administrator tool. The onboarding portal added a second audience, the
**applicant**, who must reach the intake form **anonymously** and then return
**authenticated** to their own request. That is an extension of the decision above, not a
competing one: the client shape (confidential `web-app`, Authorization Code + PKCE, no
browser-held token) is unchanged for both audiences.

**1. One `asr-frontend` client, role-distinguished — no separate applicant client.**
The applicant is a logged-in user carrying the realm role `requestor` instead of
`association-admin`; there is no second Keycloak client, no second login flow, and no new
realm wiring. The real authorization boundary sits in `asr-service` and is identical either
way, so a distinct applicant client would buy only nominal blast-radius separation at the cost
of a duplicated client lifecycle — *rejected*. The SPA reads its roles from `MeResource` to
pick chrome and routes, never as an authorization boundary.

> **Scope note ([ADR-00033](00033-split-admin-and-participant-portals-and-realms.md),
> 2026-09-24).** This rejection was evaluated for applicant vs. admin *inside one realm* and
> stands on those terms. It does not extend to the admin-vs-participant boundary: ADR-00033
> (COMP-951) does add a second Keycloak client/realm/login flow, one per portal, with the
> applicant journey staying together with the participant journey in the Participant Realm.

**2. Anonymous intake traverses a SEPARATE, explicitly anonymous proxy — intake paths only.**
The public intake endpoints — `POST /api/v1/onboarding/<association>-{nl,de,be}` and the country-keyed
route lookup `GET /api/v1/onboarding/intake` at the BFF edge, relayed to the
`/v1/onboarding/…` paths `asr-service` itself permits — are handled by a dedicated
`@PermitAll` resource (`AnonymousIntakeProxyResource`) that forwards with **no bearer, ever**
and never touches `SecurityIdentity`. The token-bearing `/api/v1/*` proxy (`ApiProxyResource`)
is left literally invariant: always authenticated, always attaching the session token. A single
proxy branching its auth behaviour on path or token-presence was *rejected* as a footgun —
permit-list drift or a token-presence bug could attach a session token to a public path. Two
resources make that class of bug structurally impossible, because there is no token code on
the anonymous path at all. The anonymous allow-list is per-path and per-method, mirroring the
one `asr-service` enforces on the same endpoints. Note that the anonymous resource owns the
**longer** path literal and therefore shadows the token-bearing catch-all beneath it: the
applicant's authenticated edit traffic, which shares the `/api/v1/onboarding` prefix, needs a
third same-prefix `@Authenticated` resource (`OnboardingEditProxyResource`) declaring exactly
those methods, rather than any widening of the anonymous surface.

**3. The BFF's HTTP layer stays coarse `authenticated`; role and ownership authz stay in
`asr-service`.** On authenticated paths the edge policy is a single `authenticated` — any
logged-in user — and `asr-service` enforces the role map plus the subject-owner check
(`actor.sub() == request.applicantUserId`). This is forced as much as chosen: the same path
serves both audiences with different behaviour (`GET /v1/onboarding-requests/{id}` is allowed
for `association-admin` and `requestor`, but the requestor sees only their own), so edge
role-gating cannot split them without re-encoding the backend's role map at the edge and
drifting from it. Edge role-gating as defence-in-depth was *rejected* on those grounds — the
edit proxy named above is likewise only `@Authenticated`; its requestor scoping lives in
`asr-service` like everyone else's. The applicant's own space (`/my-requests`) is nevertheless
`authenticated` at the HTTP layer, because the SPA fallback would otherwise serve those routes
publicly and the "log in" navigation would merely reload an anonymous page — only a
server-side redirect to Keycloak turns it into a login.

**4. Interactive step-up runs in the BFF as a second named tenant.** This ADR was silent on
Keycloak Application-Initiated Actions, which the demo drove from a browser Keycloak client
that no longer exists here. The eHerkenning control proof is one deployment-specific example
of the generic BFF step-up boundary described by this decision. That proof
([ADR-00014](00014-claim-verification-provider-seam-and-eherkenning.md)) therefore relocates
into the BFF as a **dedicated `link` OIDC tenant** that reuses the same confidential client id
and secret, adds the `kc_action` AIA as a static authorization-request parameter, and gets its
own callback path and a session cookie scoped to that path. Quarkus performs the authorize
redirect and the code exchange; the resulting realm-signed access token is forwarded to
`asr-service` server-side and discarded, and only an outcome flag reaches the SPA. The browser
still never holds a token, and — because the step-up session cookie is path-scoped — the
brokered claims never enter the main portal session. Re-authenticating the *main* session with
the AIA was *rejected*: it would leave the brokered claims riding the portal's own token for
its lifetime. Hand-rolling the authorize redirect or the token exchange is explicitly not
needed; a named tenant with static extra-params does it natively.

### Consequences of this amendment
- **Positive**: the anonymous surface is a small, explicit, auditable allow-list rather than a
  behaviour of the authenticated proxy; adding an audience cost no new Keycloak client.
- **Negative**: **authentication becomes lazy for the whole BFF** —
  `quarkus.http.auth.proactive=false` is set globally, because the named step-up tenant must be
  selected per request and a single proactively-resolved tenant prevents that. It is a global
  change to the auth mode of an app whose other paths did not ask for it, so the authenticated
  proxy, the anonymous intake proxy and every HTTP permission policy must be held in place by
  tests rather than by the framework's default. The three proxy resources sharing one path
  prefix are load-bearing in the same way: their relative specificity decides which one answers,
  and is likewise test-pinned.
- **Neutral**: the applicant flow depends on Keycloak realm configuration this ADR does not
  own — the protocol mappers that emit the brokered claims, and the account role the AIA
  requires.

## Amendment 2 (2026-09-14, COMP-595): graceful session probe at /api/me (HTTP 204)

Unauthenticated visitors opening the portal trigger `GET /api/me` via the SPA's account and auth
stores to detect whether a session already exists. Previously, `MeResource` was `@Authenticated`
and Quarkus OIDC's `java-script-auto-redirect=false` answered unauthenticated calls carrying
`X-Requested-With: JavaScript` with HTTP `499`. While the SPA handled `499` cleanly without crashing,
browser developer tools inevitably logged a red network error (`status 499`) on every initial visit
to public pages.

**1. `/api/me` is a graceful probe answering HTTP 204 when unauthenticated.**
`MeResource` replaces `@Authenticated` with `@PermitAll`. When `SecurityIdentity.isAnonymous()` is
true, it answers `204 No Content` rather than rejecting the call. An authenticated caller continues to
receive `200 OK` with the `CurrentUser` JSON payload.

**2. Explicit HTTP permit policy for `/api/me`.**
The BFF's HTTP security configuration overrides the coarse `quarkus.http.auth.permission.api.paths=/api/*`
rule by declaring `quarkus.http.auth.permission.api-me.paths=/api/me` with `policy=permit` and `methods=GET`,
allowing the unauthenticated probe to reach `MeResource` cleanly without edge rejection.

### Consequences of this amendment
- **Positive**: eliminates spurious HTTP 499 network errors in browser developer tools on
  initial load of public pages; establishes clean HTTP semantics (`204 No Content`) for anonymous session probes.
- **Negative**: none; the endpoint exposes no sensitive information when unauthenticated and only returns
  the caller's own identity when a valid session cookie is present.
- **Neutral**: the SPA's `fetchCurrentUser()` treats `204` as `'unauthenticated'`.

## Amendment 3 (2026-10-13, COMP-1487): no `__Host-` prefix on the session cookie

Option 1 and Phase 1 promised a `__Host-`-prefixed session cookie. Neither BFF has one, and this
amendment drops the prefix rather than building it.

**1. Quarkus OIDC cannot name the session cookie.** In `quarkus-oidc` 3.36 the name is fixed:
`OidcUtils.getSessionCookieName()` returns `q_session`, plus `_<tenant>` for a named tenant and
`_<tenant>_<suffix>` once `cookie-suffix` is set — the admin portal's cookie is
`q_session_Default_admin`. `cookie-suffix` is the only knob; there is no name or prefix property.
A custom `TokenStateManager` does not help: it produces the cookie's *value*, not its name. And
the name prefix is load-bearing, because Quarkus resolves a request's tenant by looking for a
cookie whose name starts with `q_session`.

**2. A cookie-renaming filter is *rejected*.** The only way to get `__Host-` today is a filter
that renames `Set-Cookie` on the way out and the request cookies on the way in — for the session
cookie, its `_chunk_N` parts and its logout expiry, in both BFFs. That is a hand-written layer
around the framework's session handling, and it would also have to keep our `LogoutResource`
and `LinkStepUpLogoutCookies`, which match on the `q_session` names, in step. The protection it
buys does not justify owning that layer. The step-up tenant's cookie could not take the prefix
anyway: it is scoped to `Path=/link` (Amendment 1, decision 4), and `__Host-` requires `Path=/`.

**3. What the session cookie still guarantees.** The main session cookie carries the attributes
`__Host-` would require, set by the BFF rather than enforced by the browser:
- **`Secure`** wherever the portal is served over TLS. Quarkus sets it when it sees the request
  as TLS. Behind the ingress, it sees the forwarded scheme only because the deployment manifests
  set `QUARKUS_HTTP_PROXY_PROXY_ADDRESS_FORWARDING=true`. Neither `application.properties` sets
  it, nor `quarkus.oidc.authentication.cookie-force-secure`, which would make `Secure`
  unconditional. Local dev on plain-HTTP `localhost` gets no `Secure`.
- **No `Domain`** (no `cookie-domain` is set), so the browser sends it only to the host that set
  it, and **`Path=/`** (the default `cookie-path`).
- **`HttpOnly`** and **`SameSite=Strict`**, as decided above — `Lax` on the participant portal since
  Amendment 4.

### Consequences of this amendment
- **Positive**: the BFFs keep Quarkus' own session-cookie handling; there is no hand-written
  renaming layer to keep in step with it across upgrades.
- **Negative**: the browser does not stop a sibling host from setting a cookie with the same
  name. Any host under the same parent domain — on preview, every `*.preview.<association-domain>`
  host — can set a `q_session` cookie with `Domain=preview.<association-domain>`. It cannot forge one,
  because the cookie is encrypted with the BFF's secret. It can plant a valid session it got by
  logging in itself, so the victim acts inside the attacker's account (login CSRF). This is
  accepted while every host under the portals' parent domain is one we run.
- **Neutral**: revisit when a host we do not control shares the portals' parent domain, or when
  Quarkus OIDC makes the session cookie name configurable — the main session can then take the
  prefix without a renaming layer.

## Amendment 4 (2026-11-16, COMP-2291): the participant portal's session cookie is `SameSite=Lax`

Option 1 chose a `SameSite=Strict` session cookie. This amendment makes the participant portal's session cookie
`SameSite=Lax`. The admin portal stays `Strict`. The full analysis, the rejected options and the evidence are in
[TDR-CORE-0095](tdr/TDR-CORE-0095-participant-session-cookie-samesite-lax.md).

**1. Strict breaks a login brokered through an external identity provider.** An eHerkenning login starts on
the user's eHerkenning service and returns through Signicat and Keycloak to the BFF by redirects alone. The
browser treats the whole chain as one cross-site navigation and withholds a `Strict` cookie on every hop, even
on the portal's own host. The BFF sets `q_session` on the callback, does not receive it on the very next
redirect, and starts a new code flow; Keycloak's SSO session answers silently, and the browser loops until
"too many redirects". This hits the main login and the eHerkenning step-up (Amendment 1) alike. It does not show
on dev, whose eHerkenning simulator is on the portal's own site.

**2. The admin portal keeps `Strict`.** Its realm brokers no external identity provider (ADR-00033), so its
logins always finish on a Keycloak form on the same site. If it ever brokers one, it needs this amendment too.

**3. CSRF discipline, as Consequences required.** The Consequences above make CSRF discipline a condition of
relaxing `Strict` to `Lax`. `Lax` still withholds the cookie from cross-site `POST`, `PUT`, `PATCH` and `DELETE`,
fetch/XHR, iframes and subresources, and `CrossSiteRequestFilter` refuses cross-site unsafe methods regardless.
What newly carries the session is a cross-site top-level `GET`.

### Consequences of this amendment
- **Positive**: eHerkenning logins and step-ups through the real broker complete.
- **Negative**: another site can send the user's browser to a participant-portal URL with the session attached.
  The one effect that matters is a forced logout via `GET /logout`; it is to be fixed at `/logout` itself. An
  `/api/**` response or an authenticated page opened this way renders in the user's own tab, where the
  attacking site cannot read it.
- **Neutral**: the cookie's other attributes (Amendment 3, item 3) are unchanged, and sibling `*.<association-domain>`
  hosts were already same-site under `Strict`.

## Related Documents

- Research note (primary-source survey, all claims cited):
  `spa-auth-bff-vs-browser-jwt-2026.md` (in the former monorepo)
- IETF OAuth 2.0 for Browser-Based Apps (IESG-approved BCP):
  <https://datatracker.ietf.org/doc/html/draft-ietf-oauth-browser-based-apps>
- RFC 9700 — Best Current Practice for OAuth 2.0 Security:
  <https://datatracker.ietf.org/doc/html/rfc9700>
- Quarkus OIDC code-flow guide (web-app mode, TokenStateManager):
  <https://quarkus.io/guides/security-oidc-code-flow-authentication>
- OWASP Session Management / HTML5 Security cheat sheets:
  <https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html>,
  <https://cheatsheetseries.owasp.org/cheatsheets/HTML5_Security_Cheat_Sheet.html>
- [ADR-00023](00023-test-strategy.md) — notes the portal frontend stack as an open question;
  this ADR settles the auth part of it.
- [TDR-CORE-0095](tdr/TDR-CORE-0095-participant-session-cookie-samesite-lax.md) — the analysis behind
  Amendment 4.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-16 | Proposed | Initial proposal based on primary-source research note |
| 2026-07-18 | Proposed | Hosting wording aligned with ADR-00028: the BFF is `asr-frontend`, `asr-service` stays `application-type=service` (COMP-238) |
| 2026-08-03 | Proposed | Amendment 1 (COMP-249): applicant session — dual-role single client, a separate anonymous intake proxy, coarse `authenticated` at the edge, and the eHerkenning step-up as a named OIDC tenant (decisions [D1] COMP-244 and [D4] COMP-247) |
| 2026-09-14 | Proposed | Amendment 2 (COMP-595): graceful session probe at /api/me — returns 204 No Content when unauthenticated to prevent browser console 499 errors on public page visits |
| 2026-10-13 | Proposed | Amendment 3 (COMP-1487): no `__Host-` prefix on the session cookie — Quarkus OIDC fixes the cookie name; `Secure`, `Path=/` and no `Domain` stay, and the sibling-host risk is stated |
| 2026-11-16 | Proposed | Amendment 4 (COMP-2291): the participant portal's session cookie is `SameSite=Lax` — `Strict` loops an eHerkenning login brokered through an external IdP; the admin portal stays `Strict` (TDR-CORE-0095) |
