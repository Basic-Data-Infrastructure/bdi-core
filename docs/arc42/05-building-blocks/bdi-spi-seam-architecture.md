---
status: Draft
lastUpdate: 2026-12-08
derived-at: 9e0627fa7
derived-from:
  - asr-service/src/main/java/org/bdinetwork/marketplace/asr/
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/
  - asr-service/src/main/java/org/bdinetwork/asr/participant/
  - asr-service/src/main/java/org/bdinetwork/asr/participant/ParticipantService.java
  - asr-service/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantServiceImpl.java
  - asr-service/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantStatusChangedEvent.java
  - asr-service/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantActivityAssembler.java
  - asr-service/src/main/java/org/bdinetwork/asr/participant/rest/ParticipantResource.java
  - asr-service/src/main/java/org/bdinetwork/asr/attribute/
  - asr-service/src/main/java/org/bdinetwork/asr/document/
  - asr-service/src/main/java/org/bdinetwork/asr/common/
  - asr-service/src/main/java/org/bdinetwork/asr/governance/
  - asr-service/src/main/java/org/bdinetwork/asr/system/rest/SystemResource.java
  - asr-service/src/main/java/org/bdinetwork/asr/system/SystemService.java
  - asr-service/src/main/java/org/bdinetwork/asr/system/internal/SystemServiceImpl.java
  - asr-service/src/main/java/org/bdinetwork/asr/system/exceptions/
  - asr-service/src/main/java/org/bdinetwork/asr/backgroundtask/
  - asr-service/src/main/java/org/bdinetwork/asr/participant/exceptions/
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/keycloak/KeycloakIdentityResolver.java
  - asr-service/src/main/resources/application.properties
  - asr-service/src/test/java/org/bdinetwork/asr/ModuleBoundaryTest.java
  - asr-service/src/test/java/org/bdinetwork/asr/onboarding/OnboardingFixtures.java
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md
  - bdi-core/docs/arc42/09-decisions/00009-layered-source-code-structure.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md
  - bdi-core/docs/arc42/09-decisions/00012-onboarding-request-lifecycle-transition-seam.md
  - bdi-core/docs/arc42/09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md
  - bdi-core/docs/arc42/09-decisions/00021-document-store-objectstorageprovider-seam.md
  - bdi-core/docs/arc42/09-decisions/00022-module-seam-pattern.md
  - bdi-core/docs/arc42/09-decisions/00027-frontend-auth-bff-via-quarkus-oidc.md
  - bdi-core/docs/arc42/09-decisions/00031-onboarding-approval-promotes-to-participant.md
  - bdi-core/docs/arc42/09-decisions/00024-onboarding-evaluator-seam.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0006-evidence-module-carve-and-caller-resolved-ownership.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0055-primary-business-register-identifier-precedence.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0058-admin-judgement-recorded-as-evidence.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0114-generic-admin-judgement-evidence-mechanism.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0059-check-declares-its-own-evidence.md
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/PromotionPolicy.java
  - asr-service/src/main/java/org/bdinetwork/asr/onboarding/internal/AttributePromotion.java
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0071-promotion-policy-per-association.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0063-participant-suspension-mutation-lock.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0040-system-suspension.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0051-descriptive-audit-log-with-actor-resolution.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0054-stable-organization-mapping.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0070-check-declares-the-attestations-it-read.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0085-background-tasks-status-table-no-resume-stale-on-read.md
---

# BDI Core SPI & Seam Architecture (as-built)

This document is the **as-built (IST)** view of Core seams in the current monorepo and how an association application uses
them today, with the focus the architecture board asked for — the **SPIs** (Service Provider Interfaces) and the
**seams** the system is being grown along. An association application's aspirational
(SOLL) Building Block View is an example of a downstream target system; this document
describes the running one and marks, per element, whether it is **implemented**, **stubbed**, or **shape-only**
(interface present, no driver yet).

> **Scope.** Only the seam-bearing parts of the service. The full data model is
> in [ASR Data Model](association-register-data-model.md); an association application's target component tree is in
> its own Building Blocks document. Runtime flows that are *not* about a
> seam (M2M authentication) live in their own building-block docs.
>
> **Layer boundary.** Downstream code and documentation listed as sources or linked below support the as-built association
> examples only. They are provenance, not authorities for Core contracts; changes to downstream examples do not oblige
> Core owners to change a contract or this document.
>
> **Placeholders.** `Association*` class names and `<association>.asr` packages stand for the association
> application's own classes and packages; they are not part of Core.

## How to keep this document alive

This is a **living document**. Each diagram below carries a `<!-- derived-from -->` comment naming the Core contracts it
reflects and, where useful, the current association implementation example. The contract is:

- **A Core contract change updates its diagram in the same PR.** If a Core-owned SPI changes, add or remove a Core
  implementor, add a lifecycle verb, or move the seam from packages to Quarkus extensions
  ([TDR-CORE-0109](../09-decisions/tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md) phase 2), update the matching diagram here.
  The `derived-from` list is provenance, not a blanket watch-list: downstream implementation changes may refresh an
  example but do not require a Core contract change.
- **Status markers are part of the diagram.** When a `stub` becomes real or a `shape-only` interface gets its first
  implementor, flip the marker and the legend note. The markers are the difference between this doc and the SOLL one.
- **The glossary is the authority for names.** Terms used here (Claim Verification Provider, Verified Claim Set,
  Attestation, Lifecycle verb, Enrichment, Intake Country, Actor) are defined in [
  `bdi-core/docs/arc42/12-glossary/GLOSSARY.md`](../12-glossary/GLOSSARY.md) and the [arc42 glossary](../12-glossary/bdi-glossary.md). Don't redefine
  them here.

Legend used throughout:

| Marker         | Meaning                                                                                                     |
|----------------|-------------------------------------------------------------------------------------------------------------|
| ✅ implemented | code exists and is wired into a runtime path                                                                |
| 🟡 stubbed     | wired, but the external edge is faked (e.g. broker claims come from a test source, not a live signed token) |
| ⚪ shape-only  | interface defined, **no implementor** yet — a marked seam                                                   |
| 🔒 core-only   | exists in the pure core but has no driver (endpoint / scheduler) wired                                      |

---

## 1. System context (C4 Level 1)

Who and what the seam-bearing service talks to. The two **external seams** — Keycloak-as-broker for identity, and
register sources for claims — are where the SPIs sit.

<!-- derived-from: org/bdinetwork/asr/onboarding/, org/bdinetwork/asr/participant/, marketplace/asr/eherkenning/, asr/document/, TDR-CORE-0107, TDR-CORE-0108, ADR-00014, ADR-00021, ADR-00031 -->

```mermaid
graph TB
    applicant["👤 Applicant / Requestor<br/>(same person, two phases)"]
    admin["👤 Admin<br/>(reviewer)"]
    sysacct["⚙️ Expiry service account<br/>⚪ future — shell verb removed (COMP-372)"]
    consumer["🤖 M2M Consumer"]

    subgraph asr["asr-service (Quarkus, Java 25)"]
        core["Core + SPI<br/>org.bdinetwork.asr"]
    end

    kc["🔑 Keycloak<br/>IdP + broker"]
    eh["eHerkenning broker<br/>(Signicat OIDC facade)<br/>🟡 simulated realm"]
    reg["Register sources<br/>KvK / VIES / GLEIF / KBO<br/>✅ polled by Review Enrichers<br/>(KvK / KBO key-gated;<br/>VIES / GLEIF keyless, on by default)"]
    obj["Object store<br/>MinIO / S3<br/>⚪ future — Postgres today"]
    pg[("PostgreSQL")]

    applicant -->|"intake (anonymous), edit, step-up"| core
    admin -->|"review verbs"| core
    sysacct -.->|"expire sweep ⚪ future"| core
    consumer -->|"access token via client-credentials"| kc

    core -->|"persists (incl. document bytes today)"| pg
    core -->|"OIDC resource server + admin client"| kc
    core -->|"mints the admitted participant's organization<br/>Organizations Admin API ✅ (needs manage-realm)"| kc
    kc -.->|"federates (first-broker-login)"| eh
    core -->|"register polls — Review Enrichment Run"| reg
    core -.->|"future document bytes via ObjectStorageProvider"| obj

    classDef stub stroke-dasharray: 5 5;
    class eh,obj,sysacct stub;
```

**Read this as:** the applicant and admin drive the service directly; the service never talks to eHerkenning —
**Keycloak brokers it** ([TDR-CORE-0108](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md)), and ASR only ever
consumes a broker-neutral result. Register sources are now really called: the Review Enrichment Run polls them through
the marketplace Review Enrichers (KvK / KBO / VIES / GLEIF —
the [enrichment seam doc](onboarding-enrichment-seam.md) owns that architecture). The paid KvK and KBO channels
register only where a deployment injects their key; VIES and GLEIF are keyless and on by default — GLEIF behind the
`gleif.enabled` flag a deployment can turn off (`application.properties`).
The older [
`BackendEvidenceVerificationProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/BackendEvidenceVerificationProvider.java)
(§3) remains shape-only — whether it folds into the enricher seam is recorded convergence debt. An external object store
is likewise a declared future seam (the [
`ObjectStorageProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/ObjectStorageProvider.java),
§3, [ADR-00021](../09-decisions/00021-document-store-objectstorageprovider-seam.md)) — document bytes live in PostgreSQL
today. Keycloak is no longer only read from and authenticated against: since COMP-388 the service also **writes** to it,
minting an admitted participant's own organization through the Organizations Admin API (§4). That is the first identity
mutation the service performs, and it is server-side only — never a user-driven proxy verb
([TDR-CORE-0107](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md), whose remaining user-facing mutations stay undecided).
Its price is a realm-wide `manage-realm` grant on the service account, because Keycloak 26 offers no narrower
organization-write role — recorded and accepted in that ADR.

---

## 2. Layered packages & the SPI seam (C4 Level 2)

The single deployable is split into **three package layers**
([ADR-00009](../09-decisions/00009-layered-source-code-structure.md), [TDR-CORE-0109](../09-decisions/tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md)
phase 1). Each core (`org.bdinetwork.asr.*`) domain module's own root package is the **seam** (per-domain SPI
layout, TDR-CORE-0109's amendment — replacing the single catch-all `org.bdinetwork.asr.spi`): the core
defines the interfaces, and the marketplace and consortium layers plug in implementations discovered via CDI. The core
never imports downward. This was one packed diagram until it grew too wide to read; it is now two, split by concern —
**§2.1** who plugs into the SPI seam, **§2.2** how the core wires its own internals once a request is inside it. `svc`,
`shell` and `pgOsp` appear in both: §2.1 shows them as the seam's own implementors, §2.2 shows what they do once
called.

### 2.1 Providers implementing the SPI seam

<!-- derived-from: org/bdinetwork/asr/onboarding/, org/bdinetwork/asr/attribute/, org/bdinetwork/asr/common/, org/bdinetwork/asr/document/, marketplace/asr/, ADR-00009, TDR-CORE-0109, ADR-00021 -->

```mermaid
graph TB
    subgraph assocapp["association application packages — association-specific"]
        direction TB
        assocAssoc["ExampleAssociationProvider ✅"]
        assocPromo["AssociationPromotionPolicy ✅"]
        assocCountry["AssociationCountryOnboardingProvider<br/>(abstract skeleton, owns the intake/edit endpoints)<br/>+ NL / BE / DE subclasses ✅"]
        assocEval["AssociationNl / AssociationBe / AssociationDe<br/>OnboardingEvaluator ✅"]
        assocEnr["AssociationNl / AssociationBe Submission-<br/>and ReviewEnricher (composition) ✅"]
        assocAssoc ~~~ assocPromo ~~~ assocCountry ~~~ assocEval ~~~ assocEnr
    end

    subgraph mkt["org.bdinetwork.marketplace.asr — reusable implementations"]
        direction TB
        ehProv["EHerkenningClaimVerificationProvider 🟡"]
        defEval["DefaultOnboardingEvaluator<br/>(floor for evaluator-less countries) ✅"]
        mkChecks["onboarding checks<br/>(22 OnboardingCheck impls, incl. the<br/>per-scheme identifier verified family<br/>and AliasSchemeIdentifierCheck) ✅"]
        mkEnr["register enrichers + steps<br/>KvK / KBO / VIES / GLEIF, EUID, VAT ✅"]
        smtp["SmtpEmailProvider ✅"]
        mkDet["EHerkenning- / Document-<br/>EvidenceDetailsProvider ✅"]
        ehProv ~~~ defEval ~~~ mkChecks ~~~ mkEnr ~~~ smtp ~~~ mkDet
    end

    subgraph coreImpl["org.bdinetwork.asr — core (self-hosted SPI implementations)"]
        direction TB
        svc["onboarding per-duty seams<br/>(implements OnboardingCallback,<br/>internal wiring: §2.2) ✅"]
        shell["OnboardingTransitions<br/>(implements OnboardingEditor,<br/>internal wiring: §2.2) ✅"]
        pgOsp["PostgresObjectStorageProvider ✅"]
        adjProv["AdminJudgement- / TermsAndConditions-<br/>SignatureEvidence- / RegisterExtract-<br/>DetailsProvider ✅"]
        kcIdRes["KeycloakIdentityResolver ✅<br/>(cached, short negative cache)"]
        svc ~~~ shell ~~~ pgOsp ~~~ adjProv ~~~ kcIdRes
    end

    subgraph spi["⟦ SPI seam ⟧ core domain module roots (per-domain SPI layout, TDR-CORE-0109) — full contract catalogue: §3"]
        direction TB
        iOnb["OnboardingProvider"]
        iCb["OnboardingCallback"]
        iEd["OnboardingEditor"]
        iEval["OnboardingEvaluator<br/>+ OnboardingCheck"]
        iEnr["enrichment SPI family<br/>(SubmissionEnricher / ReviewEnricher /<br/>EnrichmentStep / EvidenceWriter …)"]
        iCvp["EvidenceVerificationProvider<br/>(Interactive / Backend)"]
        iDet["EvidenceDetailsSPI"]
        iAssoc["AssociationProvider"]
        iPromo["PromotionPolicy"]
        iOsp["ObjectStorageProvider"]
        iMail["EmailProvider"]
        iIdRes["IdentityResolver"]
        iOnb ~~~ iCb ~~~ iEd ~~~ iEval ~~~ iEnr ~~~ iCvp ~~~ iDet ~~~ iAssoc ~~~ iPromo ~~~ iOsp ~~~ iMail ~~~ iIdRes
    end

    assocCountry -.implements.-> iOnb
    assocEval -.implements.-> iEval
    assocEnr -.implements.-> iEnr
    assocAssoc -.implements.-> iAssoc
    assocPromo -.implements.-> iPromo
    ehProv -.implements.-> iCvp
    mkDet -.implements.-> iDet
    defEval -.implements.-> iEval
    mkChecks -.implements.-> iEval
    mkEnr -.implements.-> iEnr
    smtp -.implements.-> iMail
    svc -.implements.-> iCb
    shell -.implements.-> iEd
    pgOsp -.implements.-> iOsp
    adjProv -.implements.-> iDet
    kcIdRes -.implements.-> iIdRes

    assocCountry -->|"save + confirmation"| iCb
    assocCountry -->|"edit"| iEd

    classDef seam fill:#fff3cd,stroke:#d39e00;
    class iOnb,iCb,iEd,iEval,iEnr,iCvp,iDet,iAssoc,iPromo,iOsp,iMail,iIdRes seam;
```

**The dependency rule:** arrows of `implements` point **up** into the core's owning domain module (its own root
package); the core depends only on its own interfaces. The association's three country wizards (NL/BE/DE) share an abstract skeleton, 
`AssociationCountryOnboardingProvider` —
provider-driven intake (COMP-283/287): each provider owns its own JAX-RS intake `POST` and edit `PUT`, maps its national
DTO to the canonical one, and reaches the core only through [
`OnboardingCallback`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingCallback.java) (persist +
DTO-only confirmation) and [
`OnboardingEditor`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEditor.java) (guarded edit).
Only the country code, routes, DTOs and OpenAPI surface stay on the concrete subclasses. Swapping eHerkenning for a real
broker, or adding a new consortium, is an additive change in the upper layers — the core does not
move. [TDR-CORE-0109](../09-decisions/tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md) phase 2 (turning these layers into Quarkus
extensions / separate Maven modules) would harden this seam from a package boundary into a module boundary; **today it
is package-only**.

### 2.2 Core internal wiring — onboarding, documents, the participant module

<!-- derived-from: org/bdinetwork/asr/onboarding/, org/bdinetwork/asr/document/, org/bdinetwork/asr/participant/, org/bdinetwork/asr/participant/ParticipantService.java, org/bdinetwork/asr/participant/internal/ParticipantServiceImpl.java, org/bdinetwork/asr/participant/internal/ParticipantStatusChangedEvent.java, org/bdinetwork/asr/participant/internal/ParticipantActivityAssembler.java, org/bdinetwork/asr/participant/OwnParticipantGuard.java, org/bdinetwork/asr/participant/IdentifierRanking.java, org/bdinetwork/asr/system/rest/SystemResource.java, org/bdinetwork/asr/system/SystemService.java, org/bdinetwork/asr/system/internal/SystemServiceImpl.java, org/bdinetwork/asr/system/exceptions/, org/bdinetwork/asr/participant/exceptions/, marketplace/asr/checks/IdentifierAvailableCheck.java, ADR-00021, ADR-00031, TDR-CORE-0040, TDR-CORE-0052, TDR-CORE-0054, TDR-CORE-0055, TDR-CORE-0063, TDR-CORE-0071, COMP-882, COMP-975, COMP-980, COMP-977, COMP-978, COMP-1083, COMP-1105, COMP-1221, COMP-993, COMP-1651, COMP-1653, COMP-1922, COMP-1929, COMP-1935, COMP-2102 -->

```mermaid
graph TB
    subgraph coreL["org.bdinetwork.asr — core (internal wiring)"]
        direction TB
        svc["onboarding per-duty seams<br/>(OnboardingRoutes / Intake / Reads /<br/>Enrichment / AttributeTransitions —<br/>one impl, implements OnboardingCallback) ✅"]
        shell["OnboardingTransitions<br/>(transition shell,<br/>implements OnboardingEditor) ✅"]
        lc["OnboardingLifecycle<br/>(pure core) ✅"]
        docSvc["DocumentService<br/>(store boundary) ✅ GET /v1/documents/{id}"]
        pgOsp["PostgresObjectStorageProvider ✅<br/>(seam implementor: §2.1)"]
        repo["Repositories + JPA model ✅"]
        svc ~~~ shell ~~~ docSvc ~~~ pgOsp

        subgraph part["participant module (COMP-379 / COMP-388 / COMP-396 / COMP-882)"]
            direction TB
            admit["ParticipantAdmission<br/>(admit — the whole seam) ✅"]
            iOrg["⟦ module port ⟧<br/>ParticipantOrganizations"]
            aliasCfg["OrganizationAliasSchemes<br/>(@ConfigMapping — per-country<br/>primary register scheme) ✅"]
            kcOrg["KeycloakParticipantOrganizations ✅<br/>(internal.keycloak, @IfBuildProperty)<br/>+ Unconfigured… (@DefaultBean, fail-fast)"]
            partRes["ParticipantResource ✅<br/>GET list-all / mine / {id} / {id}/activities<br/>POST {id}/suspend / {id}/reactivate"]
            profAsm["ParticipantProfileAssembler ✅<br/>(internal)"]
            actAsm["ParticipantActivityAssembler ✅<br/>(internal)"]
            partSvc["ParticipantService<br/>(suspend/reactivate — cascades to<br/>the Participant's Systems;<br/>requireParticipantForUpdate row lock;<br/>isIdentifierHeld reads) ✅"]
            guard["OwnParticipantGuard ✅<br/>(row-level: resolveRead / resolveWrite —<br/>a suspended Participant writes nothing;<br/>resolveAsAssociationAdmin)"]
            rank["IdentifierRanking ✅<br/>(primary register identifier first)"]
            callerRes["CallerResolver ✅"]
            iCallerClaim["⟦ module port ⟧<br/>CallerOrganizationClaim"]
            admit ~~~ iOrg ~~~ aliasCfg ~~~ kcOrg ~~~ partRes ~~~ profAsm ~~~ actAsm ~~~ partSvc ~~~ guard ~~~ rank ~~~ callerRes ~~~ iCallerClaim
        end
    end

    iEval["OnboardingEvaluator<br/>(SPI — full catalogue: §2.1 / §3)"]
    iCvp["EvidenceVerificationProvider<br/>(SPI — full catalogue: §2.1 / §3)"]
    iOsp["ObjectStorageProvider<br/>(SPI — full catalogue: §2.1 / §3)"]
    mkChecksRef["onboarding checks<br/>(marketplace — §2.1) ✅"]

    shell -->|"submit / approve gates:<br/>evaluator resolved by Intake Country"| iEval
    shell -->|"startStepUp"| iCvp
    shell --> lc
    svc --> repo
    docSvc --> iOsp
    docSvc --> repo
    pgOsp -.implements.-> iOsp

    shell -->|"approve: promote the PromotionPolicy set<br/>(primary per ranking, derived identifiers)"| rank
    shell -->|"approve admits<br/>(same transaction)"| admit
    admit --> iOrg
    admit --> aliasCfg
    admit --> repo
    kcOrg -.implements.-> iOrg
    kcOrg -->|"Organizations Admin API"| kcOut(["🔑 Keycloak"])
    mkChecksRef -->|"identifier.alias-scheme<br/>reads the same policy"| aliasCfg
    mkChecksRef -->|"identifier.available:<br/>isIdentifierHeldByOtherThan"| partSvc

    partRes -->|"list / mine"| callerRes
    partRes -->|"by-id: resolveRead(caller, id),<br/>admin: resolveAsAssociationAdmin(id)"| guard
    sysRes["SystemResource ✅<br/>(system module)"] -->|"reads: resolveRead<br/>requestor mutations: resolveWrite"| guard
    sysRes -->|"create / update / archive /<br/>suspend / unsuspend"| sysSvc["SystemService ✅<br/>(archived: 409 · participant suspended:<br/>admin 409, member 403 · lock wait: 409)"]
    sysSvc -->|"every lifecycle verb first:<br/>requireParticipantForUpdate"| partSvc
    partRes -->|"assemble(participant)"| profAsm
    profAsm -->|"identifiers in rank order"| rank
    rank --> aliasCfg
    partRes -->|"activities: assemble(participant)"| actAsm
    partRes -->|"suspend / reactivate"| partSvc
    guard --> repo
    callerRes --> iCallerClaim
    iCallerClaim -.implements.-> tokenClaim["TokenCallerOrganizationClaim ✅<br/>(reads the organization claim off SecurityIdentity)"]
    profAsm --> repo
    actAsm --> repo
    partSvc --> repo
    partSvc -->|"suspend cascades onto active Systems only<br/>(archived and already-suspended skipped)<br/>reactivate does not cascade"| sysSvc
    partSvc -->|"fires"| statusEvt(["ParticipantStatusChangedEvent ✅<br/>(notifies the participant by email)"])

    classDef seam fill:#fff3cd,stroke:#d39e00;
    class iEval,iCvp,iOsp,iOrg,iCallerClaim seam;
```

**The participant module's second seam started as a read, not a write (
COMP-396/COMP-600, [ADR-00027](../09-decisions/00027-frontend-auth-bff-via-quarkus-oidc.md) Amendment 1 point 3), and
gained its first mutation with participant suspend/reactivate (COMP-882/975/980).** [
`ParticipantResource`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/rest/ParticipantResource.java)
exposes `GET /v1/participants` (association-admin list-all, batched legal-name lookup), `GET /v1/participants/mine` (the
caller's own participants), `GET /v1/participants/{id}` (a single profile, row-level guarded), `GET
/v1/participants/{id}/activities` (the participant's activity feed, assembled by [
`ParticipantActivityAssembler`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantActivityAssembler.java)
naming each actor through the `IdentityResolver` port as `actorName` plus `actorResolution` — §3), and `POST /v1/participants/{id}/suspend` / `POST /v1/participants/{id}/reactivate`. Both
mutations go through [
`ParticipantService`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantService.java)
(implemented by `ParticipantServiceImpl`): a flat two-state `Participant.Status{Active,Suspended}` guard — not a full
transition table like [the onboarding-request lifecycle](#4-seam-onboarding-request-lifecycle-adr-00012) — that fires
`ParticipantStatusChangedEvent`, which notifies the participant by email. Suspend cascades onto the participant's
`System`s; reactivate does not, so each system stays suspended until it is unsuspended on its own. Suspend holds the
Participant's row lock and reads
[`SystemService.states`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/SystemService.java) once under it,
suspending only the `ACTIVE` systems: an already-suspended one keeps its suspension, and an archived one is skipped.
ASR's own `archive` cannot land after that read, because it takes the same lock; a client removed outside ASR still
can, and its suspend then throws
[`SystemArchivedException`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/exceptions/SystemArchivedException.java),
which the cascade skips without rolling back the participant's transaction. The same exception guards every System edit
and lifecycle verb: [`SystemServiceImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/internal/SystemServiceImpl.java)
refuses `update`, `suspend`, `suspendCascadedFrom` and `unsuspend` on an archived system, and `archive` on a system
that already has its archive record (archive is terminal and happens once; a system whose Keycloak client is gone but
that has no record is archived, which writes the record). The central mapper renders it as `409` "System archived"
(COMP-993, COMP-1651, COMP-2102). "Archived" means what `states()` reports — an archive record *or* a Keycloak client
that is gone — because Keycloak is the ground truth
([TDR-CORE-0052](../09-decisions/tdr/TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md), Amendment 1).

**Every System lifecycle verb serializes on the owning Participant's lock
([TDR-CORE-0063](../09-decisions/tdr/TDR-CORE-0063-participant-suspension-mutation-lock.md)).** Each verb first calls
`ParticipantService.requireParticipantForUpdate` — the same `PESSIMISTIC_WRITE` row lock `suspend` and `reactivate`
take — so a system write and a participant suspension can never interleave; a lock not granted within
`asr.participant.lock-timeout` answers `409` "Participant busy"
([`ParticipantBusyException`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/exceptions/ParticipantBusyException.java)).
The verbs take a `SystemService.Caller` (the actor plus its stated association-admin role) and decide under that lock
what the role may do: a member of a `Suspended` Participant is refused every write with `403`
([`MemberOfSuspendedParticipantException`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/exceptions/MemberOfSuspendedParticipantException.java)),
an association admin is refused `create` and `unsuspend` for a `Suspended` Participant with `409`
([`ParticipantSuspendedException`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/exceptions/ParticipantSuspendedException.java)),
and only an association admin lifts a suspension the association imposed directly on a system (`403`
[`SystemSuspendedByAssociationException`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/exceptions/SystemSuspendedByAssociationException.java),
[TDR-CORE-0040](../09-decisions/tdr/TDR-CORE-0040-system-suspension.md)). While the Participant is suspended its members also no longer
read a system's client secret. The edge role check stays coarse; the row-level authorization is [
`OwnParticipantGuard`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/OwnParticipantGuard.java), a
named, separately-testable component that matches the path id against the caller's own `keycloakOrganizationId`s and
answers a uniform `404` whether the id belongs to someone else or does not exist at all — the same non-leaking shape §4
uses for onboarding ownership. It has three entry points. `resolveRead` answers regardless of the Participant's status.
`resolveWrite` additionally refuses a `Suspended` Participant with `403`
([TDR-CORE-0063](../09-decisions/tdr/TDR-CORE-0063-participant-suspension-mutation-lock.md)): [
`SystemResource`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/rest/SystemResource.java) routes every
requestor-side system mutation through it, and lets an association admin bypass the guard so suspension cascades and
admin management still work. That early `403` is a fast path only: the binding member check is the one `SystemService`
repeats under the Participant's lock (above), so a write that waited behind a suspension is still refused. `resolveAsAssociationAdmin` serves the by-id profile to an association admin for any
Participant (COMP-1083), because the back office carries no organization claim to match. Both `mine()` and the guard read the caller's organizations through [
`CallerResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/CallerResolver.java), which parses [
`Caller`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/Caller.java) from the token's `organization`
claim via the module port [
`CallerOrganizationClaim`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/CallerOrganizationClaim.java) —
implemented by [
`TokenCallerOrganizationClaim`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/TokenCallerOrganizationClaim.java),
and injectable so tests substitute a fake claim shape without minting a JWT. `Caller` never throws on a malformed claim:
an absent, empty, or unrecognised shape yields an empty organization set and the guard fails closed (`403`). [
`ParticipantProfileAssembler`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantProfileAssembler.java)
builds the full [
`ParticipantProfileResp`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/dto/ParticipantProfileResp.java)
(legal entity, identifiers, terms signature, contacts, linked systems) from the resolved `Participant`, listing the
identifiers in [
`IdentifierRanking`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/IdentifierRanking.java) order —
the country's business-register identifier first and flagged `primary`, the rest alphabetically by URI, with the scheme
read from `OrganizationAliasSchemes` ([TDR-CORE-0055](../09-decisions/tdr/TDR-CORE-0055-primary-business-register-identifier-precedence.md)) —
and filtering soft-deleted rows by hand since [no `@Where`/`@SQLRestriction` exists anywhere in the model](association-register-data-model.md)
(COMP-395 tracks the repo-wide fix).

**Not every seam is an SPI ([ADR-00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md),
COMP-379/388).** The participant module shows the other kind. Its own seam, [
`ParticipantAdmission`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantAdmission.java), is
an *in-process module* boundary (§6) — one verb a sibling module calls, not a plug-in point for an outer layer. Its [
`ParticipantOrganizations`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantOrganizations.java)
is a **module-owned port**: it abstracts an external system for one module's benefit, so it lives in the participant
module and *not* at another domain module's root (per-domain SPI layout, TDR-CORE-0109's amendment), and its
implementations live in that module's hidden `internal.keycloak`
zone rather than in an upper layer. The port is deliberately not borrowed from onboarding's user-level
`ApplicantAccountProvisioner` — that one provisions *users* and belongs to intake, so reusing it would point the
participant module at the onboarding seam and cycle the behavior graph. It carries the same trio the user-level
provisioner has: a live adapter, a `@DefaultBean` fail-fast stand-in that lets a Keycloak-less build boot, and a test
fake. The two arrows that reach *down* out of the marketplace layer in the diagram are plain dependencies, not
implementations: 
`AliasSchemeIdentifierCheck`
reads the core's [
`OrganizationAliasSchemes`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/OrganizationAliasSchemes.java)
so the gate and the admission's ranking cannot disagree about which scheme a country uses, and 
`IdentifierAvailableCheck`
asks [`ParticipantService`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantService.java)
`isIdentifierHeldByOtherThan` — the one held-by-any-participant rule (Active, Suspended and soft-deleted holders all
count) that registration, the check and admission's `isIdentifierHeld` share. For list pages that seam also offers
`withIdentifierHoldersPrefetched`, one of the core's prefetch seams built on
[`ScopedBatch`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/ScopedBatch.java): a batch bound for the
duration of one call on the calling thread, so no prefetched read can outlive it.

---

## 3. SPI catalogue (C4 Level 3)

The contracts across the core's domain module roots (`org.bdinetwork.asr.onboarding`, `org.bdinetwork.asr.attribute`,
`org.bdinetwork.asr.common`, `org.bdinetwork.asr.document`; per-domain SPI layout, TDR-CORE-0109's amendment), their
sub-interfaces, value types, and who implements each. This is the heart of the "specific attention to SPIs" request.

<!-- derived-from: org/bdinetwork/asr/onboarding/*.java, org/bdinetwork/asr/attribute/*.java, org/bdinetwork/asr/common/*.java, org/bdinetwork/asr/document/*.java, org/bdinetwork/asr/attribute/internal/AdminJudgementEvidenceDetailsProvider.java, marketplace/asr/checks/, org/bdinetwork/asr/common/IdentityResolver.java, org/bdinetwork/asr/attribute/EvidenceAudience.java, TDR-MARKETPLACE-0056, TDR-CORE-0058, TDR-CORE-0059, TDR-CORE-0070, COMP-1000, COMP-988, COMP-923, COMP-913, COMP-924, COMP-1033, COMP-1034, COMP-1035, COMP-1146, COMP-1150, COMP-1163, COMP-1164, COMP-1688, COMP-2105, COMP-2138, COMP-2153 -->

```mermaid
classDiagram
    direction TB

    class OnboardingProvider {
        <<SPI>>
        +supports(countryCode) boolean
        +entryUrl() String
        +editUrl() String
        +fieldOptions() Map
    }
    class OnboardingCallback {
        <<SPI core-side>>
        +save(CreateOnboardingReq, String applicantEmail) OnboardingReqResp
        +onboardingSucceeded(OnboardingReqResp) IntakeConfirmation
    }
    class OnboardingEditor {
        <<SPI core-side>>
        +edit(UUID, Actor, EditOnboardingReq) void
    }
    class OnboardingEvaluator {
        <<SPI>>
        +supports(intakeCountry) boolean
        +getAttributeRequirements(CheckView) List~AttributeRequirement~
        +approvalOverrideCeiling() Severity
        +evaluationOf(CheckView) Evaluation
    }
    class OnboardingCheck {
        <<SPI>>
        +checkId() String
        +evaluate(CheckView) CheckFinding
        +messageKey() String
        +defaultMessage() String
        +restatableByAdmin() boolean
        +consumedAttestations() Set~ConsumedAttestation~
    }
    class CheckFinding {
        <<record>>
        CheckOutcome outcome
        List~AttestationRead~ attestations
    }
    class AttestationRead {
        <<record>>
        UUID attestationId
        UUID evidenceId
        String evidenceType
        String attestationType
        AttestationSupport support
    }
    class AssociationProvider {
        <<SPI>>
        +getLegalName() String
        +getFriendlyName() String
    }
    class ObjectStorageProvider {
        <<SPI>>
        +put(UUID, InputStream) void
        +get(UUID) InputStream
    }
    class EmailProvider {
        <<SPI>>
        +send(EmailRequest) void
    }

    class EvidenceVerificationProvider {
        <<SPI base>>
        +validationSource() String
    }
    class InteractiveEvidenceVerificationProvider~C~ {
        <<SPI>>
        +start(AttributeWithEvidence) String
        +complete(AttributeWithEvidence, C) EvidenceOutcome
    }
    class BackendEvidenceVerificationProvider {
        <<SPI shape-only>>
        +verify(AttributeWithEvidence) Object
    }
    class EvidenceDetailsSPI {
        <<SPI>>
        +supports(String) boolean
        +controlEvidenceTypes() Set~String~
        +isControlEvidence(Evidence) boolean
        +getDetails(Evidence) Map
        +getDetails(Evidence, EvidenceAudience) Map
        +associationAdminDetails() Set~String~
        +withoutKeys(Map, Set)$ Map
        +getAssuranceLevel(Evidence) String
    }
    class EvidenceAudience {
        <<enum>>
        Admin
        Requestor
    }
    class IdentityResolver {
        <<SPI>>
        +resolve(UUID sub) ResolvedName
    }
    class ResolvedName {
        <<record>>
        NameResolution resolution
        String name
    }
    class NameResolution {
        <<enum>>
        Known
        FormerUser
        Unavailable
    }

    EvidenceVerificationProvider <|-- InteractiveEvidenceVerificationProvider
    EvidenceVerificationProvider <|-- BackendEvidenceVerificationProvider
    OnboardingEvaluator ..> OnboardingCheck : composes into requirements
    OnboardingCheck ..> CheckFinding
    CheckFinding ..> AttestationRead

    class AttributeWithEvidence {
        <<interface / subject>>
        +getEvidences() List~Evidence~
        +addEvidence(Evidence, Collection~String~) void
        +getValidationStatus() Status
    }
    class AssuranceLevel {
        <<enum>>
        LOW
        SUBSTANTIAL
        HIGH
    }
    class EvidenceOutcome {
        <<sealed>>
        Matched
        Mismatched
        Abandoned
    }

    InteractiveEvidenceVerificationProvider ..> AttributeWithEvidence
    InteractiveEvidenceVerificationProvider ..> EvidenceOutcome
    BackendEvidenceVerificationProvider ..> AttributeWithEvidence
    EvidenceDetailsSPI ..> AssuranceLevel
    EvidenceDetailsSPI ..> EvidenceAudience
    IdentityResolver ..> ResolvedName
    ResolvedName ..> NameResolution
```

The **enrichment SPI family** ([
`SubmissionEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/SubmissionEnricher.java) / [
`ReviewEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ReviewEnricher.java) / [
`OnboardingEnricher`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEnricher.java), [
`EnrichmentStep`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentStep.java), [
`EnrichmentFact`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/EnrichmentFact.java), [
`EvidenceWriter`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EvidenceWriter.java), [
`GuardEvaluator`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/GuardEvaluator.java) and the register
ports [`RegisterExtracts`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/RegisterExtracts.java), [
`RegisterFacts`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/RegisterFacts.java), [
`EnrichmentRuns`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/EnrichmentRuns.java)) also lives
across the onboarding and attribute module roots — with the VAT-verdict port 
`VatValidations` in the
marketplace `vies` package beside the VIES
enricher that feeds it — but is catalogued in its own living doc,
the [enrichment seam architecture](onboarding-enrichment-seam.md) — it is deliberately not duplicated here. The same
holds for the evaluation value types ([
`Evaluation`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/Evaluation.java), [
`CheckResult`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/CheckResult.java), [
`Severity`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/Severity.java), [
`Rollup`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/Rollup.java), [
`BooleanAttributeId`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/BooleanAttributeId.java), [
`AttributeRequirement`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/AttributeRequirement.java)).

**Which decisions count as
overridden ([TDR-CORE-0016](../09-decisions/tdr/TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md),
COMP-681):** an admin's Accept/Reject act snapshots every decision the country evaluator declared as an [
`AcceptedDecision`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/AcceptedDecision.java) —
the decision id, the backend's suggested `Rollup` at that moment, and the ids of that decision's evidence that was not
good. A snapshot is **overridden** when it carries a suggestion that was anything other than `GREEN`; a decision the
evaluator declared with no evidence at all carries no suggestion and is therefore never overridden. The audit trail
records only the overridden subset, so "the admin answered against the backend" is decided here and nowhere else.

**The decision rows ([ADR-00032](../09-decisions/00032-attributes-evidence-attestations.md) §1).** Each declared
decision is one `OnboardingDecisionAttribute` row on the request, and that row is the decision's only record: `submit`
and `resubmit` open it `Pending` for every declared decision that has none (a request sent back keeps the rows and
answers it has), the admin's per-decision answer moves it through `AttributeLifecycle.decisionAnswer`, `approve` moves
the still-`Pending` ones to `Verified`, and `reject` leaves them as they stand. No decision act writes a row of its own;
the overridden decisions ride the StatusChange audit, derived from the snapshot above. On promotion the Participant is
joined to every live decision row and the signed Terms and Conditions row — the same rows, one live join per attribute
(`uq_participant_decision_attribute_live`); judgements stay with the request.

**What a check reads, and what an admin may restate ([TDR-CORE-0070](../09-decisions/tdr/TDR-CORE-0070-check-declares-the-attestations-it-read.md),
[TDR-CORE-0058](../09-decisions/tdr/TDR-CORE-0058-admin-judgement-recorded-as-evidence.md)).** [
`OnboardingCheck`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingCheck.java)`.evaluate`
returns a [`CheckFinding`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/CheckFinding.java): the
outcome together with the [
`AttestationRead`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/AttestationRead.java)s the check read
to reach it, each naming the attestation, its evidence and the `AttestationSupport` that evidence gave it — `null` for a
check that reads no attestations, an empty list for one that looked and found none. There is no second evidence method,
so the declaration cannot drift from the read. `terms.signed` counts a signature that is not `Unsupported` and gates
submit; `terms.signature-accepted` needs it `Supported` and gates approval. The defaulted `restatableByAdmin` says whether the finding is the administrator's to state rather than a
register-computed fact. A check whose outcome an administrator decides reads a judgement recorded through the onboarding
seam [`OnboardingJudgements`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingJudgements.java)
(`recordJudgement` / `expireJudgement`, driven by `POST /v1/onboarding-requests/{requestId}/checks/{checkId}/judgement`
and `.../judgement/expire`, association-admin only). The judgement is an `AdminJudgement` [
`Evidence`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/entity/Evidence.java) row, carrying a
[`Verdict`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/Verdict.java) and a mandatory rationale, on
a judgement `OnboardingDecisionAttribute` keyed by check id; one live judgement per check, so a second is refused with
`409` until the first is expired. Its details reach the admin through the core [
`AdminJudgementEvidenceDetailsProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/internal/AdminJudgementEvidenceDetailsProvider.java)
(`EvidenceDetailsSPI`). 
`RegisterManualJudgementCheck`
(`register.manual-judgement`) and `terms.signatory-authorized` read their outcome this way.

**Who an evidence view names, and how a name is resolved.** An evidence view is built for an [
`EvidenceAudience`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceAudience.java): `Admin`
sees everything, `Requestor` sees the source and the time but never which association admin recorded or judged it.
Each `EvidenceDetailsSPI` provider declares the detail keys that name an admin (`associationAdminDetails`), and the
default `getDetails(Evidence, EvidenceAudience)` drops them for a requestor through the interface's one static strip
helper `withoutKeys`; a provider that overrides the view to skip the lookup (as `AdminJudgementEvidenceDetailsProvider`
does) calls the same helper, so the strip rule lives in one place. People are named at read time through the port [
`IdentityResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/IdentityResolver.java)`.resolve(sub)`,
which answers a [`ResolvedName`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/ResolvedName.java) — a
[`NameResolution`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/NameResolution.java) (`Known`,
`FormerUser`, `Unavailable`) plus the name, present exactly when `Known`. Every actor a response carries is one such
`{id, name, resolution}` value (`actorName` + `actorResolution` on the activity feeds, `EvidenceCreatorResp` on
evidence); there is no separate name-only lookup. The live [
`KeycloakIdentityResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/keycloak/KeycloakIdentityResolver.java)
caches an answer for `asr.identity-resolver.cache-ttl` and an answer given while Keycloak failed for the shorter
`asr.identity-resolver.negative-cache-ttl`, so an outage costs one timeout per actor per window rather than one per
read.

### SPI contracts (source)

The interfaces and value types, each at its owning domain module's root package (per-domain SPI layout,
TDR-CORE-0109's amendment): [
`OnboardingProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/onboarding/OnboardingProvider.java) · [
`OnboardingCallback`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingCallback.java) · [
`AssociationProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/common/AssociationProvider.java) · [
`ObjectStorageProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/ObjectStorageProvider.java) · [
`EvidenceVerificationProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/attribute/EvidenceVerificationProvider.java)
([
`Interactive`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/InteractiveEvidenceVerificationProvider.java) / [
`Backend`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/BackendEvidenceVerificationProvider.java)) · [
`EvidenceDetailsSPI`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceDetailsSPI.java) · 
`AssuranceLevel` · [
`EvidenceOutcome`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceOutcome.java) · [
`OnboardingEditor`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEditor.java) · [
`OnboardingEvaluator`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEvaluator.java) · [
`OnboardingCheck`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingCheck.java) · [
`CheckFinding`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/CheckFinding.java) · [
`AttestationRead`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/AttestationRead.java) · [
`ConsumedAttestation`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ConsumedAttestation.java) · [
`EvidenceAudience`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceAudience.java) · [
`IdentityResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/IdentityResolver.java). The
interactive/backend subject is the interface [
`AttributeWithEvidence`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/AttributeWithEvidence.java)
(implemented by `LegalEntityIdentifier` and `OnboardingDecisionAttribute`, each holding its evidence through [
`Attestation`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/entity/Attestation.java) rows,
[TDR-CORE-0069](../09-decisions/tdr/TDR-CORE-0069-attestation-link-table-shape.md)), and the produced record is an [
`Evidence`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/entity/Evidence.java). A writer asks [
`AttestationTypeResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/AttestationTypeResolver.java)
which Attestation Types the evidence attests for the request's Intake Country and passes them to
`EvidenceService.record`. The former
`VerifiedClaimSet`/`VerifiedClaim` value record was retired when claim verification became **evidence** verification
(the evidence module carve, ADR-00022 / TDR-CORE-0006).

### Implementor & status table

> **Downstream example:** The country-composition rows below describe the first association's current assembly, not Core-wide
> requirements. The association's own registered-company judgement TDR
> records that assembly's registered-company judgement; each association owns its own composition policy.

| SPI                                                                                                                                                                                                                                                                                               | Sub-interface                                                                                                                                          | Implementor(s)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        | Layer                 | Status                                                                |
|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------|-----------------------------------------------------------------------|
| [`OnboardingProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/onboarding/OnboardingProvider.java)                                                                                                                                                                                         | —                                                                                                                                                      | `AssociationCountryOnboardingProvider` (abstract skeleton) ← `AssociationNlOnboardingProvider`, `AssociationBeOnboardingProvider`, `AssociationDeOnboardingProvider`                | <association>.asr                | ✅                                                                    |
| [`OnboardingCallback`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingCallback.java)                                                                                                                                                                                         | —                                                                                                                                                      | [`OnboardingRequestServiceImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java) (also the impl behind the per-duty onboarding seams)                                                                                                                                                                                                                                                                                                                                    | core                  | ✅                                                                    |
| [`OnboardingEditor`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEditor.java)                                                                                                                                                                                             | —                                                                                                                                                      | [`OnboardingTransitionsImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java) (guards core-side; the only edit surface since COMP-372)                                                                                                                                                                                                                                                                                                                                      | core                  | ✅                                                                    |
| [`OnboardingEvaluator`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingEvaluator.java) ([ADR-00024](../09-decisions/00024-onboarding-evaluator-seam.md))                                                                                                                     | —                                                                                                                                                      | `DefaultOnboardingEvaluator` (floor), `AssociationNlOnboardingEvaluator`, `AssociationBeOnboardingEvaluator`, `AssociationDeOnboardingEvaluator`       | marketplace / <association>.asr  | ✅                                                                    |
| [`EvidenceTypeCatalogue`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceTypeCatalogue.java) ([ADR-00032](../09-decisions/00032-attributes-evidence-attestations.md) §7, [TDR-CORE-0067](../09-decisions/tdr/TDR-CORE-0067-attestation-type-vocabulary.md))                                    | —                                                                                                                                                      | [`DefaultEvidenceTypeCatalogue`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/internal/DefaultEvidenceTypeCatalogue.java) (core, supports every country), `AssociationNlEvidenceTypeCatalogue`, `AssociationBeEvidenceTypeCatalogue`, `AssociationDeEvidenceTypeCatalogue` — resolved by [`EvidenceTypeCatalogues`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/internal/EvidenceTypeCatalogues.java), which **unions** every applicable catalogue rather than picking one | core / <association>.asr         | ✅                                                                    |
| [`OnboardingCheck`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingCheck.java)                                                                                                                                                                                               | —                                                                                                                                                      | 22 reusable checks in `org.bdinetwork.marketplace.asr.checks` — incl. the per-scheme `identifier.<scheme>.verified` family (KvK / KBO / EUID / LEI) on the abstract `IdentifierSchemeVerifiedCheck` (TDR-MARKETPLACE-0056) beside the VIES-backed `identifier.vat-valid`, `VerificationOnFileCheck` (`verification.on-file`, matched eHerkenning or a live Mandate before submit), the judgement-backed `register.manual-judgement` / `terms.signatory-authorized` ([TDR-CORE-0058](../09-decisions/tdr/TDR-CORE-0058-admin-judgement-recorded-as-evidence.md)), and `AliasSchemeIdentifierCheck` (`identifier.alias-scheme`, COMP-388); the aggregate `identifier.verified` is `@Deprecated(forRemoval)`, and it and `identifier.kvk.verified` are composed by no evaluator (the association's registered-company judgement TDR)                                                                                                                                                                                                 | marketplace           | ✅                                                                    |
| Enrichment SPI family ([ADR-00026](../09-decisions/00026-onboarding-enricher-seam.md) / [00029](../09-decisions/00029-enrichment-fact-open-recorder-seam.md) / [00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md))                                                     | `SubmissionEnricher` / `ReviewEnricher` / `EnrichmentStep` / `EvidenceWriter` …                                                                        | register enrichers and steps in Marketplace modules (KvK / KBO / GLEIF / EUID / VAT) and `org.bdinetwork.marketplace.asr.vies` (VIES), composed per country in `<association>.asr` — full catalogue in the [enrichment seam doc](onboarding-enrichment-seam.md)                                                                                                                                                                                                               | marketplace / <association>.asr  | ✅                                                                    |
| [`AssociationProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/common/AssociationProvider.java)                                                                                                                                                                                       | —                                                                                                                                                      | `ExampleAssociationProvider`; no generic example provider is shipped                                                                                                                                                                                                                                                                                                                                                                                     | <association>.asr                | ✅ association implementation; no production injection point currently found |
| [`PromotionPolicy`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/PromotionPolicy.java) ([TDR-CORE-0071](../09-decisions/tdr/TDR-CORE-0071-promotion-policy-per-association.md)) | — | `AssociationPromotionPolicy` over core's [`DefaultPromotionPolicy`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/DefaultPromotionPolicy.java) | <association>.asr / core | ✅ |
| [`ObjectStorageProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/ObjectStorageProvider.java)                                                                                                                                                                                   | —                                                                                                                                                      | [`PostgresObjectStorageProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/internal/PostgresObjectStorageProvider.java)                                                                                                                                                                                                                                                                                                                                                                                         | core                  | ✅ seam + HTTP drivers (document download + evidence upload/download) |
| [`EvidenceVerificationProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/attribute/EvidenceVerificationProvider.java)                                                                                                                                                                     | [`InteractiveEvidenceVerificationProvider<C>`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/InteractiveEvidenceVerificationProvider.java) | `EHerkenningClaimVerificationProvider`                                                                                                                                                                                                                                                                                                                                                            | marketplace           | 🟡 broker stubbed                                                     |
| [`EvidenceVerificationProvider`](../../../bdi-core-spi/src/main/java/org/bdinetwork/asr/attribute/EvidenceVerificationProvider.java)                                                                                                                                                                     | [`BackendEvidenceVerificationProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/BackendEvidenceVerificationProvider.java)            | —                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     | —                     | ⚪ shape-only                                                         |
| [`EvidenceDetailsSPI`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceDetailsSPI.java)                                                                                                                                                                                         | —                                                                                                                                                      | `EHerkenningEvidenceDetailsProvider`, `DocumentEvidenceDetailsProvider`, [`AdminJudgementEvidenceDetailsProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/internal/AdminJudgementEvidenceDetailsProvider.java) (core, `AdminJudgement` evidence), [`TermsAndConditionsSignatureEvidenceDetailsProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/internal/TermsAndConditionsSignatureEvidenceDetailsProvider.java) (core, T&C signature evidence), [`RegisterExtractDetailsProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/internal/RegisterExtractDetailsProvider.java) (core, `RegisterExtract` evidence)                                                                                                                                                                                                 | marketplace / core    | ✅                                                                    |
| **module seam** [`ParticipantAdmission`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantAdmission.java) ([ADR-00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md))                                                                         | —                                                                                                                                                      | [`ParticipantAdmissionImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantAdmissionImpl.java) (hidden; one caller — onboarding `approve`)                                                                                                                                                                                                                                                                                                                                                    | core (`participant`)  | ✅                                                                    |
| **module port** [`ParticipantOrganizations`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantOrganizations.java) ([TDR-CORE-0107](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md) / [ADR-00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md)) | —                                                                                                                                                      | [`KeycloakParticipantOrganizations`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/keycloak/KeycloakParticipantOrganizations.java) (live, `@IfBuildProperty`), [`UnconfiguredParticipantOrganizations`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/UnconfiguredParticipantOrganizations.java) (`@DefaultBean`, fail-fast), `FakeParticipantOrganizations` (tests) | core (`participant`)  | ✅                                                                    |
| [`EmailProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/EmailProvider.java)                                                                                                                                                                                                   | —                                                                                                                                                      | `SmtpEmailProvider` (Quarkus Mailer + Qute), `AzureCommunicationEmailProvider` (`@IfBuildProperty` — throws)                                                                                                                                                                                      | marketplace (`email`) | ✅ SMTP default; ⚪ Azure stub                                        |
| **module port** [`CallerOrganizationClaim`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/CallerOrganizationClaim.java) (COMP-396)                                                                                                                                            | —                                                                                                                                                      | [`TokenCallerOrganizationClaim`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/TokenCallerOrganizationClaim.java) (reads the `organization` claim off `SecurityIdentity`)                                                                                                                                                                                                                                                                                                                                         | core (`participant`)  | ✅                                                                    |
| [`IdentityResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/IdentityResolver.java) → [`ResolvedName`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/ResolvedName.java) | — | [`KeycloakIdentityResolver`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/keycloak/KeycloakIdentityResolver.java) (cache + short negative cache), `FakeIdentityResolver` (tests) | core (`common` port, onboarding `internal.keycloak` impl) | ✅ |
| **module seam** [`BackgroundTasks`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/backgroundtask/BackgroundTasks.java) ([TDR-CORE-0085](../09-decisions/tdr/TDR-CORE-0085-background-tasks-status-table-no-resume-stale-on-read.md)) | — | [`BackgroundTasksImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/backgroundtask/internal/BackgroundTasksImpl.java) (hidden; one caller — the association's bulk import) | core (`backgroundtask`) | ✅ |

The **module seam** / **module port** rows are **not** per-domain SPI contracts and are listed here only so the catalogue
stays the one place to look up "who implements what": they are the participant and background-task modules' own seams
and ports (§2, §4, §6), interfaces of a module rather than of a layer, with their implementations hidden inside — or, for
`CallerOrganizationClaim`, injected next to — that module. `IdentityResolver` is a port at the `common` root that every
module naming a person reads (§3 above).

**Why two sub-interfaces ([ADR-00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md)):**
`InteractiveEvidenceVerificationProvider` is `start → redirect`, `complete → outcome` (user present, multi-round) and
yields a broker-neutral [
`EvidenceOutcome`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceOutcome.java) (`Matched` /
`Mismatched` / `Abandoned`); `BackendEvidenceVerificationProvider` is `verify → …` (user absent, one synchronous call).
Forcing one signature onto both would leak one mode's accident into the other. The recorded result of a verification is
an [`Evidence`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/entity/Evidence.java) row (the evidence
module, §6); marketplace/country satellites attach their specialised payload via a `@OneToOne` and expose it through
the [`EvidenceDetailsSPI`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/attribute/EvidenceDetailsSPI.java)
(`EHerkenningEvidence`, `DocumentEvidence`). The register-polling enrichers that design anticipated are now real and
live in 
Marketplace modules
behind the enrichment SPI family ([enrichment seam doc](onboarding-enrichment-seam.md)); whether
`BackendEvidenceVerificationProvider` folds into that seam remains recorded **convergence debt**.

**Why `ObjectStorageProvider` ([ADR-00021](../09-decisions/00021-document-store-objectstorageprovider-seam.md), Phase
1):** document **bytes** are owned by the seam (`put`/`get` on `InputStream`, keyed by the Document's UUID), not by
the [`Document`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/internal/persistence/Document.java)
metadata — so the Postgres-first [
`PostgresObjectStorageProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/internal/PostgresObjectStorageProvider.java)
(a `document_blob` table) can later be swapped for MinIO/S3 without touching the model or any referrer. The contract is
`InputStream` in/out (never `byte[]`) and offers **no** presigned/direct-URL operation — document access stays
API-mediated. The store boundary [
`DocumentService`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/DocumentService.java) (ingest guards,
per-type expiry, write-once, authorization via an explicit `CallerContext`) now has HTTP drivers: the core [
`DocumentResource`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/document/rest/DocumentResource.java) serves
`GET /v1/documents/{id}`, and the marketplace 
`DocumentEvidenceResource`
drives evidence-document upload/download. The upload's `kind` form field names a 
`DocumentUploadKind`,
and each kind records its own evidence type: `mandate` (the default) a `Mandate`, `register-extract` a
`RegisterExtractDocument` (`DocumentEvidenceTypes`).
An upload is refused with a 400 unless the Intake Country's `EvidenceTypeCatalogue` declares that type for the
identifier's scheme, so a register extract is accepted only on a BE request's KBO identifier. An upload supersedes
(`EvidenceService.replaceableDocumentEvidence`, then `supersede`) only the newest `Rejected` or `Expired` evidence of
its own type on that identifier, so it can never erase what an automatic `RegisterExtract` attests. The superseded row
is kept, for an admin to see what the upload replaced.

---

## 4. Seam: onboarding-request lifecycle (ADR-00012)

The `OnboardingRequest` status changes **only** through guarded lifecycle verbs
([ADR-00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md)). The seam is split three ways so
that an illegal transition is unrepresentable *even from inside the module*. Since the onboarding module was zoned to
the seam pattern (ADR-00022, §6), the pure core lives in `onboarding.internal`, the entity in the published
`onboarding.entity` zone, and the CDI shell interface at the module root.

<!-- derived-from: org/bdinetwork/asr/onboarding/internal/OnboardingLifecycle.java, org/bdinetwork/asr/onboarding/internal/OnboardingLifecycleAction.java, org/bdinetwork/asr/onboarding/OnboardingTransitions.java, org/bdinetwork/asr/onboarding/entity/OnboardingRequest.java, ADR-00012, ADR-00022, ADR-00031 -->

```mermaid
stateDiagram-v2
    [*] --> Created: Intake (actor-less, not a verb)
    Created --> InProgress: activate ✅<br/>(the owner's own first /mine read, idempotent)
    Created --> NeedsReview: submit ✅<br/>(requestor, enrichment-guarded)
    InProgress --> NeedsReview: submit ✅<br/>(requestor, enrichment-guarded)
    NeedsReview --> SentBack: sendBack ✅<br/>(admin, note req.)
    SentBack --> NeedsReview: resubmit ✅<br/>(requestor, enrichment-guarded)
    SentBack --> NeedsReview: submit ✅<br/>(same edge, first-submission verb)
    NeedsReview --> Approved: approve ✅<br/>(admin)
    NeedsReview --> Declined: reject ✅<br/>(admin, note req.)
    Created --> Declined: expire ⚪<br/>(core edge only — no shell verb, COMP-372)
    InProgress --> Declined: expire ⚪<br/>(core edge only — no shell verb, COMP-372)
    SentBack --> Declined: expire ⚪<br/>(core edge only — no shell verb, COMP-372)
    Created --> Declined: supersede ✅<br/>(admission elsewhere took the identifier, note req.)
    InProgress --> Declined: supersede ✅
    SentBack --> Declined: supersede ✅
    NeedsReview --> Declined: supersede ✅
    Created --> Cancelled: cancel ✅<br/>(requestor, own request only)
    InProgress --> Cancelled: cancel ✅<br/>(requestor, own request only)
    SentBack --> Cancelled: cancel ✅<br/>(requestor, own request only)
    NeedsReview --> Cancelled: cancel ✅<br/>(requestor, own request only)
    Created --> Archived: archive ✅<br/>(admin, may re-apply later)
    InProgress --> Archived: archive ✅
    SentBack --> Archived: archive ✅
    NeedsReview --> Archived: archive ✅
    Approved --> [*]
    Declined --> [*]
    Cancelled --> [*]
    Archived --> [*]

    note right of SentBack
        Open states = {Created, InProgress, SentBack, NeedsReview}
        Terminal = {Approved, Declined, Cancelled, Archived}
        Both derived from the edge topology, never hardcoded.
        The signatory-verification wait an applicant cannot complete
        alone is M2's: it brings that state and its edges in together,
        so the vocabulary never carries a label no verb can reach.
        Both editable pre-review states (InProgress and SentBack)
        can submit.
        Created/InProgress are pre-review (COMP-252): intake lands
        in Created, the owner's first authenticated read promotes to
        InProgress, and their explicit submit enters the queue —
        there is no separate admin claim step (COMP-410 retired
        startReview; submit lands NeedsReview directly).
        23 edges — supersede leaves all four open
        states, and is NOT expire: different reason, different audit
        trail, different mail. cancel (COMP-411) also leaves all four
        open states, reachable only by the request's own applicant —
        no admin route reaches Cancelled. Cancelled is terminal, so it
        needs no supersede edge of its own, and a fresh intake for the
        same identifier succeeds once a rival request is cancelled: the
        open-request duplicate guard already reads terminal-vs-open
        from this same topology. archive also leaves all four open
        states (admin-only): a soft reject — the applicant may apply
        again — where reject says not acceptable. delete, flag and
        unflag are same-status marker verbs, not edges.
    end note
```

### The three-part seam — who is allowed to write `status`

```mermaid
graph LR
    res["OnboardingRequestResource<br/>(coarse @RolesAllowed) ✅"]
    shell["OnboardingTransitions<br/>(CDI shell — only writer) ✅"]
    entity["OnboardingRequest.transitionTo()<br/>(locked setter) ✅"]
    core["OnboardingLifecycle<br/>(pure topology table) ✅"]
    pol["OnboardingEvaluator<br/>(submit gate + approve gate,<br/>resolved by Intake Country, Default floor)"]
    dup["OpenRequestDuplicates<br/>(the one open-request<br/>duplicate query) ✅"]
    adm["ParticipantAdmission.admit<br/>(participant module) ✅"]

    res -->|"verb + Actor"| shell
    shell -->|"ownership / clock / evaluation guards"| shell
    shell -->|"resolves by intakeCountry"| pol
    shell -->|"transitionTo(target)"| entity
    entity -->|"is this edge legal?"| core
    core -.->|"absent edge → IllegalTransitionException"| entity
    shell -->|"approve only: admit,<br/>same transaction"| adm
    shell -->|"approve only: which rivals<br/>hold an admitted identifier?"| dup
    dup -.->|"each rival → supersede"| shell
```

| Layer                                                                                                                                                                                                                                                                 | Owns                                                                                                                              | Lives in                                                       |
|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------|
| **Pure core** [`OnboardingLifecycle`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingLifecycle.java)                                                                                                                             | the legal `(from, verb) → to` edge table; `isOpen` / `isTerminal` derived from it                                                 | `onboarding.internal` — no JPA/CDI/IO, unit-test target        |
| **Entity** [`OnboardingRequest`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/entity/OnboardingRequest.java)                                                                                                                                      | a single non-public `status` + locked `transitionTo()` delegating legality to the core                                            | `onboarding.entity` (published zone) — JPA                     |
| **CDI shell** [`OnboardingTransitions`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingTransitions.java) (impl in [`internal`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java)) | the **only** writer of `status`; contextual guards (ownership, clock, per-country completeness), actor/time stamping, persistence | root seam interface + `@ApplicationScoped @Transactional` impl |

**Two-layer authorization:** coarse role checks (admin vs requestor) at the HTTP resource; the **data-dependent
ownership guard** (`actor.sub == request.applicantUserId`) in the shell, where the aggregate is loaded — so a new
endpoint cannot bypass it. The guard runs **before** the state/existence check (`findOwned` / `enrich` / `resubmit`), so
a non-owner gets a uniform `403` — never a `404`/`409` that would leak whether the request exists or what state it is in
(`SecurityException` not `IllegalTransitionException`).

### Approve admits — promotion to a Participant (ADR-00031, COMP-379 / COMP-388)

`approve` is the one lifecycle verb with an effect **outside** the request. After its guards and its persist, still
inside the same transaction, it calls the participant module's admission seam [
`ParticipantAdmission`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantAdmission.java),
then sweeps the losing rivals through the new `supersede` verb, and answers [
`ApproveOnboardingResp`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/dto/ApproveOnboardingResp.java) —
participant id, identifiers now held, rivals named — as `200` (it was `204`). What this closes is the **double-admission
hole**: `identifier.available` resolves "free" by looking for the identifier on a Participant (any status, through
`ParticipantService.isIdentifierHeldByOtherThan` — §2.2), and until
COMP-379 no Participant was ever created anywhere, so the check was permanently SATISFIED and a second request naming
the same identifier could be approved too.

The participant module's two contracts and its config policy:

<!-- derived-from: org/bdinetwork/asr/participant/ParticipantAdmission.java, org/bdinetwork/asr/participant/ParticipantOrganizations.java, org/bdinetwork/asr/participant/OrganizationAliasSchemes.java, org/bdinetwork/asr/participant/internal/ParticipantAdmissionImpl.java, org/bdinetwork/asr/participant/internal/keycloak/KeycloakParticipantOrganizations.java, org/bdinetwork/asr/participant/internal/UnconfiguredParticipantOrganizations.java, ADR-00031, TDR-CORE-0054 -->

```mermaid
classDiagram
    direction LR

    class ParticipantAdmission {
        <<module seam>>
        +admit(OnboardingRequest, Actor) Participant
    }
    class ParticipantOrganizations {
        <<module port>>
        +createOrganization(name, organizationAlias, description, identifiers) UUID
        +addUnmanagedMember(organizationId, memberUserId) void
        +deleteOrganization(organizationId) void
    }
    class OrganizationAliasSchemes {
        <<@ConfigMapping>>
        +aliasScheme() Map~String, SchemeUri~
        +schemeFor(intakeCountry) Optional~SchemeUri~
    }
    class ParticipantAdmissionImpl {
        <<internal — no @Transactional>>
        -refuseIdentifierHeldElsewhere() void
        -createParticipant() Participant
        -giveAttributesTo() void
        -grantOrganization() void
        -compensateOnRollback() void
    }
    class KeycloakParticipantOrganizations {
        <<internal.keycloak — @IfBuildProperty>>
        Organizations Admin API
    }
    class UnconfiguredParticipantOrganizations {
        <<internal — @DefaultBean>>
        every call throws
    }

    ParticipantAdmission <|.. ParticipantAdmissionImpl
    ParticipantOrganizations <|.. KeycloakParticipantOrganizations
    ParticipantOrganizations <|.. UnconfiguredParticipantOrganizations
    ParticipantAdmissionImpl ..> ParticipantOrganizations
    ParticipantAdmissionImpl ..> OrganizationAliasSchemes
```

One approve, end to end — note that **everything up to the commit is one transaction**, including the Keycloak write,
which is why it needs a compensation:

<!-- derived-from: org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java, org/bdinetwork/asr/onboarding/internal/OpenRequestDuplicates.java, org/bdinetwork/asr/onboarding/rest/OnboardingRequestResource.java, org/bdinetwork/asr/participant/internal/ParticipantAdmissionImpl.java, org/bdinetwork/asr/participant/internal/keycloak/KeycloakParticipantOrganizations.java, org/bdinetwork/asr/onboarding/dto/ApproveOnboardingResp.java, org/bdinetwork/asr/participant/IdentifierRanking.java, org/bdinetwork/asr/onboarding/internal/AttributePromotion.java, org/bdinetwork/asr/onboarding/internal/PromotionSet.java, ADR-00031, TDR-CORE-0054, TDR-CORE-0071, COMP-379, COMP-388, COMP-1217 -->

```mermaid
sequenceDiagram
    autonumber
    actor A as Admin
    participant Res as OnboardingRequestResource<br/>POST .../{id}/approve
    participant Sh as OnboardingTransitions (shell)
    participant Ev as OnboardingEvaluator<br/>(by Intake Country)
    participant Ad as ParticipantAdmission<br/>(participant module)
    participant Org as ParticipantOrganizations<br/>→ Keycloak
    participant Dup as OpenRequestDuplicates

    A->>Res: approve {reason, overrides?}
    Res->>Sh: approve(requestId, actor, decision)

    rect rgb(240, 248, 255)
        Note over Sh, Org: one transaction — nothing below survives a rollback
        Sh->>Sh: load the request under a row lock (select … for update)
        Sh->>Ev: getAttributeRequirements(CheckView.of(request)) — recomputed inside the tx
        Ev-->>Sh: the AttributeRequirement groups, composed into an Evaluation
        Note over Sh: overrides validated, then the override-aware gate<br/>identifier.alias-scheme's acceptObs sits at BLOCKS_TECHNICAL, so no override clears it
        Note over Sh: promotion gate: an attribute in the PromotionPolicy set whose status<br/>its mode refuses (first association: Rejected) → ApprovalBlockedException 409, nothing moves
        Sh->>Sh: transitionTo(Approved) + persist
        Sh->>Sh: promote the set through AttributeLifecycle: Pending decisions (T&C included),<br/>primary and derived identifiers → Verified (each audited)
        Sh->>Ad: admit(request, actor)
        alt an identifier is already held by a Participant
            Ad-->>Sh: IdentifierAlreadyHeldException → 409, the approve rolls back
        else every identifier free
            Ad->>Ad: create Active Participant + LegalEntity
            Ad->>Ad: hand the identifier, decision and signed-terms rows to the Participant<br/>(same rows, same Evidence,<br/>still referencing the request they were applied for)
            Ad->>Org: createOrganization(legal name + primary identifier,<br/>alias participant-{id}, description, verified identifiers)
            Org-->>Ad: organizationId → recorded on the Participant
            Ad->>Ad: register compensating delete on the transaction
            Ad->>Org: addUnmanagedMember(organizationId, applicant)
            Ad-->>Sh: the admitted Participant
        end
        Sh->>Dup: openRequestsHolding(identifier, excluding this request)
        Dup-->>Sh: rival open requests
        loop each rival, once
            Sh->>Sh: supersede(rival, actor, note naming the identifier)
        end
    end

    Sh->>Sh: fire OnboardingStatusChangedEvent (observers run AFTER_SUCCESS)
    Sh-->>Res: ApproveOnboardingResp
    Res-->>A: 200 {participantId, identifiers, superseded[]}

    alt anything above fails
        Note over Sh, Org: request stays NeedsReview — no Participant, no rival rejected<br/>the synchronization fires and deletes the minted organization<br/>a failing delete is logged at WARN and swallowed
    end
```

The rulings that shape this flow, and where each is enforced:

| Ruling                                                                                                                            | Where it lives                                                                                                                                                                                                                                                                        | Status      |
|-----------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------|
| Promotion is in-transaction, not an after-commit listener or saga                                                                 | `admit` declares **no** `@Transactional`, joining approve's                                                                                                                                                                                                                           | ✅          |
| **One** attribute row, held by the Participant and still read through the request — same row, id, `validationStatus` and Evidence | `participant` is set and `onboardingRequest` is left in place, so the approved request still shows what it was approved on; `approve` records the Participant on `OnboardingRequest.participant`                                                                                      | ✅          |
| Approval **promotes** the association's `PromotionPolicy` set: for the first association every declared decision (the `terms-and-conditions-accepted` row the T&C signature sits on included), the primary identifier (per `IdentifierRanking`) and every identifier live evidence attests `derived`; an attribute in the set whose status the mode refuses (the first association's `VERIFY_ON_PROMOTION`: `Rejected`) refuses the approve with a 409 before anything moves | `PromotionSet` resolved and promoted by [`AttributePromotion`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/AttributePromotion.java) from [`OnboardingTransitionsImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java), before `admit`, every status from an `AttributeLifecycle` transition and each flip audited through `AuditRecorder`; policy bean `AssociationPromotionPolicy` over core's `DefaultPromotionPolicy`; a secondary intake identifier is outside the set ([TDR-CORE-0071](../09-decisions/tdr/TDR-CORE-0071-promotion-policy-per-association.md)) | ✅          |
| Admission **refuses** an identifier a Participant already holds                                                                   | `IdentifierAlreadyHeldException` → `409`, rolling the approve back; returning the existing Participant would admit the applicant into somebody else's organization                                                                                                                    | ✅          |
| The onboarding write verbs stop at the decision                                                                                   | `transitionIdentifier`, `transitionDecision` and `enrichManually` refuse a terminal request, so a closed request cannot edit a live Participant's attributes                                                                                                          | ✅          |
| The approve fill never overwrites an admin's answer                                                                               | `approve` and `transitionDecision` both load the request under a pessimistic write lock ([`OnboardingRequestRepository.findByIdForUpdate`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/persistence/OnboardingRequestRepository.java)) before reading its decision rows: an answer committed first is kept by the fill, and an answer waiting on a committing approve reads the request as Approved and is refused (`DecisionAnswerApproveRaceIT`) | ✅ |
| Sibling supersession stays in **onboarding**                                                                                      | `supersede` is an onboarding lifecycle verb the approve transition orchestrates — inside `admit` it would force `participant → onboarding` and cycle the behavior graph (§6)                                                                                                          | ✅          |
| The organization is **bare** — no e-mail domain, no groups                                                                        | [`bareOrganization`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/keycloak/KeycloakParticipantOrganizations.java): a domain silently claims every matching account, and KC26 organization groups carry no role assignment (ADR-00003 §108)              | ✅          |
| The alias is a **stable id**; the primary scheme is **configuration** ([TDR-CORE-0054](../09-decisions/tdr/TDR-CORE-0054-stable-organization-mapping.md)) | the alias is `participant-{participantId}`, never derived from an identifier; `asr.participant.organization.alias-scheme.<country>` (NL = KvK, BE = KBO/BCE, DE = EUID) in `application.properties` names the primary scheme that ranks the identifier the organization **name** carries (`Acme B.V. (KvK 12345678)`) and that `identifier.alias-scheme` demands; only verified identifiers are copied onto the organization (`legal_identifiers` attribute) | ✅          |
| The one-identifier rule is enforced at the **gate**, not in admission                                                             | `AliasSchemeIdentifierCheck` (`identifier.alias-scheme`) at `acceptObs` `BLOCKS_TECHNICAL` in the NL, BE, DE **and** Default profiles; admission keeps a defensive assertion only | ✅          |
| No live adapter → fail loudly, never fabricate an id                                                                              | `UnconfiguredParticipantOrganizations` (`@DefaultBean`) throws on every call                                                                                                                                                                                                          | ✅          |
| No roles, no organization-scoped privilege                                                                                        | KC26 has none, so no `participant-admin` is seeded — **membership implies administration** for now; the primary-organization design is deferred (ADR-00006 OQ#4 / COMP-385)                                                                                                           | ⚪ deferred |
| Backfill for pre-COMP-388 Participants                                                                                            | deliberately not written — a repair migration would have to invent aliases                                                                                                                                                                                                            | ⚪ none     |

The frontend half is the admin request-details screen, which now renders the returned summary (created participant,
identifiers, superseded rivals) instead of a bare success.

### Lifecycle notifications — the status-change event fan-out (COMP-23)

The audit hook is no longer a no-op: the single transition writer now **fires a CDI event** on every status change, and
hidden observers react. The shell [
`OnboardingTransitionsImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java)
(each verb) and the intake path in [
`OnboardingRequestServiceImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java)
publish an [
`OnboardingStatusChangedEvent`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingStatusChangedEvent.java)
`(request, from, to, actor, note, appliedOverrides, newlyCreatedAccountSub, accountOrigin, marker, overriddenDecisions)` — `from == null` marks intake creation, and a same `from`/`to` with a `marker` (`deleted` / `flagged` / `unflagged`) carries the marker verbs that leave `status` untouched. Four
`@ApplicationScoped` observers, all onboarding-internal, consume it; because the event is fired and observed only inside
the module, it stays in `internal` and never widens the seam.

<!-- derived-from: org/bdinetwork/asr/onboarding/internal/OnboardingStatusChangedEvent.java, org/bdinetwork/asr/onboarding/internal/AuditingOnboardingRequestListener.java, org/bdinetwork/asr/onboarding/internal/EmailOnboardingRequestListener.java, org/bdinetwork/asr/onboarding/internal/LoggingOnboardingRequestListener.java, org/bdinetwork/asr/onboarding/internal/ApplicantInvitationListener.java, spi/EmailProvider.java, ADR-00012, COMP-23 -->

```mermaid
graph LR
    intake["OnboardingRequestServiceImpl<br/>(intake: from = null → Created;<br/>activation: Created → InProgress) ✅"]
    shell["OnboardingTransitionsImpl<br/>(lifecycle verbs) ✅"]
    evt(["OnboardingStatusChangedEvent<br/>(CDI event, internal)"])
    aud["AuditingOnboardingRequestListener<br/>→ AuditRecorder seam ✅<br/>(REQUIRES_NEW, AFTER_SUCCESS)"]
    eml["EmailOnboardingRequestListener<br/>→ EmailProvider SPI ✅<br/>(async, AFTER_SUCCESS)"]
    setpw["ApplicantInvitationListener<br/>→ EmailProvider SPI: invitation for an<br/>invited applicant's unclaimed account ✅<br/>(on the intake thread, AFTER_SUCCESS)"]
    log["LoggingOnboardingRequestListener ✅"]

    intake -->|"fire"| evt
    shell -->|"fire"| evt
    evt --> aud
    evt --> eml
    evt --> setpw
    evt --> log
```

The audit and email observers fire **after** the transaction commits (`AFTER_SUCCESS`) so nothing is recorded or mailed
for a rolled-back transition; auditing runs in its own `REQUIRES_NEW` transaction, and email is dispatched
asynchronously. `AuditingOnboardingRequestListener` is the concrete audit writer the §4 hook always anticipated — it
calls the **audit module seam** ([
`AuditRecorder`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/audit/AuditRecorder.java), §6), the only
cross-module edge these listeners add (and one onboarding already had). `EmailOnboardingRequestListener` renders a
per-status template through the [
`EmailProvider`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/common/EmailProvider.java) SPI (§3, COMP-156).
`ApplicantInvitationListener` mails an invited applicant's invitation through the same SPI, on the intake thread rather
than asynchronously, linking into the email-OTP claim ([TDR-CORE-0076](../09-decisions/tdr/TDR-CORE-0076-invited-applicant-claims-account-via-email-otp-from-asr-sent-invitation.md)).

---

## 5. Seam: claim verification (ADR-00014) — eHerkenning step-up

The interactive seam in motion ([ADR-00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md);
implementation in 
`org.bdinetwork.marketplace.asr.eherkenning`):
an authenticated requestor proves control of their KvK via eHerkenning, brokered by Keycloak, and the service writes a
**write-once `EHerkenning` evidence**. The **broker-neutral boundary** is the key seam — all broker-specific mapping is confined to
Keycloak's IdP-mapper layer. The resource only verifies the token; 
`EHerkenningStepUpOutcomes`
decides and records the round: it refuses a round below substantial assurance (LoA3) with `400` before any evidence is
written, and writes one `Evidence`/`Added` audit record per completed round in the evidence's own transaction, which
the admin Activities feed shows as an eHerkenning entry of its own.

<!-- derived-from: EHerkenningResource.java, EHerkenningStepUpOutcomes.java, OnboardingTransitions.java, marketplace/asr/eherkenning/, eherkenning-sim-realm.json, ADR-00014 -->

```mermaid
sequenceDiagram
    autonumber
    actor R as Requestor (browser)
    participant Res as EHerkenningResource<br/>/v1/onboarding-requests/{id}/eherkenning
    participant Sh as OnboardingTransitions (shell)
    participant KC as Keycloak (broker)
    participant EH as eHerkenning broker<br/>🟡 simulated realm
    participant O as EHerkenningStepUpOutcomes
    participant P as EHerkenningClaimVerificationProvider
    participant V as evidence table<br/>(append-only control evidence)
    participant Au as AuditRecorder

    R->>Res: POST .../eherkenning/start
    Res->>Sh: startStepUp(requestId, actor, source)
    Sh->>P: start(subject)
    P-->>R: frontend redirect route (data, not origin)

    R->>KC: first-broker-login
    KC-->>EH: SAML/OIDC federate
    EH-->>KC: brokered claims (kvk, loa, acting_subject, represents)
    Note over KC: IdP-mapper → user-session-note → protocol-mapper<br/>(claims stay transient — never a user attribute)
    KC-->>R: token carrying eHerkenning claims

    R->>Res: POST .../eherkenning/token {token}
    Note over Res: EHerkenningTokenVerifier is a configured CDI bean<br/>(Path A self-signed) — production trusted-key source deferred (KEYC-1192)
    Res->>O: complete(requestId, verified claims, actor)
    O->>Sh: loadEditableOwned(requestId, actor)
    Sh-->>O: owned, editable request
    alt no KvK claim
        O-->>Res: MissingKvkNumberException → 400 (missing-kvk-number), nothing persisted, no audit record
    else loa below substantial (LoA3)
        O-->>Res: InsufficientAssuranceException → 400, nothing persisted
    else claims usable
        loop each identifier of the request
            O->>P: complete(identifier, claims)
            P-->>O: EvidenceOutcome
        end
        alt Matched (any identifier)
            O->>V: persist Approved evidence (EHerkenningEvidencePersister, write-once)
        else Mismatched
            O->>V: persist Rejected evidence against the KvK identifier (else the first identifier)
        end
        O->>Au: Evidence Added, step-up audit (verified / mismatch), same transaction
    end
```

**The broker-neutral seam (why it is reusable):**

```mermaid
graph LR
    subgraph broker["Broker-specific — confined to Keycloak config"]
        m["IdP mappers<br/>(literal broker claim names)"]
    end
    subgraph neutral["Broker-neutral — what ASR code reads"]
        t["token: kvk / loa /<br/>acting_subject / represents"]
        vcs["EvidenceOutcome + Evidence row<br/>(broker-neutral, eIDAS assurance)"]
    end
    m -->|"session-note → protocol-mapper"| t
    t --> vcs
    note["A real-broker swap (Signicat → other)<br/>= a config change in the mapper layer only.<br/>EHerkenningTokenVerifier still reads kvk/loa/acting_subject/represents."]
    m -.-> note
```

The service consumes a **broker-neutral** `EvidenceOutcome` (and records a broker-neutral `Evidence` row) regardless of
broker; the only broker-specific knowledge is the literal claim names in the Keycloak IdP-mapper layer (the simulated
realm: `eherkenning-sim-realm.json`).
Replacing the simulated realm with a real Herkenningsmakelaar is therefore a **configuration change**, not a code change
([ADR-00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md), Path A vs Path B deferred to
KEYC-1192).

---

## 6. In-process module seams (ADR-00022)

Alongside the *SPI* seams (§2–§5, which let outside layers plug implementations in), the service has *in-process module*
seams: boundaries between the business packages under `org.bdinetwork.asr` themselves, so one module cannot reach
another's internals. Each module exposes a small **seam** — its root package (service interface + seam value types) plus
the whitelisted sub-packages `dto`, `exceptions` and the published `entity` zone — and hides everything else behind
`internal..`; its HTTP `rest..` boundary is visible but **not** injectable by siblings. The rule is enforced by ArchUnit
(`ModuleBoundaryTest`), not the
compiler. Since COMP-373 the boundary also binds **test classes**: tests fixture persisted onboarding state through the
deep test-side fixture module 
`OnboardingFixtures` ("a
request in state X with identifiers Y", lifecycle walked over the entity's legal edges) — the sanctioned
internal-persistence toucher, beside the narrower fixture modules `AuditFixtures`, `ParticipantFixtures` (each installs
a failing audit recorder or admission) and `BackgroundTaskFixtures` (stages task rows of any age) — instead of injecting
`internal.persistence` repositories directly; only a module's own white-box tests residing in its `internal..` zone may
still touch it. COMP-146 migrated **audit**, **onboarding** and
**evidence** — the module now named **attribute**, which owns every evidence-carrying fact (the identifier, the
decision attribute, the Evidence rows) that onboarding and participant compose
([TDR-CORE-0053](../09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md)); **document**, **governance** and
the marketplace **email**, **eherkenning** and **document** packages have since adopted the same zoning (`internal..` /
`rest..` / `dto`). **governance** owns the Terms and Conditions entities and repositories (COMP-1027), so no `model/` /
`repository/` parking package remains outside a module. **participant** is the first module enforced *from
birth* — the skeleton was listed before it had content, so COMP-379/388's admission code landed module-shaped from the
first commit rather than being carved out later, and **backgroundtask** ([`BackgroundTasks`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/backgroundtask/BackgroundTasks.java):
run a piece of work off the request thread and record the run in a status table,
[TDR-CORE-0085](../09-decisions/tdr/TDR-CORE-0085-background-tasks-status-table-no-resume-stale-on-read.md)) was likewise enforced from
its first commit; its one caller is the association's bulk import, which commits a checked spreadsheet as a task and answers
`202`. See [ADR-00022](../09-decisions/00022-module-seam-pattern.md)
and [TDR-CORE-0006](../09-decisions/tdr/TDR-CORE-0006-evidence-module-carve-and-caller-resolved-ownership.md).

<!-- derived-from: org/bdinetwork/asr/onboarding/, org/bdinetwork/asr/attribute/, org/bdinetwork/asr/participant/, org/bdinetwork/asr/governance/, org/bdinetwork/asr/common/, org/bdinetwork/asr/backgroundtask/, ModuleBoundaryTest.java, src/test/java/org/bdinetwork/asr/onboarding/OnboardingFixtures.java, ADR-00022, ADR-00027, ADR-00031, TDR-CORE-0006, TDR-CORE-0053, TDR-CORE-0058, TDR-CORE-0085, COMP-373, COMP-396, COMP-600, COMP-882, COMP-975, COMP-980, COMP-977, COMP-978, COMP-1027, COMP-1150 -->

```mermaid
graph TB
    subgraph onb["org.bdinetwork.asr.onboarding — module ✅"]
        onbSeam["root seam: OnboardingRoutes, OnboardingIntake,<br/>OnboardingReads, OnboardingEnrichment,<br/>AttributeTransitions, OnboardingTransitions,<br/>OnboardingActivity, OnboardingNotes,<br/>OnboardingJudgements, OnboardingLifecycleConfig,<br/>ApplicantAccountProvisioner + dto/ + exceptions/ ✅"]
        onbEnt["entity/ OnboardingRequest, OnboardingNote,<br/>request-to-identifier / decision-attribute joins<br/>(published zone) ✅"]
        onbRest["rest/ OnboardingRequestResource,<br/>OnboardingUrlResource,<br/>OnboardingSettingsResource ✅<br/>(HTTP boundary — not seam)"]
        onbInt["internal/ impls, lifecycle,<br/>persistence, keycloak ✅ (hidden)"]
    end

    subgraph ev["org.bdinetwork.asr.attribute — module ✅"]
        evSeam["root seam: EvidenceService, NewEvidence,<br/>AttestationTypeResolver, EvidenceLifecycleAction, LegalEntityIdentifiers,<br/>AttributeLifecycle, DerivedIdentifierPolicy, EvidenceDetailsSPI,<br/>EvidenceAudience … + dto/ + exceptions/ ✅"]
        evEnt["entity/ Evidence, Attestation, LegalEntityIdentifier,<br/>OnboardingDecisionAttribute, DocumentEvidence,<br/>RegisterExtract (published zone) ✅"]
        evInt["internal/ EvidenceServiceImpl,<br/>EvidenceLifecycle, the core<br/>EvidenceDetailsSPI providers, persistence ✅ (hidden)"]
    end

    subgraph pa["org.bdinetwork.asr.participant — module ✅ (enforced from birth)"]
        paSeam["root seam: ParticipantAdmission,<br/>ParticipantService (suspend/reactivate,<br/>participant lock, identifier holders),<br/>ParticipantNames,<br/>ParticipantOrganizations (port),<br/>OrganizationAliasSchemes (config),<br/>IdentifierRanking, Caller, CallerResolver,<br/>CallerOrganizationClaim (port),<br/>OwnParticipantGuard,<br/>TokenCallerOrganizationClaim<br/>+ dto/ SuspendParticipantReq,<br/>ReactivateParticipantReq,<br/>ParticipantActivityResp<br/>+ exceptions/ ParticipantBusyException … ✅"]
        paEnt["entity/ Participant + its identifier /<br/>decision-attribute joins (published zone) ✅"]
        paRest["rest/ ParticipantResource,<br/>ParticipantInfoResource ✅<br/>(HTTP boundary — not seam)"]
        paInt["internal/ ParticipantAdmissionImpl,<br/>ParticipantServiceImpl,<br/>ParticipantStatusChangedEvent,<br/>ParticipantProfileAssembler,<br/>ParticipantActivityAssembler,<br/>ParticipantNamesImpl, ParticipantInfoService,<br/>Unconfigured…, persistence (LegalEntity),<br/>internal.keycloak/<br/>KeycloakParticipantOrganizations ✅ (hidden)"]
    end

    subgraph gov["org.bdinetwork.asr.governance — module ✅"]
        govSeam["root seam: TermsAndConditionsService<br/>+ dto/ + exceptions/ ✅"]
        govEnt["entity/ TermsAndConditions,<br/>TermsAndConditionsSignature<br/>(published zone) ✅"]
    end

    subgraph bg["org.bdinetwork.asr.backgroundtask — module ✅ (enforced from birth)"]
        bgSeam["root seam: BackgroundTasks,<br/>TaskKind, TaskState, TaskOutcome,<br/>BackgroundTaskConfig + dto/ ✅"]
        bgRest["rest/ BackgroundTaskResource ✅<br/>GET /v1/background-tasks<br/>(HTTP boundary — not seam)"]
        bgInt["internal/ BackgroundTasksImpl,<br/>persistence ✅ (hidden)"]
    end

    common["org.bdinetwork.asr.common<br/>Actor, RequestorActor, IdentifierUri,<br/>SchemeUri, Rollup, IdentityResolver,<br/>ResolvedName, ScopedBatch … ✅"]

    onbSeam -->|"behavior: drives evidence<br/>with resolved context ✅ enforced acyclic"| evSeam
    onbEnt -.->|"data: join entities reference<br/>identifier / decision-attribute rows"| evEnt
    onbSeam -->|"behavior: approve admits, promotion<br/>ranks by the alias scheme ✅ one-way"| paSeam
    onbEnt -.->|"data: OnboardingRequest.participant"| paEnt
    paSeam -.->|"data: admit(OnboardingRequest)<br/>✅ the one allow-listed pair (TDR-CORE-0053)"| onbEnt
    paInt --> evSeam
    paEnt -.->|"data"| evEnt
    onbInt -->|"behavior: sign the terms"| govSeam
    evEnt -.->|"data: Evidence references<br/>TermsAndConditionsSignature"| govEnt
    onbSeam --> common
    evSeam --> common
    paSeam --> common
    bgSeam --> common
```

**Caller-resolves-ownership (TDR-CORE-0006).** The `EvidenceService` seam takes **already-resolved context** —
`record(LegalEntityIdentifier, …, attestationTypes)`, `listEvidence(LegalEntityIdentifier)`, `evidenceDetailsFor(requestId)` — and does
**no** ownership/authorization. Onboarding's resource/shell resolve the owning request and target identifier first (the
two-layer authorization of §4), then call the attribute module. So `attribute` imports **zero** onboarding — neither
behavior nor entity — and is a leaf towards onboarding in both graphs. `Actor` was promoted to
`org.bdinetwork.asr.common` (#161) so no module depends on another just to name the acting identity.

**Two graphs, both enforced (ADR-00022 Amendment 1).** Cross-module dependencies split by target zone into a
**behavior graph** (edges into a module root / `dto` / `exceptions`) and a **data graph** (edges into `entity/`), each
cycle-checked independently, so a module may be upstream of a sibling in one graph and downstream in the other. The
behavior graph is cycle-free unconditionally. The data graph carries exactly one tolerated cycle, `participant ↔
onboarding`: `ParticipantAdmission.admit(OnboardingRequest, Actor)`
([ADR-00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md)) is the `participant → onboarding`
leg and `OnboardingRequest.participant` the return leg.
[TDR-CORE-0053](../09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) accepts that pair rather than cutting
it, and the allow-list excuses only that direct round trip — a longer cycle passing through one of its edges still fails.
The behavior edge stays one-way `onboarding → participant` (approve calls `admit`, and approve's promotion reads
`IdentifierRanking` / `OrganizationAliasSchemes`); keeping the rival sweep in onboarding rather than inside `admit` is
what stops it becoming a behavior cycle.

| Rule (`ModuleBoundaryTest`)                       | Counts                                                                                                                                                                   | Status                                                                                                                                                              |
|---------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `onlySeamReachableAcrossModules`                  | only root + `dto` + `exceptions` + `entity` reachable from outside a module                                                                                              | ✅ enforced (`@ArchTest`) over 10 modules — `audit`, `onboarding`, `backgroundtask`, `attribute`, `participant`, `document`, `governance`, marketplace `email`, `eherkenning`, `document` |
| `behaviorGraphIsCycleFree`                        | cross-module edges into root / `dto` / `exceptions`                                                                                                                      | ✅ enforced (`@ArchTest`), no exemptions                                                                                                                            |
| `dataGraphIsCycleFree`                            | cross-module edges into `entity/`                                                                                                                                        | ✅ enforced (`@ArchTest`) with one allow-listed pair, `participant ↔ onboarding` (TDR-CORE-0053); a stale allow-list entry is reported                                   |
| `queryStringsNameNoOtherModulesEntity`            | production query strings naming another module's entity — the coupling the bytecode rules cannot see                                                                    | ✅ enforced (plain `@Test`)                                                                                                                                         |
| `testClassesFixtureThroughTheSeamNotTheInternals` | test-scope: dependencies from test classes into any enforced module's `internal..` zone (white-box tests inside the zone and the sanctioned `OnboardingFixtures`, `AuditFixtures`, `ParticipantFixtures`, `BackgroundTaskFixtures` exempt) | ✅ enforced (plain `@Test`, COMP-373) — 44 legacy offenders frozen in a shrink-only list (new offenders fail; stale entries fail until removed)                     |

---

## 7. Seam summary

| Seam                               | SPI / mechanism                                                                                                                                                                          | Status                                                                                                                                   | ADR                                                                                                                                                                                                             |
|------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Country onboarding flow            | `OnboardingProvider` + `OnboardingCallback` (CDI, `supports(country)`; provider-owned intake/edit endpoints)                                                                             | ✅ NL/BE/DE                                                                                                                              | [00010](../09-decisions/tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md)                                                                                                                                                |
| Requestor edit                     | `OnboardingEditor` (DTO-only; ownership + editable-state + participant-held guards core-side)                                                                                                   | ✅ — the only edit surface since COMP-372                                                                                                | [00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md)                                                                                                                                  |
| Per-country admission judgement    | `OnboardingEvaluator` + `OnboardingCheck` (resolved by Intake Country, Default floor); a check declares the attestations it read (`CheckFinding`)                                       | ✅ floor + NL/BE/DE                                                                                                                      | [00024](../09-decisions/00024-onboarding-evaluator-seam.md), TDR-MARKETPLACE-0056, [TDR-CORE-0070](../09-decisions/tdr/TDR-CORE-0070-check-declares-the-attestations-it-read.md)                                                                                                                                                     |
| Admin judgement                    | `OnboardingJudgements` (`recordJudgement` / `expireJudgement`) → `AdminJudgement` Evidence on a judgement decision attribute keyed by check id; read by judgement-backed checks            | ✅ (COMP-1150, COMP-1149)                                                                                                                | [TDR-CORE-0058](../09-decisions/tdr/TDR-CORE-0058-admin-judgement-recorded-as-evidence.md)                                                                                                                                      |
| Enrichment                         | `SubmissionEnricher` / `ReviewEnricher` / `EnrichmentStep` / `EvidenceWriter` — see the [enrichment seam doc](onboarding-enrichment-seam.md)                                         | ✅ both trigger families, register polls live (config-gated)                                                                             | [00026](../09-decisions/00026-onboarding-enricher-seam.md), [00029](../09-decisions/00029-enrichment-fact-open-recorder-seam.md), [00030](../09-decisions/00030-assembled-enricher-guard-recorder-in-result.md) |
| Request lifecycle                  | pure core + locked entity + CDI shell                                                                                                                                                    | ✅ verbs incl. `supersede` (COMP-379) and `archive`; ⚪ expire is a core edge with no shell verb (COMP-372)                                            | [00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md)                                                                                                                                  |
| Promotion to Participant           | `ParticipantAdmission.admit` — participant-module seam, one verb, called only by onboarding `approve`, in its transaction, after approve promotes the `PromotionPolicy` set (decisions, T&C included, primary and derived identifiers) | ✅ (COMP-379, COMP-1217)                                                                                                                            | [00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md), [TDR-CORE-0071](../09-decisions/tdr/TDR-CORE-0071-promotion-policy-per-association.md)                                                                                                                                   |
| Participant identity home          | `ParticipantOrganizations` module port → Keycloak Organizations Admin API; alias policy in `OrganizationAliasSchemes` config                                                             | ✅ live adapter + fail-fast default + test fake; ⚪ no organization-scoped roles (KC26), ⚪ no backfill                                  | [00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md), [00007](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md)                                                                        |
| Own-participant profile read       | `ParticipantResource` (list-all / mine / by-id / by-id activities) + `OwnParticipantGuard` (row-level `resolveRead`; `resolveAsAssociationAdmin` for the back office) + `CallerResolver` → `CallerOrganizationClaim` port → `TokenCallerOrganizationClaim`; identifiers ranked primary-first by `IdentifierRanking` | ✅ (COMP-396, COMP-600, COMP-977/978, COMP-1083, COMP-1105)                                                                                                                  | [00027](../09-decisions/00027-frontend-auth-bff-via-quarkus-oidc.md) Amendment 1 point 3, [TDR-CORE-0055](../09-decisions/tdr/TDR-CORE-0055-primary-business-register-identifier-precedence.md)                                                                                                                        |
| Participant status mutation        | `ParticipantService.suspend` / `.reactivate` — suspend cascades to the participant's active `System`s (archived ones skipped, `SystemArchivedException` → `409` on a direct System edit), fires `ParticipantStatusChangedEvent` (notify by email); every System lifecycle verb takes the same Participant row lock (`requireParticipantForUpdate`, `409` "Participant busy" on timeout) and re-checks under it: a member of a suspended Participant is refused (`403`, also early via `OwnParticipantGuard.resolveWrite`), an admin is refused `create` / `unsuspend` (`409`); `archive` is refused once archived | ✅ (COMP-882, COMP-975, COMP-980, COMP-1221, COMP-993, COMP-1651)                                                                                    | [00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md), [TDR-CORE-0063](../09-decisions/tdr/TDR-CORE-0063-participant-suspension-mutation-lock.md), [TDR-CORE-0052](../09-decisions/tdr/TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md)                                                                                                                                   |
| Interactive evidence verification  | `InteractiveEvidenceVerificationProvider<C>` → `EvidenceOutcome` + `Evidence`                                                                                                            | 🟡 eHerkenning, broker stubbed                                                                                                           | [00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md)                                                                                                                              |
| Backend evidence verification      | `BackendEvidenceVerificationProvider`                                                                                                                                                    | ⚪ shape-only                                                                                                                            | [00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md)                                                                                                                              |
| Specialised evidence details       | `EvidenceDetailsSPI` (`@All List`, by evidence type string); per-audience view strips `associationAdminDetails` for a requestor                                                                 | ✅ eHerkenning + document + admin judgement + T&C signature + register extract                                                                                                              | [00022](../09-decisions/00022-module-seam-pattern.md)                                                                                                                                                           |
| Document byte storage              | `ObjectStorageProvider` (Postgres-first; UUID-keyed `InputStream`)                                                                                                                       | ✅ seam + Postgres impl + HTTP drivers (download, evidence upload/download)                                                              | [00021](../09-decisions/00021-document-store-objectstorageprovider-seam.md)                                                                                                                                     |
| Broker independence                | Keycloak IdP-mapper layer → broker-neutral token                                                                                                                                         | 🟡 simulated realm                                                                                                                       | [00008](../09-decisions/tdr/TDR-CORE-0108-external-idp-federation-strategy.md), [00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md)                                                          |
| Identity ownership                 | Keycloak owns identity; ASR owns verification records — and, since COMP-388, **writes** participants' organizations into it as `asr-service-admin` (realm-wide `manage-realm`, accepted) | ✅                                                                                                                                       | [00003](../09-decisions/00003-separate-users-and-participants.md), [00007](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md)                                                                                    |
| In-process module boundary         | package-placement seam + ArchUnit allow-list (§6)                                                                                                                                        | ✅ seam + behavior graph + data graph (one allow-listed pair, TDR-CORE-0053) + query-string guard + test-scope ratchet (COMP-373, 44 frozen); ✅ `participant` enforced from birth | [00022](../09-decisions/00022-module-seam-pattern.md)                                                                                                                                                           |
| Audit                              | `AuditRecorder` seam module (COMP-146 pilot)                                                                                                                                             | ✅ seam; ✅ onboarding transition + intake now audited via the status-change event listener (COMP-23)                                    | [00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md), [00022](../09-decisions/00022-module-seam-pattern.md)                                                                           |
| Onboarding lifecycle notifications | CDI `OnboardingStatusChangedEvent` → audit / email / logging observers (§4)                                                                                                              | ✅ audit + logging; ✅ email (SMTP)                                                                                                      | [00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md)                                                                                                                                  |
| Outbound email                     | `EmailProvider` SPI (Qute templates, `AFTER_SUCCESS`, async)                                                                                                                             | ✅ SMTP default; ⚪ Azure stub                                                                                                           | [00022](../09-decisions/00022-module-seam-pattern.md)                                                                                                                                                           |
| Actor naming                       | `IdentityResolver` port → `ResolvedName` (`Known` / `FormerUser` / `Unavailable`); every actor a response carries is `{id, name, resolution}`                                         | ✅ Keycloak adapter with positive and short negative cache                                                                               | [TDR-CORE-0051](../09-decisions/tdr/TDR-CORE-0051-descriptive-audit-log-with-actor-resolution.md)                                                                                                                              |
| Background work                    | `BackgroundTasks` module seam (`start` / `visibleTo`) + status table, read stale-on-read                                                                                                  | ✅ one kind (`BULK_IMPORT`)                                                                                                              | [TDR-CORE-0085](../09-decisions/tdr/TDR-CORE-0085-background-tasks-status-table-no-resume-stale-on-read.md)                                                                                                                     |

---

## Related documents

- Building Block View (SOLL) — target component tree, kept by each association application (not in this repository)
- [ASR Data Model](association-register-data-model.md) — the `evidence` / `attestation` / `audit_record` tables behind the attestation
- Marketplace Catalogue — the menu of checks and enrichment steps offered to other
  associations
- [Onboarding Enrichment Seam (as-built)](onboarding-enrichment-seam.md) — the enrichment SPI family, Enrichment
  Runs and the AttributeLifecycle / DerivedIdentifierPolicy write guard
- [ADR-00024](../09-decisions/00024-onboarding-evaluator-seam.md) — per-country Onboarding Evaluator seam
- [ADR-00009](../09-decisions/00009-layered-source-code-structure.md), [TDR-CORE-0109](../09-decisions/tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md) —
  the layering the SPI seam sits on
- [ADR-00012](../09-decisions/00012-onboarding-request-lifecycle-transition-seam.md) — lifecycle transition seam
- [ADR-00014](../09-decisions/00014-claim-verification-provider-seam-and-eherkenning.md) — claim/evidence verification
  provider seam
- [ADR-00021](../09-decisions/00021-document-store-objectstorageprovider-seam.md) — document store behind the
  `ObjectStorageProvider` seam
- [ADR-00022](../09-decisions/00022-module-seam-pattern.md) — in-process module seam pattern (§6)
- [ADR-00027](../09-decisions/00027-frontend-auth-bff-via-quarkus-oidc.md) — frontend auth via a BFF/Quarkus OIDC;
  Amendment 1 point 3 keeps row-level authorization in asr-service (§2)
- [ADR-00031](../09-decisions/00031-onboarding-approval-promotes-to-participant.md) — approval promotes the applicant to
  a Participant, its Keycloak organization and the `supersede` verb (§4)
- [TDR-CORE-0107](../09-decisions/tdr/TDR-CORE-0107-identity-mutation-proxy.md) — identity mutation proxy: the service-account privilege
  the organization write needs
- [TDR-CORE-0006](../09-decisions/tdr/TDR-CORE-0006-evidence-module-carve-and-caller-resolved-ownership.md) — evidence module carve,
  caller-resolved ownership, two-graph boundary
- [TDR-CORE-0053](../09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) — the `attribute` module and the
  accepted `participant ↔ onboarding` data-graph pair (§6)
- [TDR-CORE-0058](../09-decisions/tdr/TDR-CORE-0058-admin-judgement-recorded-as-evidence.md) — admin judgement recorded as evidence (§3)
- [TDR-CORE-0052](../09-decisions/tdr/TDR-CORE-0052-keycloak-is-ground-truth-for-system-archived-state.md) — Keycloak is ground truth for
  a System's archived state; the archived-system write guard (§2.2)
- [TDR-CORE-0063](../09-decisions/tdr/TDR-CORE-0063-participant-suspension-mutation-lock.md) — suspended participants write nothing;
  the participant lock every System lifecycle verb takes (§2.2)
- [TDR-CORE-0040](../09-decisions/tdr/TDR-CORE-0040-system-suspension.md) — system suspension and who may lift it (§2.2)
- [TDR-CORE-0054](../09-decisions/tdr/TDR-CORE-0054-stable-organization-mapping.md) — stable organization alias, name carries the
  primary identifier (§4)
- [TDR-CORE-0085](../09-decisions/tdr/TDR-CORE-0085-background-tasks-status-table-no-resume-stale-on-read.md) — the Background Task
  module (§6)
- [`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`](../12-glossary/GLOSSARY.md) — glossary for every term used here

---

[↑ Back to Core Index](../README.md)
