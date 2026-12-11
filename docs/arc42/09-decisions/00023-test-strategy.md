---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00023: BDI Core Test Strategy — layers, ownership, and CI gating

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-08-11 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Pending | — |
| BDI Framework Team | Pending | — |

## Context and Problem Statement

The current BDI reference implementation comprises backend services (`asr-service`), multiple portals (`asr-participant-portal`, `asr-admin-portal`), identity federation via Keycloak, and external BDI network integrations. Ensuring high quality and maintainability requires a coordinated test estate spanning unit, component, integration, contract, and end-to-end automation.

Previously, individual decisions addressed specific testing facets — such as in-repo Java browser tests ([ADR-00015](00015-e2e-playwright-chromium-failsafe.md)), strategic TypeScript automation ([ADR-000017](000017-test-automation-using-playwright-with-typescript.md)), and test data handling ([ADR-00020](00020-test-data-handling-strategy.md)).

Without a unified overview, test placement becomes ambiguous, leading to slow or duplicated suites. This ADR defines the overarching, layered test strategy: what is tested at which layer, the tooling used, ownership, execution triggers, and gating policies.

> **Core boundary.** The four-tier test strategy, its tooling decisions (including Java browser tests, Playwright TypeScript, and BrowserStack traceability), and ownership principles are Core policy. The ASR module names, current GitHub workflow, Jira project and environment names, test cadence, and acceptance-data set are implementation examples from one association application; other Core adopters choose their own deployment and operational details.

The guiding goal is test-driven development with fast feedback loops:
1. Fast local verification and strict CI gating.
2. API-first design where business functionality is tested thoroughly and independently at the service layer.
3. Clean separation between UI rendering and backend integration.
4. A shared suite where developers, testers, and product owners contribute effectively.

## Decision Outcome

Core adopts a four-tier layered test strategy. Each tier has a defined surface, tooling, execution trigger, and owner. The layers are complementary; each answers a distinct architectural question. The table names the current ASR implementation of each surface.

### Test Layers Overview

The decisive factor for test placement is **surface**: what system components must run for the assertion to be meaningful.

| Tier | Surface | What it proves | Tooling | Runs | Owner |
|---|---|---|---|---|---|
| **1 — Backend & API** | `asr-service`, no browser | Business logic in isolation, validation rules, state transitions, security/authz rules, and sequential REST endpoint flows. Proves backend functionality independently from the UI. | JUnit 5 (Surefire); Quarkus `@QuarkusTest` `*IT` on Failsafe with DevServices Postgres + Keycloak, `@Tag("requires-database")`, Docker-gated; RestAssured + Keycloak admin client | Every build / commit; DB/wire suites on every Docker-enabled build (skipped with notification when absent) | Developers |
| **2 — Frontend (on Typed Mock Seam)** | `asr-participant-portal`, `asr-admin-portal`, **no backend running** | Component rendering, user interaction, state management, client routing, and ensuring actions dispatch expected API calls. Explicitly decoupled from real backend execution. | vitest + `@vue/test-utils` against the mock data seam (`src/data/mock/`); typed via OpenAPI contracts per [TDR-CORE-0010](tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md) | Every build, runs in seconds | Developers |
| **3 — Strategic User Journeys** | Complete stack from user perspective | Top-level integration verifying end-to-end user stories and acceptance criteria across portals and backend services; provides traceability and reporting via BrowserStack Test Management. | **Playwright + TypeScript** framework in `test-automation/` per [ADR-000017](000017-test-automation-using-playwright-with-typescript.md) + BrowserStack Test Management ([TDR-CORE-0022](tdr/TDR-CORE-0022-test-case-management-browserstack.md)) | Current ASR example: nightly against interim preview; environment and cadence are deployment-owned. A dedicated Tier 3 environment with CI accounts and preview-deployment runs are planned. | Test engineer designs the framework and sketches; testers and product owners grow scenarios; developers and agents maintain/extend per [TDR-CORE-0073](tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md) |
| **4 — Cross-Stack Integration (Sparse)** | Complete stack, in-repo | Real-stack interactions that cannot be proven at lower tiers: real OAuth/OIDC redirects, email-OTP flows, and token step-ups. | **Playwright for Java** on Maven Failsafe, `*BrowserE2EIT` per [ADR-00015](00015-e2e-playwright-chromium-failsafe.md) | Nightly only (including weekends, #934); excluded from PR builds (`-Pci-skip-browser-e2e`) | Developers |
| **Test Data** | Fixtures across all tiers | Consistent, schema-compliant synthetic development/CI fixtures; acceptance data is owner-governed. | Tiered test data framework per [ADR-00020](00020-test-data-handling-strategy.md) | Underpins all tiers | Developers + Testers |

---

### Layer Details and Quality Criteria

#### 1. API-First Design and Direct Backend Verification (Tier 1)

The current ASR implementation is designed **API-first**. Core domain logic, validation constraints, data integrity, and role-based access control (RBAC) live in its service modules and are exposed via standardized REST APIs described by OpenAPI specifications.

Consequently, **the vast majority of functional testing happens directly against the API and backend service layers**, without launching a browser or frontend:
- **Domain Logic & Invariant Coverage**: Maintain **>= 80% line and branch coverage floor** across all backend code, with a target of **> 90%** on pure business algorithms, domain entities, value objects, rule evaluators, and state transition engines. Enforced in CI via the JaCoCo gate (COMP-1859). (Mutation testing is left out of scope).
- **Direct OpenAPI Endpoint Contract Coverage**: 100% of documented OpenAPI routes must be covered by RestAssured wire tests verifying:
  - **Happy Path (2xx)**: Valid payload processing, correct schema serialization, and persistent state changes.
  - **Client Faults (400/422)**: Request schema violations, invalid data types, and boundary constraints.
  - **Authentication & RBAC (401/403)**: Access by unauthenticated callers, invalid tokens, and non-admin callers attempting admin actions (e.g. asserting non-admins cannot inspect admin queues).
  - **Conflict & State Invariants (404/409)**: Attempting illegal lifecycle transitions or accessing non-existent entities.
  - *Measurement & Enforcement*: Quarkus (`SmallRye OpenAPI`) generates the OpenAPI spec at build time, validated against the committed snapshot by `OpenApiContractSnapshotTest` (failing the build on schema drift or outbound route leakage), while JAX-RS wire tests and the JaCoCo coverage floor (COMP-1859) guarantee full endpoint execution.
- **Database & Transaction Integrity**: Integration tests (`@QuarkusTest` with `@Tag("requires-database")`) verify entity mappings, database constraints, optimistic locking, and transaction rollbacks against DevServices PostgreSQL.

#### 2. Frontend Behavior on Typed Mock Seam (Tier 2)

Frontend behaviour — what a screen renders, how forms validate, how tabs filter, and which API payloads are emitted on user actions — is verified in Tier 2 using `vitest` against a local mock data seam.
- **Use Cases & 4-State Visual Completeness**: Every view and card is verified across four primary visual states:
  1. *Loading / Skeleton* state.
  2. *Empty* state (no data returned from mock).
  3. *Populated* state (standard payload).
  4. *Error / Toast* banner (API error or network failure).
- **No Raw UI Line Coverage Enforcement**: Template markup and layout formatting are intentionally excluded from raw line coverage gating to avoid brittle DOM snapshot testing and unnecessary maintenance drag.
- **Form Action & Payload Validation**: 100% of user submit and mutation actions assert that outbound payloads match the exact schemas defined in generated TypeScript contracts (`api-types.gen.d.ts`).
  - *Measurement & Enforcement*: Measured at compile time via `openapi-typescript` interfaces ([TDR-CORE-0010](tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md)) using TypeScript `satisfies` assertions, and at runtime via Vitest component/store specs asserting dispatched payload structures match required schema contracts.
- **High-Density Logic Coverage**: Target **>= 80%** branch coverage floor on pure composables (`use*`), state machines, and business utility functions (verified via vitest; SonarQube quality gate SVP05 is planned under COMP-1915).
- **Contract Safety via [TDR-CORE-0010](tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md)**: Mock fixtures satisfy OpenAPI-generated TypeScript types at compile time; backend contract changes trigger immediate compile errors in frontend tests.

#### 3. Strategic UI Automation (Tier 3)

Tier 3 provides end-to-end assurance from the perspective of external actors and end-users across portals and backend services.
- **Location & Framework**: Maintained in `test-automation/` in this repository using the **Playwright + TypeScript** framework ([ADR-000017](000017-test-automation-using-playwright-with-typescript.md)).
- **Scope & Delegation to Lower Tiers**: Directly aligned with user story acceptance criteria spanning complete portal-to-backend workflows. Granular field validation permutations, component edge cases, and HTTP error code checking are pushed down where they can be proven there (to Tiers 1 and 2) to keep Tier 3 fast, reliable, and free of flakiness, while Tier 3 retains tests (including API-driven test suites) that directly prove story-level acceptance criteria.
- **Acceptance Criteria & Test Naming Rule**:
  - Every functional story has numbered acceptance criteria. (Since 2026-10-30, acceptance criteria are numbered and approved by the product owner in Jira for the 18 functional 1.0 stories that lacked them).
  - Story tests follow the naming pattern `COMP-<n> AC-<n>: <description> TC-<n>`.
  - The rule establishes a sizing baseline of at least one automated test per acceptance criterion (placed at the lowest tier that can prove it). This is a minimum baseline (not every test needs an explicit AC — technical, infrastructure, helper, or smoke tests exist without an explicit story AC).
  - Cardinality is many-to-many: one test can cover several ACs, and conversely, a single AC can be covered by several tests across tiers.
  - When an acceptance criterion is untestable or awkward to test, it goes back to the product owner to change or clarify the story/AC first, and the test follows. A test never redefines or weakens a criterion.
- **Shared-Suite Collaboration**: Developers, testers, and product owners continuously grow and expand the shared suite to ensure full coverage of critical business capabilities. The test engineer provides the test design framework and sketches for brand-new tests; testers and product owners author and expand scenarios; developers and agents fix drift and extend existing tests per [TDR-CORE-0073](tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md).
- **Run Cadence & Early Regression Detection**: Runs nightly (including weekends, #934) against the interim `preview` environment so regressions surface as early as possible. Running Tier 3 automatically on every preview deployment is planned under COMP-1353 (no CI event currently fires on an ArgoCD sync). In addition to pre-release gating, running Tier 3 before merges is an operational objective, explicitly dependent on provisioning an ephemeral environment per PR and acceptable pipeline runtimes.
- **Traceability & Test Management (BrowserStack)**: Tier 3 forms our traceability and reporting chain, satisfying the formal compliance requirement that test results must be visible (Annex 13, SVP03). Managed per [TDR-CORE-0022](tdr/TDR-CORE-0022-test-case-management-browserstack.md):
  - **Traceability Chain**: Establishes an unbroken link: **Jira story → acceptance criterion → test case → run result**.
  - **Test Case IDs & Case-First Workflow**: In BrowserStack Test Management, the test case comes first, and the automated test carries its BrowserStack test case identifier (`TC-...`) in its title and annotations; otherwise automated uploads can create duplicate test cases. (Around 30 tests currently lack a TC id; these are tracked and being fixed under a dedicated ticket).
  - **Automated Uploads & Sync**: The nightly `test-automation-e2e` run uploads its test results to BrowserStack Test Management, while `browserstack-export` keeps the case list in sync.
  - **Public Reporting**: Test results and execution history are published to the association's test-report site on its preview domain.
- **Unattended Nightly Execution and Unproven AC Remediation**:
  - Not every AC is proven every night: currently 34 tests are tagged `@not-nightly` because they leave residual data on preview that cannot be cleaned up, and 7 tests are disabled because preview cannot produce the prerequisites they require.
  - Rather than passively tracking unproven tests, the strategy mandates addressing root causes:
    1. **Test data cleanup and isolation**: Implementing automated cleanup mechanisms (or dedicated test participants per spec) so that `@not-nightly` tests can run unattended every night.
    2. **Obsolete AC and test retirement**: Acceptance criteria that no longer apply are updated or removed in the Jira story by the product owner, and their associated tests are deleted.
    3. **Residual tracking**: Any remaining unproven acceptance criteria receive explicit Jira tickets and are formally recorded in the release decision.

#### 4. Sparse In-Repo Browser Tests (Tier 4)

Tier 4 (`*BrowserE2EIT`) is strictly restricted to verifying capabilities that **only a full running stack can prove**.
- **Admission Rule**: Every new Tier 4 test must provide an explicit architectural explanation of why the claim cannot be proven at Tiers 1–3 (e.g., real Keycloak OIDC redirect loop, real email-OTP intake round-trip through a mail sink, or packaged BFF session cookie exchange).
- Assertions such as "the screen renders data" or "clicking submit calls POST /api/..." are Tier 2 assertions and are forbidden in Tier 4.
- Kept sparse to minimize infrastructure overhead and execution time in the build gate; run nightly in full-stack verification (including weekends, #934).

### Contribution and TDD Workflow

- **Shared Suite Goal**: Developers, testers, and product owners actively contribute to and grow a unified test estate. Regressions surface as early as possible by executing suites on preview deployments and nightly runs.
- **Developers & Agents**: Maintain Tiers 1, 2, and 4; maintain drift and extend existing Tier 3 tests in `test-automation/` per [TDR-CORE-0073](tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md). All Tier 1 and 2 tests must pass locally and in CI before merging.
- **Testers & Product Owners**: Specify, expand, and grow Tier 3 user journeys, smoke tests, and critical business workflows.
- **Test Engineer**: Establishes test framework patterns and authoring sketches for brand-new suites.
- **API Prototype Migration**: Prototype API tests created during exploratory development are codified into permanent Tier 1 REST tests, ensuring ongoing contract and regression coverage.

### Environment Usage and Promotion Gates

The execution placements, promotion gates and acceptance dossier in this section describe one association's deployment example, not mandated environment names for every association. Its testing execution maps across the **DTAIP environment ladder** (defined in the association's infrastructure glossary). In that deployment, the association's interim-environments decision describes `dev`, `tst`, and `acc` on the preview cluster as interim environments rather than formal DTAIP stages (D, T, A, I, P). Its nightly automation currently targets the interim `preview` stack; other associations can use their own environments.

#### 1. Execution Placement by Tier
- **Tiers 1 and 2 (Pull Request Gate)**: Run on every PR and commit against local developer environments (`D`) or ephemeral CI runner containers using DevServices and Failsafe. PR builds explicitly exclude Tier 4 via `-Pci-skip-browser-e2e` to maintain fast developer feedback. PRs cannot be merged without 100% green pass rates across Tiers 1 and 2.
- **Tiers 3 and 4 (Nightly Automation & Preview Deployments)**:
  - **Tier 4**: Runs nightly (including weekends, #934) in local full-stack container configurations.
  - **Current ASR deployment example**: Tier 3 runs nightly against the interim `preview` environment. It shares that environment with manual testing and uses a personal account; 34 `@not-nightly` tests are therefore not yet unattended. The target is a dedicated Tier 3 environment with CI accounts and preview-deployment triggers; these are association deployment plans, not Core obligations.

#### 2. Environment Promotion Gating
Promotion between environments requires passing explicit quality gates:
- **Promotion to Test (`T` / interim `preview` / `tst`)**: Gated by the merge to `main`, requiring passing PR checks (Tiers 1 and 2), license/format compliance, and successful container image builds.
- **Promotion to Acceptance (`A` / interim `acc`)**:
  - Fully green nightly Tier 3 regression run: Planned promotion gate (currently executed nightly for regression visibility).
  - Clean security and dependency scans: SAST (CodeQL) and dependency scanning (Trivy) are currently report-only; blocking gates are planned under COMP-1916. DAST scanning is planned under COMP-1917 (no DAST tooling is in place today).
  - Verified container configuration parity.

#### 3. Formal Acceptance and Release Dossier (`acc`)
- **Current association acceptance example**: UAT and stakeholder validation occur on `acc`. Per the association's interim-environments decision, this environment uses curated association member data and production-grade external registers. Because Tier 3 tests create applicants and organisations, the full mutating suite does not run there; validation uses manual testing and a targeted non-destructive smoke run.
- **Acceptance Dossier per Release**: Every release candidate deployed to `acc` must produce a formal, auditable acceptance dossier before production promotion, fulfilling our formal commitments (Annex 13 SVP03, SVP09):
  1. **Release Changelog**: Traceable back to Jira issues (`COMP-<n>`) and conventional commits.
  2. **Test Results & Traceability Report**: Full execution summary linking Jira stories, acceptance criteria, BrowserStack test cases (`TC-...`), and run results ([TDR-CORE-0022](tdr/TDR-CORE-0022-test-case-management-browserstack.md)), explicitly noting any unproven ACs or residual tickets from the release decision.
  3. **Security & Quality Audit**: SAST (CodeQL, report-only; gate planned under COMP-1916), DAST (planned under COMP-1917), dependency vulnerability scans (Trivy, report-only; gate planned under COMP-1916), and Keycloak compliance results.
  4. **Go/No-Go Decision**: Formal sign-off by product ownership and stakeholders. Production (`P`) deployment is blocked until the acceptance dossier is signed off.

### Code coverage requirements and CI gating

Annex 13 sets explicit testing and verification requirements:
- **OSRNF16**: A minimum of 80% code coverage across every component as an enforced CI gate, rather than an unenforced target.
- **SVP03**: Automated unit, integration, and regression testing on every change, with at least 80% coverage for critical components.
- **SVP05**: Code quality gates in CI/CD pipelines (SonarQube or equivalent quality gate).

The first association defines the following coverage floors and targets across the codebase:
- **Component floor (all components)**: **≥80% line/instruction coverage** minimum for every component.
- **Critical business logic (`asr-service`)**: **>90% line coverage** on domain and business logic packages (e.g. participant management, onboarding evaluation, certificate/VAD generation).
- **Frontend composables and state (`asr-participant-portal`, `asr-admin-portal`, `portal-shared`)**: **≥80% branch coverage** and **>90% line coverage** on composables, state machines, and business utilities.

#### Gating status per target

To transition from aspirational targets to hard build gates, the gating status per target is tracked below:

| Target / Surface | Metric / Requirement | Current CI Status (Today) | Enforced CI Gate Ticket |
|---|---|---|---|
| **Backend (`asr-service`)** | ≥80% instruction/line coverage floor (OSRNF16); >90% on business logic packages (SVP03) | **Report-only**: JaCoCo instruments tests under `-Pcoverage` (producing `jacoco.xml` and HTML reports uploaded to blob storage); `jacoco:check` against the committed `coverage.line.minimum` / `coverage.branch.minimum` runs only with `-Dcoverage.check.skip=false`, which no CI job passes (see `tools/coverage/README.md`); the 80% / 90% targets and the SonarQube quality gate are not enforced. Dependency CVEs are gated only locally, by the opt-in `-Pcve` (Trivy, `.trivyignore.yaml`); no CI job runs it | **COMP-1859** (binds `jacoco:check` / SonarQube quality gate failing builds falling below 80% floor / >90% business logic) |
| **Frontend Portals (`asr-participant-portal`, `asr-admin-portal`, `portal-shared`)** | ≥80% coverage floor (OSRNF16); ≥80% branch coverage on composables / >90% line coverage on business logic | **Report-only / Test execution only**: vitest runs against the mock seam on every build, but coverage thresholds are not yet gating the build | **COMP-1859** (enforces vitest coverage thresholds / SonarQube quality gate in CI) |
| **Integration & Regression (Tiers 3 & 4)** | Automated test execution on every change (SVP03); regression suites prevent degradation | **Automated in CI**: Tier 1 DB/IT and Tier 2 vitest run on every build; Tier 3 (Playwright TS) runs in its own pipeline; Tier 4 (sparse browser E2E) runs in-repo | **COMP-1859** (consolidated gating and quality-gate reporting) |

## Consequences

- **Positive**:
  - Clear, unambiguous test placement by surface: developers know exactly where each test belongs.
  - Sub-second frontend test execution without heavy stack startup overhead.
  - Extensive functional coverage achieved at the API layer, minimizing flaky and slow UI tests.
  - Strong contract alignment enforced at compile time via OpenAPI TypeScript generation.
  - Clear separation of responsibilities between developer-led unit/integration suites and QA-led user journey automation.
- **Negative**:
  - Maintaining two Playwright ecosystems (Java in Tier 4, TypeScript in Tier 3) until a unified toolchain is justified.
  - Backend contract changes require updating the committed OpenAPI snapshot and frontend mock fixtures.
- **Neutral**:
  - Tier 4 suites remain slow (~30s startup) and must be actively guarded against scope creep.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00015: End-to-End Browser Test Tooling — Playwright + Chromium, Failsafe-bound](00015-e2e-playwright-chromium-failsafe.md) — in-repo Java Tier 4 tooling
- [ADR-000017: Test Automation Using Playwright with TypeScript](000017-test-automation-using-playwright-with-typescript.md) — strategic Tier 3 UI automation framework
- [ADR-00020: Test Data Handling Strategy](00020-test-data-handling-strategy.md) — fixture strategy across all tiers
- [TDR-CORE-0010: Frontend contract-typed mock seam](tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md) — mock seam contract validation
- [TDR-CORE-0022: Test case management: BrowserStack Test Management](tdr/TDR-CORE-0022-test-case-management-browserstack.md) — test case management, Jira linking, and test execution reporting for Tier 3
- The association's decision on interim environments dev, tst and acc on the preview cluster (in its own repository) — example of environment coordinates, data seeding rules, and acc configuration
- [TDR-CORE-0073: Agents fix and extend test automation on a merged test branch](tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md) — maintenance workflow for Tier 3
- [ADR-00028: ASR portal frontend stack](00028-asr-portal-frontend-stack.md) — portal frontend framework selection
- [Coding Standards §7 Testing](../08-crosscutting/bdi-coding-standards.md) — detailed test standards and conventions
- The association's estate glossary (DTAIP, in its own repository) — definition of the example environment ladder

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-08 | Proposed | Initial umbrella strategy tying together ADR-00015 (in-repo Java e2e) and ADR-000017 (strategic TypeScript framework), plus ADR-00020 (test data) |
| 2026-08-11 | Proposed | **Reversal, not a refresh** (COMP-473). Reshaped into four tiers and added the missing tier 2 — `asr-frontend` tested independently against a stub backend — which is now where frontend behaviour is proven. The in-repo `*BrowserE2EIT` tier drops from "the home for real-browser flows" to tier 4, run sparingly and admitted only for what the real stack alone can show; the 15 existing classes migrate gradually (COMP-477). Corrected four stale facts recorded under *2026-08 revision*. ADR-00015's tooling choice is untouched; TDR-CORE-0010's tolerance of snapshot lag is not (COMP-475). Edited in place rather than superseded because this record is still `Proposed` and declares itself the living overview |
| 2026-09-30 | Proposed | Factual correction: the kept `ActivationSetPasswordBrowserE2EIT` was deleted when self-service intake moved to the email-OTP claim (TDR-CORE-0072) and stopped mailing a set-password link. `SelfServiceIntakeEmailOtpBrowserE2EIT` is a new class admitted on its own real-stack-only claim, the email-OTP round-trip. The decision is unchanged |
| 2026-10-05 | Proposed | Tier-3 ownership narrowed (COMP-1460): the test engineer keeps the suite's design and the sketch for every brand-new test; developers and agents fix their drift and extend existing tests under TDR-CORE-0073. Edited in place, as before, because this record is still `Proposed` |
| 2026-10-06 | Proposed | Factual correction (COMP-1432): `ActivationSetPasswordBrowserE2EIT` is restored, retargeted at the admin invitation through `OnboardingIntake.importAll`. Its claim, a real action-token round-trip (UPDATE_PASSWORD + UPDATE_PROFILE) ending signed in on the portal, is still provable only against a real Keycloak and mail sink. This reverses the 2026-09-30 note that it was deleted. The decision is unchanged |
| 2026-10-08 | Proposed | Naming only (COMP-1535): tier 2 names the two portals that replaced `asr-frontend` ([ADR-00033](00033-split-admin-and-participant-portals-and-realms.md)); the tiers themselves are unchanged |
| 2026-10-12 | Proposed | Factual correction (COMP-1523): `ActivationSetPasswordBrowserE2EIT` was still in place for the admin invitation after TDR-CORE-0072, and was deleted only when the invitation moved to an ASR-sent link into the email-OTP claim (TDR-CORE-0076). `InvitedApplicantEmailOtpBrowserE2EIT` is admitted on its own real-stack-only claim. The decision is unchanged |
| 2026-10-26 | Proposed | Refactored main body to clean current-state representation without historical delta narratives; emphasized API-first architecture and direct endpoint testing; streamlined tier definitions and validation rules |
| 2026-10-27 | Proposed | Removed Tier 3 density ceiling cap; rephrased coverage density guidance around acceptance criteria (~1 test per AC baseline); added BrowserStack Test Management traceability chain (Jira story → AC → TC → run result), nightly uploads, sync, and results publishing ([TDR-CORE-0022](tdr/TDR-CORE-0022-test-case-management-browserstack.md), Annex 13 SVP03); defined environment usage across the DTAIP ladder (Tiers 1, 2, 4 on PR; Tiers 3 & 4 nightly including weekends [#934]; Tier 3 on preview deploy with pre-merge goal; dedicated test environment with CI accounts; promotion gates; formal acceptance on acc with release acceptance dossier per Annex 13 SVP03/SVP09); reaffirmed shared-suite growth across developers, testers, and product owners in in-repo `test-automation/` |
| 2026-10-29 | Proposed | Code coverage requirements and CI gating formalised (COMP-1859): Annex 13 requirements (OSRNF16, SVP03, SVP05) established with an 80% floor for all components (>90% business logic, ≥80% branch on composables). Stated per-target current gating status (JaCoCo report-only today) and scheduled CI gate enforcement under COMP-1859 |
| 2026-11-03 | Proposed | Review revisions: clarified PR gate excludes Tier 4 (-Pci-skip-browser-e2e) with Tier 4 running nightly; separated current vs planned capabilities (preview deploy trigger COMP-1353, dedicated CI accounts COMP-1918, SAST/Trivy blocking gate COMP-1916, DAST planned COMP-1917); noted dev/tst/acc are interim environments per the association's interim-environments decision with nightly targeting preview; added the acceptance criteria and test naming rule with PO approval workflow; aligned Tier 3 with AC rule and removed core journey restriction; established 80% coverage floor across components with JaCoCo gate (COMP-1859) and SonarQube quality gate status (SVP05 under COMP-1915); specified measurement and enforcement mechanisms for 100% OpenAPI-route (OpenApiContractSnapshotTest + RestAssured wire suites + JaCoCo) and 100% submit-action (openapi-typescript compile checks + Vitest payload assertions) |
| 2026-11-16 | Proposed | Review revisions (PR #951 feedback): clarified AC naming rule (minimum baseline, M:N coverage mapping, untestable ACs returned to PO); adjusted test delegation wording to push down where provable while preserving API-driven story AC tests in Tier 3; clarified BrowserStack case-first authoring workflow before automated TC ID assignment; established dedicated Tier 3 environment + CI accounts target (COMP-1918 + env ticket); marked pre-merge Tier 3 runs as dependent on ephemeral per-PR environments; defined root-cause remediation for @not-nightly tests (self-cleaning data fixtures, PO story updates for obsolete ACs, residual Jira tracking in release decisions); and clarified acc environment constraints (manual UAT + smoke runs, no data-mutating Tier 3 execution against real acc registers) |
| 2026-12-08 | Proposed | Clarified that the tier/tooling policy is Core-owned while the named ASR environments, run cadence, and acceptance data are association examples. |
