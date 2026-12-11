# Machine-to-Machine (M2M) Token Architecture

This document specifies OAuth 2.0 token profiles, audience containment, decentralized authorization, and offline verification protocols. These protocols apply to Machine-to-Machine (M2M) communication across the Basic Data Infrastructure (BDI) and Association Register (ASR).

This Core-owned specification defines reusable token contracts. References to ASR, a specific association, realms, or deployment choices illustrate one implementation; downstream adopters can configure those details without creating a Core dependency.

---

## Introduction and Executive Summary

### Document Purpose
This document explains how computer systems in the logistics and transport network communicate securely and automatically. Systems communicate without human interaction through a web browser. This document defines the rules and JSON Web Tokens (**tokens**) that software applications use to:
- Prove their technical identity.
- Identify the organization that they represent.
- Prove their authorized capabilities.

This specification applies to:
- **Data Service Providers** (organizations that publish APIs).
- **Application Developers and IT Integrators** (developers who build software that calls APIs).
- **ASR Platform Developers** (engineers who build trust infrastructure).

---

### Need for Machine-to-Machine (M2M) Tokens
In supply chains, IT systems must exchange data continuously in real time. These systems include Transport Management Systems, Terminal Operating Systems, and Customs platforms. For example, software at a trucking company automatically requests slot availability at a rail terminal or books an intermodal transfer.

To make this automated exchange secure and legally binding across organizations and countries:
1. **The receiver must identify the caller**: When System A calls System B, System B must receive cryptographic proof of the legal company responsible for the call. Verification occurs against official business registers (for example, the Dutch Chamber of Commerce / KvK or German Handelsregister).
2. **Tokens must be target-bound**: When Company A receives a token for Terminal B, Company A cannot use that token at Customs Service C. Keycloak binds the token strictly to the designated target service.
3. **Permissions must follow least privilege**: Software connectors receive only the specific capabilities that they require (for example, reading slot availability without permission to write or cancel bookings).
4. **Verification must be local and fast**: API providers must verify tokens independently in less than 1 millisecond. Providers do not make synchronous network calls to a central server for each incoming request.

---

### Core Token Dimensions
When an automated system calls an API, the system includes a signed JSON Web Token (JWT). The receiving service examines this token to answer three primary questions:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                            THE 3 TOKEN DIMENSIONS                            │
├─────────────────────┬───────────────────────────┬───────────────────────────┤
│ 1. WHO is calling?  │ 2. WHERE is it going?     │ 3. WHAT can it do there?  │
│ (Identity & Context)│ (Target / Containment)    │ (Capability & Action)     │
├─────────────────────┼───────────────────────────┼───────────────────────────┤
│ • Legal Company ID  │ • Target Service Name     │ • Allowed Action Verbs    │
│ • Technical Client  │   (e.g., Rail Booking API)│   (e.g., Read slots only) │
└─────────────────────┴───────────────────────────┴───────────────────────────┘
```

1. **WHO is calling? (Identity and Context)**
   * *Legal Principal*: The verified legal organization responsible for the transaction (for example, *North Sea Logistics B.V.*).
   * *Technical Client*: The software connector or SaaS platform that presents the credentials (for example, *fastlog-tms-01* or *CloudTMS Platform*).
2. **WHERE is it going? (Audience Containment)**
   * *Target Service*: The specific API service for which Keycloak issued the token (for example, *Alpine Rail Slot Booking API*). The token is invalid at other services.
3. **WHAT can it do there? (Functional Scopes)**
   * *Allowed Actions*: The permissions that administrators grant to the connector (for example, `slots:read` to view times, but not `slots:write` to create or modify bookings).

---

### System Roles and Interactions

```
┌───────────────────────────────────────────────────────────────────────────────────────────┐
│                                 HOW THE ROLES INTERACT                                    │
├───────────────────────────────────────────────────────────────────────────────────────────┤
│                                                                                           │
│  [1. Consuming IT / App Devs]         [2. ASR Platform & Trust]     [3. Data Service Providers]   │
│  (e.g., North Sea Logistics)          (Association Register & IdP)  (e.g., AlpenTrans Rail)       │
│                                                                                           │
│   • Sets up software connectors        • Verifies legal identities   • Publishes API services &   │
│   • Picks target APIs from catalog     • Stores service catalog        permissions in catalog     │
│   • Requests digital passes (tokens)   • Issues signed digital passes • Validates passes offline  │
│   • Calls APIs with token attached     • Enforces delegation rules   • Serves authorized data     │
│                                                                                           │
│  ───────────────────────────────────────────────────────────────────────────────────────  │
│  [4. Multi-Tenant SaaS Vendors]        [5. Managers & Compliance Auditors]                 │
│  • Cloud platforms acting on behalf   • Review legal agreements, mandate chains, and     │
│    of transport companies with explicit  cryptographic audit trails to ensure compliance │
│    delegation mandates.                                                                   │
└───────────────────────────────────────────────────────────────────────────────────────────┘
```

* **Data Service Providers (API Producers)**: Organizations that publish APIs and data services. Read this document to register services in the ASR catalog, define permission scopes, and verify incoming tokens offline.
* **Application Developers and IT Integrators (API Consumers)**: Developers who build connectors, TMS integrations, and automated scripts. Read this document to request tokens from Keycloak, cache tokens per target service, attach tokens to API calls, and handle error responses.
* **ASR Developers and Trust Operators**: Engineers who build and maintain the Association Register, Identity Providers, and federated trust anchors. Read this document to understand the token schema, Keycloak configuration, and federation rules.
* **Business Managers and Security Auditors**: Persons who review compliance and security governance. Read this document to understand how the architecture ensures data sovereignty, auditability, least-privilege access, and SaaS delegation.

---

## 1. Scope, Architectural Principles, and Example Configuration

### 1.1 Purpose and System Boundaries
This specification defines:
- How computer systems obtain client-credentials access tokens.
- How multi-tenant SaaS platforms act on behalf of participant companies under explicit delegation.
- How API servers verify incoming tokens.

This specification covers **automated background system-to-system connections**. Interactive user sessions (such as web portal logins via eHerkenning, itsme, or username and password) use separate Backend-for-Frontend (BFF) services.

### 1.2 Core Architectural Principles
The architecture follows six core principles:

* **Authority Separation**: Keycloak and ASR have separate responsibilities. Keycloak validates client credentials and signs JSON Web Tokens. The Association Register (ASR) stores verified company registrations, legal identities, service catalogs, and delegation mandates.
* **Audience Containment**: Keycloak binds each token to a target service by using RFC 8707 resource indicators. A token issued for a rail booking service is not valid for a customs or terminal service.
* **Verified Legal Identity**: Each token includes verified legal entity identifiers in the `legal_identifiers` claim. The receiving service uses this claim to identify the legal organization responsible for the call.
* **Offline Verification**: The API service verifies the token signature locally by using cached public keys (JWKS). The API service does not call Keycloak or ASR during API requests.
* **Decentralized Authorization**: Consuming organizations assign minimal necessary scopes to their connectors. Data Service Providers evaluate caller identities against internal commercial contracts, quotas, and business rules.
* **Token Minimalism and Privacy by Design (AVG/GDPR O11)**: Tokens contain strictly designed claims required for technical routing and authorization. Default Keycloak session metadata (`clientAddress`, `clientHost`) and redundant fields (`client_id`) are stripped to prevent personal/network data leakage and reduce payload overhead.

### 1.3 Example Configuration and Test Data
This specification uses the following example organizations and systems:

```
┌───────────────────────────────────────────────────────────────────────────────────────────┐
│                          EXAMPLE SETUP & PARTICIPANTS (Example Data Used)                 │
├─────────────────────────────────────────────┬─────────────────────────────────────────────┤
│ ASSOCIATION A: North Sea Data Logistics     │ ASSOCIATION B: Alpine Freight Exchange      │
│ Association (NSDLA)                         │ Association (AFEA)                          │
│ • Identity Provider: `idp.nsdla-federation` │ • Identity Provider: `idp.afea-logistics`   │
│ • Trust Anchor: NSDLA ASR Registry          │ • Trust Anchor: AFEA ASR Registry           │
├─────────────────────────────────────────────┼─────────────────────────────────────────────┤
│ CONSUMER (Participant A - The Caller)       │ PRODUCER (Data Service Provider B)          │
│ • Company: North Sea Logistics B.V.         │ • Company: AlpenTrans Intermodal AG         │
│ • Legal ID: `urn:iso6523:0106:49158372`     │ • Legal ID: `urn:iso6523:0009:DE90001004`   │
│ • IT System / Connector: `fastlog-tms-01`   │ • Data Service: Alpine Rail Slot Booking API│
│                                             │ • Target Service URN:                       │
│                                             │   `urn:bdi:service:alpen-rail`              │
│                                             │ • Published Scopes: `slots:read`,           │
│                                             │   `slots:write`, `status:read`              │
├─────────────────────────────────────────────┴─────────────────────────────────────────────┤
│ 3RD-PARTY SAAS VENDOR (Multi-Tenant Cloud Platform)                                       │
│ • Company: CloudTMS Global Ltd. (Verified Participant: `urn:iso6523:0106:88332211`)       │
│ • Technical Client ID: `cloudtms-multi-tenant-prod` (Acts on behalf of North Sea Logistics)│
└───────────────────────────────────────────────────────────────────────────────────────────┘
```

### 1.4 Operational Roles and Policy Architecture (PAP / PIP / PDP / PEP)
The architecture follows the standard Attribute-Based Access Control (ABAC / XACML / NIST SP 800-162) policy framework, clearly separating administration, information, decision, and enforcement points:

```
┌─────────────────────────────────────────────────────────────────────────────────────────────┐
│                                 1. TOKEN ISSUANCE PHASE (IdP)                               │
├───────────────────┬───────────────────┬───────────────────────────────┬─────────────────────┤
│ PAP (Admin)       │ PIP (Attributes)  │ PDP (Decision)                │ PEP (Enforcement)   │
├───────────────────┼───────────────────┼───────────────────────────────┼─────────────────────┤
│ ASR Web Portal    │ ASR Registry      │ Keycloak Policy Evaluator     │ Keycloak Token      │
│ • Service catalog │ • Verified KvK/LEI│ • Validates client creds      │   Endpoint          │
│ • Scope config    │ • Active status   │ • Checks scope assignments    │ • Returns signed    │
│ • Delegation grant│ • Mandate store   │ • Binds target audience (aud) │   JWT or 400/401    │
└───────────────────┴───────────────────┴───────────────────────────────┴─────────────────────┘

┌─────────────────────────────────────────────────────────────────────────────────────────────┐
│                              2. RESOURCE CONSUMPTION PHASE (API)                            │
├───────────────────┬───────────────────┬───────────────────────────────┬─────────────────────┤
│ PAP (Admin)       │ PIP (Attributes)  │ PDP (Decision)                │ PEP (Enforcement)   │
├───────────────────┼───────────────────┼───────────────────────────────┼─────────────────────┤
│ Provider Back-    │ • Token Claims    │ Policy Engine (OPA / Embedded)│ API Gateway / Filter│
│   office & Portal │   (`legal_ids`,   │ • Validates JWT crypto & `aud`│ • Intercepts HTTP   │
│ • Rate limits     │    `scope`, `exp`)│ • Evaluates scope match       │ • Rejects with      │
│ • SLA & contracts │ • Provider CRM /  │ • Evaluates commercial        │   `WWW-Authenticate`│
│ • Quota policies  │   Contract DB     │   contract & quota eligibility│ • Passes to backend │
└───────────────────┴───────────────────┴───────────────────────────────┴─────────────────────┘
```

Different operational roles interact with these policy points:

* **Consuming Organization IT Administrator (PAP Operator)**: Registers software connectors in the ASR portal. Selects target APIs from the catalog. Assigns scopes to each connector.
* **Consuming Integration Client (PEP Client)**: Requests tokens with client credentials. Caches tokens per target service. Attaches tokens to outbound HTTP requests.
* **Data Service Provider (Resource Server PEP & PDP Operator)**: Publishes service endpoints and scopes in ASR (PAP). Verifies incoming tokens offline at the API Gateway (PEP). Applies fine-grained business authorization via a Policy Engine (PDP) before returning data.
* **Association Registry Operator (PAP / PIP Custodian)**: Governs service catalog namespaces. Maintains verified legal entity records and delegation mandates (PIP). Coordinates cryptographic key rotations. Configures trust between federated associations.
* **Multi-Tenant SaaS Platform**: Operates software infrastructure for multiple logistics companies. Obtains delegated tokens that contain the SaaS technical identity and the customer legal identity.
* **Security and Compliance Auditor**: Verifies legal delegation mandates. Verifies audience containment. Audits transaction logs for compliance.

---

## 2. Architectural Plane Separation

Access management operates in two separate phases: **Administrative Setup** (configuration in the ASR web portal) and **Runtime Execution** (automated protocol execution between software systems).

```
┌─────────────────────────────────────────────────────────────────────────────┐
│ 1. ADMINISTRATIVE SETUP (ASR Portal GUI - PAP & PIP Configuration)          │
├─────────────────────────────────────────────────────────────────────────────┤
│ Step 1 (Provider / PAP): AlpenTrans registers Data Service "Alpen Rail"     │
│                          and publishes capabilities: slots:read, write, etc.│
│                                                                             │
│ Step 2 (Consumer / PAP): North Sea Logistics configures connector           │
│                          "fastlog-tms-01" and assigns target "Alpen Rail".  │
│ • Selects allowed capabilities: [x] slots:read  [ ] slots:write             │
│ • ASR (PIP) persists entitlement policy and provisions IdP client profile.  │
└──────────────────────────────────────┬──────────────────────────────────────┘
                                       │ (Provisions identity and scope policy)
                                       ▼
┌─────────────────────────────────────────────────────────────────────────────┐
│ 2. RUNTIME DATA PLANE (Keycloak PDP & Resource Server PEP/PDP Execution)    │
├─────────────────────────────────────────────────────────────────────────────┤
│ • Client daemon requests token: POST /token to Keycloak IdP (Issuance PDP)  │
│   (client_id=fastlog-tms-01, resource=urn:bdi:service:alpen-rail-slots,    │
│    scope=legal_identifiers slots:read)                                      │
│ • Keycloak PDP evaluates credentials & entitlement, returning signed JWT.   │
│ • Client sends API call: GET /v1/slots with Authorization: Bearer <JWT>     │
│ • Resource Server PEP (Gateway) validates signature, aud, exp, headers.     │
│ • Resource Server PDP (Policy Engine) evaluates scopes & business contracts.│
│ • Backend service returns authorized data.                                  │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 2.1 Key Distinctions
The separation between human administration and machine runtime provides the following guarantees:

1. **Identity Types**:
   * *Administrative Setup*: Human administrators authenticate with official identity systems (such as eHerkenning, itsme, or corporate Single Sign-On).
   * *Runtime Data Plane*: Automated machine clients authenticate with OAuth 2.0 `client_credentials`, mTLS certificates, or Private Key JWTs.
2. **Authoritative Systems (PAP, PIP, PDP)**:
   * *ASR (Association Register)*: Acts as the network **PAP** (authoring service definitions, entitlements, delegation mandates) and **PIP** (storing verified participant registrations and legal identifiers like KvK, KBO, Handelsregister, LEI).
   * *Keycloak*: Acts as the **Token Issuance PDP**, authenticating client software, enforcing entitlement policies, and minting signed JSON Web Tokens.
   * *Data Service Provider Gateway & Engine*: Acts as the **Runtime PEP** (intercepting requests and enforcing protocol rules) and **Runtime PDP** (evaluating business policy and commercial agreements).
3. **Decoupled Offline Verification**:
   * The Resource Server PEP/PDP verifies tokens offline by using cached public keys (JWKS) from Keycloak. The Resource Server does not send synchronous HTTP requests to Keycloak or ASR during high-throughput API calls.

---

## 3. Administrative Setup Operations (The Portal Phase)

Before systems exchange data automatically, administrators configure organizations, register connectors, publish services, and assign permissions in the ASR Portal.

### 3.1 Consuming Organization IT Administration
When an organization configures internal software to call external APIs, the IT administrator performs these steps in the ASR Portal:

1. **Authentication**: Log into the ASR Portal with a verified identity (for example, eHerkenning).
2. **Client Registration**: Register a new software connector (for example, `fastlog-tms-01`). Select the client authentication method (Client Secret, mTLS certificate, or Private Key JWT).
3. **Target Service Selection**: Select the destination API service from the ASR catalog (for example, `urn:bdi:service:alpen-rail-slots`).
4. **Scope Assignment**: Select the scopes that the connector requires:
   * `[x] slots:read` — Read slot availability and bookings (Granted).
   * `[ ] slots:write` — Create and cancel bookings (Not granted).
   * `[x] status:read` — Read operational status telemetry (Granted).
5. **Credential Distribution**: Copy the generated credentials. Configure the credentials and target service URN in the client software.

```
┌─────────────────────────────────────────────────────────────────────────┐
│               PORTAL CONFIGURATION VIEW (LEAST PRIVILEGE)                │
├─────────────────────────────────────────────────────────────────────────┤
│ Client ID: `fastlog-tms-01`                                             │
│ Target Service: `urn:bdi:service:alpen-rail-slots`                      │
│ Allowed Scopes:                                                         │
│   [*] `slots:read`    (Read slot availability and active bookings)      │
│   [ ] `slots:write`   (Create, modify, and delete slot bookings)        │
│   [*] `status:read`   (Read terminal operational telemetry)             │
└─────────────────────────────────────────────────────────────────────────┘
```

### 3.2 Data Service Provider Operations
Data Service Providers publish APIs for other participants. Providers define their services and scopes in the ASR Portal:

1. **Service Registration**: Register service metadata in the ASR catalog. Specify a display name, a canonical Service URN (`urn:bdi:service:alpen-rail-slots`), and OpenAPI documentation URL.
2. **Scope Taxonomy Definition**: Define descriptive scope names and descriptions:
   * `slots:read`: Query active and available rail capacity.
   * `slots:write`: Create, modify, or cancel rail reservations.
   * `status:read`: Query terminal telemetry and gate queues.
3. **Scope Immutability and Versioning**: Published scope names are immutable. When new features require new permissions, add new scope names. If breaking API changes occur, register a new versioned Service URN (for example, `urn:bdi:service:alpen-rail-slots:v2`).

### 3.3 Multi-Tenant SaaS Platform Delegation
Transport companies frequently use third-party cloud applications (such as a multi-tenant Cloud TMS). To permit a SaaS platform to call APIs on behalf of a customer:

1. **Platform Registration**: The SaaS vendor registers as a verified BDI participant (`urn:iso6523:0106:88332211`) and creates technical client `cloudtms-multi-tenant-prod`.
2. **Delegation Mandate Authorization**: The customer company (North Sea Logistics) logs into the ASR Portal and authorizes the SaaS vendor for specific target services.
3. **Mandate Record**: ASR stores the verified delegation mandate linking the Principal Company (`urn:iso6523:0106:49158372`), the SaaS Agent (`urn:iso6523:0106:88332211`), and the Target Service (`urn:bdi:service:alpen-rail-slots`).

### 3.4 Association Registry Administration
Registry operators manage network trust, naming conventions, and security policies:

1. **Namespace Governance**: Enforce standard Service URN syntax (`urn:bdi:service:<service-slug>[:v<n>]`) to ensure unique service identifiers.
2. **Key Lifecycle Management**: Coordinate key rotations for Identity Providers. Ensure public keys overlap in JWKS endpoints for at least 24 hours before activating a new key.
3. **Federation Trust Anchors**: Configure trust relationships between Identity Providers in different associations.
4. **Emergency Revocation**: Suspend compromised organizations or client credentials in ASR to stop Keycloak from issuing new tokens.

### 3.5 Security and Compliance Auditing
Auditors verify that operations follow legal and technical requirements:

1. **Participant Verification**: Confirm that legal entity identifiers in the registry match official business registers (such as KvK, Handelsregister, KBO, and LEI).
2. **Least Privilege Auditing**: Review client permissions to ensure connectors hold only required scopes.
3. **Delegation Mandate Review**: Audit active SaaS delegation records for valid, unexpired customer authorizations.

---

## 4. Token Dimensions and Claims Specification

Each M2M access token is a signed JSON Web Token (JWT) that contains three authorization dimensions:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                            THE 3 TOKEN DIMENSIONS                            │
├─────────────────────┬───────────────────────────┬───────────────────────────┤
│ 1. WHO is calling?  │ 2. WHERE is it going?     │ 3. WHAT can it do there?  │
│ (Identity & Context)│ (Target / Containment)    │ (Capability & Action)     │
├─────────────────────┼───────────────────────────┼───────────────────────────┤
│ `azp`: Client ID    │ `aud`: Audience           │ `scope`: Capabilities     │
│ `legal_identifiers` │ (Data Service URN)        │ (Use-case / Action verbs) │
└─────────────────────┴───────────────────────────┴───────────────────────────┘
```

### 4.1 Dimension 1: Caller Identity and Context (`azp`, `legal_identifiers`)
This dimension specifies the technical caller and the legally responsible organization:
* **Authorized Party (`azp`)**: Identifies the technical software client that presents the credentials (for example, `fastlog-tms-01` or `cloudtms-multi-tenant-prod`).
* **Verified Legal Principal (`legal_identifiers`)**: Contains an array of verified URNs representing the legal organization responsible for the transaction (for example, `urn:iso6523:0106:49158372` for North Sea Logistics B.V.).

### 4.2 Dimension 2: Target Destination and Containment (`aud`)
This dimension binds the token to the target service:
* **Audience Binding (`aud`)**: Identifies the target Resource Server that can accept the token.
* **Standard Protocol Parameter**: The client requests the target service by using RFC 8707 Resource Indicators (`resource=urn:bdi:service:alpen-rail-slots`).
* **Security Containment**: The token is valid only at the designated target service. Other services must reject the token.

### 4.3 Dimension 3: Functional Capabilities (`scope`)
This dimension defines the actions that the client can execute:
* **Capability Verbs**: Action scopes published by the Data Service Provider (for example, `slots:read` or `slots:write`).
* **Identity Trigger Scope**: The scope `legal_identifiers` instructs Keycloak to populate the `legal_identifiers` claim in the token.
* **Relative Scope Namespace**: Because the token contains a specific `aud` value, scope names do not require global prefixes.

### 4.4 Verified Legal Identity Claim (`legal_identifiers`)
The `legal_identifiers` claim contains an array of ISO 6523 and BDI URNs. An organization can carry multiple identifiers across jurisdictions (for example, Dutch KvK, Belgian KBO, German Handelsregister, EU VAT, EORI, or global LEI). The claims `azp` and `sub` identify the technical software client.

*Reference*: [TDR-CORE-0039](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md), [TDR-CORE-0093](../09-decisions/tdr/TDR-CORE-0093-system-token-privacy-and-default-claims-removal.md), and [ADR-00006](../09-decisions/00006-token-claim-composition.md).

### 4.5 Token Minimalism and Allowed Claims Whitelist (Privacy by Design)
To satisfy design principle O11 (prevent personal and network metadata leakage where it does not belong) and minimize payload overhead, token payloads follow a strict **Allowed Claims Whitelist**.

#### 1. Allowed Claims Whitelist
Tokens minted for machine-to-machine system clients contain only the following claims:

| Claim | Type | Presence | Description & Utility |
|---|---|---|---|
| `iss` | `String` (URL) | Mandatory | URL of the Keycloak realm authority signing the token. |
| `sub` | `String` (UUID) | Mandatory | Internal Keycloak client/service account entity identifier. |
| `azp` | `String` | Mandatory | Authorized party client identifier (`system-<uuid>` or technical client ID). |
| `aud` | `String` / `Array` | Conditional / Phase 2+ | Target service URN (RFC 8707 audience containment). |
| `exp` | `Long` (Epoch) | Mandatory | Token expiration timestamp. |
| `iat` | `Long` (Epoch) | Mandatory | Token issuance timestamp. |
| `jti` | `String` (UUID) | Mandatory | Unique token identifier for replay protection. |
| `typ` | `String` | Mandatory | Token type, fixed to `Bearer`. |
| `scope` | `String` | Conditional | Granted scopes (e.g. `legal_identifiers slots:read`). |
| `acr` | `String` | Optional | Authentication context class reference (`0` or `1`). |
| `legal_identifiers` | `List<String>` | Conditional | Verified ISO 6523 and BDI legal entity identifiers (when `legal_identifiers` scope requested). |

#### 2. Prohibited Default Claims
Keycloak's built-in `service_account` client scope attaches default session-note mappers. In accordance with [TDR-CORE-0093](../09-decisions/tdr/TDR-CORE-0093-system-token-privacy-and-default-claims-removal.md), these protocol mappers are stripped from realm configurations:
* ❌ `clientAddress`: Caller IP address (removed — leaks network/personal metadata with zero cryptographic origin binding).
* ❌ `clientHost`: Caller hostname/IP (removed — leaks network metadata).
* ❌ `client_id`: Legacy duplicate of standard `azp` (removed — redundant payload overhead).

### 4.6 Token Claims Reference Matrix
The following table defines the claims in the M2M access token:

| Claim / Parameter | Specification | Example Value | Source & Authority | Definition |
|---|---|---|---|---|
| `azp` | RFC 7519 / OIDC Core | `fastlog-tms-01` (or SaaS ID) | Keycloak Client Record | Technical client or SaaS platform that presents the credentials. |
| `aud` | RFC 7519 / RFC 8707 | `urn:bdi:service:alpen-rail-slots` | RFC 8707 `resource` parameter | Target API service that can accept this token. |
| `legal_identifiers` | BDI / TDR-CORE-0039 (ISO 6523) | `["urn:iso6523:0106:49158372"]` | ASR Verified Registry | Legal organization responsible for the transaction. |
| `scope` | RFC 6749 | `legal_identifiers slots:read` | Client request & ASR policy | Actions and permissions granted to this connector. |
| `sub` | RFC 7519 | Internal UUID | Keycloak Client DB | Unique identifier of the technical client in Keycloak. |
| `iss` | RFC 7519 | `https://idp.nsdla-federation.eu/...` | Keycloak Issuer Config | URL of the Identity Provider that signed this token. |
| `exp` | RFC 7519 | Epoch timestamp (e.g. +5 min) | Keycloak Token Policy | Expiration timestamp after which the token is invalid ($\le 300\text{ s}$). |
| `iat` | RFC 7519 | Epoch timestamp | Keycloak Clock | Timestamp when Keycloak generated the token. |
| `jti` | RFC 7519 | Unique UUID | Keycloak Token Generator | Unique identifier for this token to prevent replay attacks. |
| `typ` | RFC 7519 | `Bearer` | Keycloak Token Generator | Token type identifier. |
| `acr` | RFC 6711 / OIDC Core | `0` | Keycloak Auth Engine | Authentication context class reference. |
| `resource` *(request)* | RFC 8707 | `urn:bdi:service:alpen-rail-slots` | Client Token Request | Target service identifier in the token request. |

---

## 5. Runtime Data Plane Protocols and Procedures

This section provides technical procedures, checklists, and error scenarios for client developers and API providers.

---

### 5.1 Consuming Client Implementation (Guide for Application Developers)

This section explains how client applications obtain tokens from Keycloak, cache tokens, attach tokens to requests, and process responses.

#### 1. Token Acquisition Protocol
Before calling a target API, the client requests an audience-bound token from Keycloak by using OAuth 2.0 `client_credentials`. The client supplies the target service URN in the RFC 8707 `resource` parameter.

##### Token Request:
```bash
curl -X POST "https://idp.nsdla-federation.eu/realms/participant/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=client_credentials" \
  -d "client_id=fastlog-tms-01" \
  -d "client_secret=secure-secret-value" \
  -d "resource=urn:bdi:service:alpen-rail-slots" \
  -d "scope=legal_identifiers slots:read"
```

##### Token Response:
```json
{
  "access_token": "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IjIwMjYtMTAtbnNkbGEifQ...",
  "token_type": "Bearer",
  "expires_in": 300,
  "scope": "legal_identifiers slots:read"
}
```

##### Decoded JWT Payload:
```json
{
  "iss": "https://idp.nsdla-federation.eu/realms/participant",
  "sub": "client-uuid-49158372-fastlog",
  "azp": "fastlog-tms-01",
  "aud": "urn:bdi:service:alpen-rail-slots",
  "scope": "legal_identifiers slots:read",
  "legal_identifiers": [
    "urn:iso6523:0106:49158372"
  ],
  "exp": 1793621100,
  "iat": 1793620800,
  "jti": "b53f6a29-0d1a-4c22-b5e1-95c52c0f6412"
}
```

#### 2. Resource Server Request
The client attaches the token to the `Authorization` header in the HTTP request:
```bash
curl -X GET "https://api.alpentrans-intermodal.com/v1/slots" \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCIsImtpZCI6IjIwMjYtMTAtbnNkbGEifQ..." \
  -H "Accept: application/json"
```

#### 3. Consuming Client Implementation Checklist
Client applications must follow these technical requirements:
* [ ] **Audience-Keyed Token Cache**: Cache tokens in memory by using the `ServiceURN` as the key (`Map<ServiceURN, CachedToken>`). Do not reuse tokens across different destination services.
* [ ] **Pre-Expiration Token Refresh**: Verify token expiration before sending API calls. Request a new token when fewer than 30 seconds remain before `exp`.
* [ ] **Target Resource Indicator**: Include `resource=urn:bdi:service:<service-slug>` (RFC 8707) in every `POST /token` request.
* [ ] **Identity Trigger Scope**: Include `scope=legal_identifiers <functional-scopes>` in token requests to populate the legal identity claim.
* [ ] **Error Handling**:
  * *401 Unauthorized (`invalid_token`)*: Remove the cached token for that target service URN and request a new token.
  * *403 Forbidden (`insufficient_scope`)*: Read the required scope from the `WWW-Authenticate` response header. Notify the administrator to enable that scope in the ASR Portal.

#### 4. Client Error Scenarios and Corrective Actions
* **Insufficient Scope (403 Forbidden)**:
  * *Cause*: The client calls an endpoint without the required scope (for example, calling `POST /v1/slots/book` with only `slots:read`).
  * *Response Header*: `WWW-Authenticate: Bearer error="insufficient_scope", scope="slots:write", error_description="Operation requires write privileges"`
  * *Corrective Action*: The administrator enables `slots:write` for the connector in the ASR Portal.
* **Audience Mismatch (401 Unauthorized)**:
  * *Cause*: The client sends a token issued for Customs (`aud: urn:bdi:service:customs-gateway`) to the Rail Booking API (`urn:bdi:service:alpen-rail-slots`).
  * *Response Header*: `WWW-Authenticate: Bearer error="invalid_token", error_description="Token audience does not match target service"`
  * *Corrective Action*: The client requests a new token with `resource=urn:bdi:service:alpen-rail-slots`.

---

### 5.2 Resource Server Validation Pipeline (Guide for Data Service Providers)

Data Service Providers verify incoming tokens offline by using cached public keys (JWKS). This process avoids external network calls during API requests and cleanly separates the **Policy Enforcement Point (PEP)** from the **Policy Decision Point (PDP)**.

```
┌─────────────────────────────────────────────────────────────────────────────────────────────┐
│                          RESOURCE SERVER VALIDATION ARCHITECTURE                            │
├─────────────────────────────────────────────────┬───────────────────────────────────────────┤
│ PEP LAYER (API Gateway / Reverse Proxy / Filter)│ PDP LAYER (Policy Engine / Domain Backend)│
├─────────────────────────────────────────────────┼───────────────────────────────────────────┤
│ 1. Extract Bearer Token from HTTP Auth Header   │ 5. Evaluate Route Capabilities & Scopes   │
│ 2. Verify Signature against cached JWKS         │ 6. Extract Verified `legal_identifiers`   │
│ 3. Validate Issuer (`iss`) & Lifetime (`exp`)   │ 7. Query Local Contracts & Quotas (PIP)   │
│ 4. Validate Target Audience (`aud`)             │ 8. Render Autonomous Access Decision      │
│ • Enforce RFC 6750 WWW-Authenticate on Error    │ • Authorize Business Transaction          │
└─────────────────────────────────────────────────┴───────────────────────────────────────────┘
```

#### 1. Resource Server Offline Validation Checklist
API gateways (PEP) and policy engines (PDP) must execute these validation steps in sequence:

##### Policy Enforcement Point (PEP - Gateway / Transport Layer):
* [ ] **1. Cryptographic Signature Verification**: Verify the token signature against cached public keys from the trusted Identity Provider JWKS endpoint (`/protocol/openid-connect/certs`).
* [ ] **2. Issuer Validation (`iss`)**: Confirm that `iss` matches a trusted Identity Provider in the federation registry.
* [ ] **3. Audience Validation (`aud`)**: Confirm that `aud` matches the canonical Service URN (`urn:bdi:service:alpen-rail-slots`). If `aud` does not match, return `401 Unauthorized` with `WWW-Authenticate: Bearer error="invalid_token"`.
* [ ] **4. Temporal Validation**: Confirm that current server time is between `nbf`/`iat` and `exp` (allow maximum 60 seconds clock skew). If the token is expired, return `401 Unauthorized` with `WWW-Authenticate: Bearer error="invalid_token"`.

##### Policy Decision Point (PDP - Domain & Contract Layer):
* [ ] **5. Functional Scope Verification**: Confirm that `scope` contains the required scope for the endpoint (for example, `slots:read` for `GET /v1/slots`). If the scope is missing, return `403 Forbidden` with `WWW-Authenticate: Bearer error="insufficient_scope", scope="<required_scope>"`.
* [ ] **6. Legal Identity Extraction (`legal_identifiers`)**: Extract the array of ISO 6523 and BDI URNs from `legal_identifiers`. If this claim is missing, return `401 Unauthorized` with `WWW-Authenticate: Bearer error="invalid_token"`.
* [ ] **7. Local Business Contract Authorization**: Match the verified legal identifier against internal customer records. Verify commercial contracts, credit balances, and rate limits.
* [ ] **8. Mandatory `WWW-Authenticate` Header on Rejection**: Include a standard `WWW-Authenticate: Bearer ...` header (RFC 6750 Section 3) on every `401 Unauthorized` and `403 Forbidden` response.

#### 2. Mandatory `WWW-Authenticate` Header Specification (RFC 6750)
Data Service Providers **must** return standardized `WWW-Authenticate` challenge headers when rejecting requests. This header enables client software and administrators to identify error causes automatically.

```
┌───────────────────────────────────────────────────────────────────────────────────────────┐
│                    DATA SERVICE ERROR RESPONSE MATRIX (RFC 6750)                          │
├──────────────────────┬─────────────┬───────────────────┬──────────────────────────────────┤
│ Error Condition      │ HTTP Status │ RFC 6750 Error    │ Required WWW-Authenticate Header │
├──────────────────────┼─────────────┼───────────────────┼──────────────────────────────────┤
│ Missing Bearer token │ 401         │ (none)            │ `WWW-Authenticate: Bearer`       │
│                      │             │                   │ `  realm="<service_urn>"`        │
├──────────────────────┼─────────────┼───────────────────┼──────────────────────────────────┤
│ Invalid signature /  │ 401         │ `invalid_token`   │ `WWW-Authenticate: Bearer`       │
│ expired / bad issuer │             │                   │ `  error="invalid_token",`       │
│                      │             │                   │ `  error_description="..."`      │
├──────────────────────┼─────────────┼───────────────────┼──────────────────────────────────┤
│ Audience mismatch    │ 401         │ `invalid_token`   │ `WWW-Authenticate: Bearer`       │
│ (wrong service pass) │             │                   │ `  error="invalid_token",`       │
│                      │             │                   │ `  error_description="Token aud  │
│                      │             │                   │    does not match <svc_urn>"`    │
├──────────────────────┼─────────────┼───────────────────┼──────────────────────────────────┤
│ Missing or invalid   │ 401         │ `invalid_token`   │ `WWW-Authenticate: Bearer`       │
│ `legal_identifiers`  │             │                   │ `  error="invalid_token",`       │
│                      │             │                   │ `  error_description="Missing    │
│                      │             │                   │    legal_identifiers claim"`     │
├──────────────────────┼─────────────┼───────────────────┼──────────────────────────────────┤
│ Insufficient scope   │ 403         │ `insufficient_    │ `WWW-Authenticate: Bearer`       │
│ (missing permission) │             │  scope`           │ `  error="insufficient_scope",`  │
│                      │             │                   │ `  scope="<required_scope>",`    │
│                      │             │                   │ `  error_description="..."`      │
└──────────────────────┴─────────────┴───────────────────┴──────────────────────────────────┘
```

##### Implementation Rules for Data Services:
1. **Scope Attribute on 403 Forbidden**: When returning `403 Forbidden`, the Data Service **must** include the attribute `scope="<missing-scope>"`. This informs client software which scope is missing.
2. **Descriptive Error Text**: Provide clear diagnostic text in `error_description` (for example, expired token or audience mismatch).
3. **No Sensitive Data**: Do not include database keys, stack traces, or personal data in error headers.

#### 3. Policy Engine Reference Implementation (Open Policy Agent / Rego)
Data Service Providers can implement the PDP by using an embedded or sidecar policy engine such as **Open Policy Agent (OPA)**. The policy verifies token integrity, audience binding, route capabilities, and customer contract status:

```rego
package bdi.authz

import future.keywords.in

default allow = false
default error_code = "invalid_token"
default error_desc = "Unauthorized"

# Expected Service Audience
canonical_service_urn := "urn:bdi:service:alpen-rail-slots"

# Map of HTTP routes and methods to required BDI scopes
required_scopes := {
    "GET":  {"/v1/slots": "slots:read", "/v1/status": "status:read"},
    "POST": {"/v1/slots/book": "slots:write"}
}

# 1. Decode & Verify JWT Payload (Signature validated against JWKS by Gateway/Envoy)
jwt_payload := payload {
    [_, payload, _] := io.jwt.decode(input.token)
}

# 2. Audience Containment Check
valid_audience {
    jwt_payload.aud == canonical_service_urn
}

# 3. Temporal Validation
valid_time {
    now := time.now_ns() / 1000000000
    jwt_payload.nbf <= now + 60
    jwt_payload.exp >= now - 60
}

# 4. Scope Verification
has_required_scope {
    req_scope := required_scopes[input.method][input.path]
    token_scopes := split(jwt_payload.scope, " ")
    req_scope in token_scopes
}

# 5. Customer Commercial Contract Check (Internal PIP / Local Database)
customer_has_active_contract {
    legal_id := jwt_payload.legal_identifiers[_]
    data.contracts[legal_id].status == "ACTIVE"
}

# Composite Policy Decision
allow {
    valid_audience
    valid_time
    has_required_scope
    customer_has_active_contract
}

# Diagnostic error mapping for WWW-Authenticate headers
error_code = "insufficient_scope" {
    valid_audience
    valid_time
    not has_required_scope
}
```

#### 4. Dynamic PIP Queries vs. Fast Offline Verification
Access evaluation in the BDI ecosystem prioritizes high-throughput, low-latency API interactions:

* **Current Architecture (Fast Offline Verification)**: Resource Servers evaluate authorization strictly using the self-contained claims in the signed JWT and cached JWKS keys. Revocation is governed by the short token lifetime ($\le 300\text{ seconds}$), ensuring total cryptographic autonomy without central network dependencies during transactions.
* **Future Extension (Dynamic PIP Queries)**: For high-value transactions (such as cross-border customs declarations or high-liability cargo transfers), Resource Server PDPs may optionally query ASR endpoints or OAuth 2.0 UserInfo / introspection endpoints dynamically at runtime. This provides real-time revocation checks and dynamic attribute hydration (e.g., real-time accreditation checks), as specified in forthcoming extension profiles.

#### 5. Resource Server Verification Scenarios

##### Scenario A: Successful Request (Valid Token and Scope):
```bash
curl -i -X GET "https://api.alpentrans-intermodal.com/v1/slots" \
  -H "Authorization: Bearer <valid_token_with_aud_and_slots:read>"

# Response:
# HTTP/1.1 200 OK
# Content-Type: application/json
# {"slots": [{"id": "slot-101", "status": "AVAILABLE"}]}
```

##### Scenario B: Rejected Request — Missing Token (401 Unauthorized):
```bash
curl -i -X GET "https://api.alpentrans-intermodal.com/v1/slots"

# Response:
# HTTP/1.1 401 Unauthorized
# WWW-Authenticate: Bearer realm="urn:bdi:service:alpen-rail-slots"
```

##### Scenario C: Rejected Request — Audience Mismatch (401 Unauthorized):
```bash
curl -i -X GET "https://api.alpentrans-intermodal.com/v1/slots" \
  -H "Authorization: Bearer <token_issued_for_customs_gateway>"

# Response:
# HTTP/1.1 401 Unauthorized
# WWW-Authenticate: Bearer error="invalid_token", error_description="Token audience does not match urn:bdi:service:alpen-rail-slots"
```

##### Scenario D: Rejected Request — Insufficient Scope (403 Forbidden):
```bash
curl -i -X POST "https://api.alpentrans-intermodal.com/v1/slots/book" \
  -H "Authorization: Bearer <token_with_only_slots:read>" \
  -H "Content-Type: application/json" \
  -d '{"slot_id": "slot-101"}'

# Response:
# HTTP/1.1 403 Forbidden
# WWW-Authenticate: Bearer error="insufficient_scope", scope="slots:write", error_description="Operation requires write privileges"
```

---

### 5.3 Multi-Tenant SaaS Platform Delegation Runtime

When a logistics company uses a cloud application (such as CloudTMS), the SaaS platform requests delegated tokens. Keycloak combines the SaaS technical identity with the customer legal identity.

```
┌───────────────────────────────────────────────────────────────────────────────────────────┐
│                          3RD-PARTY SAAS DELEGATION ARCHITECTURE                           │
├───────────────────────────────────────────────────────────────────────────────────────────┤
│ 1. RUNTIME DELEGATED TOKEN ISSUANCE                                                       │
│ • SaaS daemon calls Keycloak: `POST /token` with client credentials and                   │
│   represented participant: `represented_participant=urn:iso6523:0106:49158372`           │
│ • Keycloak verifies SaaS credentials and confirms active ASR delegation mandate.          │
│ • Keycloak mints token: `azp: cloudtms-multi-tenant-prod`, `legal_id: North Sea Logistics`│
├───────────────────────────────────────────────────────────────────────────────────────────┤
│ 2. TARGET API VERIFICATION                                                                │
│ • Resource Server validates JWT:                                                          │
│   - `azp` (`cloudtms-multi-tenant-prod`): Connection pooling and transport rate limits.   │
│   - `legal_identifiers` (North Sea Logistics): Tenant authorization and contract checks.  │
└───────────────────────────────────────────────────────────────────────────────────────────┘
```

#### 1. Delegation Token Request Protocol
The SaaS platform requests a token for a represented customer:

##### Delegation Token Request:
```bash
curl -X POST "https://idp.nsdla-federation.eu/realms/participant/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=client_credentials" \
  -d "client_id=cloudtms-multi-tenant-prod" \
  -d "client_secret=saas-master-secret" \
  -d "resource=urn:bdi:service:alpen-rail-slots" \
  -d "represented_participant=urn:iso6523:0106:49158372" \
  -d "scope=legal_identifiers slots:read"
```

##### Resulting Delegated JWT Payload:
```json
{
  "iss": "https://idp.nsdla-federation.eu/realms/participant",
  "azp": "cloudtms-multi-tenant-prod",
  "aud": "urn:bdi:service:alpen-rail-slots",
  "scope": "legal_identifiers slots:read",
  "legal_identifiers": [
    "urn:iso6523:0106:49158372"
  ],
  "exp": 1793621100,
  "iat": 1793620800,
  "jti": "e4a211bc-9912-4c22-b5e1-95c52c0f9988"
}
```

#### 2. Multi-Tenant SaaS Platform Checklist
* [ ] **Separate Identities**: Use `azp` for connection pooling, transport rate limits, and vendor analytics. Use `legal_identifiers` for customer tenant isolation and contract checks.
* [ ] **Compound Cache Key**: Key cached tokens by `(service_urn, represented_participant)` to ensure tokens for different customers remain isolated.

---

### 5.4 Registry Key Rollover and Emergency Revocation

Security keys rotate periodically. Compromised credentials stop immediately.

#### 1. Key Rollover Checklist
* [ ] **Public Key Overlap Window**: Publish current and new signing keys together in the Identity Provider JWKS endpoint (`/protocol/openid-connect/certs`) for at least 24 hours before activating the new key.
* [ ] **Key Identifier (`kid`) Header**: Include the active `kid` in the header of each signed JWT. API servers use this identifier to select the public key.

#### 2. Emergency Revocation Checklist
* [ ] **Immediate Token Halt**: Suspending an organization or revoking client credentials in ASR stops Keycloak from issuing new tokens.
* [ ] **Token Expiration Convergence**: Tokens expire in $\le 300\text{ seconds}$ (5 minutes). Within 5 minutes of revocation, all active tokens expire naturally across distributed servers.

---

### 5.5 Runtime Audit and Non-Repudiation

API providers maintain audit logs for compliance and accountability.

#### 1. Audit Verification Matrix

| Control Objective | Guarantee | Technical Mechanism |
|---|---|---|
| **Audience Containment** | Tokens cannot be used at other services. | RFC 8707 `aud` matches target Service URN. |
| **Legal Entity Non-Repudiation** | Identifies the responsible legal organization. | `legal_identifiers` contains ASR-verified ISO 6523 URN. |
| **Technical Client Accountability** | Identifies the software connector or SaaS platform. | `azp` records registered client ID. |
| **Least Privilege Enforcement** | Client cannot execute unauthorized actions. | `scope` contains only granted permissions. |
| **Temporal Bounding** | Limits exposure duration for intercepted tokens. | Token lifetime ($\text{exp} - \text{iat}$) $\le 300\text{ seconds}$. |
| **Provider Sovereignty** | API provider retains commercial access control. | Resource Server evaluates local customer contracts. |

#### 2. Transaction Log Retention Checklist
API servers record audit logs for every transaction:
* [ ] **Timestamp and Transaction ID**: Record UTC timestamp and unique correlation ID.
* [ ] **Issuer (`iss`) and Key ID (`kid`)**: Record Identity Provider URL and key identifier.
* [ ] **Technical Client (`azp`)**: Record calling client ID.
* [ ] **Audience (`aud`)**: Record target Service URN.
* [ ] **Legal Principal (`legal_id`)**: Record primary legal entity identifier.
* [ ] **Scope and Token ID (`jti`)**: Record granted scopes and unique JWT identifier.
* [ ] **HTTP Method, URI, and Status**: Record endpoint and HTTP status code.

##### Example Audit Log Entry:
```
[2026-11-02T14:30:00Z] [TX-883921] [GET] [/v1/slots]
  iss: "https://idp.nsdla-federation.eu/realms/participant"
  azp: "fastlog-tms-01"
  aud: "urn:bdi:service:alpen-rail-slots"
  legal_id: "urn:iso6523:0106:49158372"
  scope: "slots:read"
  jti: "b53f6a29-0d1a-4c22-b5e1-95c52c0f6412"
  result: "200_OK"
```

---

## 6. Phased Adoption Roadmap and Compatibility

M2M capabilities deploy across five progressive phases:

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                                 PHASED ADOPTION ROADMAP                                │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ PHASE 1: Baseline Legal Identifiers                                                    │
│ • Claims: `iss`, `azp`, `scope: legal_identifiers`, `legal_identifiers` array.         │
│ • Status: Baseline identity established. Lacks target destination containment.         │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ PHASE 2: Audience Containment                                                          │
│ • Claims: Adds `"aud": "urn:bdi:service:<service-id>"`.                                │
│ • Effect: Binds token to target service; eliminates token replay across services.      │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ PHASE 3: Functional Capability Scopes                                                  │
│ • Claims: `scope: "legal_identifiers slots:read"`.                                     │
│ • Effect: Enables client-level least privilege configuration and granular permissions. │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ PHASE 4: Cross-Association Federation                                                  │
│ • Mechanism: Federated client authentication (RFC 7523) / multi-issuer JWKS trustlists.│
│ • Effect: Enables seamless cross-association data exchange without shared credentials. │
├────────────────────────────────────────────────────────────────────────────────────────┤
│ PHASE 5: Multi-Tenant SaaS Delegation                                                  │
│ • Mechanism: SaaS `azp` tracking with represented participant `legal_identifiers`.     │
│ • Effect: Cloud platforms serve multiple participants over single connector accounts.   │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### 6.1 Backwards Compatibility and Transition Analysis

* **Phase 1 to Phase 2 (Target Audience Binding) — Managed Breaking Transition**:
  * *Resource Servers*: Enabling strict audience checks rejects Phase 1 tokens that lack `aud` with `401 Unauthorized`.
  * *Clients*: Clients must add `resource=urn:bdi:service:...` to token requests and cache tokens by `ServiceURN`.
  * *Transition Strategy*: Resource Servers implement a temporary transition window (for example, 90 days) that logs warnings before rejecting tokens.
* **Phase 2 to Phase 3 (Functional Scopes) — Managed Transition**:
  * *Impact*: Resource Servers that check route scopes reject default-scoped tokens with `403 Forbidden`.
  * *Transition Strategy*: Providers publish scope names in OpenAPI specifications and map legacy tokens to default read scopes during migration.
* **Phase 3 to Phase 4 (Cross-Association Federation) — Non-Breaking**:
  * *Impact*: Resource Servers add trusted federated Identity Providers to local trustlists. Existing single-association clients continue operating without changes.
* **Phase 4 to Phase 5 (SaaS Delegation) — Non-Breaking**:
  * *Impact*: Tokens preserve the standard schema (`azp`, `aud`, `legal_identifiers`). Resource Servers process delegated tokens without code modifications.

---

## 7. Implementation and Governance Notes

### 7.1 Keycloak Scope Policy Architecture
Client protocols (`POST /token` with `resource` and `scope`) and JWT schemas remain standard. Keycloak evaluates client service scopes by using one of these options:
1. *Native Client Scopes*: Scopes mapped directly to Keycloak client records.
2. *ASR Policy SPI*: A Keycloak protocol mapper that queries ASR entitlement policies during token generation.

Internal Keycloak configuration does not change the external OAuth 2.0 interface.

### 7.2 Operational Rules
* Always bind access tokens to an explicit target Service URN (`resource=urn:bdi:service:...`). Unbounded tokens are deprecated.
* Published scope identifiers are immutable. Register a new Service URN version for breaking API changes.
* Authorize business data access by using `legal_identifiers`. Use `azp` for connection metering and transport rate limiting.

---

## 8. Standards and Glossary References

Technical definitions align with international standards and project domain glossaries:

* **NIST SP 800-162**: Guide to Attribute Based Access Control (ABAC) Definition and Considerations (PAP, PIP, PDP, PEP Architecture)
* **RFC 6749**: The OAuth 2.0 Authorization Framework
* **RFC 6750**: The OAuth 2.0 Authorization Framework: Bearer Token Usage
* **RFC 7519**: JSON Web Token (JWT)
* **RFC 8707**: Resource Indicators for OAuth 2.0
* **RFC 8693**: OAuth 2.0 Token Exchange
* **ISO 6523**: Information technology — Structure for the identification of organizations and organization parts
* **Open Policy Agent (OPA)**: Declarative Policy Engine and Rego Specification
* **Domain Decisions**: [TDR-CORE-0039](../09-decisions/tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md) (Legal Identifiers Claim), [TDR-CORE-0093](../09-decisions/tdr/TDR-CORE-0093-system-token-privacy-and-default-claims-removal.md) (Token Privacy & Default Claims Removal), [ADR-00006](../09-decisions/00006-token-claim-composition.md) (Token Claim Composition)
* **Domain Glossary**: [`bdi-glossary.md`](../12-glossary/bdi-glossary.md) and [`GLOSSARY.md`](../12-glossary/GLOSSARY.md)

---

## 9. Architecture Board Decision Checklist

This section lists technical decisions required by the **Architecture Board** for additions beyond the Phase 1 baseline.

---

### 9.1 Baseline Architecture Compared to Target Architecture

```
┌───────────────────────────────────────────────────────────────────────────────────────────┐
│                           BASELINE vs. TARGET ARCHITECTURE MATRIX                         │
├────────────────────────────┬─────────────────────────────┬────────────────────────────────┤
│ Architectural Dimension    │ Current Baseline (Phase 1)  │ Target Architecture (Phases 2-5)│
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Target Audience Binding    │ Unbounded (no `aud` check)  │ Strict Service URN (RFC 8707)  │
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Functional Scopes          │ Coarse (`legal_identifiers`)│ Granular (`slots:read`, etc.)  │
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Token Privacy & Claims     │ Strict Whitelist (TDR-CORE-0093) │ Strict Whitelist (preserved)   │
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Error Signaling (APIs)     │ Generic 401/403 responses   │ Mandatory RFC 6750 headers     │
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Cross-Association Trust    │ Single Keycloak realm       │ Federated IdP Trustlists       │
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Cloud SaaS Delegation      │ 1:1 Direct credentials only │ Mandate-backed SaaS delegation │
├────────────────────────────┼─────────────────────────────┼────────────────────────────────┤
│ Legal Identity Format      │ Basic `legal_identifiers`   │ Multi-scheme ISO 6523 array    │
└────────────────────────────┴─────────────────────────────┴────────────────────────────────┘
```

---

### 9.2 Architecture Board Decision Items

#### Decision 1: Audience Binding and Containment via RFC 8707 (Phase 2)
* **Addition to Baseline**: Consuming clients submit target service identifiers (`resource=urn:bdi:service:<slug>`) during token acquisition. Keycloak generates a single-value `aud` matching the service URN. Data Services reject mismatched or unbounded tokens.
* **Architecture Board Checklist**:
  * [ ] **Approve Canonical Service URN Namespace**: Ratify `urn:bdi:service:<service-slug>[:v<n>]` as the standard syntax across all association registries.
  * [ ] **Enforce Single Audience Containment**: Mandate one target audience per access token. Prohibit multi-audience and wildcard tokens to prevent token reuse.
  * [ ] **Establish Deprecation Grace Period**: Approve the migration schedule for Phase 1 unbounded tokens (for example, a 90-day warning period before strict rejection).

---

#### Decision 2: Functional Capability Scopes and Least Privilege (Phase 3)
* **Addition to Baseline**: Data Service Providers publish granular capability scopes in the ASR catalog (for example, `slots:read` and `slots:write`). IT administrators grant subsets of scopes to client connectors. Keycloak filters minted scopes.
* **Architecture Board Checklist**:
  * [ ] **Standardize Scope Taxonomy**: Adopt lowercase colon-delimited syntax (`<resource>:<action>`, for example, `slots:read`). Enforce scope immutability.
  * [ ] **Approve Keycloak Scope Resolution Architecture**: Select between *Native Keycloak Client Scopes* and *ASR Policy SPI protocol mapper* for runtime scope filtering.
  * [ ] **Reserve System Trigger Scopes**: Reserve `legal_identifiers` as an immutable system scope across all association Identity Providers.

---

#### Decision 3: Mandatory `WWW-Authenticate` Error Signaling (RFC 6750)
* **Addition to Baseline**: Require RFC 6750 `WWW-Authenticate: Bearer ...` response headers on all `401 Unauthorized` and `403 Forbidden` responses from Data Service Providers.
* **Architecture Board Checklist**:
  * [ ] **Mandate Conformance Test Requirement**: Include RFC 6750 `WWW-Authenticate` header validation in the official BDI Conformance Test Suite.
  * [ ] **Mandate Scope Attribute on 403 Forbidden**: Require Data Services to return `scope="<missing-scope>"` in `403 Forbidden` headers.
  * [ ] **Approve Standard Error Description Format**: Standardize error code taxonomies (`invalid_token`, `insufficient_scope`) and error messages across registered services.

---

#### Decision 4: Cross-Association Trust Federation and Key Management (Phase 4)
* **Addition to Baseline**: Establish a federated trust model. Resource Servers in one association validate tokens issued by Identity Providers in another association.
* **Architecture Board Checklist**:
  * [ ] **Select Trust Anchor Synchronization Model**: Select between *ASR-governed central JWKS trustlist synchronization* and *OIDC Federation 1.0 dynamic trust discovery*.
  * [ ] **Mandate Public Key Rollover Overlap Window**: Require Identity Providers to publish new signing keys in JWKS at least 24 hours before key activation.
  * [ ] **Ratify Maximum Token Lifetime Policy**: Enforce a token lifetime cap ($\le 300\text{ seconds}$ / 5 minutes) to ensure rapid expiration of revoked credentials.

---

#### Decision 5: Multi-Tenant SaaS Platform Delegation Model (Phase 5)
* **Addition to Baseline**: Permit third-party cloud software vendors to use technical credentials (`azp`) to request tokens for represented customer companies (`legal_identifiers`), backed by legal delegation mandates stored in ASR.
* **Architecture Board Checklist**:
  * [ ] **Standardize Delegation Protocol Parameter**: Select between `represented_participant=urn:iso6523:...` request parameter and RFC 8693 OAuth 2.0 Token Exchange (`actor_token` / `subject_token`).
  * [ ] **Approve Delegation Mandate Lifecycle Policy**: Define mandate approval workflows, maximum validity durations, and revocation hooks in the ASR Portal.
  * [ ] **Mandate SaaS Token Cache Isolation Rules**: Require multi-tenant cloud platforms to implement compound cache keys `(service_urn, represented_participant)` to prevent tenant data leakage.

---

#### Decision 6: Legal Entity Identifier Governance and Multi-Registration Format
* **Addition to Baseline**: Multi-identifier array format `legal_identifiers: ["urn:iso6523:..."]` supporting international cross-border registrations (KvK, KBO, Handelsregister, VAT, EORI, LEI).
* **Architecture Board Checklist**:
  * [ ] **Ratify Supported Scheme Identifier Registry**: Formally approve official ISO 6523 ICDs recognized by BDI (`0106` for NL KvK, `0208` for BE KBO, `0009` for DE Handelsregister, `0196` for LEI).
  * [ ] **Approve Identifier Resolution Priority Policy**: Establish deterministic rules for resolving primary national company identifiers when interacting with single-identifier legacy backend systems.
