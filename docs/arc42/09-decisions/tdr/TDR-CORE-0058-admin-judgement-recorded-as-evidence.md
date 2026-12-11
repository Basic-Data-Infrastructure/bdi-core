---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by TDR-CORE-0114
---

# TDR-CORE-0058: Admin Judgement Recorded as Evidence, Keyed by Check Id

*Date: 2026-09-18*
*Status: Superseded by TDR-CORE-0114*<br>
*Deciders: Hartmut Benz*

## Context and Problem Statement

`register.manual-judgement` (`RegisterManualJudgementCheck`) reports `AWAITING_JUDGEMENT` unconditionally: nothing
about a request's approve-time evaluation ever moves it to `SATISFIED` or `FAILED`, so the check exists purely to give
an admin an overridable block to reason about at Accept, with no backing data model recording what she actually
decided. `terms.signatory-authorized` (`TermsSignatoryAuthorizedCheck`) is the same shape for a different question:
whether the person who signed the terms is authorised to bind the legal entity.

Both checks need the same missing piece: a place to persist "an administrator looked at this and decided X, for this
reason," readable by the check itself on the next evaluation. Building that mechanism twice — once per check — would
duplicate the write path, the read path, and the evidence-details rendering, and would leave the two checks free to
drift on shape (does a judgement need a mandatory reason? can it reference an artefact? how does "the admin changed
her mind" work?) for no reason other than which check asked first.

This decision covers the attachment point for a single, shared admin-judgement mechanism — not the individual checks
that will read it. `register.manual-judgement` is wired to it here; `terms.signatory-authorized` is deliberately left
unchanged, so the mechanism is judged against two intended consumers rather than shaped around the one that happened
to need it first.

## Considered Options

### Option 1: A New Kind of Row on `OnboardingDecisionAttribute`, Anchoring Evidence (Chosen)

- **Description**: A judgement is an `Evidence` row of a new type, `AdminJudgement`, whose `validationStatus` carries
  the verdict (`Approved`/`Rejected`) and whose `reason` carries the mandatory rationale. The evidence hangs off an
  `OnboardingDecisionAttribute` row keyed by check id (`type` = the check's id, e.g. `register.manual-judgement`), a
  third kind of row alongside the existing decision-answer and governance-decision rows that table already carries.
  A new `judgement` boolean column marks it as such, since — unlike the one reserved
  `terms-and-conditions-signed` literal — a judgement's `type` is an open-ended check id and cannot be excluded from
  the decision-answer queries (`findAnswer`, `answersByDecisionId`) by value alone.
- **Pros**:
  - Reuses `EvidenceService#record` and the existing `EvidenceLifecycle` (Pending -> Approved/Rejected, Approved ->
    Expired) as-is: no new persistence mechanism, no new status, no new transition.
  - `Evidence` already carries the soft-delete, supersession and status columns a judgement's liveness is expressed
    in, so "at most one live judgement per check per request" is a partial unique index over columns that already
    exist, rather than a new mechanism.
  - `EvidenceDetailsSPI` already exists for rendering type-specific evidence detail; a provider for `AdminJudgement`
    slots in next to `TermsAndConditionsSignatureEvidenceDetailsProvider` with no new rendering seam.
  - Reads are keyed by check id through one shared method (`OnboardingRequest#judgementFor(checkId)`), so a second
    check reads its own judgement with no change to the mechanism.
- **Cons**:
  - `OnboardingDecisionAttribute` now carries a third row shape, on top of the two the class-level Javadoc and the
    partial-index migration already document — a reader has one more shape to hold in mind when working in that class.
  - Two partial unique indexes are needed, not the one this TDR first assumed. The attribute-row index
    `uq_onboarding_decision_attribute_live` gives at most one judgement ATTRIBUTE ROW per check per request, which is
    weaker than at most one live judgement: the verdicts are `Evidence` rows hanging off that attribute, so
    `uq_evidence_live_judgement` holds the invariant the ticket actually needs. And because a check id is an
    open-ended string that may equal a declared decision id (`authorized-to-sign` is one on all three country
    evaluators), the attribute index itself has to be split on `is_judgement` so the two row kinds cannot collide.
    Both are schema changes this option was initially credited with avoiding.

### Option 2: A Dedicated `admin_judgement` Table (Rejected)

- **Description**: A standalone table, one row per judgement, with its own foreign key to the request and its own
  check-id column, independent of `OnboardingDecisionAttribute` and `Evidence` entirely.
- **Pros**: No new row kind on an already multi-shaped entity; the table's own name says what it is.
- **Cons**: Duplicates evidence lifecycle concerns (status, source, audit) that `Evidence` already models, needs its
  own uniqueness constraint instead of reusing one that already exists, and gives evidence-details rendering
  (`EvidenceDetailsSPI`) nothing to hook into — a judgement would need a second, parallel details mechanism to show up
  anywhere evidence already does.

### Option 3: A Document-Taxonomy Approach (Rejected)

- **Description**: Model a judgement as a specialised document type in the existing document/evidence taxonomy
  (`DocumentEvidenceService`'s `EVIDENCE_TYPE` family), on the theory that "the admin examined something and recorded
  a verdict" resembles a document review.
- **Pros**: Reuses the document module's existing upload and retrieval plumbing when the admin did examine an
  uploaded document.
- **Cons**: A judgement is not a document and often has no artefact at all — the checklist explicitly requires an
  artefact-less judgement to be equally valid — so shaping the mechanism around the document taxonomy would make the
  common case (no artefact) the awkward one. `Evidence#examinedEvidenceId`, a plain self-referencing id mirroring the
  existing `supersededByEvidenceId`, already lets a judgement optionally name an artefact — of any evidence type, not
  only a document — without borrowing that taxonomy's shape.

### Option 4: A New Attachment Point on `Evidence` Keyed by Request and Check Id

- **Description**: The alternative the ticket names. Rather than anchoring a judgement on an
  `OnboardingDecisionAttribute` row, give `Evidence` its own attachment point for judgements: a foreign key to the
  onboarding request plus a check-id column, so a judgement hangs directly off the request.
- **Pros**: More honest about the model. A judgement is not a decision attribute, and this option stops pressing one
  entity into a third role; the check id would live on the row that actually carries the verdict.
- **Cons**: A schema change and a **fourth** nullable foreign key on a table that already has three
  (`legal_entity_identifier_id`, `terms_and_conditions_signed_id`, `terms_and_conditions_signature_id`). Every read of
  `Evidence` gains another anchor to disambiguate, and the "exactly one anchor set" invariant — already implicit —
  gets harder to hold. Option 1 reuses an anchor that exists, at the cost of a third row shape on one entity; this
  option buys a cleaner model with a permanently wider `Evidence` table.

## Decision Outcome

**Chosen option**: Option 1 — an `Evidence` row of a new `AdminJudgement` type, anchored on a judgement
`OnboardingDecisionAttribute` row keyed by check id.

### Rationale

The write path, the uniqueness guarantee, and the details-rendering seam all already exist for exactly this shape of
data; the only genuinely new pieces are the `AdminJudgement` evidence type, the `judgement` discriminator column, and
`Evidence#examinedEvidenceId`. Keying by check id rather than special-casing `register.manual-judgement` is what
makes `terms.signatory-authorized` a second consumer of the same mechanism rather than a reason to build a second one.

### Consequences

- **Positive**: `register.manual-judgement` now computes a real outcome from persisted evidence instead of a
  constant; the same reader (`OnboardingRequest#judgementFor`) is ready for `terms.signatory-authorized` with no
  change to this mechanism. `register.manual-judgement` no longer sits unconditionally in the approve-time waiver
  list — once judged Approved, it reports `SATISFIED` and needs no override at all.
- **Negative**: `OnboardingDecisionAttribute` carries a third row shape; a future reader of that entity needs to know
  the `judgement` flag exists and why `findAnswer`/`answersByDecisionId` exclude it.
- **Neutral**: `EvidenceLifecycle`, `EvidenceService`, and the `OnboardingNote`/Notes-tab surface are all untouched —
  a judgement is not a note and is never written to, read from, or displayed as one.

## Implementation Plan

1. **Phase 1** (this ticket): `EvidenceTypes.ADMIN_JUDGEMENT`, the `judgement` column and
   `OnboardingDecisionAttribute#liveJudgementEvidence`, `OnboardingRequest#judgementFor`, the
   `OnboardingJudgements` seam and its `POST {requestId}/checks/{checkId}/judgement` endpoint,
   `AdminJudgementEvidenceDetailsProvider`, and wiring `RegisterManualJudgementCheck` to read a real verdict.
2. **Phase 2**: Wire `TermsSignatoryAuthorizedCheck` to the same mechanism, proving the "second consumer" claim this
   TDR makes.
3. **Phase 3**: A review-modal UI action to record a judgement from the back office (tracked separately).

## Related Documents

- [ADR-00024](../00024-onboarding-evaluator-seam.md) — the Severity/override model
  `register.manual-judgement` and its `acceptObs=BLOCKS` sit inside.
- `003-decision-attribute-uniqueness.yaml` — the partial unique index this mechanism splits on `is_judgement`, in
  changeset `011-admin-judgement-4`.

## Status History

| Date       | Status   | Notes                                                                |
|------------|----------|-----------------------------------------------------------------------|
| 2026-09-18 | Accepted | Implemented alongside `register.manual-judgement`'s real evaluate()    |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*
