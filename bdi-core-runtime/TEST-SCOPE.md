# bdi-core-runtime test scope: what moved from asr-service, what stayed, and why

`bdi-core-runtime` runs the `@QuarkusTest` classes that need nothing from an association assembly or a marketplace
plugin. A class is association-free when it (1) compiles against Core's test classpath (Core plus the generic fixtures) and
(2) passes on Core's own test configuration (`src/test/resources/application.properties`, Core's Liquibase master,
no country plugin). Both were measured by moving every candidate into Core and running
`./mvnw -pl bdi-core-runtime -am test`, not guessed from imports: a class with no `org.bdinetwork.marketplace` or
association-package import can still fail because the behaviour it asserts is supplied by an association plugin at runtime.

A class that stays is listed below with the first failure that excluded it. When a missing piece is later
extracted into Core (or into the fixtures jar), the class is a candidate to move; re-run the probe.

## Stayed in asr-service: does not compile against Core

| Class | Missing from Core |
| --- | --- |
| `OpenApiContractSnapshotTest` | `CoreUiPackage`, `NumberedSchemaNames` (assembly test support) |
| `QuarkusTestClassOrderingTest` | `TestStackClassOrderer` (assembly test support) |
| `DocumentResourceTest` | `DevLiquibaseContextProfile` |
| `TermsAndConditionsRepositoryTest` | `DevLiquibaseContextProfile` |
| `TermsAndConditionsServiceDuplicateUploadTest` | `DevLiquibaseContextProfile`, `RaceOpenTermsAndConditionsRepository` |
| `TermsAndConditionsServiceRenameRaceTest` | `DevLiquibaseContextProfile`, `RaceOpenTermsAndConditionsRepository` |
| `TermsAndConditionsServiceUnrelatedConstraintTest` | `DevLiquibaseContextProfile`, `UnrelatedConstraintTermsAndConditionsRepository` |
| `TermsAndConditionsResourceTest` | `DevLiquibaseContextProfile`, `DevSeedFixture` |
| `OnboardingDecisionAttributeRepositoryTest` | `DevLiquibaseContextProfile` |
| `MeResourceTest` | `EHerkenningStepUpBrokerProfile`, the eHerkenning keycloak package |
| `KeycloakIdentityResolverTest` | `AdminRealmIssuerTestProfile` |
| `<Association>AcceptSeedAppliedTest` | `<Association>AcceptSeedFixture` (association seed) |
| `DevSeedAbsenceTest` | `DevSeedFixture`, `<Association>AcceptSeedFixture` (association seed) |
| `DevSeedAppliedTest` | `DevSeedFixture` (association seed) |
| `DevSeedRerunTest` | `DevSeedAppliedTest` |
| `OnboardingEnrichmentTriggerTest` | `SentinelFreeEnricher` |
| `EmailTemplateFooterConfiguredTest` | Qute and jsoup are not on Core's test classpath |
| `EmailTemplateRenderingTest` | Qute and jsoup are not on Core's test classpath |

## Stayed in asr-service: compiles, fails on Core's configuration

| Class | First failure on Core |
| --- | --- |
| `HttpSecurityDefaultsTest` | 1 of 2 assertions fails; not diagnosed further, the class asserts the assembly's HTTP configuration |
| `DocumentIngestGuardsTest` | expected an oversize rejection, none raised (size caps not configured in Core's test properties) |
| `OnboardingApproveAliasSchemeBlockedTest` | expected approval to be blocked, no exception raised (rule not present without the country plugin) |
| `OnboardingApproveOverrideTest` | no evidence-type catalogue for Intake Country `NL`; check ids differ |
| `OnboardingApprovePromotionTest` | expected Verified, was Pending; refusal not raised (not diagnosed further) |
| `OnboardingEnrichmentResourceTest` | 401 expectation fails (Core's test config disables the OIDC tenant) |
| `OnboardingFixturesTest` | expected pending decision rows, found none (no country evaluator) |
| `OnboardingListRollupTest` | rollup is GREEN where ATTENTION is expected (no NL evaluator) |
| `OnboardingRequestDecisionAttributeFetchTest` | statement count 0, expected 2 (no evaluator creates decision rows) |
| `OnboardingRequestListStatementCountTest` | no evidence-type catalogue for Intake Country `NL` |
| `OnboardingRequestOpenApiTest` | needs a live HTTP server (connection refused on Core's config) |
| `OnboardingTransitionsResourceTest` | 1 assertion fails; not diagnosed further, the class drives NL requests |
| `OnboardingTransitionsTest` | expected NL eHerkenning mismatch refusal, none raised (no NL evaluator) |
| `ComposedChecksProducedPerCountryTest` | no evaluator for NL / DE |
| `EnrichmentRunRecordRepositoryDbTest` | expected 1 run row, found 0 (not diagnosed further) |
| `PrimaryContactBackfillTest` | `/db/changelog/sql/021-backfill-primary-contact.sql` is not in Core's changelog |
| `OnboardingRequestEnrichmentTest` | added with the Core test suite on purpose: asserts the marketplace `NlEuidEnricher` |

## Classes that import `org.bdinetwork.marketplace` or an association package

All remaining `@QuarkusTest` classes outside the tables above import a marketplace or association class directly,
so they are not association-free by definition.

## Moved to Core

49 test classes run in Core (24 in the first slice, 25 in the second), moved with `git mv`, so each keeps its
history and its test methods. Core's suite reports 498 tests; asr-service's fast tier reports 2544, all green.
`ParticipantResource` and `ParticipantInfoResource` are now in `TESTED_IN_CORE` of both the Core twin rule and the
assembly's `RestArchitectureTest`, so each resource's happy/unhappy-path convention is checked exactly once.
