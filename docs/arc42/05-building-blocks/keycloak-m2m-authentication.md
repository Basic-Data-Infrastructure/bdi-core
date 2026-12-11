---
status: Review
lastUpdate: 2026-12-07
---

# Keycloak M2M Authentication — Architecture Documentation

## 1. Introduction and Goals

### Business Context
The Keycloak M2M (Machine-to-Machine) Authentication component provides secure, self-hosted authentication for external organisations and systems to access Association Register APIs without an interactive user login. It lets terminal operators, carriers, logistics portals, and IoT devices authenticate programmatically using the **OAuth 2.0 client-credentials grant**.

In the ASR an M2M client is called a **System** (see the [glossary](../12-glossary/GLOSSARY.md)): a software system operated by a participant, which correlates with exactly one Keycloak client. This document marks what is built (as of 2026-11-14) and what is still target state; unmarked quality targets and deployment options are target state.

> **IdP choice.** Keycloak is the chosen IdP for the entire ASR stack (see [ADR-00002 — Preferred stack](../09-decisions/00002-define-a-preferred-stack.md) and [TDR-CORE-0108 — External IdP federation strategy](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md)). The same Keycloak instance handles user authentication and M2M client-credentials flows. It holds two application realms ([ADR-00033](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md)): the **Participant Realm** `asr-participant` (applicants, participant users, the Keycloak Organizations and every System client) and the **Admin Realm** `asr-admin` (association staff only). Outward federation to Entra ID or a production eHerkenning broker is target state; the only identity provider configured today is the eHerkenning simulator (`eherkenning-sim`).

### Primary Goals
- **Self-hosted independence** — full control over identity infrastructure; no dependency on US-based managed identity providers.
- **Standard M2M authentication** — OAuth 2.0 client-credentials, no custom flows.
- **Multi-organisation support** — the Participant Realm serves all of the association's participants; each System is one confidential client, tied to its participant by the ASR `system` record (Keycloak Organizations hold users, not clients).
- **Fine-grained API authorisation** — scope- and role-based access control. *As built:* one optional scope, `legal_identifiers`, which puts the participant's verified identifiers in the token so that a resource server can decide. Per-data-product scopes and Keycloak Authorization Services are target state and not configured.
- **Audit compliance** — complete audit trail of M2M authentication and API access.

### Quality Goals
- **Security**: RS256 JWT signature validation, token expiration enforcement, JWKS-based key management, HSM-backed signing keys.
- **Performance**: <200ms token issuance, <50ms token validation (with JWKS caching at the consumer).
- **Reliability**: highly available, because every M2M data exchange starts with a token request.
- **Independence**: self-hosted, EU-resident.
- **Scalability**: hundreds of concurrent M2M clients.

### Stakeholders
- **Terminal operators** — accessing container tracking and ETA APIs.
- **Carriers** — updating transport status and arrival information.
- **External portals** — integrating association data into third-party platforms.
- **System administrators** — managing M2M client credentials and access control.

## 2. Architecture Constraints

### Technical
- **OAuth 2.0 client-credentials** — standard grant flow.
- **JWT format** — RS256-signed JSON Web Tokens (JWS).
- **JWKS discovery** — public-key retrieval for distributed token validation.
- **Container deployment** — Keycloak runs as an OCI image with a PostgreSQL backend.

### Regulatory
- **Data sovereignty** — self-hosted infrastructure for full data control.
- **EU residency** — Keycloak instance hosted in an EU region; no cross-border secret material.
- **GDPR** — audit logging and data-protection controls.

### Integration
- **Quarkus compatibility** — every ASR service uses `quarkus-oidc` as resource server against this Keycloak.
- **Coexistence with user authentication** — the Participant Realm hosts both human users (applicants and participant users) and System clients; flows do not interfere. A System client has the password grant switched off, so it can only authenticate as itself.
- **Per-participant mapping** — every System belongs to exactly one participant through `system.participant_id` in the ASR database; the Keycloak client id `system-<system UUID>` leads back to that row.

## 3. Solution Strategy

### Keycloak realm structure

```
Realm: asr-participant            (Participant Realm, ADR-00033)
├── Organizations                 (one per admitted participant, alias participant-<participant UUID>)
│   └── members                   (participant users — no clients)
├── Clients
│   ├── system-<system UUID>      (one per System: confidential, service account on,
│   │                              standard flow and password grant off)
│   ├── asr-frontend              (Participant Portal BFF, ADR-00027)
│   ├── asr-service               (the ASR API as audience)
│   ├── asr-service-admin         (ASR's service account for the Admin REST API)
│   └── external-claims-mapper    (service account for the claims callback)
├── Client scopes
│   ├── legal_identifiers         (optional; external-claims-mapper protocol mapper)
│   └── organization              (optional; Keycloak Organization membership)
└── Realm roles
    └── requestor                 (human users; a System's service account needs none)

Realm: asr-admin                  (Admin Realm — association staff, role association-admin; no Systems)
```

The realm definitions are `asr-participant-realm.json` and `asr-admin-realm.json` (dev; the deployed copies live under `infrastructure/azure-cluster/keycloak/realms/`). The scopes `api.access`, `endpoints.read`, `endpoints.register` and `containers.read` and the roles `participant-admin` / `participant-member` that earlier versions of this document listed were never configured.


### Client-credentials flow

```
1. System → Keycloak: POST /realms/asr-participant/protocol/openid-connect/token
   grant_type=client_credentials
   scope=legal_identifiers
   Basic Auth: client_id : client_secret   (client_id = system-<system UUID>)

2. Keycloak → ASR: GET /v1/participantinfo   (external-claims-mapper callback, only when the
   legal_identifiers scope was requested; headers X-Client-Id, X-Account-Id, X-Scopes)
   ASR → Keycloak: the verified legal-identifier URIs of the System's participant

3. Keycloak → System: access_token (JWT, RS256, 10 min TTL) carrying legal_identifiers

4. System → resource server (a participant's data service): GET <resource>
   Authorization: Bearer <access_token>

5. Resource server:
   - Fetch JWKS from Keycloak (cached)
   - Validate signature (RS256), iss, exp
   - Read legal_identifiers and apply its own access policy
```

Steps 1–3 are built and covered by `KeycloakSystemProvisionerIT`. The identifiers are **not** copied into Keycloak: the mapper asks the ASR at token-mint time ([`ParticipantInfoResource`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/rest/ParticipantInfoResource.java)), so a token always reflects the identifiers verified at that moment. A token requested without the `legal_identifiers` scope carries no such claim.

Steps 4–5 describe the consuming side, which is outside this repository. Note that a System's token is **not accepted by the ASR API itself**: `asr-service` requires the audience `asr-service`, and only the two portal BFF clients and the claims mapper carry it. The ASR API is reached by people through the portals; Systems use their tokens towards other parties. `client_assertion` (JWT client authentication) instead of a client secret is target state.

## 4. Building Block View

### Core components
- **Keycloak realm `asr-participant`** — the Participant Realm, hosting participant users, Organizations and System clients.
- **Service accounts** — one per System client; the participant link is the ASR `system` row, not the Organization.
- **Client scope `legal_identifiers`** — the `external-claims-mapper` protocol mapper (a Keycloak provider jar shipped in the Keycloak image) that fetches the claim from the ASR ([TDR-CORE-0039](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md) for the claim design; the callback replaced the attribute-copy mechanism that TDR describes). Keycloak Authorization Services are not used.
- **JWKS endpoint** — `https://<keycloak>/realms/asr-participant/protocol/openid-connect/certs`.
- **Admin REST API** — for the ASR-fronted client lifecycle (create / suspend / unsuspend / archive), called by the ASR as the service-account client `asr-service-admin` through [`KeycloakSystemProvisioner`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/internal/keycloak/KeycloakSystemProvisioner.java).
- **ASR Systems API** — [`SystemResource`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/rest/SystemResource.java) at `/v1/systems`, the only way a System client is created or changed.

### Supporting components
- **Quarkus `quarkus-oidc` extension** — resource-server validation in `asr-service` (two tenants, one per realm, resolved by issuer) and the web-app flow in both portal BFFs.
- **Audit** — every System lifecycle action (create, update, suspend, unsuspend, archive) writes an ASR audit record, readable at `/v1/systems/{id}/audit-trail`. Shipping Keycloak admin and login events to a central log platform is target state; the realm definitions have event recording switched off.
- **Secret store** — Azure Key Vault holds the client secrets of the ASR's own clients, synced into the cluster by the External Secrets Operator. HSM-backed storage for Keycloak's signing keys is target state; today the realm keys are Keycloak-managed.

## 5. Runtime View

### Token issuance

```mermaid
sequenceDiagram
    participant Client as System (M2M client)
    participant KC as Keycloak
    participant ASR as ASR API (asr-service)

    Client->>KC: POST /token (client_credentials, client_id+secret, scope=legal_identifiers)
    KC->>KC: Authenticate client
    KC->>ASR: GET /v1/participantinfo (external-claims-mapper callback)
    ASR-->>KC: verified legal-identifier URIs of the participant
    KC-->>Client: access_token (JWT, RS256, legal_identifiers claim)
```

### Resource access

The consuming side is outside this repository; the diagram shows the intended use of the token by a participant's data service.

```mermaid
sequenceDiagram
    participant Client as System (M2M client)
    participant API as Resource server (data service)
    participant KC as Keycloak (JWKS)

    Client->>API: GET resource (Bearer JWT)
    API->>KC: GET /protocol/openid-connect/certs (cached)
    KC-->>API: JWKS
    API->>API: Validate signature, iss, exp
    API->>API: Read legal_identifiers claim
    API->>API: Check own access policy against the identifiers
    alt Allowed
        API-->>Client: 200 OK + data
    else Denied
        API-->>Client: 403 Forbidden
    end
```

### Access-token structure (example)

```json
{
  "exp": 1785999432,
  "iat": 1785998832,
  "jti": "trrtcc:107def32-8560-eab0-d052-85ba484e45f2",
  "iss": "https://id.preview.example.org/realms/asr-participant",
  "typ": "Bearer",
  "azp": "system-3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "scope": "legal_identifiers",
  "legal_identifiers": [
    "urn:iso6523:0106:68750110",
    "urn:bdi:legal-id:euid:NLNHR.68750110"
  ]
}
```

The claim design follows [TDR-CORE-0039](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md): `legal_identifiers` is an array of the verified identifier URIs of the System's participant ([ADR-00011](../09-decisions/00011-uri-based-legal-entity-identifier-scheme.md)), present only when that scope is requested. The exact default-claim set (`sub`, `aud`, `acr`, …) depends on the client's default scopes; the example shows the minimum.

A System token carries no `organization` claim — that claim belongs to user tokens, where it is requested with the `organization` scope and carries the participant's `legal_identifiers` as an Organization attribute. Which claims compose the participant context for users, and how a user who belongs to several participants selects one, is the subject of [ADR-00006 — Token Claim Composition](../09-decisions/00006-token-claim-composition.md), which is still Proposed.

## 6. Deployment View

### Example association deployment (Azure)

The following describes the first association's preview and interim dev/tst/acc environments, not a Core deployment requirement:

- **Compute**: Azure Kubernetes Service (AKS), one Keycloak replica, running the project's own image built from `keycloak/docker/Dockerfile` on `quay.io/keycloak/keycloak:26.8.2` (adds the login/email theme and the `external-claims-mapper` provider).
- **Database**: Azure Database for PostgreSQL — Flexible Server (database `keycloak`, private access only).
- **Secret store**: Azure Key Vault, synced by the External Secrets Operator.
- **Ingress**: a Kubernetes Ingress (ingress class `nginx`); preview is served at the association's own `id.preview.` host.
- **Realm configuration**: realm JSON imported at start (`--import-realm`); an import never updates an existing realm. As an association-specific example, one association's own TDR proposes managing these realms with keycloak-config-cli.

*Target:* Managed HSM for signing keys, a WAF-fronted ingress (e.g. Azure Front Door) and more than one replica.

### Cloud-agnostic alternatives

| Component | Azure (reference) | AWS | Self-hosted |
|---|---|---|---|
| Compute | AKS (Kubernetes) | EKS | Kubernetes / Nomad |
| Database | PostgreSQL Flexible Server | RDS for PostgreSQL | Patroni / Crunchy |
| Secret store | Key Vault (Managed HSM as target) | KMS + Secrets Manager | HashiCorp Vault |
| Ingress | Kubernetes Ingress (Front Door as target) | CloudFront + ALB | Traefik / NGINX |

## 7. Security Considerations

- **Client secrets**: generated by Keycloak when the client is created and stored only there; the ASR never persists a secret. Scheduled rotation (90 days target) and `client_assertion` (JWT-bearer) for clients that can hold a private key are target state — there is no rotate operation yet.
- **Grants**: a System client can use `client_credentials` only. The password grant is switched off on every System client, and on every client of the Participant Realm, so no token is minted outside the login flow's MFA.
- **Scopes**: every M2M client is granted the **minimum** scope set needed. As built that is the single optional scope `legal_identifiers`; default-deny per-data-product scopes are target state.
- **Token lifetime**: access tokens 10 minutes (`accessTokenLifespan` 600 in both realms); no refresh tokens for client-credentials clients (per OAuth 2.0).
- **Audience**: `asr-service` accepts only tokens that name it as audience; System tokens do not, so a leaked System secret gives no access to the ASR API.
- **Audit logging**: every System lifecycle action writes an ASR audit record with actor, reason and role. Keycloak event recording for token issuance, and shipping those events to a central log platform with a `participant_id` correlation, is target state.
- **JWKS hardening**: target state — signing keys in an HSM-backed key vault. Today realm keys are Keycloak-managed and rotated through Keycloak's key-management UI.

## 8. Operations

### Provisioning a new System (ASR-fronted)

All System operations go through the ASR ([TDR-CORE-0107](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md)), at `/v1/systems`. Callers are people signed in through a portal: a participant user (realm role `requestor`, own participant only) or an association administrator (`association-admin`, Admin Realm).

1. The caller sends `POST /v1/systems` with the participant, a name and an optional note.
2. The ASR checks ownership and that the participant is not suspended, stores the `system` row and calls the Keycloak Admin REST API with its service account (`asr-service-admin`).
3. Keycloak creates the confidential client `system-<system UUID>` in the Participant Realm — service account on, password grant off, `legal_identifiers` as optional scope — and generates the client secret.
4. The ASR returns the System record **without** the secret.
5. The secret is read with `GET /v1/systems/{id}`, which fetches it from Keycloak on each call; it stays retrievable for as long as the client exists. It is withheld (`clientSecret` null) from a participant's own users while that participant is suspended.
6. The participant distributes the secret to the M2M system through their own secure channel.

### Operations on an existing System

| Operation | Endpoint | Effect in Keycloak |
|---|---|---|
| List / read | `GET /v1/systems`, `GET /v1/systems/{id}` | Reads the client's enabled flag and secret |
| Rename / edit note | `PUT /v1/systems/{id}` | None |
| Suspend | `POST /v1/systems/{id}/suspend` (reason required) | Client disabled — no new tokens ([TDR-CORE-0040](../09-decisions/tdr/TDR-CORE-0040-system-suspension.md)) |
| Unsuspend | `POST /v1/systems/{id}/unsuspend` | Client enabled again |
| Archive | `DELETE /v1/systems/{id}` (reason required) | Client deleted; terminal, there is no unarchive ([TDR-CORE-0052](../09-decisions/tdr/TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md)) |
| Audit trail | `GET /v1/systems/{id}/audit-trail` | None |

A System's status (`ACTIVE`, `SUSPENDED`, `ARCHIVED`) is read from its Keycloak client, not stored in the ASR: a disabled client is suspended, a missing client is archived. Suspending a participant suspends all its Systems.

After a suspend or archive, tokens already issued remain valid until they expire (at most 10 minutes).

### Rotating a client secret (target — not built)

There is no rotate operation. The intended contract is a rotate call that returns a new secret, valid immediately, with the previous secret invalidated after a grace period to allow rolling deploys. Until then, a leaked secret is handled by suspending or archiving the System and creating a new one.

### Error contract

M2M error responses follow RFC 9457 (Problem Details), consistent with the [coding standards](../08-crosscutting/bdi-coding-standards.md). The contract below is the **target** for resource servers that accept System tokens; no such resource server exists in this repository, and the `https://schemas.example.org/problems/…` type URIs and the `containers.read` scope in the examples are illustrative. The ASR API's own problem responses use `about:blank` or `urn:asr:problem:<slug>` types. The three authentication/authorisation failures a client must handle:

**401 — authentication failed.** Returned with a `WWW-Authenticate: Bearer` header per OAuth 2.0. Causes: expired token, invalid RS256 signature, issuer mismatch (`iss`), or a malformed `Authorization` header. Action: request a new access token; if it persists, verify the configured issuer matches the token.

```json
{
  "type": "https://schemas.example.org/problems/unauthorized",
  "title": "Unauthorized",
  "status": 401,
  "detail": "Invalid or expired token"
}
```

**403 — insufficient scope.** The token is valid but lacks a required scope or role. Scope names are case-sensitive and must match exactly. Action: grant the missing scope to the client in Keycloak.

```json
{
  "type": "https://schemas.example.org/problems/insufficient-scope",
  "title": "Insufficient scope",
  "status": 403,
  "detail": "Missing required scope: containers.read",
  "required_scopes": ["containers.read"],
  "missing_scopes": ["containers.read"]
}
```

**403 — client not linked to a participant.** Authentication succeeded but the client cannot be tied to an active ASR participant, so no participant context can be resolved (see [ADR-00003](../09-decisions/00003-separate-users-and-participants.md)). With the as-built token this shows as a token without `legal_identifiers`. Action: check the System and its participant in the ASR.

```json
{
  "type": "https://schemas.example.org/problems/participant-not-mapped",
  "title": "Participant not mapped",
  "status": 403,
  "detail": "No active ASR participant is linked to this client"
}
```

### Troubleshooting

| Symptom | Likely cause | Check |
|---|---|---|
| 401 "issuer mismatch" | Configured OIDC issuer ≠ token `iss` | Confirm `quarkus.oidc.auth-server-url` resolves to `https://<keycloak>/realms/asr-participant`; no trailing slash. |
| 401 "JWKS fetch failed" | API cannot reach Keycloak certs endpoint | Network/egress to `/realms/asr-participant/protocol/openid-connect/certs`; no firewall block on outbound HTTPS. |
| Token has no `legal_identifiers` | Scope not requested, or the participant has no verified identifier | Request `scope=legal_identifiers`; check the participant's identifiers in the ASR. The mapper is configured not to fail token issuance when the callback fails, so also check that Keycloak can reach the ASR's `/v1/participantinfo`. |
| Token endpoint refuses the client | System suspended (client disabled) or archived (client deleted) | Read the System's status at `GET /v1/systems/{id}`. |
| 403 after successful auth | Resource server policy rejects the identifiers | Compare the token's `legal_identifiers` with the resource server's accepted identifiers; verify the participant is active. |
| 403 "missing scope" | Scope/role not assigned, or case mismatch | Token `scope` / `realm_access.roles` contains the exact (case-sensitive) value; re-issue token after granting. |

## 9. Quality Requirements

| Quality | Target |
|---|---|
| Token issuance latency | <200ms (P95) |
| Token validation latency | <50ms (P95) with JWKS cached |
| Audit completeness | 100% of token issuance and admin actions logged |
| Secret rotation cadence | ≤90 days |

## 10. Risks and Technical Debt

| Risk | Mitigation |
|---|---|
| Compromise of the Keycloak admin service account → full realm takeover | Least-privilege service-account role; secrets in HSM-backed store; quarterly access review. |
| Stolen client secret used elsewhere | Short token TTL; per-client audit; offer `client_assertion` (JWT-bearer) for high-value M2M flows. |
| JWKS cache TTL too long → revoked keys still accepted | Standard JWKS cache TTL of 10 minutes at consumers; emergency JWKS push via cache invalidation event. |
| Keycloak Admin API list calls are capped (≈100 organisations, 100 members, 1000 admin events per call) | Add pagination before scaling past these thresholds; log a truncation warning when a cap is hit. |
| Provisioning is best-effort compensation, not a durable saga (no idempotency keys, no retry/backoff on Admin API calls, no drift reconciliation) | Acceptable at current volume; track as TD — add idempotency keys, a retry/backoff wrapper, and a periodic Keycloak↔ASR reconciliation job when volume grows. |

## 11. Related Documents

- [ADR-00002 — Define a preferred stack](../09-decisions/00002-define-a-preferred-stack.md)
- [ADR-00003 — Separate users and participants](../09-decisions/00003-separate-users-and-participants.md)
- [ADR-00006 — Token Claim Composition](../09-decisions/00006-token-claim-composition.md)
- [TDR-CORE-0107 — Identity Mutation Proxy](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md)
- [TDR-CORE-0108 — External IdP Federation Strategy](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md)
- [Centralised Authentication](centralized-authentication.md)
- [ADR-00011 — URI-based legal entity identifier scheme](../09-decisions/00011-uri-based-legal-entity-identifier-scheme.md)
- [ADR-00033 — Split admin and participant portals and realms](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md)
- [TDR-CORE-0039 — Keycloak `legal_identifiers` claim](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md), [TDR-CORE-0040 — System suspension](../09-decisions/tdr/TDR-CORE-0040-system-suspension.md), [TDR-CORE-0052 — Keycloak is ground truth for a System's archived state](../09-decisions/tdr/TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md)
- ASR Data Model — As-Built ERD — the ASR-side `system` row links to the Keycloak client by ID (`keycloak_client_id`); the secret stays in Keycloak.
- Keycloak documentation: <https://www.keycloak.org/documentation>
