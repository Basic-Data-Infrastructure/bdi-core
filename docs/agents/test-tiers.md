# Which tier does this test belong in?

Authority: [ADR-00023](../arc42/09-decisions/00023-test-strategy.md); the full standard is
[coding standards §7.0–§7.5](../arc42/08-crosscutting/bdi-coding-standards.md). This page is
the short form, on the surface an agent actually reads before it writes a test.

The tier is chosen by **surface** — what has to be running for the assertion to mean
anything — not by what feels thorough.

| Tier | Surface | Belongs here |
|---|---|---|
| 1 | `asr-service`, no browser | Its own logic; a known flow driven through endpoints in sequence |
| 2 | `asr-participant-portal`, **no backend running** | What a screen renders, which endpoint a click calls, how a list partitions |
| 3 | Whole stack, user's view | User stories — the `test-automation` suite: we fix our drift and extend existing tests; a brand-new test starts from the test engineer's sketch ([TDR-CORE-0073](../arc42/09-decisions/tdr/TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md)) |
| 4 | Whole stack, in-repo (`*BrowserE2EIT`) | Only what the real stack alone can show — run **sparingly** |

## Repository-wide guard checks are tier 1

A check whose surface is files on disk — `TestConventionTest`, `ModuleBoundaryTest`,
`DocReferenceLinkTest` — is tier 1 even when what it reads lives outside `asr-service`.
Nothing has to be running for the assertion to mean anything, so nothing higher is
warranted. See [`doc-link-check.md`](doc-link-check.md).

## The admission rule for a new `*BrowserE2EIT`

A new tier-4 browser suite must name something **only the real stack can prove**: a real
token, a real IdP redirect, a real row persisted and read back through the real endpoint.

Two things that sound like justifications and are not:

- "The screen shows the right thing" — tier 2 by definition.
- "Clicking calls the right endpoint" — tier 2 by definition.

If the assertion survives with the backend stubbed, it is tier 2. Write it as a vitest spec
against the mock seam at `bdi-core/portal-shared/src/data/mock/`.

```
✗ BAD:  a *BrowserE2EIT booting Quarkus + Keycloak + the BFF jar + Chromium (~30s) to
        prove a flagged row moves between two queue tabs — the partition is pure
        frontend logic, and both ends already have vitest coverage
✓ GOOD: a vitest spec for the partition, and a tier-4 suite only if the flag's
        persistence through a real login is the thing actually in doubt
```

## Why this is written down

The `*BrowserE2EIT` classes that predate this rule are **not precedent**. Each was the right
call under the previous ADR-00023, which named the browser tier as where frontend behaviour
is proven — so ticket after ticket correctly added one. A stale strategy does not fail
loudly; it keeps being followed. They were migrated under COMP-477, one class per ticket
(COMP-601..617): `AdminNewRequestTabsBrowserE2EIT` (601), `AdminQueueOverdueMarkerBrowserE2EIT`
(602), `ApplicantCancelApplicationBrowserE2EIT` (603), `ApplicationWizardBrowserE2EIT` (604),
`ApplicationWizardSubmitBlockedBrowserE2EIT` (605), `BffAdminApproveBrowserE2EIT` (606),
`BffAdminArchiveBrowserE2EIT` (607), `BffAdminFlagBrowserE2EIT` (608), `BffApplicantBrowserE2EIT`
(609), `BffAppShellBrowserE2EIT` (610), `BffMyRequestsBrowserE2EIT` (611),
`BffParticipantProfileBrowserE2EIT` (612), `PublicRegistrationBrowserE2EIT` (613),
`AdminQueueBulkActionsBrowserE2EIT` (614), `AdminQueueStatusGuideDialogBrowserE2EIT` (615),
`AdminQueueTabsBrowserE2EIT` (616), `BffAdminReminderBrowserE2EIT` (617). Two classes were
kept as-is because each names a real-stack-only claim: `ActivationSetPasswordBrowserE2EIT`
and `BffLinkStepUpBrowserE2EIT`. `ActivationSetPasswordBrowserE2EIT` was later deleted when the
invited applicant stopped receiving a Keycloak set-password link (TDR-CORE-0076).

**Four** classes exist today: `BffLinkStepUpBrowserE2EIT`, and three added *after* the
migration, each passing the admission rule on its own terms. `OrgSelectionLoginBrowserE2EIT`
(COMP-670/COMP-673): only a real Chromium against the packaged BFF and a real Keycloak can show
that the realm's bare `organization` scope arms the KC26 "Browser - Conditional Organization"
picker, where `organization:*` silently returns every membership with no prompt.
`SelfServiceIntakeEmailOtpBrowserE2EIT` (TDR-CORE-0072): only a real Keycloak with the email-OTP
providers and a real mail sink can show that the emailed access code claims the account intake
provisioned. `InvitedApplicantEmailOtpBrowserE2EIT` (TDR-CORE-0076): only ASR's real mail, the packaged
BFF and that same real Keycloak together can show that the invitation's link — the BFF adding its own
client and redirect — reaches the access code for the invited account and ends signed in on its request. Counted wrong here until 2026-08-27; a new class is expected to be added to this
list when it lands.

Editing an existing `*BrowserE2EIT` is fine. Creating a new one needs the rule above, and
the `guard-browser-e2e-tier.sh` hook will ask you to justify it out loud first.

## Related

- [`afkbuild-runbook.md`](afkbuild-runbook.md) — the unattended build gate that runs these suites
- [ADR-00015](../arc42/09-decisions/00015-e2e-playwright-chromium-failsafe.md) — the tier-4 tooling choice
- [TDR-CORE-0010](../arc42/09-decisions/tdr/TDR-CORE-0010-frontend-contract-typed-mock-seam.md) — the typed mock seam tier 2 rests on
