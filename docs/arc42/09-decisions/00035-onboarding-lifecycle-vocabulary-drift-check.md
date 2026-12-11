---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# ADR-00035: Onboarding lifecycle vocabulary drift — derive-and-fail over generate or version

*Date: 2026-08-15*
*Status: Accepted*
*Deciders: Arjan Lamers (asked for a mechanism, no preference on shape), Hartmut Benz*

## Context and Problem Statement

The onboarding lifecycle vocabulary — `OnboardingRequest.Status` on the backend — is
echoed by hand in three unrelated places: the frontend's status classification lists
(`requestMarkers.ts`'s open/closed split, `requestQueue.ts`'s `STATUS_META`), and the
backend's own mail dispatch (`EmailOnboardingRequestListener`'s per-status `templateId`
switch and the `email.onboarding.subject.<status>` message-bundle keys). Nothing forces
these three echoes to stay in lockstep with the enum or with each other: a status rename
or addition can land in the backend enum while one of the FE lists, a mail template name,
or a message-bundle key silently keeps the old name — a build that stays green while a
production mail dispatch or a FE tab silently misclassifies the new status.

A mechanism was asked for that makes this **drift build-breaking rather than merely
discouraged by convention or code review** — the naming was decided per Jira COMP-579,
mechanism choice left open.

## Considered Options

### Option 1: Generate the FE list from the backend model
- **Description**: emit the FE's open/closed classification (and the mail-template/
  subject-key naming) from a backend-owned source at build time — e.g. an annotation
  processor or a Liquibase/OpenAPI-adjacent generator producing a FE constants file.
- **Pros**: a single authored source; the FE file becomes generated, so it cannot itself
  drift from what generated it.
- **Cons**: introduces a new generation step and toolchain wiring for a seam this project
  does not otherwise generate (the existing OpenAPI-type generation covers *shape*, not
  the open/closed *classification*, which is FE-specific judgment, not part of the wire
  contract); a new generator is more machinery than three small lists warrant.

### Option 2: Hand-versioned vocabulary, checked at runtime
- **Description**: stamp a version number alongside the `Status` enum and its FE/mail
  echoes; a start-up or CI check compares the versions and fails on mismatch.
- **Pros**: no generation step; a human is forced to bump the version on any vocabulary
  change.
- **Cons**: the version number is itself hand-maintained and can be bumped without
  actually reconciling the lists it guards — the classic "I incremented the counter,
  which is not the same as fixing the drift" failure; it also gives no compile-time
  signal, only a runtime/CI one that requires the check to actually execute.

### Option 3: Derive-and-fail — type the FE classification as exhaustive over the
generated union; assert the mail vocabulary against `Status.values()` in a test (chosen)
- **Description**: FE — type `requestMarkers.ts`'s open/closed split as a
  `Record<OnboardingStatus, 'open' | 'closed'>` (the same treatment `requestQueue.ts`'s
  `STATUS_META` already gives its own classification), so a status added to or removed
  from the generated `OnboardingStatus` union fails `vue-tsc -b` until the map is
  updated, naming the missing member in the compiler error; back it with a vitest
  cross-check that the two FE files' classifications agree, since the compiler alone
  cannot catch two *present* entries disagreeing with each other. Backend — a plain JUnit
  test enumerates `OnboardingRequest.Status.values()` and asserts, per status: the
  listener's `switch` decides it explicitly (already exhaustive by `javac` — no `default`
  arm); each non-null `templateId` names an existing classpath template resource *derived
  from the status name*; and each mailed status has a matching
  `email.onboarding.subject.<status>` key in every `messages*.properties` file.
- **Pros**: no new generation step or toolchain; reuses a pattern (`STATUS_META`) already
  proven in this codebase; the failure is at the earliest possible point — `javac`/
  `vue-tsc` for a rename or removal, a named-status test failure for a mail-vocabulary
  drift; the FE and BE halves are independent and each fails loudly on its own side.
- **Cons**: does not prevent a *renamed* mail template/message key that still compiles
  (a `javac`-caught rename only fires when the enum member itself changes; a
  freestanding string literal drifting from it needs the derived-name test, which this
  option adds specifically for that reason); three separate checks (two compile-time,
  one behavioural) rather than one central version gate.

**Chosen option**: Option 3.

### Rationale

- **Business alignment**: COMP-579 asks only that drift become build-breaking, not that
  a new authoring workflow be introduced; derive-and-fail meets that bar with the
  smallest addition to the toolchain.
- **Technical considerations**: `requestQueue.ts`'s `STATUS_META` already demonstrates
  that a `Record<OnboardingStatus, ...>` fails the FE typecheck on a missing status —
  extending the same idiom to `requestMarkers.ts` is mechanical and keeps one convention
  in the codebase rather than two. The backend rename is already caught by `javac`'s
  exhaustive-switch requirement; the only genuine gap was the freestanding template/
  message-key strings, which the derived-name JUnit test closes directly.
- **Risk assessment**: a version counter (Option 2) can be bumped without reconciling
  anything, so it does not actually close the risk COMP-579 raises; a generator
  (Option 1) adds a maintenance surface (the generator itself can drift from the wire
  contract) disproportionate to three small lists.
- **Cost/benefit**: the chosen option costs one typed map (FE), one cross-check test
  (FE), and one enumerating test (BE) — all additions to files already in this ticket's
  scope — against permanent, compiler- and test-enforced parity.

### Consequences

- **Positive**: a status add/remove/rename on `OnboardingRequest.Status` now fails
  `vue-tsc -b` (FE classification) and/or the new BE test (mail template/subject-key
  naming) by construction, each naming the offending status; no new build tooling.
- **Negative**: the FE cross-check (two files agreeing) is a behavioural test, not a
  compiler guarantee — a reviewer could in principle land both files re-agreeing on a
  *wrong* classification; the BE derived-name convention (`onboarding-<status
  lowercased-with-dashes>.html`, `email.onboarding.subject.<status lowercased>`) is a
  project convention enforced by the test, not the type system.
- **Neutral**: `requestMarkers.ts` and `requestQueue.ts` each keep their own
  `Record<OnboardingStatus, ...>` — no shared classification type is introduced, since
  the two files classify by different axes (open/closed vs. terminal/openTab/
  pendingDecision/tone) and forcing one shared type would blur that distinction.

## Implementation Plan

1. **FE**: type `requestMarkers.ts`'s status classification as
   `Record<OnboardingStatus, 'open' | 'closed'>`; add a vitest cross-check against
   `requestQueue.ts`'s `TERMINAL_STATUSES` over every status in `FILTERABLE_STATUSES`.
2. **BE**: add a JUnit test enumerating `OnboardingRequest.Status.values()`, asserting
   the derived template/subject-key naming and their presence on the classpath and in
   every `messages*.properties` file; rename the mail templates and `EmailTemplateRenderingTest`
   /`EmailOnboardingRequestListenerTest` expectations to match.

## Compliance and Validation

- [x] Security review completed (not applicable — no security-relevant surface)
- [ ] Performance impact assessed
- [x] Integration impact evaluated — FE/BE build gates only, no runtime behaviour change
- [x] Documentation updated (this record)
- [x] Stakeholder approval obtained — Arjan Lamers asked for a mechanism and left the
      shape to this record

## Related Documents

- `bdi-core/portal-shared/src/lib/requestQueue.ts` — `STATUS_META`, the
  `Record<OnboardingStatus, ...>` idiom this record extends to `requestMarkers.ts`
- `bdi-core/bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EmailOnboardingRequestListener.java`
- COMP-579 (this ticket) — Jira

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-15 | Accepted | Derive-and-fail chosen over generation or a hand-versioned vocabulary: type the FE classification as exhaustive over the generated status union (mirroring `STATUS_META`), and assert the mail-vocabulary naming against `Status.values()` in a backend test. |
| 2026-12-07 | Accepted | Factual correction (COMP-333): updated the listener source path to its modularized Core Runtime location; decision unchanged. |
