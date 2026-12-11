---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00012: Shared Onboarding Request Lifecycle

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-06-13 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Pending | — |
| BDI Framework Team | Pending | — |



RdN Question: I don't really understand in which cases this can occur. It is pending with the "aspirant-participant" and in that case the request can only be managed with him/her. Or he/she has submitted the request and than it is in the hands of the ASR-admin. In other words in my opinion we can't have colliding states in which ASR admin and the adspirant-participant are stepping on each other feet.

## Context and Problem Statement

An onboarding request passes between the applicant and administrators as it is prepared, reviewed, and brought to a conclusion. Associations using the Core onboarding lifecycle need a common understanding of its states and the transitions between them, while retaining their own checks and policy.

Amendment 2 recorded the eight states and their transitions as implementation facts, leaving their architectural status open. Amendment 3 proposed them as the shared business lifecycle; this decision presents that same proposal as the main decision, without changing its governance status.

## Decision Outcome

**Proposed decision:** ratify the following state set and transition topology as the shared Core onboarding lifecycle, applying consistently to every association using that lifecycle. An association may supply its own checks and policy, but it may not define a different state set or transition graph.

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

No transition leaves a terminal state. Intake creates a request in `Created`; it is not a transition action. `expire` is permitted topology only: no expiry sweep currently runs, and this proposal does not decide that one must be built.

### Consequences and unresolved matters

- Associations share the same lifecycle vocabulary and graph; their own checks and policy can determine whether a permitted transition is allowed.
- Whether abandoned requests should actually expire, and whether a duplicate open request should be blocked at intake, remain open. The RdN question above also remains unanswered.
- This is a proposal, not an approval: the ADR and governance statuses remain as shown above.

## Historical record of the original proposal and amendments

The following original implementation-focused proposal and amendments are retained as history. Their older state names, proposed implementation details, and consequences must be read in light of Amendments 2 and 3 and the proposed business decision above. [TDR-CORE-0111](tdr/TDR-CORE-0111-onboarding-lifecycle-technical-history.md) also preserves the technical implementation history.

### Original context and problem statement

`OnboardingRequest` is becoming a long-lived, stateful aggregate. Today its `status` is a bare JPA-mapped enum (`Submitted, UnderReview, Approved, Rejected`) on an entity with all-public mutable fields, and the only transition that exists is intake setting `status = Submitted` inside `OnboardingRequestService.save`.

The roadmap (see GLOSSARY.md *Onboarding lifecycle*, and the project memory `onboarding-future-lifecycle`) turns it into an aggregate mutated by **two human actors taking turns** — a requestor (authenticated "edit onboarding request" page) and an admin (validation, with multi-round "needs more data" back-and-forth) — plus a **system sweep** that auto-rejects abandoned requests. Three handlers (edit page, admin validation, expiry job) are about to land, each tempted to mutate `status` directly.

Without a seam, the transition rules (which moves are legal, who may make them, what gates each) scatter across those handlers and the invariant "an illegal transition is unrepresentable" is enforced only by reviewer vigilance. The country-flow divergence (NL eHerkenning step-up, DE document upload) also needs a home; the settled intake design keeps intake DTOs uniform, so divergence must live **post-intake**, in this phase.

We need a place that owns the lifecycle so that:

- the legal set of state transitions is defined once and illegal moves cannot be expressed,
- each transition records *who* performed it,
- per-country enrichment requirements plug in as guards without leaking into the intake DTOs or the core,
- the one-open-request-per-identifier intake invariant (ADR-scope of the duplicate guard) and the lifecycle stay consistent about which states are "open".

### Original considered options

#### Option 1: Status quo — anaemic field, transitions in handlers

- **Description**: Keep `public Status status` and let each handler assign it.
- **Pros**: No new code; familiar.
- **Cons**: Transition rules duplicated across three handlers; illegal moves (`Submitted → Approved`, mutating someone else's request) representable and only caught by review; no single place for guards, actor recording, or the future audit hook. This is the smell the ADR exists to remove.

#### Option 2: Rich-entity methods

- **Description**: Put `startReview()/sendBack()/approve()/…` on the `OnboardingRequest` entity; it guards its own status.
- **Pros**: Behaviour with data; "tell, don't ask".
- **Cons**: To make illegal moves unrepresentable the public `status` field must be locked, fighting the house anaemic-entity style; worse, contextual guards need injected collaborators (repositories, the per-country enrichment SPI, the acting Actor) — an `@Entity` reaching into CDI beans is the wrong dependency direction.

#### Option 3: Typed state-machine library

- **Description**: Model the lifecycle with a state-machine framework / explicit transition table as the runtime engine.
- **Pros**: Strong "illegal edge absent from the table" guarantee.
- **Cons**: Over-engineered for 5 states / 6 verbs; injectable guards still need a home outside the table; adds a dependency and a vocabulary the rest of the service doesn't use.

#### Option 4: Hybrid — pure transition core wrapped by a CDI shell *(chosen)*

- **Description**: A dependency-free transition **core** owns the legal-edge topology `(from, verb) → to`; a CDI **shell** is the only writer of `status` and owns the contextual (I/O-dependent) guards, actor recording, and persistence. The entity's `status` is locked behind a single `transitionTo(next)` mutator that delegates to the core.
- **Pros**: Illegal transitions unrepresentable *even from inside the model package* (compiler + core, not review); pure core is a trivial unit-test/prototype target; guards that need injected deps live where injection works; fits the existing `@ApplicationScoped` / `@Transactional` style.
- **Cons**: One more module than a single rich entity; the `status` field becomes the one non-public field on an otherwise public-field entity (mixed visibility).

### Original decision outcome

**Chosen option**: Option 4 — pure transition core + CDI shell + locked setter.

#### State set

*(Superseded on this point by Amendment 2 below, which records the as-built state names and edges.)*

```
Submitted ──startReview──▶ UnderReview ──approve──▶ Approved (terminal)
                              │  ▲                  
                       sendBack │  │ resubmit         
                              ▼  │                  
                        ChangesRequested            
UnderReview ──reject──▶ Rejected (terminal)         
Submitted | ChangesRequested ──expire──▶ Rejected   
```

- `ChangesRequested` is a **distinct first-class state**, not a flag on `UnderReview` — it marks that control has passed back to the requestor.
- Stale/abandoned requests are auto-rejected into **`Rejected`**; there is no separate `Expired` state (product treats abandonment as a rejection).
- **Open states** (a request "in progress") = `Submitted, UnderReview, ChangesRequested`. **Terminal** = `Approved, Rejected`.

#### Lifecycle verbs

*(Superseded on this point by Amendment 2 below, which records the as-built verbs; there is no `startReview`.)*

| verb         | edge                                  | actor              |
|--------------|---------------------------------------|--------------------|
| `startReview`| Submitted → UnderReview               | admin (explicit)   |
| `sendBack`   | UnderReview → ChangesRequested        | admin (note req.)  |
| `resubmit`   | ChangesRequested → UnderReview        | requestor          |
| `approve`    | UnderReview → Approved                | admin              |
| `reject`     | UnderReview → Rejected                | admin (note req.)  |
| `expire`     | Submitted \| ChangesRequested → Rejected | system service acct |

- Creation into `Submitted` is **Intake**, not a verb (intake stays one-phase).
- **Enrichment** (requestor adding/correcting documents and data) is a **separate guarded data-update**, *not* a transition; `resubmit` is the requestor's explicit "I'm done, look again" move. `startReview` is explicit (an admin claim), never implicit on a list/read.

#### Structure

- **Pure core** (in the `…onboarding` model/lifecycle package): the transition table, `transition(from, verb) → to`, and the derived `isTerminal(status)` = "no outgoing edge" / `isOpen` = its negation. No JPA, no CDI, no I/O.
- **Entity**: `status` is non-public; the sole mutator `transitionTo(next)` delegates to the core for legality (throws `IllegalTransitionException` on an edge the table does not contain). JPA field-access hydration is unaffected.
- **Shell** (CDI, `@Transactional`): loads the aggregate, runs the **contextual guards**, calls `entity.transitionTo(next)`, stamps actor/time, persists. It is the only writer of `status`.

#### Guards and authorization

- **Topology** (is this edge legal at all) lives in the core.
- **Contextual guards** (is this legal edge allowed *now*) live in the shell: ownership, per-country enrichment completeness, the expiry clock.
- **Authorization is two-layer**: coarse role checks stay at the HTTP/resource layer (existing Quarkus security policy — admin vs authenticated requestor); the **data-dependent ownership guard** (`actor.sub == request.applicantUserId` for requestor verbs) lives in the shell, where the aggregate is loaded, so it cannot be bypassed by a new endpoint.
- **Every verb carries a non-null Actor** (KC `sub`), used for both the ownership guard and the future audit record. `expire` runs under a **service-account Actor**, not as an absent actor (see the narrowed *Actor* glossary entry). Only Intake is actor-less.

#### Per-country divergence

*(Superseded on this point by Amendment 2 below, which records the as-built guard; `OnboardingEnrichmentPolicy` was retired by ADR-00024.)*

Per-country enrichment requirements are a pluggable SPI, **`OnboardingEnrichmentPolicy`**, mirroring the existing `OnboardingProvider` SPI (TDR-CORE-0109 phase 1): CDI-discovered, `supports(country)` + a completeness check, resolved by **`intakeCountry`** (the server-stamped flow country, not the applicant's address country). The shell invokes it as the guard on **`resubmit`** — a requestor cannot hand the ball back to review until systematic country requirements are met. Ad-hoc admin requests ("scan is unreadable") are handled by the `sendBack` note and re-judged by the admin, not machine-guarded.

#### Audit

*(Superseded on this point by Amendment 2 below, which records the as-built audit; transition history is persisted.)*

A full transition history (per-round who/when/from→to/note) is **deferred** to a future auditing service; **until then transition history is not persisted**. The shell, as the single transition writer, is the **one place the future audit call goes** and is marked as an explicit (currently no-op) extension point. Retained as current state now: a single overwritten `lastDecisionNote` (the latest `sendBack`/ `reject` reason — functional, the requestor reads it) and the existing `reviewedAt`/`reviewedBy` stamps (denormalised "latest decision").

#### Open-states consistency (interaction with the duplicate-request invariant)

*(Superseded on this point by Amendment 2 below, which records the as-built duplicate handling; the partial unique index no longer exists.)*

The intake duplicate guard (one open request per business register identifier) **keeps ownership of that invariant** but **sources the open-state definition from the lifecycle core** (`isOpen`) instead of a hand-maintained list. The DB partial unique index `uq_onboarding_open_identifier` and the status check constraint must be widened to include `ChangesRequested`; because SQL cannot derive the set, a test **pins the index's status list to the core's open set** so the two cannot drift.

#### Consequences

- **Positive**:
    - Illegal transitions are unrepresentable; transition rules live once.
    - Three upcoming handlers call verbs, never `status =`.
    - Country divergence has a home that keeps intake DTOs uniform.
    - "Open vs terminal" derives from topology — adding a state can't silently break the duplicate guard once the pin-test is in place.
- **Negative**:
    - Transition history is lost until the auditing service exists (accepted; the seam is marked).
    - A DB migration is required (widen check constraint + partial index for `ChangesRequested`).
    - Mixed field visibility on the entity (`status` non-public, the rest public).
- **Neutral**:
    - Assumes an authenticated requestor identity and a system service account exist — provisioning them is **out of scope** (see dependency below).

### Original implementation plan

1. **Phase 1 — core + entity lock**: pure transition core (table + `isTerminal`/ `isOpen`), entity `transitionTo` + non-public `status`, `IllegalTransitionException`. Unit-test the topology (a prototype is a reasonable first pass).
2. **Phase 2 — shell + verbs**: CDI transition shell with the six verbs, non-null Actor parameter, ownership guard, `lastDecisionNote`, the marked (no-op) audit hook. Migrate intake's duplicate guard to consume `isOpen`.
3. **Phase 3 — schema**: Liquibase migration widening the check constraint and the partial unique index for `ChangesRequested`; the index-vs-core pin test.
4. **Phase 4 — enrichment SPI**: `OnboardingEnrichmentPolicy` interface + the country implementations; wire it as the `resubmit` guard. Lands with the edit page.

### Original dependencies and out of scope

- **KC account at intake** (ADR-00003 sibling, **deferred**): this ADR *assumes* the requestor has an authenticated Keycloak identity (Actor = `sub`) by the time they `resubmit`/enrich, and that a service-account identity exists for `expire`. Provisioning the requestor's KC account at intake — a shift from today's anonymous intake — and the expiry service account are a separate identity decision to be made when the edit page is built. Not decided here. **Decided in [TDR-CORE-0110](tdr/TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md)**: the account is provisioned (reuse-or-create by email) on intake; the expiry service account remains out of scope.
- The "edit onboarding request" page and the expiry scheduler themselves are consumers of this seam, designed separately.

### Compliance and validation

- [ ] Security review completed (ownership guard, service-account scope)
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated (GLOSSARY.md lifecycle terms added)
- [ ] Stakeholder approval obtained

### Amendment 1 (2026-07-19, COMP-252): pre-review `Draft` state

*(The state this amendment introduces is named `Created` as built, and its other state names changed too — see Amendment 2.)*

D6 (COMP-251) settled the applicant journey as *create-minimal → activate → enrich → submit*: a freshly-registered
application must sit **pre-review** until the applicant completes the member-portal wizard and explicitly submits it
(Step 3, "agree T&C + submit") — not enter the reviewer queue at register time, as the original one-phase intake did.

The state set gains an initial **`Draft`** state and the verb set gains **`submit`**:

```
[*] ──Intake──▶ Draft ──submit──▶ Submitted ──startReview──▶ UnderReview ─ … (unchanged)
Draft | Submitted | ChangesRequested ──expire──▶ Rejected
```

- **Name**: `Draft` over `Created` — for an admin scanning the queue, "Draft" reads immediately as "applicant still
  working, not ready"; "Created" is vacuous (every row was created). A real `Status` enum value with its own edges,
  not a boolean flag.
- **`submit`** (requestor, owner-guarded, enrichment-guarded like `resubmit`): `Draft → Submitted`. Stamps
  `submittedAt` — intake no longer does — so FIFO triage orders by actual submission and drafts (null) sort last.
- **`startReview` stays legal only from `Submitted`**: a draft is visible to the admin but never claimable — the
  pre-review guarantee is an absent edge, unrepresentable rather than checked.
- **`expire`** additionally covers `Draft` (an abandoned, never-submitted draft is the most abandonable request).
- **Open states** = `Draft, Submitted, UnderReview, ChangesRequested` — derived from the topology as before, so the
  COMP-15 soft duplicate guard covers drafts automatically. Requestor-editable states = `Draft, Submitted,
  ChangesRequested`.
- **What fires when**: intake (→ `Draft`) keeps account provisioning, the set-password mail and the FREE Enrichment
  Run, but sends **no** status mail; the "submitted" confirmation mail, the `submittedAt` stamp and the submit gate
  (`BLOCKS_SUBMIT`) move to `submit`. EXTERNAL enrichment stays on the entries into `UnderReview`.
- **Bulk import** (ADR-00025) shares intake's persist path and therefore also lands rows in `Draft`: imported
  applicants walk the same activate → complete → submit journey.
- **T&C and submission required-ness: split, not folded in.** `submit` takes no T&C payload — agreement rides the
  existing `enrich` PUT (the wizard PUTs, then POSTs submit), and the only backend rule enforced at submit is the
  existing `BLOCKS_SUBMIT` gate (today: `identifier.present`). Making T&C-signed or verification *required* for a
  valid submission is the deferred required-ness rule (D6/COMP-247; terms severities stay ADVISORY until COMP-176)
  and lands by raising check severities, not by widening this verb.

DB: changeset 028 widens the `onboarding_request_status_check` CHECK with `'Draft'`.

### Amendment 2 (2026-11-14): as-built alignment — state names, verbs, guards, audit and duplicate handling

#### Context

The decision of this ADR stands and is built: a dependency-free transition core, a CDI shell that writes `status`, and a locked field on the entity. The vocabulary and several details around it have moved since. The body and Amendment 1 still speak of `Draft`, `Submitted`, `UnderReview`, `ChangesRequested` and `Rejected`, of a `startReview` verb, of an `OnboardingEnrichmentPolicy` guard, of unpersisted history and of a hard duplicate guard. None of that describes the code on `main`. This amendment records the as-built state; it changes no decision.

#### As built

**1. States.** `OnboardingRequest.Status` in [`OnboardingRequest`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/entity/OnboardingRequest.java) has eight values, and the database CHECK `onboarding_request_status_check` in [`001-core-base-schema.yaml`](../../../bdi-core-runtime/src/main/resources/db/changelog/bdi-core/001-core-base-schema.yaml) lists the same eight (the changeset 028 that Amendment 1 names was folded into this baseline).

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

Open and closed are still derived from the topology (`isOpen` / `isTerminal` in [`OnboardingLifecycle`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingLifecycle.java)), as decided.

**2. Verbs.** [`OnboardingLifecycleAction`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingLifecycleAction.java) has ten verbs; the edges are those of `OnboardingLifecycle`.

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
- **`expire` is topology only.** The core holds its edges, but the seam [`OnboardingTransitions`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/OnboardingTransitions.java) has no `expire` method and nothing calls the verb: there is no expiry sweep and no service-account Actor yet.
- **`sendBack` takes an optional note**, where the body's verb table says the note is required. `reject` still requires one.
- **Not every status write goes through the seam.** Intake sets `Created` through the entity's `markCreated`, and `activate` runs from [`OnboardingRequestServiceImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingRequestServiceImpl.java) on the applicant's first authenticated read. The seam also carries `confirmHolder` (Created → InProgress) and `declineHolder` (Created → Cancelled) for a request filed against an already claimed account; both travel existing edges and add no verb. The `status` field stays non-public with `transitionTo`, `markCreated` and `activate` as its only mutators, and `transitionTo` still refuses an edge the core does not contain.
- **Markers are not transitions.** `flag`, `unflag`, `sendReminder` and `delete` (of an `Archived` request) leave `status` untouched.

**3. Guards.** The ownership guard is in the shell as decided, checked before the lifecycle state ([`OnboardingTransitionsImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OnboardingTransitionsImpl.java)). `OnboardingEnrichmentPolicy` does not exist: [ADR-00024](00024-onboarding-evaluator-seam.md) absorbed and retired it. `submit` and `resubmit` now run the Submission Enrichment Run ([ADR-00026](00026-onboarding-enricher-seam.md), [ADR-00030](00030-assembled-enricher-guard-recorder-in-result.md)) and then the Evaluator's submit gate; `approve` runs the Evaluator's approval gate with per-check overrides. Requestor-editable states are `Created`, `InProgress` and `SentBack`.

**4. Audit is persisted.** The shell fires an `OnboardingStatusChangedEvent` for every transition and marker act, and [`AuditingOnboardingRequestListener`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/AuditingOnboardingRequestListener.java) writes it after commit to the append-only audit trail (from, to, actor, note, overrides). The "currently no-op extension point" of the body is therefore filled, and the negative consequence "transition history is lost" no longer holds. The shape of the record is decided in [TDR-CORE-0051](tdr/TDR-CORE-0051-descriptive-audit-log-with-actor-resolution.md) and [TDR-CORE-0080](tdr/TDR-CORE-0080-audit-record-carries-reason-role-and-standard-diff.md). `lastDecisionNote`, `reviewedAt` and `reviewedBy` are kept as current state, as decided.

**5. A duplicate open request is a warning at intake, not a hard guard.** [`OpenRequestDuplicates`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/OpenRequestDuplicates.java) is the one predicate, and it reads `OnboardingLifecycle.isOpen` as decided. Intake reports a hit as an `IntakeWarning` and still creates the request; only a later edit of an identifier onto one held by another open request is refused (`DuplicateOnboardingRequestException`). The partial unique index `uq_onboarding_open_identifier` no longer exists in the changelog, and `OnboardingRequestSchemaTest` asserts that the database accepts two open requests for one identifier. The index-versus-core pin test of Phase 3 has nothing left to pin. Contested identifiers are resolved at approval instead: `approve` supersedes the rival open requests ([ADR-00031](00031-onboarding-approval-promotes-to-participant.md)).

**6. Vocabulary drift.** The status names are echoed in the frontends and the mail templates; [ADR-00035](00035-onboarding-lifecycle-vocabulary-drift-check.md) makes drift between those echoes and the enum build-breaking.

#### What this amendment does not decide

- **The vocabulary itself.** The renames and the new states (`InProgress`, `Cancelled`, `Archived`) arrived ticket by ticket (ADR-00035 cites COMP-579 for the naming; `archive` cites COMP-572 and COMP-684). No ADR ratifies the eight-state set. This amendment states it as fact; ratifying it remains with the governance bodies listed under Approval Status. *(Superseded by Amendment 3 below.)*
- **Whether abandoned requests expire.** The `expire` edges exist but nothing drives them. Building the sweep, or removing the verb, is open.
- **Whether a duplicate open request should be blocked at intake.** The body's one-open-request-per-identifier invariant is no longer enforced at intake or in the database. Allow-with-warning came in under COMP-15; whether that is the intended end state is a product decision.
- **The "RdN Question" at the top of this ADR** stays unanswered by this amendment.

### Amendment 3 (2026-12-07): proposed shared lifecycle vocabulary and topology

Amendment 2 recorded the eight states and their legal transitions as implementation facts, leaving their architectural status open. This amendment proposes that the state set and transition topology below are the shared Core onboarding lifecycle and apply consistently to every association using that lifecycle. An association may supply its own checks and policy, but it may not define a different state set or transition graph.

#### States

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

#### Legal transitions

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

## Related Documents

- [TDR-CORE-0111](tdr/TDR-CORE-0111-onboarding-lifecycle-technical-history.md) — onboarding lifecycle implementation history
- [00003-separate-users-and-participants.md](00003-separate-users-and-participants.md) — Keycloak owns identity; basis for the deferred KC-account-at-intake sibling
- [tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md](tdr/TDR-CORE-0109-evolving-to-quarkus-extensions.md) — the `OnboardingProvider` SPI pattern the enrichment SPI mirrors
- [00011-uri-based-legal-entity-identifier-scheme.md](00011-uri-based-legal-entity-identifier-scheme.md) / [TDR-CORE-0002](tdr/TDR-CORE-0002-onboarding-stores-registry-identifier-as-identifier-uri.md) — the business register identifier the duplicate guard keys on
- `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` — *Onboarding lifecycle* and *Actors and auditing* terms
- `onboarding-future-lifecycle` (project memory) — roadmap/source of intent

## Status History

| Date       | Status   | Notes            |
|------------|----------|------------------|
| 2026-06-13 | Proposed | Initial proposal |
| 2026-07-19 | Proposed | Amendment 1: pre-review `Draft` state + `submit` verb (COMP-252) |
| 2026-11-14 | Proposed | Amendment 2: as-built alignment — eight states (`Created`, `InProgress`, `SentBack`, `NeedsReview`, `Approved`, `Declined`, `Cancelled`, `Archived`), ten verbs without `startReview`, `OnboardingEnrichmentPolicy` retired by ADR-00024, audit persisted (TDR-CORE-0051, TDR-CORE-0080), duplicate open request a warning at intake |
| 2026-12-07 | Proposed | Amendment 3: proposed shared state set and transition topology across associations |
| 2026-12-07 | Proposed | Factual correction (COMP-333): updated as-built source links to the modularized Core runtime; lifecycle decision unchanged. |
| 2026-12-08 | Proposed | Editorial reframing: promoted Amendment 3's proposed shared lifecycle to the main decision; retained implementation history. |
