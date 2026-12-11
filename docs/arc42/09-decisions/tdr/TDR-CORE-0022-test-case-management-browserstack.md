---
owner: CORE
status: Proposed
lastUpdate: 2026-12-08
---

# TDR-CORE-0022: Test case management: BrowserStack Test Management (free plan), linked to Jira and CI

Status: proposed · 2026-09-29 · trial 2026-09-30 · COMP-1340

> **Core boundary.** BrowserStack Test Management and stable test-case-to-result traceability are the Core-owned tool decision. Jira links, CI triggers, seat assignment, the ASR test suite, and Allure hosting below describe the reference association's current implementation; Core requires owner-supplied long-term result retention but does not depend on that association's site or workflow.

Manual and acceptance test cases are currently kept as Markdown files under `test-automation/tests/00_testCaseManagement/` (27 files, 111 test cases, each with a stable ID such as `E2E-ONBOARDING-002` and a link to its automated test). The format is sound, but it lives with one author: nobody else sees what was run against which build, what the outcome was, or which Jira story a case covers. ADR-00023 sets the goal — product owners, testers and end-users contribute to one shared suite — and ADR-000017 leaves test management independent of the automation framework. The reference association's own test-results-site decision records its current Allure reporting site; that downstream choice is an example, not authority for Core's test-case-management contract.

## Decision

- **BrowserStack Test Management, free plan**, as the single place for test cases, test runs and their results. Free for up to five named users with no end date: unlimited test cases, runs and projects, 10 GB storage, test cases kept indefinitely, run history 30 days. Nothing to host.
- **Jira link through the free integration app** (`BrowserStack Test Management (Webapp) Integration for Jira`, payment model *free* on the Marketplace). It links test cases and runs to COMP issues in both directions. It is not licensed per Jira user; only the five BrowserStack seats count. The Jira-native BrowserStack app, which *is* priced per Jira user, is not used.
- **BrowserStack's test case ID links a result to its case; our ID stays alongside it.** BrowserStack maps an uploaded result to a test case by its own ID (`TC-…`) in the test title. The existing IDs (`E2E-…`, `API-…`) are kept as a field on the test case and in the Playwright title and `testId` annotation, and the migration writes each case's `TC-…` ID back into its Playwright title — e.g. `'E2E-ONBOARDING-002: existing organisation signs in TC-1234'`. Without a `TC-…` ID an upload may create duplicate cases.
- **Automated results are imported, not re-typed.** An owner-operated CI step uploads the JUnit XML its suites already write to BrowserStack as a test run. The reference association's current workflow uses Playwright `junit-results.xml` and Maven surefire/failsafe output, runs on `main`, and publishes alongside its Allure site (see its test-results-site decision). Triggers, report publication, and API-key storage are deployment-owned; no BrowserStack SDK enters test code.
- **One-time migration of the Markdown files** by a script that parses the three Markdown layouts in use (ID, preconditions, steps, expected results, automation link) into BrowserStack's CSV/API import. After migration BrowserStack is the source of truth and the Markdown files are removed, so there is never a second copy to keep in step.
- **Seats**: the reference association's current trial assigns seats to the test engineer and solution architect first, the product owner after the trial, and the remaining places to test-case authors. Each owner assigns its own seats; other contributors can follow coverage through Jira links and the owner's reporting archive (the reference association uses its Allure test-results site).
- **AI: generate test cases in BrowserStack, write scripts in the repo.** The free plan includes the Test Case Generator Agent (10 source documents — Jira stories, PRDs, PDFs — per user per month, output as plain steps or Gherkin). It replaces hand-writing the Markdown case; the accountable test engineer reviews what it generates. Turning a case into Playwright code stays in the owning repository with its existing tooling; BrowserStack's Low-Code Automation Agent and Test Failure Analysis Agent are paid-tier and not used.
- **Long-term result retention is owner-supplied.** BrowserStack keeps test cases, manual execution and a 30-day run view; a deployment that needs longer automated-run history supplies an archive. The reference association currently uses Allure, recorded in its own test-results-site decision, as its example.

## Consequences

- BrowserStack is a hosted service; the reference association's current trial adds no ArgoCD app, database, backup or proxy to its estate.
- Test cases live in a SaaS outside the owner's tenant. Test cases and results must not contain personal data; each owner approves the synthetic or otherwise authorized identifiers it uses. Data location and a processing agreement must be confirmed by the service owner before production use.
- Five seats are a hard ceiling on the free plan. A sixth regular author means a paid plan (list price roughly USD 19 per user per month) or a revisit.
- Run history beyond 30 days requires an owner-provided archive; the reference association's current archive is Allure.
- Dependence on one vendor's free plan. Test cases are exportable (CSV/API), which is the exit.
- The current migration script rephrases steps that BrowserStack's web firewall rejects (HTTP 403, e.g. SQL-like cell text); this import behavior is an implementation note, not a Core contract.

## Trial (2026-09-30)

- Create the project; connect the Jira integration to COMP and link one story end to end.
- Import the onboarding test cases from Markdown and check that ID, steps and expected results survive.
- Upload one Playwright `junit-results.xml` (with `TC-…` IDs in the titles) and confirm results land on the matching test cases, without duplicates.
- Generate test cases for one Jira story with the Test Case Generator Agent and compare them with the existing Markdown cases.
- Execute two cases manually and see the result appear on the linked Jira issue.
- Decide: accept this TDR, or fall back to a Considered option.

## Considered

- **SquashTM Community, self-hosted** (earlier draft of this TDR) — free and in our tenant, but SSO, the Jira Cloud bug link and the in-Jira panel are Premium; it adds a stateful workload with backup, a proxy, a second login and our own CI import script.
- **Jira apps (AgileTest, AIO Tests, QAlity Plus; Xray, Zephyr)** — everything inside Jira, but licensed for every Jira user on the site: roughly USD 750–1,150 a year at 50 users for the cheap group, 3,400–3,600 for Xray or Zephyr. The fallback if the free plan's limits bite.
- **QAlity (free)** — free for any number of users inside Jira, but 25 executions a day and no CI import.
- **Qase, TestQuality** — SaaS priced per tester; Jira and GitHub integration only on paid plans.
- **Kiwi TCMS, QuAck, Testsigma CE** — Kiwi has no Jira story link; QuAck has had no commit since February 2024 and needs MongoDB; Testsigma CE is a codeless automation platform, not test case management, and would compete with the Playwright tier.
- **Markdown in the repository (status quo)** — versioned and free, but no execution history, no per-story coverage, one author.

## Revisit triggers

- More than five regular authors → paid plan versus a Jira app, priced then.
- BrowserStack changes or withdraws the free plan → export and move to the fallback.
- Data-location or processing-agreement check fails → self-hosted (SquashTM) or a Jira app.
- The team needs manual-run history beyond 30 days inside the tool → paid plan.
- Ten generated source documents per user per month prove too few → paid plan, or generate in the repository instead.

## Change History

| Date | Notes |
|------|-------|
| 2026-12-08 | Clarified that BrowserStack traceability is Core-owned while CI triggers, Jira workflows, and Allure hosting are reference-association examples. |
