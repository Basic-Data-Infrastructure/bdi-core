---
status: Published
lastUpdate: 2026-11-14
---

# Centralised Authentication — Architecture Documentation

## 1. Introduction and Goals

### Business Context
The Centralised Authentication component provides the OAuth / OIDC server used by the Association Register. It issues OAuth client credentials for M2M flows and signs the access tokens that data providers validate locally. The 2026 architecture has a **single shared authentication layer**; there is no separate authentication service per association domain.

### Implementation status (as of 2026-11-14)

This document describes the **target** component. The table describes one association's assembly as an example of what runs today and its target; its realm configuration, production eHerkenning choice and deployment targets are not requirements for every association. Everything not listed as built — in particular the quality targets, the multi-region deployment and the HSM — is target state.

| Aspect | As built | Target (rest of this document) |
|---|---|---|
| OAuth / OIDC server | One self-hosted Keycloak 26.8 instance | Same |
| Realms | Two application realms on that instance ([ADR-00033](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md), Proposed but implemented): the **Participant Realm** `asr-participant` (applicants, participant users, Keycloak Organizations, System clients) and the **Admin Realm** `asr-admin` (association staff, role `association-admin`). No SSO between them. The Participant Realm was renamed from `quarkus`. | — |
| Human sign-in | Authorization Code + PKCE through a backend-for-frontend per portal ([ADR-00027](../09-decisions/00027-frontend-auth-bff-via-quarkus-oidc.md)): client `asr-frontend` (Participant Portal) and `asr-admin-portal` (Admin Portal). No token reaches the browser. In the reference association both realms use the email address as username; that is the association's own decision. | Same |
| M2M | Client-credentials for **Systems**, provisioned through the ASR — see [Keycloak M2M Authentication](keycloak-m2m-authentication.md) | Same, plus secret rotation |
| Token for data providers | A Keycloak access token (JWT, RS256, 10 minutes) with the claim `legal_identifiers` — the participant's verified identifier URIs — when that scope is requested ([TDR-CORE-0039](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md)) | Same |
| ASR API as resource server | `asr-service` accepts bearer tokens from both realms (one `quarkus-oidc` tenant per realm, resolved by issuer), requires the audience `asr-service`, and honours `association-admin` only from the Admin Realm | Same |
| eHerkenning | A simulator realm (`eherkenning-sim`) brokered into the Participant Realm for step-up | A production eHerkenning broker ([TDR-CORE-0108](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md), [ADR-00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md)) |
| Key material | Keycloak-managed realm keys; client secrets in Azure Key Vault | HSM-backed key vault |
| Webhooks, API gateway, anomaly detection | Not built | As described |
| Deployment | One replica on AKS in West Europe; preview issuer `https://id.preview.<association-domain>/realms/<realm>` | Multi-region, highly available |

### Primary Goals
- **Unified authentication** — one OAuth / OIDC server for all of the association's participants and their systems.
- **Token issuance** — signed access tokens that carry the participant's verified identifiers and that every data provider can validate on its own.
- **EU data compliance** — full GDPR alignment; EU-resident infrastructure and key material.
- **High availability** — reliable authentication for critical trade operations.
- **Standards compliance** — OAuth 2.0 (client credentials), OpenID Connect, JWS RS256.

### Quality Goals
- **Security** — robust signing, JWKS-based key distribution, HSM-backed private keys.
- **Performance** — <200ms token issuance, <100ms token validation.
- **Reliability** — highly available, because every data exchange depends on it.
- **Compliance** — EU data residency, GDPR.
- **Scalability** — thousands of concurrent authentication requests.

### Stakeholders
- **Participants** — organisations consuming or providing data.
- **Association administrators** — managing onboarding and OAuth client lifecycle.
- **Data providers** — validating access tokens before releasing data.
- **EU regulatory bodies** — ensuring compliance with data-protection regulations.

## 2. Architecture Constraints

### Technical
- **OAuth 2.0** — full client-credentials support; OIDC where human authentication is involved.
- **EU data residency** — all authentication data inside EU jurisdiction.
- **JWS** — JWT signing with RS256 minimum.
- **High availability** — multi-region deployment within the EU.

### Regulatory
- **GDPR** — data protection.
- **eIDAS** — compatible with eHerkenning for authorised-representative login.
- **Audit** — complete audit trail.

### Integration
- **Single OAuth server** — serves the association's entire ASR estate; no per-domain split.
- **Webhook support** — events for OAuth-client lifecycle.

## 3. System Scope and Context

### Technical Context
- **Upstream**: KvK, KBO, VIES, GLEIF, eHerkenning.
- **Downstream**: the Association Register and every data provider that validates access tokens.
- **Integration points**: JWKS endpoint, OAuth APIs, webhook receivers, audit pipeline.

## 4. Solution Strategy

### Key Decisions
- **Self-hosted OAuth server** — Keycloak is the chosen IdP (see [ADR-00002](../09-decisions/00002-define-a-preferred-stack.md)).
- **EU-first design** — all services and data storage within EU boundaries.
- **Standards-based integration** — OAuth 2.0, OpenID Connect, JWS RS256.

### Technology choice

**Keycloak (self-hosted)** is the chosen IdP — see [ADR-00002](../09-decisions/00002-define-a-preferred-stack.md). The detailed M2M integration is described in [Keycloak M2M Authentication](keycloak-m2m-authentication.md); per-participant federation (Entra ID, eHerkenning, local) is decided in [TDR-CORE-0108](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md).

Target: key material lives in an HSM-backed key vault (e.g. Azure Key Vault Managed HSM, AWS KMS Managed HSM, or HashiCorp Vault). Today the realm signing keys are managed by Keycloak itself.

## 5. Building Block View

### Core Components
- **OAuth provider** — authentication and authorisation server.
- **Claims mapper** — adds the participant's verified identifiers to the access token when it is minted, by calling back into the ASR.
- **Key management** — cryptographic key storage and rotation.
- **Admin interface** — administration of users and OAuth clients.
- **JWKS endpoint** — public-key discovery for token validation.

### Integration Components
- **API gateway** — rate limiting, monitoring, API management.
- **Webhook service** — events for OAuth-client lifecycle.
- **Audit service** — logging for compliance and security monitoring.
- **Identity federation** — integration with eHerkenning and eIDAS.

### Security Components
- **Certificate management** — X.509 lifecycle.
- **MFA** — for administrative access.
- **Rate limiting** — protection against authentication attacks.
- **Anomaly detection** — suspicious authentication patterns.

## 6. Runtime View

### Token Issuance (M2M, client credentials)

A participant's System obtains its access token with the client-credentials grant; the full flow and an [access-token example](keycloak-m2m-authentication.md#access-token-structure-example) are in [Keycloak M2M Authentication](keycloak-m2m-authentication.md).

```
Consumer System → OAuth server: POST /realms/asr-participant/protocol/openid-connect/token (client_credentials)
OAuth server → ASR: /v1/participantinfo (resolve the participant's verified identifiers)
OAuth server → Consumer System: access_token (JWT, RS256, 10 minutes, claim legal_identifiers)
```

### Token Validation (at the data provider)
```
Provider → JWKS endpoint: GET /realms/<realm>/protocol/openid-connect/certs (cached)
JWKS endpoint → Provider: public keys
Provider → Provider: verify signature, claims, expiry
Provider → Audit service: log validation result
```

### Token validation checklist (data service provider)

A provider validates every incoming access token in this order; reject on the first failure:

1. **Signature** — valid against the JWKS public keys of the issuing realm → 401 on failure.
2. **Expiry** — `exp` is in the future (allow ~30s clock skew) → 401.
3. **Issuer** — `iss` equals the expected issuer, the Participant Realm → 401.
4. **Audience** — `aud` contains the provider's own client ID → 403. **Critical:** without this check, a token minted for another API would be accepted here. *As built, a System's token carries no provider-specific audience, so a data provider cannot apply this check yet; the ASR API does apply it for its own audience `asr-service`.*
5. **Organisation** — read the participant identity from the token for local business rules (as built: the `legal_identifiers` claim).

Operational rules: cache JWKS and refresh on an unknown `kid`; reject `alg: none`; never log raw tokens (log the `jti` for traceability).

### Integration Patterns
- **OAuth 2.0 client-credentials flow** — M2M.
- **JWT bearer pattern** — stateless authentication with cryptographic verification.
- **JWKS discovery** — automated public-key distribution.
- **Webhook notifications** — event-driven updates for OAuth-client lifecycle.

## 7. Deployment View

### EU Deployment
- **Primary region**: EU-West (Frankfurt or Amsterdam). As built: Azure West Europe, a single region.
- **Secondary region**: EU-Central (Dublin or Paris) for disaster recovery — target, not provisioned.
- **Data residency**: all authentication data inside EU boundaries.

### Scaling Strategy
- **Horizontal scaling** — multiple OAuth server instances behind a load balancer.
- **Database scaling** — read replicas for token validation, master for token issuance.
- **Caching** — JWKS cache at the consumer and provider edge.

## 8. Cross-cutting Concepts

### Security Patterns
- Zero Trust — every request authenticated; no implicit trust.
- Defence in depth — multiple security layers.
- Principle of least privilege.
- Continuous monitoring.

### EU Compliance
- GDPR-compliant data processing.
- Data portability.
- Right to be forgotten.
- Consent management.

### Error Handling
- Graceful degradation if a component fails.
- Circuit breaker for downstream calls.
- Audit preservation for all errors.
- User-facing error messages without exposing system internals.

## 10. Quality Requirements

### Performance
- Token issuance <200ms.
- Token validation <100ms.
- 10,000+ token operations per minute supported.
- JWKS endpoint <50ms.

### Security
- RSA-2048 (or stronger) signing.
- Automated key rotation every 90 days.
- 100% of authentication events logged.

### Compliance
- GDPR-compliant.
- 100% authentication data in the EU.
- Minimum 7 years audit retention.
- SOC 2 Type II (or equivalent) target.

## 11. Risks and Technical Debt

### Current Risks
- **Vendor lock-in** — mitigated by Keycloak's open-source status and the standard OAuth/OIDC protocols (other compliant IdPs could replace it if ever needed).
- **Regulatory change** — privacy and identity rules evolve; design assumes regular review.
- **Single point of failure** — the OAuth server is central by design; multi-region failover mitigates this.
- **Non-EU participants** — handle case by case.

### Technical Debt
- **Token versioning** — no formal versioning strategy yet (see risks register, TD-2).
- **Provider migration playbook** — to be documented.
- **Compliance automation** — some controls are still manual.

### Future Improvements
- Multi-provider support for resilience.
- AI-powered anomaly detection.
- Full eIDAS-2 wallet integration.
- Quantum-safe cryptography readiness.

---

*This document is part of the 2026 scope. Components related to dossier-bound authorisation (the Orchestration Register) are out of scope for 2026 — see the association's roadmap.*
