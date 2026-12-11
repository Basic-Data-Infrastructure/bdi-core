---
owner: CORE
status: Proposed
lastUpdate: 2026-12-07
---

# TDR-CORE-0111: Onboarding lifecycle implementation history

This TDR preserves the implementation-specific history associated with ADR-00012. Its status is Proposed; the existing as-built details are historical context, not a separate governance approval.

## Amendment 2 (2026-11-14): as-built alignment — state names, verbs, guards, audit and duplicate handling

### Context

The decision of this ADR stands and is built: a dependency-free transition core, a CDI shell that writes `status`, and a locked field on the entity. The vocabulary and several details around it have moved since. The body and Amendment 1 still speak of `Draft`, `Submitted`, `UnderReview`, `ChangesRequested` and `Rejected`, of a `startReview` verb, of an `OnboardingEnrichmentPolicy` guard, of unpersisted history and of a hard duplicate guard. None of that describes the code on `main`. This amendment records the as-built state; it changes no decision.

### As built

**1. States.** `OnboardingRequest.Status` in [`OnboardingRequest`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/entity/OnboardingRequest.java) has eight values, and the database CHECK `onboarding_request_status_check` in [`001-core-base-schema.yaml`](../../../../bdi-core-runtime/src/main/resources/db/changelog/bdi-core/001-core-base-schema.yaml) lists the same eight (the changeset 028 that Amendment 1 names was folded into this baseline).

| As built | Open or closed | Name in the body / Amendment 1 |
|---|---|---|
| `Created` | open | `Draft` |
| `InProgress` | open | — (new: the applicant has activated the account and is working on the request) |
| `NeedsReview` | open | `Submitted` and `UnderReview`, merged |
| `SentBack` | open | `ChangesRequested` |
| `Approved` | closed | `Approved` |
| `Declined` | closed | `Rejected` |
| `Cancelled` | closed | — (new: withdrawn by the applicant, or declined by the holder of a claimed account) |
| `Archived` | closed | — (new: closed by an admin without a judgement on the applicant) |

Open and closed are still derived from the topology (`isOpen` / `isTerminal` in [`OnboardingLifecycle`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingLifecycle.java)), as decided.

**2. Verbs.** [`OnboardingLifecycleAction`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingLifecycleAction.java) has ten verbs; the edges are those of `OnboardingLifecycle`.

| Verb | Edge | Actor |
|---|---|---|
| `activate` | Created → InProgress | applicant (first authenticated read) |
| `submit` | Created \| InProgress \| SentBack → NeedsReview | applicant |
| `sendBack` | NeedsReview → SentBack | admin (note optional) |
| `resubmit` | SentBack → NeedsReview | applicant |
| `approve` | NeedsReview → Approved | admin |
| `reject` | NeedsReview → Declined | admin (note required) |
| `archive` | Created \| InProgress \| SentBack \| NeedsReview → Archived | admin |
| `expire` | Created \| InProgress \| SentBack → Declined | system |
| `supersede` | Created \| InProgress \| SentBack \| NeedsReview → Declined | the approving admin, as a side effect of approving a rival request |
| `cancel` | Created \| InProgress \| SentBack \| NeedsReview → Cancelled | applicant |

- **There is no `startReview`.** `submit` and `resubmit` enter `NeedsReview` directly; an admin does not claim a request before deciding it. The body's "`startReview` is explicit (an admin claim)" and Amendment 1's "`startReview` stays legal only from `Submitted`" no longer apply.
- **`expire` is topology only.** The core holds its edges, but the seam [`OnboardingTransitions`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingTransitions.java) has no `expire` method and nothing calls the verb: there is no expiry sweep and no service-account Actor yet.
- **`sendBack` takes an optional note**, where the body's verb table says the note is required. `reject` still requires one.
- **Not every status write goes through the seam.** Intake sets `Created` through the entity's `markCreated`, and `activate` runs from [`OnboardingRequestServiceImpl`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java) on the applicant's first authenticated read. The seam also carries `confirmHolder` (Created → InProgress) and `declineHolder` (Created → Cancelled) for a request filed against an already claimed account; both travel existing edges and add no verb. The `status` field stays non-public with `transitionTo`, `markCreated` and `activate` as its only mutators, and `transitionTo` still refuses an edge the core does not contain.
- **Markers are not transitions.** `flag`, `unflag`, `sendReminder` and `delete` (of an `Archived` request) leave `status` untouched.

**3. Guards.** The ownership guard is in the shell as decided, checked before the lifecycle state ([`OnboardingTransitionsImpl`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java)). `OnboardingEnrichmentPolicy` does not exist: [ADR-00024](../00024-onboarding-evaluator-seam.md) absorbed and retired it. `submit` and `resubmit` now run the Submission Enrichment Run ([ADR-00026](../00026-onboarding-enricher-seam.md), [ADR-00030](../00030-assembled-enricher-guard-recorder-in-result.md)) and then the Evaluator's submit gate; `approve` runs the Evaluator's approval gate with per-check overrides. Requestor-editable states are `Created`, `InProgress` and `SentBack`.

**4. Audit is persisted.** The shell fires an `OnboardingStatusChangedEvent` for every transition and marker act, and [`AuditingOnboardingRequestListener`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/AuditingOnboardingRequestListener.java) writes it after commit to the append-only audit trail (from, to, actor, note, overrides). The "currently no-op extension point" of the body is therefore filled, and the negative consequence "transition history is lost" no longer holds. The shape of the record is decided in [TDR-CORE-0051](TDR-CORE-0051-descriptive-audit-log-with-actor-resolution.md) and [TDR-CORE-0080](TDR-CORE-0080-audit-record-carries-reason-role-and-standard-diff.md). `lastDecisionNote`, `reviewedAt` and `reviewedBy` are kept as current state, as decided.

**5. A duplicate open request is a warning at intake, not a hard guard.** [`OpenRequestDuplicates`](../../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OpenRequestDuplicates.java) is the one predicate, and it reads `OnboardingLifecycle.isOpen` as decided. Intake reports a hit as an `IntakeWarning` and still creates the request; only a later edit of an identifier onto one held by another open request is refused (`DuplicateOnboardingRequestException`). The partial unique index `uq_onboarding_open_identifier` no longer exists in the changelog, and [`OnboardingRequestSchemaTest`](../../../../../asr-service/src/test/java/org/bdinetwork/asr/onboarding/OnboardingRequestSchemaTest.java) asserts that the database accepts two open requests for one identifier. The index-versus-core pin test of Phase 3 has nothing left to pin. Contested identifiers are resolved at approval instead: `approve` supersedes the rival open requests ([ADR-00031](../00031-onboarding-approval-promotes-to-participant.md)).

**6. Vocabulary drift.** The status names are echoed in the frontends and the mail templates; [ADR-00035](../00035-onboarding-lifecycle-vocabulary-drift-check.md) makes drift between those echoes and the enum build-breaking.

### What this amendment does not decide

- **The vocabulary itself.** The renames and the new states (`InProgress`, `Cancelled`, `Archived`) arrived ticket by ticket (ADR-00035 cites COMP-579 for the naming; `archive` cites COMP-572 and COMP-684). No ADR ratifies the eight-state set. This amendment states it as fact; ratifying it remains with the governance bodies listed under Approval Status. *(Superseded by Amendment 3 below.)*
- **Whether abandoned requests expire.** The `expire` edges exist but nothing drives them. Building the sweep, or removing the verb, is open.
- **Whether a duplicate open request should be blocked at intake.** The body's one-open-request-per-identifier invariant is no longer enforced at intake or in the database. Allow-with-warning came in under COMP-15; whether that is the intended end state is a product decision.
- **The "RdN Question" at the top of this ADR** stays unanswered by this amendment.

## Amendment 3 (2026-12-07): proposed shared lifecycle vocabulary and topology

Amendment 2 recorded the eight states and their legal transitions as implementation facts, leaving their architectural status open. This amendment proposes that the state set and transition topology below are the shared Core onboarding lifecycle and apply consistently to every association using that lifecycle. An association may supply its own checks and policy, but it may not define a different state set or transition graph.

### States

| State | Classification |
|---|---|
| `Created` | Open |
| `InProgress` | Open |
| `SentBack` | Open |
| `NeedsReview` | Open |
| `Approved` | Terminal |
| `Declined` | Terminal |
| `Cancelled` | Terminal |
| `Archived` | Terminal |

### Legal transitions

| Action | From | To |
|---|---|---|
| `activate` | `Created` | `InProgress` |
| `submit` | `Created`, `InProgress`, or `SentBack` | `NeedsReview` |
| `sendBack` | `NeedsReview` | `SentBack` |
| `resubmit` | `SentBack` | `NeedsReview` |
| `approve` | `NeedsReview` | `Approved` |
| `reject` | `NeedsReview` | `Declined` |
| `archive` | `Created`, `InProgress`, `SentBack`, or `NeedsReview` | `Archived` |
| `expire` | `Created`, `InProgress`, or `SentBack` | `Declined` |
| `supersede` | `Created`, `InProgress`, `SentBack`, or `NeedsReview` | `Declined` |
| `cancel` | `Created`, `InProgress`, `SentBack`, or `NeedsReview` | `Cancelled` |

No transition leaves a terminal state. Intake creates a request in `Created`; it is not a transition action. `expire` is part of the permitted topology only: this decision does not assert that an expiry process currently runs.

This amendment proposes the shared model; it does not change the ADR's `Proposed` status or record approval by any governance body.

## Status History

| Date | Status | Notes |
|---|---|---|
| 2026-12-07 | Proposed | Preserved the technical as-built history separated from the business lifecycle ADR. |
| 2026-12-07 | Proposed | Factual correction (COMP-333): updated source links to the modularized Core runtime; implementation history unchanged. |
