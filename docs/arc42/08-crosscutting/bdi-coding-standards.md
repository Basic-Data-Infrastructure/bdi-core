---
status: Review
lastUpdate: 2026-11-14
---

# BDI ASR Coding Standards

This document defines the coding standards for the Association Register (ASR) project. All code should follow these conventions for consistency and maintainability.

> **Stack reminder.** The preferred stack is decided in [ADR-00002](../09-decisions/00002-define-a-preferred-stack.md): **Quarkus + PostgreSQL + Keycloak**, Java 25, open-source, cloud-agnostic. The conventions below assume that stack. The portal frontend stack is decided in [ADR-00028](../09-decisions/00028-asr-portal-frontend-stack.md): a Quarkus + Quinoa BFF serving a Vue 3 + TypeScript SPA (PrimeVue 4, Tailwind v4, Pinia, vue-i18n), split into `asr-participant-portal` and `asr-admin-portal` over the shared `portal-shared` sources by [ADR-00033](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md).
>
> **What is enforced.** Several rules below are checked by the build rather than by review: formatting and import order by Spotless ([ADR-00018](../09-decisions/00018-build-enforced-java-formatting-via-spotless.md)), structural rules by ArchUnit (§5.4). Where a section states a rule the build enforces, it names the check.

---

## 1. Naming Conventions

### 1.1 Database Schema (PostgreSQL)

**Column Names — `snake_case`**
```sql
✓ GOOD:
legal_entity_id
created_at
updated_at
created_by
kvk_verification_status
document_uploaded_at

✗ BAD:
legalEntityId
createdAt
dt_created                  -- audit columns are created_at / created_by / updated_at / updated_by
documentUploadedAt          -- missing prefix when part of kvk_* group
```

**Table Names — `snake_case`, singular**
```sql
✓ GOOD:
legal_entity
legal_entity_identifier
onboarding_request

✗ BAD:
LegalEntity
legalEntityContact
legal_entities              -- plural
```

**Consistency Rule:** related columns share a prefix.
```sql
✓ GOOD:
kvk_document_url
kvk_verification_status
kvk_verified_at
kvk_verified_by
kvk_extracted_company_name

✗ BAD:
kvk_document_url
verification_status          -- missing kvk_ prefix
document_uploaded_at         -- missing kvk_ prefix
```

**Primary keys.** Every JPA `@Entity` has an identifier field named `id` of type `UUID` ([TDR-CORE-0034](../09-decisions/tdr/TDR-CORE-0034-mandate-id-as-primary-key-name-and-type.md), enforced by `PersistenceArchitectureTest.entities_must_have_id_named_id_of_type_uuid`).

**Schema ownership.** Liquibase owns the schema ([TDR-CORE-0001](../09-decisions/tdr/TDR-CORE-0001-liquibase-owns-schema.md)); changes go in a YAML changeset under `asr-service/src/main/resources/db/changelog/`, never through Hibernate schema generation.

### 1.2 API Routes

**Every resource path carries a version segment** (`/v1/...`) — [TDR-CORE-0033](../09-decisions/tdr/TDR-CORE-0033-mandate-versioning-in-rest-resource-paths.md), enforced by `RestArchitectureTest.every_rest_resource_path_must_contain_version`.

**Path Segments — `kebab-case`**
```
✓ GOOD:
/v1/onboarding-requests/{requestId}/identifiers/{identifierId}/evidence
/v1/audit-records
/v1/background-tasks

✗ BAD:
/v1/onboardingrequests/...   -- no separation
/v1/audit_records/...        -- snake_case in URL
/onboarding-requests/...     -- no version segment
```

**Path Parameters — `camelCase`**
```
✓ GOOD:
/v1/participants/{participantId}/activities
/v1/onboarding-requests/{requestId}/decisions/{decisionId}/verify

✗ BAD:
/v1/participants/{participant_id}       -- snake_case in URL params
/v1/participants/{ParticipantId}        -- PascalCase
```

**Query Parameters and JSON properties — `camelCase`**

Query parameters and the properties of request/response bodies use the Java component name unchanged; no Jackson naming strategy is configured, so a record component `createdAt` is `createdAt` on the wire.
```
✓ GOOD:
?participantId=...
?limit=50
{ "entityType": "...", "createdAt": "..." }

✗ BAD:
?participant_id=...
{ "entity_type": "...", "created_at": "..." }
```

### 1.3 Java / Quarkus Code

**Packages — lowercase, dotted**
```java
✓ GOOD:
package org.bdinetwork.asr.participant;
package org.bdinetwork.marketplace.asr.email;
package <association>.asr.onboarding;

✗ BAD:
package org.bdinetwork.asr.Participant;
package <Association>.asr.onboarding;    // upper case in a package segment
```

**Classes / Records / Sealed interfaces — `PascalCase`**
```java
✓ GOOD:
public record LegalEntity(UUID id, String name, ...) { }
public sealed interface VerificationOutcome permits Approved, Pending, Rejected { }
public class ParticipantResource { }

✗ BAD:
public class participantResource { }
public record legal_entity(...) { }
```

**Transport DTOs — `Req` / `Resp` suffixes.** Request/response records in `dto` packages abbreviate the suffix words *Request* → `Req` and *Response* → `Resp` (`CreateOnboardingReq`, `OnboardingReqResp`). This is the **only** sanctioned abbreviation, and only for the transport-role suffix — glossary terms inside the name stay full words ([ADR-00004](../09-decisions/00004-naming-follows-glossary.md)): the entity stays `OnboardingRequest`. Rationale: avoids stutter like `OnboardingRequestResponse` where the glossary term *Request* collides with the transport suffix. `ArchitectureTest` enforces the pairing in both directions: a type named `…Req`/`…Resp` lives in a `dto` package, a type in a `dto` package carries one of the suffixes (`Req`, `Resp`, `ReqResp`) and is a `record` (or an interface whose variants are records), and a `Req` never depends on a `Resp` or the reverse.
```java
✓ GOOD:
public record CreateOnboardingReq(...) { }     (dto package, transport suffix)
public class OnboardingRequest { }             (domain entity, full glossary term)

✗ BAD:
public class OnboardingReq { }                 (domain term abbreviated)
public record CreateOnboardingRqst(...) { }    (unsanctioned abbreviation)
```

**Methods / Variables — `camelCase`**
```java
✓ GOOD:
public Optional<Participant> findByEuid(String euid) { }
private final ParticipantRepository participantRepository;
var legalEntityId = UUID.randomUUID();

✗ BAD:
public Optional<Participant> Find_By_EUID(String EUID) { }
private final ParticipantRepository ParticipantRepository;
```

**Constants — `UPPER_SNAKE_CASE`**
```java
✓ GOOD:
public static final String ASR_SERVICE_AUDIENCE = "asr-service";
public static final Duration KVK_CACHE_TTL = Duration.ofHours(24);

✗ BAD:
public static final String asrServiceAudience = "...";
public static final Duration KvkCacheTtl = Duration.ofHours(24);
```

**File Names — match the public class / record / interface inside.**
```
✓ GOOD:
ParticipantResource.java          (public class ParticipantResource)
LegalEntity.java                  (public record LegalEntity)
VerificationOutcome.java          (public sealed interface VerificationOutcome)

✗ BAD:
participantResource.java
legal-entity.java
```

### 1.4 Records, Sealed Interfaces, Pattern Matching

Java 25 features that the codebase actively uses:

- **`record`** for DTOs, value objects, and immutable data carriers (legal entities, identifiers, claim payloads).
- **`sealed interface` + `permits`** for closed sets of outcomes (as-built: `EvidenceOutcome`, `AttestationTarget`; the `VerificationOutcome` below is an illustration, not a type in the codebase).
- **Pattern matching for `switch`** on those sealed hierarchies — exhaustiveness checked by the compiler.

```java
✓ GOOD:
public sealed interface VerificationOutcome
    permits Approved, Pending, Rejected { }

public record Approved(Instant at, String verifiedBy) implements VerificationOutcome { }
public record Pending(String waitingFor) implements VerificationOutcome { }
public record Rejected(String reason) implements VerificationOutcome { }

return switch (outcome) {
    case Approved a -> Response.ok(a).build();
    case Pending p  -> Response.status(202).entity(p).build();
    case Rejected r -> Response.status(409).entity(r).build();
};

✗ BAD:
// Don't expose mutable POJOs in REST layers
public class VerificationResultDTO {
    public String status;
    public Date when;
}
```

---

## 2. Date and Timezone Standards

### 2.1 Database Timestamps

**ALWAYS use `TIMESTAMP WITH TIME ZONE`**
```sql
✓ GOOD:
dt_created TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
kvk_verified_at TIMESTAMP WITH TIME ZONE
expires_at TIMESTAMP WITH TIME ZONE

✗ BAD:
created_at TIMESTAMP WITHOUT TIME ZONE    -- no timezone info
updated_at TIMESTAMP                       -- ambiguous
```

**Rationale:** `TIMESTAMP WITH TIME ZONE` stores timestamps in UTC internally and converts to/from any timezone automatically. This prevents timezone bugs. In a Liquibase changeset the column type is written `timestamp(6) with time zone`.

**Unix Timestamp Conversion:**
```sql
✓ GOOD:
to_timestamp($1) AT TIME ZONE 'UTC'

✗ BAD:
to_timestamp($1)                           -- assumes server timezone
```

### 2.2 Java Date Handling

**Use `java.time.*` only. Never `java.util.Date`, `java.util.Calendar` or `Joda-Time`.**
```java
✓ GOOD:
Instant createdAt = Instant.now();
OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusHours(24);
LocalDate dueDate = LocalDate.of(2026, 6, 1);

✗ BAD:
Date created = new Date();                 // legacy, mutable, timezone-naive
Calendar.getInstance();                    // legacy
```

**Persistence**: store `Instant` (mapped to `TIMESTAMP WITH TIME ZONE`) for events, `LocalDate` for calendar dates without time.

### 2.3 API Date Responses

**Always return dates in ISO 8601 with UTC offset (`Z`).** Jackson serialises `Instant` exactly this way.

```json
✓ GOOD:
{
  "createdAt": "2026-05-29T14:30:00.000Z",
  "expiresAt": "2026-05-30T14:30:00.000Z"
}

✗ BAD:
{
  "createdAt": "2026-05-29T14:30:00",      // no timezone
  "expiresAt": "05/30/2026"                 // ambiguous format
}
```

### 2.4 Frontend Date Formatting

**The frontend MUST format dates using the user's locale, not a hard-coded one.** The portals format through the helpers in `bdi-core/portal-shared/src/lib/format.ts`, which wrap `Intl.DateTimeFormat` with the active vue-i18n locale; use those rather than formatting in a component.

```
✓ GOOD:
Format with the user's locale (resolved from i18n or browser).

✗ BAD:
Hard-coded "nl-NL" or "en-GB" in display code.
```

**For relative times** (e.g. "2 hours ago"), use the platform-standard relative-time formatter.

### 2.5 Timezone Display

**Show timezone information for absolute timestamps:**
```
✓ GOOD:
"Created: 2026-05-29 14:30 UTC"
"Expires: 2026-05-30 14:30 (in 23 hours)"

✗ BAD:
"Created: 2026-05-29 14:30"               -- no timezone info
```

**For relative times, timezone is not needed:**
```
✓ GOOD:
"Created 2 hours ago"
"Expires in 23 hours"
```

---

## 3. Error Handling Standards

### 3.1 HTTP Status Codes

```
200 OK             - Successful GET / PUT
201 Created        - Successful POST
204 No Content     - Successful DELETE
400 Bad Request    - Validation error
401 Unauthorized   - Missing / invalid auth token
403 Forbidden      - Valid auth but no permission
404 Not Found      - Resource doesn't exist
409 Conflict       - Duplicate resource / illegal state transition
413 Payload Too L. - Upload exceeds the per-type size limit
415 Unsupported M. - Upload MIME type not allowed
500 Server Error   - Unexpected server error
502 Bad Gateway    - An outbound call to an upstream service failed
```

### 3.2 Error Response Format (RFC 9457 — Problem Details for HTTP APIs)

```json
✓ GOOD:
{
  "type": "urn:asr:problem:duplicate-onboarding-request",
  "title": "Conflict",
  "status": 409,
  "detail": "An open onboarding request already exists for this identifier"
}

{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Validation failed",
  "errors": [
    { "field": "kvkNumber", "message": "must be 8 digits", "key": "..." }
  ]
}

✗ BAD:
{ "message": "Error" }                     -- not helpful
```

The values above illustrate the shape; the members are those of the `ProblemDetails` record. Empty members are omitted from the wire.

**How an error becomes a response ([TDR-CORE-0045](../09-decisions/tdr/TDR-CORE-0045-decentralize-rest-error-mapping-via-embedded-problem-details.md)).** A domain exception extends `ProblemException` (`org.bdinetwork.asr.error`) and declares its own HTTP status; its `type` defaults to a URN derived from the class name (`DuplicateOnboardingRequestException` → `urn:asr:problem:duplicate-onboarding-request`). The single `GlobalExceptionMapper` turns every `ProblemException`, Bean Validation failure and unexpected throwable into a `ProblemDetails` body. Resources and services throw; they never build an error response themselves.

- Every non-interface type in an `exceptions` package extends `ProblemException` (`ArchitectureTest.domain_exceptions_must_extend_problem_exception`). Use the intermediate bases (`ConflictProblemException`, `NotFoundProblemException`, `ValidationProblemException`, …) rather than repeating the status.
- A Bean Validation constraint carries a project-owned message key (`ValidationArchitectureTest.constraints_must_carry_a_project_owned_message_key`), which reaches the client as `errors[].key` so the portal can translate it (§9.4).
- A failed outbound call (Keycloak admin client, register clients) surfaces as `502`, never as the upstream's own `401`/`403`.

---

## 4. Security Standards

### 4.1 Database Access

**Use Panache or parameter-bound `PreparedStatement`. Never concatenate user input into SQL.**
```java
✓ GOOD:
participantRepository.find("email = ?1", email).firstResult();
em.createQuery("SELECT p FROM Participant p WHERE p.email = :email", Participant.class)
  .setParameter("email", email)
  .getSingleResult();

✗ BAD:
em.createQuery("SELECT p FROM Participant p WHERE p.email = '" + email + "'", ...);
```

### 4.2 Secrets

**Never commit secrets to git.** Use the configured secret store and inject through Quarkus configuration. As deployed, secrets live in Azure Key Vault and reach the pods as environment variables through the External Secrets Operator (recorded in the association's own infrastructure decision on secrets); the application itself has no secret-store driver.

```java
✓ GOOD:
@ConfigProperty(name = "kvk.api-key")
String kvkApiKey;

✗ BAD:
private static final String KVK_API_KEY = "abc123xyz";
```

`application.properties` references the secret indirectly (e.g. `${KVK_API_KEY}`); the environment supplies the value at runtime.

### 4.3 Authentication

Use `quarkus-oidc` as the resource-server, configured against Keycloak (see [ADR-00002](../09-decisions/00002-define-a-preferred-stack.md), [TDR-CORE-0108](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md)). `asr-service` accepts tokens from two realms, `asr-participant` and `asr-admin` ([ADR-00033](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md)), and is authenticated-by-default (`quarkus.http.auth.permission.authenticated-by-default`).

**Every endpoint method declares its own security posture** — `@RolesAllowed(...)`, `@PermitAll` or `@DenyAll` — with the role taken from the `Roles` constants (`ASSOCIATION_ADMIN`, `REQUESTOR`, `READ_CLAIMS`), never a string literal. An unannotated endpoint fails the build ([TDR-CORE-0031](../09-decisions/tdr/TDR-CORE-0031-enforce-explicit-endpoint-security-via-archunit.md), `RestArchitectureTest.every_rest_endpoint_must_have_explicit_security_annotation`).

**Endpoints are blocking code on virtual threads.** A resource carries `@RunOnVirtualThread` and neither it nor its signatures use reactive types (`Uni`, `Multi`) — `RestExecutionArchitectureTest`. Endpoint parameters and return types are DTOs or trivial types, never entities (`RestArchitectureTest.resource_methods_should_use_dto_or_trivial_types`).

```java
✓ GOOD:
@Path("/v1/participants")
@RunOnVirtualThread
public class ParticipantResource {
    @GET
    @Path("/{participantId}")
    @RolesAllowed(Roles.ASSOCIATION_ADMIN)
    public ParticipantResp get(@PathParam("participantId") UUID id) { ... }
}

✗ BAD:
@GET
public Uni<Participant> get(...) { ... }     // no posture declared, reactive type, entity on the wire
```

### 4.4 Object-level authorization (ownership)

`@RolesAllowed` is coarse role gating only. It does **not** answer *"may **this** caller touch **this** record?"* When an endpoint exposes user-owned data, the role check must be backed by a **data-dependent ownership check** that compares the caller's identity (Keycloak `sub`) to the record's owner. Two callers with the same role must not be able to read or mutate each other's data.

**Enforce ownership below the resource layer** (in the service/transition shell), so no endpoint — current or future — can forget the check.

**Check ownership *before* state**, so a non-owner cannot probe a record's lifecycle through differing error codes: a non-owner of an existing record always gets `403`, never a `409` that leaks what state it is in. The denial is an `OwnershipDeniedException` (`org.bdinetwork.asr.error`, status `403`), not `java.lang.SecurityException` ([TDR-CORE-0045](../09-decisions/tdr/TDR-CORE-0045-decentralize-rest-error-mapping-via-embedded-problem-details.md)). As built, a request id that does not exist at all still answers `404` — the load precedes the ownership comparison.

```java
✓ GOOD:
// OnboardingTransitions — ownership before state
public OnboardingRequest findOwned(UUID requestId, Actor actor) {
    var request = load(requestId);
    if (!actor.sub().equals(request.applicantUserId)) {     // owner == Keycloak sub
        throw new OwnershipDeniedException("Actor may only read an onboarding request they own");
    }
    return request;                                          // 403 on mismatch, before any state read
}

✗ BAD:
@GET @Path("{requestId}")
@RolesAllowed(Roles.REQUESTOR)
public OnboardingRequest get(@PathParam("requestId") UUID id) {
    return repository.findById(id);     // any requestor reads any requestor's record
}
```

**Worked example — `OnboardingRequest`.** After (anonymous) creation, only the **creator** (`applicantUserId == sub`) and the **association admin** (`ASSOCIATION_ADMIN`) may read or modify it. Admin endpoints carry `@RolesAllowed(ASSOCIATION_ADMIN)`; requestor endpoints carry `@RolesAllowed(REQUESTOR)` *and* run the `applicantUserId == actor.sub()` ownership check in the transition shell (`OnboardingTransitionsImpl.loadOwned`, which `findOwned` and every requestor verb call before their state guard).

---

## 5. Code Organisation

### 5.1 Project Layout (Maven reactor, layered packages)

The repository root `pom.xml` is a reactor over three Quarkus applications; `portal-shared` holds the Vue sources, mock seam and OpenAPI snapshot both portals build from and is not a Maven module.

```
/
├── pom.xml                       ← reactor: asr-participant-portal, asr-admin-portal, asr-service
├── asr-service/                  ← headless API (Quarkus), the only module with a database
│   ├── config/eclipse-formatter.xml          ← the one formatter profile (ADR-00018)
│   └── src/
│       ├── main/java/
│       │   ├── org/bdinetwork/asr/               ← BDI Core: modules, SPIs, shared kernel
│       │   │   ├── audit/ attribute/ backgroundtask/ document/ governance/
│       │   │   │   onboarding/ participant/ system/ me/      (business packages, §5.2)
│       │   │   └── common/ config/ error/ persistence/ api/  (shared, not modules)
│       │   ├── org/bdinetwork/marketplace/asr/   ← Marketplace: reusable plugins
│       │   │   └── checks/ document/ eherkenning/ email/ onboarding/{kvk,kbo,gleif}/ vies/
│       │   └── <association>/asr/                ← association-specific composition
│       │       └── onboarding/{nl,be,de,validation,dto}/
│       ├── main/resources/
│       │   ├── application.properties
│       │   └── db/changelog/                     ← Liquibase changelogs (YAML)
│       └── test/java/                            ← mirrors main; ArchUnit guards at org/bdinetwork/asr/
├── asr-participant-portal/       ← BFF (Quarkus + Quinoa) + Vue SPA under src/main/webui
├── asr-admin-portal/             ← BFF (Quarkus + Quinoa) + Vue SPA under src/main/webui
├── bdi-core/portal-shared/                ← shared Vue sources, src/data/mock, openapi/openapi.json
├── keycloak/  keycloak-theme/    ← Keycloak image build and Keycloakify login theme
└── test-automation/              ← tier-3 Playwright (TypeScript) suite
```

**Three layers, one direction ([ADR-00009](../09-decisions/00009-layered-source-code-structure.md)).** Dependencies point from the association layer to Marketplace to Core, never back: `org.bdinetwork.asr..` may not reference `org.bdinetwork.marketplace..` or the association's packages (`<association>..`), and the marketplace may not reference the association's packages (the two layer-direction rules in `ArchitectureTest`). Core defines the SPIs and carries no concrete `OnboardingCheck` or `OnboardingEnricher`; those are composition material for the upper layers (`core_carries_no_concrete_onboarding_checks`, `core_carries_no_concrete_onboarding_enrichers`).

Within a layer the layout is **domain-first** (`participant`, `onboarding`, `document`), not layer-first: there are no top-level `controllers/`, `services/` or `repositories/` packages. `org.bdinetwork.asr.common` is the shared kernel and must not depend on `jakarta.persistence` (`common_must_not_depend_on_jpa`).

### 5.2 Module seam pattern (ADR-00022)

Each top-level business package under `org.bdinetwork.asr` is a **module** that exposes a small, explicit **seam** and hides everything else. Because the code is a Quarkus modulith (no Spring Modulith) and Java access control cannot express "module-internal across sub-packages" — CDI proxying and JAX-RS resources force types to be `public` — the boundary is defined by **package placement** and enforced by an **ArchUnit allow-list** (`ModuleBoundaryTest`), not the compiler. See [ADR-00022](../09-decisions/00022-module-seam-pattern.md) for the full decision; this section is the working digest. Audit was the pilot. `ModuleBoundaryTest.MODULES` is the list of enforced modules and the source of truth; today it holds `audit`, `onboarding`, `backgroundtask`, `attribute`, `participant`, `document` and `governance` in the core, and `email`, `eherkenning` and `document` in the marketplace. A package joins that list when it migrates to the pattern.

A module has four package zones:

```
audit/                          ← SEAM: root package
  AuditRecorder, AuditRecords     (service interfaces — callers inject these, never the impl)
  Action                          (seam enum — root, NOT dto/)
  dto/                            ← SEAM (lazy): the interfaces' own record types
    AuditRecordResp, AuditEntryResp
  exceptions/                     ← SEAM (lazy): seam exception types (audit has none)
  entity/                         ← SEAM (lazy): published JPA entities (audit has none; see onboarding/entity)
  rest/                           ← HTTP boundary — sibling of internal, NOT seam, NOT injectable
    AuditRecordResource
  internal/                       ← hidden implementation (subtree; add packages freely)
    AuditRecorderImpl               (public, but ArchUnit-hidden)
    AuditRecordsImpl
    AuditRecordQueryService
    persistence/                    ← internal.persistence: JPA entities + repositories
      AuditRecord
      AuditRecordRepository
```

Rules:

- **Seam = module root + `dto` + `exceptions` + `entity`.** Nothing else is reachable from other modules. Cross-module communication goes through the root **service interface** (+ any published events); callers inject the interface, never the impl. Create `dto`/`exceptions`/`entity` **lazily**, only when a seam type needs them.
- **`entity/` is the published persistence zone** (ADR-00022 Amendment 1): JPA entities another module may hold a `@ManyToOne` association to. It widens the seam for data only; it feeds the data-dependency graph, not the behaviour graph.
- **Both dependency graphs are cycle-free.** `ModuleBoundaryTest` builds a behaviour graph (root + `dto` + `exceptions`) and a data graph (which adds `entity`) over the modules and rejects a cycle in either; the one tolerated data round trip is `participant` ↔ `onboarding` ([TDR-CORE-0053](../09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md)). A query string literal may not name another module's entity either.
- **`dto/` holds the interface's own types**, each a `record` named `…Req`/`…Resp` (per `ArchitectureTest.dtos_should_be_records`, §1.3). Enums and other non-record seam value types live at the **root**, not `dto/`.
- **`rest/` is a top-level sibling of `internal`, not part of the seam** (a deliberate deviation from the source spec's `internal.rest`): a module's HTTP surface is externally significant, so it is visible at a glance — but the allow-list still forbids sibling modules from injecting it. HTTP-only wire types live under `rest/` (e.g. `rest/dto`), never the seam `dto/`. A resource may freely consume its own module's `internal` (same-module access is unrestricted).
- **`internal/` is a subtree.** Add hidden packages under `internal.*` freely (fail-safe default). Persistence — JPA entities + repositories — lives in `internal.persistence`. Never create hidden packages as seam siblings other than `rest/`.
- **`model`/`repository` parking packages dissolve** into each module's `internal.persistence` as modules migrate.
- **Tests are exempt from the seam rule** (`ImportOption.DoNotIncludeTests`): same-module tests may touch `internal`; cross-module/e2e tests go through HTTP (RestAssured), not Java imports. A test that needs another module's state goes through that module's fixture seam (`AuditFixtures`, `ParticipantFixtures`, `OnboardingFixtures`) rather than its `internal` zone (`ModuleBoundaryTest.testClassesFixtureThroughTheSeamNotTheInternals`).

**Watch the Javadoc `{@link}` trap.** ArchUnit reads bytecode, so a `{@link some.other.module.internal.persistence.Entity}` — and the `import` it needs — passes the boundary test while still coupling your source to another module's internals. Reference the **seam** type (or plain prose) in cross-module Javadoc, and keep no `import` of another module's `internal..` in production code.

### 5.3 Formatting and Import Order (Spotless, ADR-00018)

Java formatting is **build-enforced**, not a matter of taste ([ADR-00018](../09-decisions/00018-build-enforced-java-formatting-via-spotless.md)): CI must fail on formatting violations. `spotless-maven-plugin` binds `spotless:check` to the `verify` phase of `asr-service`, `asr-participant-portal` and `asr-admin-portal`; an unformatted file fails the build. As a downstream example, the association's path-scoped asr-service CI workflow also runs the check as its own job. Fix with `./mvnw spotless:apply`, or build `asr-service` with `-Pformat` to reformat before compiling.

- **One profile:** `asr-service/config/eclipse-formatter.xml` (Eclipse JDT, width 120, 4-space indent), read by all three modules and by the IDEs (IntelliJ via the *Adapter for Eclipse Code Formatter* plugin). Do not hand-tune formatting against it.
- **Line breaks belong to the author:** the formatter re-wraps an over-long line but never re-joins lines you broke (`join_wrapped_lines=false`), so a phase-grouped RestAssured chain keeps its shape.
- **Import order is normalised:** `java`, `javax`, `jakarta`, `org`, `com`, everything else, then static imports last.

```java
import java.time.Instant;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.bdinetwork.asr.participant.dto.ParticipantResp;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.smallrye.common.annotation.RunOnVirtualThread;

import static org.assertj.core.api.Assertions.assertThat;
```

No wildcard imports (`forbidWildcardImports` fails the build on any `import x.*`). No unused imports (the formatter removes them). Static imports only for test assertions and obvious helpers (e.g. `Assertions.assertThat`).

### 5.4 Build-enforced structural rules (ArchUnit)

The rules below fail `./mvnw verify`; they are listed so that a red build can be traced to the convention it defends. The test classes sit in `asr-service/src/test/java/org/bdinetwork/asr/`.

| Rule | Check | Decision |
|---|---|---|
| Layer direction association → Marketplace → Core; no concrete checks/enrichers in Core | `ArchitectureTest` | [ADR-00009](../09-decisions/00009-layered-source-code-structure.md), [ADR-00024](../09-decisions/00024-onboarding-evaluator-seam.md), [ADR-00026](../09-decisions/00026-onboarding-enricher-seam.md) |
| Only a module's seam is reachable from another module; module graphs are acyclic | `ModuleBoundaryTest` | [ADR-00022](../09-decisions/00022-module-seam-pattern.md) |
| DTOs are records in a `dto` package with a `Req`/`Resp` suffix; `Req` and `Resp` do not depend on each other | `ArchitectureTest` | §1.3 |
| Every package declares its nullness (`@NullMarked`, JSpecify) in `package-info.java`; only JSpecify nullness annotations; no redundant class-level `@NullMarked` | `ArchitectureTest` | — |
| Domain exceptions extend `ProblemException` | `ArchitectureTest` | [TDR-CORE-0045](../09-decisions/tdr/TDR-CORE-0045-decentralize-rest-error-mapping-via-embedded-problem-details.md) |
| Every endpoint declares its security posture | `RestArchitectureTest` | [TDR-CORE-0031](../09-decisions/tdr/TDR-CORE-0031-enforce-explicit-endpoint-security-via-archunit.md) |
| Every endpoint that is not `@PermitAll` has a happy-path and an unhappy-path test in `<Resource>Test` | `RestArchitectureTest` | [TDR-CORE-0032](../09-decisions/tdr/TDR-CORE-0032-enforce-rest-endpoint-security-test-coverage-via-archunit.md), [TDR-CORE-0011](../09-decisions/tdr/TDR-CORE-0011-rest-test-naming-convention.md) |
| Every resource path contains a version segment | `RestArchitectureTest` | [TDR-CORE-0033](../09-decisions/tdr/TDR-CORE-0033-mandate-versioning-in-rest-resource-paths.md) |
| Endpoints take and return DTOs or trivial types; a `…Resp` record has no `Object`-typed component | `RestArchitectureTest` | §7.3 |
| Endpoints run on virtual threads; no reactive types at the REST boundary | `RestExecutionArchitectureTest` | — |
| Every `@Entity` has `UUID id` | `PersistenceArchitectureTest` | [TDR-CORE-0034](../09-decisions/tdr/TDR-CORE-0034-mandate-id-as-primary-key-name-and-type.md) |
| Bean Validation constraints carry a project-owned message key | `ValidationArchitectureTest` | §9.4 |
| No `System.out.println` or `printStackTrace` in production code | `ProductionHygieneArchitectureTest` | — |
| A `*IT` class carries a class-level tier tag; a `@Test` method makes at least one assertion | `TestConventionTest` | [TDR-CORE-0012](../09-decisions/tdr/TDR-CORE-0012-enforce-non-empty-test-bodies.md) |
| `EntityManager`, `EntityManagerFactory`, `StatelessSession` and `DataSource` (and their subtypes) are injected only through `Instance<T>`, so a Docker-less run with the datasource inactive can still boot every `@QuarkusTest` | `TestConventionTest` | §7.1 |
| The committed OpenAPI snapshot equals what `asr-service` generates | `OpenApiContractSnapshotTest` | §7.3 |
| Every `docs/...` path and ADR/TDR citation resolves | `DocReferenceLinkTest` | [TDR-CORE-0046](../09-decisions/tdr/TDR-CORE-0046-build-enforced-internal-doc-link-check.md) |

---

## 6. Documentation Standards

### 6.1 Public API documentation

Every public REST method has a doc comment that explains *what* and *why* (not just the signature). New code writes Markdown doc comments (`///`); the structure and voice rules of §6.4–§6.5 apply either way:

```java
/**
 * Creates a new legal-entity identifier (KVK, LEI, EORI, …) for the
 * given participant. Idempotent on (participant, type, value).
 *
 * @param participantId   participant the identifier belongs to
 * @param request         identifier details (type, value, country)
 * @return                201 Created with the persisted identifier
 * @throws ValidationException if the value does not match the type's format
 * @throws ConflictException   if the identifier already exists for this participant
 */
@POST
@Path("/{participantId}/identifiers")
public RestResponse<IdentifierResp> create(
        @PathParam("participantId") UUID participantId,
        @Valid CreateIdentifierReq request) { ... }
```

OpenAPI is generated from the resource classes (`quarkus-smallrye-openapi`) and is the contract for consumers. Because the generated spec *is* the consumer-facing documentation, every endpoint carries OpenAPI annotations:

- `@Operation(summary = …, description = …)` on every endpoint method. The description explains the endpoint's behaviour and intent in current, accurate terms — not a restated method name. Update it whenever behaviour changes; a stale description is a review finding, same as a wrong comment.
- `@APIResponse` for each status code the endpoint can produce (success plus the error statuses from §3), with typed `@Schema` content.
- `@Parameter` / `@RequestBody` descriptions on inputs whose meaning or format is not obvious from the name and type.
- **Examples** — `@ExampleObject` on request/response content, or `example` on `@Schema` fields — unless an example is unreasonable in the given context (trivial primitives, binary payloads, pure pass-through wrappers).
- `@Tag` on each resource class so endpoints group sensibly in the spec.

```java
@POST
@Path("/{participantId}/identifiers")
@Operation(summary = "Create a legal-entity identifier",
           description = "Registers a KVK, LEI or EORI identifier for the participant. "
                       + "Idempotent on (participant, type, value).")
@APIResponse(responseCode = "201", description = "Identifier created",
             content = @Content(schema = @Schema(implementation = IdentifierResp.class),
                                examples = @ExampleObject(name = "kvk", value = """
                                    {"type": "KVK", "value": "12345678", "country": "NL"}""")))
@APIResponse(responseCode = "409", description = "Identifier already exists for this participant")
public RestResponse<IdentifierResp> create(...) { ... }
```

### 6.2 Complex Logic Comments

```java
// A cached register lookup expires 24 hours after it was fetched
Instant expiresAt = fetchedAt.plus(Duration.ofHours(24));

// KvK numbers must be exactly 8 digits (Dutch Chamber of Commerce standard)
private static final Pattern KVK_REGEX = Pattern.compile("^\\d{8}$");
```

### 6.3 Comments state the current truth — keep the *why*, drop the *when/who*

Write every comment as if the current code is the only code that ever existed:
**present tense, no history**. The *why* (the invariant and its rationale) goes
in the comment; the *when/who* (provenance, tickets, supersession) lives in git
and the ADR log.

- **Inline the invariant and its rationale.** The valuable content is the
  constraint that must hold and why — e.g. "`survivors` have already passed the
  write-guard, so `write` never reaches an unguarded write path." An editor must
  know this before touching the method, so it belongs in the comment as a
  timeless fact.
- **No provenance.** "Used to", "changed from", "moved here by", "contrast the
  pre-X shape", supersession chains — recording history is the ADRs' job (the
  immutable decision log) and `git log`'s job. In a comment it is a layer of
  noise that grows with every reshape and never shrinks.
- **No bare ticket tags.** Drop `(COMP-NNN)` markers from code. Ticket↔code
  linkage already lives in the commit scope (`refactor(COMP-317): …`, §8) and
  `git blame`. If deleting the number would lose information, the comment is
  under-written — state the missing invariant instead of keeping the address.
  Enforced on the lines a commit adds by `.githooks/pre-commit`, which shares its
  matcher (`.githooks/lib/bare-ticket-tag.sh`) with the Claude Code write guard;
  fixture data that must hold a tag verbatim carries `ticket-tag-ok` on the line.
- **A test names the decision it pins.** `/// Plain POJO unit test of the Submission BE VAT enricher (ADR-00026)` states the test's subject:
  the decision it exists to defend. That is a contract, not provenance — a reader
  deleting the test needs to know which decision goes unguarded, and the citation is the
  only place that says so. Production code states the invariant instead, because there
  the invariant is the thing an editor can break.
- **Cite an ADR only as optional depth** — only when the decision is genuinely
  contestable *and* its rationale is too large to inline. One pointer, never a
  chain. The comment must stand on its own: an ADR number is an address, not
  the meaning, and a reader who has to fetch it to understand the code is
  reading an under-written comment.

This matters most for the agents that write most of this code. An agent editing
a method applies an inline invariant; it will not reliably fetch an ADR
mid-edit, and the ADR corpus is large. A bare ticket number with the invariant
left unstated is worse than nothing — the agent pattern-matches on the
surrounding code and silently violates the constraint. And because tickets
instruct agents to stamp their number everywhere, provenance noise compounds by
default; this rule is the counterweight.

```java
// Bad — provenance, history of deleted code, addresses instead of meaning
/// Writes this step's surviving facts back to the request (COMP-308): the
/// write-back the core used to do through the assembled enricher's `apply`
/// now lives on the atomic step.

// Good — the same contract as a timeless fact; the invariant an editor needs
/// Writes this step's **surviving** facts back to the request: a step both
/// derives ([#enrich]) and persists what it derived. `survivors` are the facts
/// the [GuardEvaluator] let through for this step's result — the write-guard
/// has already run per step, so `write` never reaches an unguarded write path.
```

### 6.4 Doc-comment structure — stratify by audience, budget the main description

The main description of a doc comment is the **contract** and nothing else: what a
caller gets, binding on every implementation. Everything else moves under the JDK's
stratification tags (a source-level convention here — no javadoc doclet runs):

- **`@apiNote`** — commentary: rationale, usage advice, comparison with alternatives.
  Explicitly not part of the contract.
- **`@implSpec`** — what an implementer must guarantee (including generic-parameter
  contracts).
- **`@implNote`** — how this particular implementation does it.

Rules, in force for every doc comment:

- **Every public or seam type says in one sentence what it is.** An SPI interface, a
  REST resource, an entity, a listener, a service, a test class — each carries a doc
  comment, whether or not anything about it needs shortening, and a nested type is a type.
  A file with no doc comment is a finding in its own right, not a file that already
  complies.
- **The first sentence is the deliverable** — ≤ 25 words, stating what the member is
  and what a caller gets. A reader who stops there must be able to decide whether this
  is the member they want.
- **Every sentence of the main description gets the same 25 words.** The budget is per
  sentence, not per description: a 55-word rationale sentence behind a short opener is
  the shape that reads as compliant and is not. The word count is what stands in for
  §6.5's one-fact-per-sentence rule. Prose that needs the room moves under a tag, where
  it is unbudgeted.
- **Budget:** type main description ≤ 3 sentences, method main description ≤ 2.
  Anything longer moves under a tag, into a short code example, or into arc42. The
  budget governs the **main description alone**: `@apiNote`, `@implSpec` and `@implNote`
  are deliberately unbudgeted, because stratification relocates text below the fold
  rather than deleting it. A comment with a two-sentence main description and twenty
  lines of tags is within the standard.
- **A code example may exceed the budget.** A contract that a third sentence would only
  restate gets a 3–6-line code example instead, and the example does not count against
  the sentence budget. The allowance also covers a worked example of a rule whose plain
  statement is ambiguous, and a hazard note naming what an editor could break: length
  spent on either outranks the cap.
- **Cross-type narrative belongs to arc42, not to a type.** Test: does the paragraph
  name a type other than the one being documented? Then it is architecture — tell it
  once in a building-block page and link it, at most one line, from the code.
- **Document what is, never what isn't.** No "carries no X", no contrast with a
  rejected alternative. If the absence matters, state the positive fact that replaces
  it.
- **Earn every block tag.** `@param`/`@return`/`@throws` only when they carry what the
  type and name cannot: units, ranges, nullability, canonical case, ownership,
  empty-vs-absent. Tag text carries one thought and wraps onto continuation lines when
  it needs the room — the formatter aligns the wrap as a hanging indent under the tag. A
  condition carrying a second thought belongs in the main description.
- **Keep a *why* only if an editor could break it.** "`survivors` have already passed
  the write-guard" — keep. "See the ADR for the rationale behind this shape" — drop;
  nobody breaks a shape rationale by editing a method.
- **Config comments track reader risk, not discovery effort.** A property whose key
  and value state their own meaning gets at most a section header. Reserve prose for a
  hazard: a value that must match something elsewhere, a footgun, a non-obvious
  ordering. Test: would a competent reader do the wrong thing without this?

### 6.5 Doc-comment voice — describe like the JDK

The JDK is the voice model: not short, but stratified, and every line
caller-actionable. Five rules:

1. **JDK openings.** Methods open with a present-tense verb phrase ("Returns…",
   "Writes…", "Closes this…"); types open "An X that…" / "A Y for…". Third-person
   declarative; "this" (not "the") for the object itself.
2. **One fact per sentence.** An em-dash apposition plus a colon-chained clause plus a
   parenthetical is three sentences.
3. **Concrete subject, plain verb.** "The step returns facts", never "derived-data
   production". Prefer returns/calls/runs/creates/writes/throws/loads.
4. **No coined jargon.** Domain-glossary terms and standard Java vocabulary only; a
   compound noun not in the domain model is either added to the glossary or unpacked.
5. **Describe, don't argue.** No bold for emphasis, no "never"/"nothing but"/"exactly
   as". A sentence that persuades is rationale — `@apiNote` or the ADR.

Final check (the cold reader): re-read each comment as a stranger. First sentence
alone decides membership; any sentence read twice gets split; any sentence that
defends a decision moves or dies.

---

## 7. Testing Standards

### 7.0 Which tier does this test belong in?

Four tiers, per [ADR-00023](../09-decisions/00023-test-strategy.md). The tier is chosen by
**surface**, not by what feels thorough:

| Tier | Surface | Belongs here |
|---|---|---|
| 1 | `asr-service`, no browser | Its own logic, unit-tested; plus a concrete known flow driven through endpoints in sequence, including that a non-admin cannot read admin-only fields (§7.1, §7.2) |
| 2 | `asr-participant-portal` and `asr-admin-portal`, **no backend running** | What a screen renders, which endpoint a click calls, how a list partitions (§7.5) |
| 3 | Whole stack, user's view | User stories, mostly happy flows — the `test-automation` suite: we fix our drift and extend existing tests on a same-ticket test branch; a brand-new test starts from the test engineer's sketch ([TDR-CORE-0073](../09-decisions/tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md)) |
| 4 | Whole stack, in-repo | Only what the real stack alone can show: a real token, a real IdP redirect, a real row persisted and read back (§7.4) — run **sparingly** |

**Frontend behaviour goes in tier 2, never tier 4.** A tier-4 browser suite costs ~30
seconds of Quarkus + Keycloak + BFF jar + Chromium boot; a tier-2 spec asserting the same
thing costs milliseconds.

```
✗ BAD:  a *BrowserE2EIT booting the whole stack to prove a flagged row moves between
        two queue tabs — the partition is pure frontend logic
✓ GOOD: a vitest spec against the mock seam for the partition, and a tier-4 suite only
        if the flag's persistence through a real login is the thing in doubt
```

### 7.1 Unit + Integration Tests (JUnit 5 + RestAssured)

- **Unit tests**: pure Java with JUnit 5 and AssertJ. Replace a collaborator with a hand-written fake (`FakeEmailProvider`, `StubKvkBasisprofielClient`, …); `asr-service` has no Mockito dependency.
- **Integration tests**: `@QuarkusTest` against a real PostgreSQL started by Dev Services (Testcontainers), with the schema built by Liquibase; outbound register calls are stubbed (fakes, or WireMock where the HTTP exchange itself is under test).
- **REST Wire Tests**: 100% of documented OpenAPI routes verified with RestAssured for 2xx happy paths, 400/422 validation faults, 401/403 RBAC boundaries, and 404/409 state invariant conflicts.
- **Two executions, selected by tag.** A test that needs the database carries `@Tag("requires-database")` and runs under Failsafe (`database-integration-tests`) on a Docker host; everything else runs under Surefire without Docker. A Docker-less run (`-DskipITs=true`) activates the `no-docker` profile and reports the tagged tests **SKIPPED**, never green. A `*IT` class must carry the tag at class level, or it runs nowhere (`TestConventionTest`). Inject a persistence bean through `Instance<T>` and call `get()` where it is used: in the Docker-less run the datasource is inactive, and one direct injection point anywhere in the test application stops every `@QuarkusTest` from booting (`TestConventionTest`).
- **Coverage target**: a minimum of **80% code coverage across all components** (Annex 13 / OSRNF16 floor) and **>90% line coverage** on business logic packages (SVP03), per [ADR-00023](../09-decisions/00023-test-strategy.md). **Not yet a gate:** today JaCoCo runs report-only in CI (`-Pcoverage`; no `jacoco:check` is bound) and the vitest coverage thresholds do not fail the build; ADR-00023 schedules enforcement under COMP-1859.

```java
@QuarkusTest
class ParticipantResourceTest {

    @Test
    void create_returns_201() {
        given()
            .contentType(JSON)
            .body(new CreateParticipantReq("Acme BV", "12345678"))
        .when()
            .post("/v1/participants")
        .then()
            .statusCode(201)
            .body("name", equalTo("Acme BV"));
    }
}
```

#### Test stacks and shared test data

Every distinct `@TestProfile` class, and every distinct set of class-restricted test resources within one, is a
separate **test stack**: its own Quarkus augmentation and boot, a fresh DevServices Postgres, and an application that
stays loaded in the test JVM's metaspace for the whole run. Stacks are what a `verify` spends its time on, and what the
failsafe metaspace cap (`failsafe.maxMetaspaceSize`) limits. Augmentation runs for every stack during test discovery,
one after another, before the first class starts: about 12–14 s each on a CI runner.

- **Swap one bean per test, not per profile.** A profile whose only purpose is a CDI alternative becomes a plain fake
  installed with `QuarkusMock.installMockForType` in the test method. Quarkus requires the fake to extend the bean
  *class*, so a fake of a module-internal bean lives in that module's `internal` zone on the test side, and tests in
  other modules install it through the module's fixture seam (`AuditFixtures`, `ParticipantFixtures`).
- **Test-wide config goes in `%test`, not in a profile**, unless a test in the default stack depends on the default value.
- **Declare a test resource on the profile, not on the class.** A class-restricted resource
  (`@QuarkusTestResource(..., restrictToAnnotatedClass = true)`) gets each class its own augmentation, even when the
  classes then share one running application. Return it from the profile's `testResources()` instead, which starts it
  for that profile only.
- **A new profile needs a reason no other stack can serve**: a different Liquibase context or seed, the `%dev` config
  profile, a browser E2E.
- **A real Keycloak is one stack, not a reason for another.** A class that needs one uses
  `@TestProfile(EHerkenningStepUpBrokerProfile.class)`, which also starts the `MailpitTestResource` sink, so it shares
  the running Keycloak. The realm is shared as well: a class restores every realm object it changes, and code under test
  addresses the application realm by `asr.onboarding.keycloak.realm`, never by the admin client's login realm.

Classes in one stack share one database, in the order the class orderer runs them. Isolation is by convention:

- **A class cleans what it asserts on**, in `@BeforeEach` (for onboarding state,
  `OnboardingFixtures.deleteAllOnboardingData()`), or **uses keys no other class uses**
  (`OnboardingFixtures.uniqueKvkNumber()`).
- **Count by difference**, before and after the action, never an absolute row count, unless the stack is yours alone.
- **A test that reads seed rows by exact count or by id keeps a stack of its own** (`DevSeedAppliedTest` has its own
  database), because another class's cleanup wipes seeded onboarding rows.

```
✗ BAD:  @TestProfile(FailingThingProfile.class) — one CDI alternative, and a whole stack for it
✓ GOOD: QuarkusMock.installMockForType(new FailingThing(), Thing.class) in the one test that needs it
✗ BAD:  assertThat(repository.count()).isEqualTo(3) in a shared stack
✓ GOOD: assertThat(repository.count()).isEqualTo(before + 1)
```

### 7.2 Authorization tests (mandatory for owner-scoped endpoints)

**Every endpoint that exposes user-owned data MUST have a test proving an unauthorized user cannot reach it.** A happy-path test (owner gets `200`) is not enough — it never exercises the deny path, so a missing or broken ownership check passes CI silently. The ownership rule of §4.4 is only real if a test defends it.

For each owner-scoped read/modify endpoint, assert at minimum:

- **Owner allowed** — the owning caller succeeds (`200`/`204`).
- **Same-role non-owner denied** — a *different* caller with the *same* role is rejected with `403` (this is the test that catches missing object-level checks).
- **Deny before leak** — where ordering matters (§4.4), the non-owner gets `403` even when the record is in a state that would otherwise yield `409`, so its lifecycle state is not leaked.

```java
✓ GOOD:
@Test
@TestSecurity(user = "stranger-read", roles = Roles.REQUESTOR)
void get_asNonOwningRequestor_returns403() {
    var requestId = seedOwned("33545678", UUID.randomUUID());   // owned by someone else
    given().when().get(PATH + "/" + requestId).then().statusCode(403);
}

@Test
void resubmit_byNonOwnerOfRequestNotSentBack_throwsOwnershipDeniedExceptionNotIllegalTransition() {
    // ownership check fires before the state check → 403, not 409 (no state leak)
}

✗ BAD:
@Test
void get_returns200() {            // only the owner path — deny path never tested
    given().when().get(PATH + "/" + ownRequestId).then().statusCode(200);
}
```

These tests live next to the resource/shell they protect (e.g. `OnboardingRequestResourceTest`, `OnboardingTransitionsTest`) and carry `@Tag("requires-database")` when they touch the DB.

### 7.3 Contract Tests

OpenAPI is the contract. Generate clients from the spec; never hand-author a type the spec
can produce.

**The committed snapshot is checked, since COMP-475.** `portal-shared`'s
`openapi/openapi.json` (the Core part) and each association portal's own OpenAPI part (the
association's per-country endpoints and the schemas they reach) are the portals' type sources, and under tier 2 (§7.5) the generated
types are the only thing standing between a stubbed frontend and real backend drift. Two
guards keep it honest, both on the asr-service side of the fence so the frontend build never
depends on an asr-service build ([TDR-CORE-0010](../09-decisions/tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md)):

- `OpenApiContractSnapshotTest` fails the build when a committed part is not an exact slice of
  what asr-service generates, when the parts do not together cover it, when a part refers to a
  schema it does not declare, and when the published contract offers an outbound third-party
  client path. The `servers` block is excluded from the comparison — the build environment
  decides it, and `openapi-typescript` does not read it.
- `npm run sync-api` refuses a source spec that is polluted (carries KVK/VIES/GLEIF paths)
  or stale (asr-service sources changed after it was generated), instead of copying it.

The association's own path-scoped asr-service CI workflow is a downstream CI example.

**Never hand-edit the snapshot.** Refresh it: build asr-service, run `npm run sync-api`, and
commit the result. Hand-splicing was the de-facto practice on every snapshot-touching commit
between 2026-07-23 and COMP-475, because nothing caught it — and it had left the published
contract describing a System archive as a soft delete, which the code does not do.

The pollution the guards catch has a root cause fixed in the same ticket:
`mp.openapi.scan.exclude.packages` keeps the outbound `@RegisterRestClient` interfaces out of
the scan, so test-mode and package-mode builds now generate byte-identical specs.

### 7.4 Cross-stack Tests (tier 4, in-repo browser)

The chosen browser framework is **Playwright for Java, driving Chromium**, decided in [ADR-00015](../09-decisions/00015-e2e-playwright-chromium-failsafe.md). It is a **test-scoped, pinned** Maven dependency bound to **Maven Failsafe**: `*BrowserE2EIT` classes carry `@Tag("requires-database")` and `@Tag("browser-e2e")`. A plain local `./mvnw verify` on a Docker host runs them alongside the DB integration tests; a Docker-less run (`-DskipITs=true`) activates the `no-docker` profile and reports them **SKIPPED**, never green (mirroring the DB/IT gating). **The PR build does not run them:** `asr-service-ci` builds with `-Pci-skip-browser-e2e`, and the tier runs in its own non-blocking workflow (`asr-service-browser-e2e`, nightly and on manual dispatch, `-Pci-only-browser-e2e`).

This names the **tooling only**; it does **not** decide the ASR portal frontend stack (that was decided later — ADR-00028, the BFF + Vue portal these suites drive, since split into `asr-participant-portal` and `asr-admin-portal` by ADR-00033).

**Admission rule (ADR-00023, 2026-08-11).** A new `*BrowserE2EIT` must name something only
the real stack can prove — a real token, a real IdP redirect, a real row persisted and read
back through the real endpoint. "The screen shows the right thing" and "clicking calls the
right endpoint" are §7.5 by definition and do not qualify. The 15 classes that predated this
rule (plus 4 more added before the migration landed, 19 total) have been triaged under
COMP-477: 17 were migrated to their correct tier, and 2 were kept (`ActivationSetPasswordBrowserE2EIT`,
`BffLinkStepUpBrowserE2EIT`) because each names a real-stack-only claim; the first was rewritten onto the
admin invitation when self-service intake stopped mailing a set-password link (TDR-CORE-0072), and deleted when
the invitation moved off that link too (TDR-CORE-0076). None of them is precedent for a new class.

**Four classes exist today**, all under `org.bdinetwork.asr.onboarding.keycloak`: `BffLinkStepUpBrowserE2EIT`, and three added after the migration that each pass the admission rule — `OrgSelectionLoginBrowserE2EIT`, `SelfServiceIntakeEmailOtpBrowserE2EIT` and `InvitedApplicantEmailOtpBrowserE2EIT`. [`bdi-core/docs/agents/test-tiers.md`](../../agents/test-tiers.md) carries the real-stack-only claim each one names.

### 7.5 Frontend Tests (tier 2, vitest on a stub backend)

Each portal (`asr-participant-portal`, `asr-admin-portal`) is tested **independently, with no backend running**: it starts, renders the
right thing, and an action calls the right endpoint. This is the primary proof of frontend
behaviour.

- vitest + `@vue/test-utils`, run by `npm run test` (ESLint, then vitest) from each portal's `src/main/webui`. `./mvnw verify` on a portal module runs the same pipeline through Quinoa, so CI never invokes npm directly.
- **Use Cases & 4-State Visual Completeness**: Every view and card is verified across four states: (1) Loading/Skeleton, (2) Empty, (3) Populated, and (4) Error/Toast banner.
- **No Raw UI Line Coverage**: Template markup is excluded from line coverage thresholds to prevent brittle DOM snapshot tests and maintenance drag; target `>= 80%` branch coverage on pure composables (`use*`), state machines, and business utility functions.
- **Form Action & Payload Contracts**: 100% of submit and mutation actions verify that outbound payloads match the schemas generated from OpenAPI contracts.
- The stub is the mock data source at `bdi-core/portal-shared/src/data/mock/` — the same seam the real `openapi-fetch` client implements, so a spec exercises the real component wiring. Both portals build on the shared sources in `bdi-core/portal-shared/`.
- **Types come from the generated OpenAPI types, never hand-authored** ([TDR-CORE-0010](../09-decisions/tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md)):
  `bdi-core/portal-shared/src/data/types.ts` re-exports `components['schemas'][…]` and fixtures are declared `satisfies` those types, so a renamed backend field is a **compile error**. This is the entire reason a stub-backed tier is safe to rely on; §7.3 describes the guards that keep the snapshot those types come from honest.
- Explicitly **not** integration with the backend. A spec that wants a real backend belongs
  in §7.4, and has to pass §7.4's admission rule to get there.

---

## 8. Commit Message Standards

Follow Conventional Commits:

```
feat(COMP-18): add KvK verification review workflow
fix(COMP-42): correct timezone handling in date display
docs(COMP-108): update API documentation for identifiers
refactor(COMP-146): standardise naming across participant package
test(COMP-239): add E2E tests for participant creation
chore(COMP-104): bump Quarkus to 3.35.0
proto(COMP-250): throwaway prototype exploring the enrichment fact seam
```

**Format:**
```
<type>(COMP-<n>[; extra]): <short description>

<optional longer description>

<optional footer>
```

Permitted types: `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`,
`ci`, `chore`, `revert`, `proto` (throwaway prototype commits, never merged).
`.githooks/commit-msg` enforces this and is the source of truth for the list.

The scope is NOT optional: it must begin with the Jira ticket id `COMP-<n>`
(optional `; extra` notes may follow — `fix(COMP-42; identifier_uri): …`).

---

## 9. User-Facing Text and Messages

All texts displayed to end-users (applicants, administrators) must be written in plain, simple language that avoids technical jargon.

### 9.1 Plain Language and Jargon

Avoid technical terms, internal identifiers, or implementation details. The reader should not need to know the technical architecture to understand a status or requirement.

```
✓ GOOD:
"European identifier (EUID) is present"
"Signatory is authorised to represent the company"
"Manual review of register data"

✗ BAD:
"The onboarding request must carry a derived EUID identifier"
"An enrichment-derived identifier value differed from an already-verified identifier"
```

### 9.2 Positive Phrasing

Formulate evaluation checks and requirements as positive statements (requirements met) rather than failure descriptions. This ensures the admin knows what is valid rather than just what failed.

```
✓ GOOD:
"Company is active in the business register"
"VAT number is valid"

✗ BAD:
"The company is no longer listed as active"
"The VAT number is invalid or could not be verified"
```

### 9.3 Localisation (i18n)

- **Technical IDs**: Use American English (en-US) for code-level identifiers, property keys, and technical IDs (e.g., `authorized-to-sign`).
- **User-facing Text**: Use British English (en-GB) for all user-facing labels and messages in English (e.g., "Authorised to sign", "Organisation").
- **Supported locales**: `en-GB` (default), `nl-NL` and `de-DE` ([ADR-00016](../09-decisions/00016-language-support-and-documentation-policy.md)). The list is `bdi-core/portal-shared/src/i18n/supported-locales.json`, and asr-service keeps its own copy in `asr-service/src/main/resources/i18n/supported-locales.json` (a participant-portal vitest spec keeps the copy equal to the installed `@basic-data-infrastructure/core-ui` package's); the portal catalogues are `bdi-core/portal-shared/src/i18n/locales/*.json`, the backend bundles `asr-service/src/main/resources/messages/msg*.properties` (e-mail and message texts) and `ValidationMessages.properties`. A vitest spec keeps the locale catalogues at key parity.
- **Translations**: Ensure Dutch and German translations match the plain-language and positive-phrasing requirements.
- **Mandatory i18n**: All user-facing text MUST be localised through the framework's i18n mechanism. Never hard-code text in Vue components or Java DTOs that are intended for direct display.

### 9.4 Dynamic Content and Error Messages

- **Backend-Supplied Keys**: For dynamic content such as error messages, activity kinds, or reason codes, the backend SHOULD provide a technical key (e.g., `invalid-email`, `reminder-sent`) rather than a pre-rendered human-readable string. For errors the key travels in the RFC 9457 body: the problem `type` URN and, per field, `errors[].key` (§3.2, [TDR-CORE-0047](../09-decisions/tdr/TDR-CORE-0047-frontend-i18n-onboarding-refusal.md)).
- **Frontend Translation**: The frontend is responsible for translating these technical keys into the user's locale using the i18n resource files. This ensures consistency and allows for locale-specific phrasing.
- **Mapping Fallbacks**: When mapping a new backend key, ensure a corresponding entry exists in the frontend's i18n files. A generic fallback (e.g., "Activity recorded") should only be used for unexpected or future keys that the current frontend version does not yet recognize.

---

## 10. Summary Checklist

When writing code, verify:

- [ ] Database columns use `snake_case` with consistent prefixes; audit columns are `created_at`/`created_by`/`updated_at`/`updated_by`.
- [ ] Database timestamps use `TIMESTAMP WITH TIME ZONE`.
- [ ] API routes carry a version segment and use `kebab-case` for paths; `camelCase` for path params, query params and JSON properties.
- [ ] Java classes/records/interfaces use `PascalCase`; methods/variables `camelCase`; constants `UPPER_SNAKE_CASE`.
- [ ] DTOs are immutable (`record`), live in a `dto` package and end in `Req`/`Resp`; closed sets of outcomes are `sealed interface`s.
- [ ] Dates use `java.time.*`; API serialises as ISO 8601 with `Z`.
- [ ] SQL is parameter-bound (Panache or `setParameter`); no string concatenation of user input.
- [ ] No secrets committed; secrets resolved via Quarkus configuration from the secret store.
- [ ] Every endpoint method declares `@RolesAllowed(Roles.…)` / `@PermitAll` / `@DenyAll` (§4.3, TDR-CORE-0031), runs on a virtual thread and exposes no reactive type or entity.
- [ ] Owner-scoped endpoints back the role check with a data-dependent ownership check (§4.4), enforced below the resource layer and evaluated before state.
- [ ] Every owner-scoped endpoint has a test proving a same-role non-owner is rejected with `403` (§7.2), not just an owner happy-path test.
- [ ] Cross-module access touches only the seam (module root + `dto` + `exceptions`); no production `import` of another module's `internal..`, not even in a `{@link}` (§5.2, ADR-00022).
- [ ] Error responses follow RFC 9457 (Problem Details): domain exceptions extend `ProblemException`; nothing builds an error body by hand (§3.2, TDR-CORE-0045).
- [ ] `./mvnw spotless:apply` has been run; no wildcard imports (§5.3).
- [ ] New packages have a `package-info.java` with `@NullMarked` (§5.4).
- [ ] Public REST methods have a doc comment and OpenAPI annotations explaining behaviour and contracts (§6.1).
- [ ] The committed `openapi.json` snapshot was **regenerated, not hand-edited** (§7.3 — `npm run sync-api` after an asr-service build; `OpenApiContractSnapshotTest` fails the build otherwise).
- [ ] Each new test is in the tier its surface dictates (§7.0) — frontend behaviour in §7.5, never a new `*BrowserE2EIT`.
- [ ] Test coverage on the touched package meets the §7.1 target (80% floor, >90% on business logic) — a target, not yet a build gate.
- [ ] User-facing text uses plain language, avoids jargon, and uses positive phrasing (§9).

---

## Open Questions

- ~~**Frontend stack**~~ — **closed** by [ADR-00028](../09-decisions/00028-asr-portal-frontend-stack.md): Quarkus + Quinoa BFF serving a Vue 3 SPA (`asr-frontend` then; split into `asr-participant-portal` and `asr-admin-portal` by [ADR-00033](../09-decisions/00033-split-admin-and-participant-portals-and-realms.md)). Listed as open long after the decision landed, and ADR-00023 pointed here for it; kept visible as a closed entry rather than deleted so the stale cross-reference resolves.
- **OpenAPI versioning**: how do we evolve `/v1` → `/v2`? [TDR-CORE-0033](../09-decisions/tdr/TDR-CORE-0033-mandate-versioning-in-rest-resource-paths.md) mandates the version segment and the build enforces it; the deprecation policy and concurrent-version support remain TBD.
- **Coverage gate**: when `jacoco:check` and the vitest thresholds start failing the build (COMP-1859, per [ADR-00023](../09-decisions/00023-test-strategy.md)).

---

**Questions or clarifications?** See [AGENTS.md](../../../../AGENTS.md) or ask in project discussions.
