---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0018: The Admin's Acceptance-Decision Answer is Revisable, and the Audit Trail is its History

*Date: 2026-08-31*
*Status: Accepted*
*Deciders: Hartmut Benz*

## Context and Problem Statement

COMP-896 mapped the reviewing admin's per-decision answers onto the acceptance decisions a country's
`OnboardingEvaluator` declares ([TDR-CORE-0016](TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)):
the answer *is* the decision attribute's own `validationStatus` on the `onboarding_decision_attribute` row, run through
the same `AttributeTrust` policy every other attribute follows
([TDR-CORE-0008](TDR-CORE-0008-move-validation-status-to-attribute-with-evidence.md)).

That policy moves `Pending` and no further, so answering was one-way: a decision could be answered once and a second
answer was a 409. The ticket recorded that as a deliberate simplification of COMP-797's revisable design, with
reversibility left to a decision of its own. This is that decision.

Reviewing a request is not one sitting. An admin opens a request, judges what she can, comes back when a document or a
register answer arrives, and reaches the approve/reject act later. Two things have to hold across those sittings, and
the one-way rule delivers only the first:

1. **Persistence** — an answer survives closing the screen, so the next sitting starts where the last one ended.
2. **Revisability** — an admin may change her mind about a judgement she has not yet acted on. Under the one-way rule
   her only escape from a mistaken click was to abandon the request or approve against her own answer.

A second question falls out of it: if there is one answer per decision rather than a growing pile, the database can say
so — but `onboarding_decision_attribute` is a mixed table, so what exactly is unique in it needs settling.

## Considered Options

### Option 1: Keep the answer one-way, add an "unanswer" verb
- **Description**: Leave `AttributeTrust.transition` as the only policy and add a third `AttributeLifecycleAction` that
  moves a settled answer back to `Pending`.
- **Pros**: One policy for every attribute; a revision is visibly two acts.
- **Cons**: Two round trips for one change of mind, and a UI that has to sequence them. It also weakens the very edge
  map that keeps an *identifier's* verification final, because the new action has to be refused there — the one-way
  rule stops being a property of the policy and becomes a per-caller convention.

### Option 2: Append a new answer row per revision, read the newest
- **Description**: Keep the row immutable and let the table carry the answer history.
- **Pros**: History is queryable without the audit trail.
- **Cons**: Every reader has to know to take the newest of N, and nothing stops two "newest" rows. It rebuilds the
  revisable second store COMP-896 removed, one table over. The audit trail already records each answer with its actor
  and timestamp, so the history would be recorded twice and could disagree.

### Option 3: Upsert the one answer row under a policy of its own
- **Description**: Give the acceptance answer its own `AttributeTrust.decisionAnswer` policy — total, and free to move
  a settled answer to the opposite one — and have the writer upsert the single row. The audit trail carries the
  history; a partial unique index in the schema keeps the row single.
- **Pros**: One change of mind is one call and one row. Every reader sees the answer standing with no
  newest-of-N rule. `AttributeTrust.transition` is untouched, so an identifier's and a signed T&C's verification stay
  final by construction rather than by convention.
- **Cons**: The table no longer holds the answer history, so a reader who wants it must go to the audit trail.
  Two policies now live in `AttributeTrust`, and a future attribute has to pick one.

## Decision Outcome

**Chosen option**: Option 3 — upsert the one answer row under a policy of its own.

### Rationale

The admin's answer is her *working judgement*, not a fact about the applicant and not a decision communicated to them
(which is why the requestor's own evaluation read withholds it). A working judgement that cannot be corrected is a
worse record than one that can. That is exactly what distinguishes it from an identifier's verification, which asserts
something about the world and stays one-way — so the two get separate policies rather than one relaxed policy.

Keeping the history in the audit trail rather than the table follows the trail's existing job: `OnboardingDecisionAnswer`
entries are already keyed by the owning request and already carry the acting admin, the decision id and the
`from -> to` statuses. Option 2 would have made the table a second, weaker copy of that.

Re-affirming the answer already standing is accepted and writes nothing — a double click is neither an error nor a
revision, and the trail stays a list of actual changes.

**Uniqueness.** `onboarding_decision_attribute` holds three kinds of row, and a plain
`UNIQUE(onboarding_request_id, type)` on the request that holds them collides with two of them:

| Row kind | Shape | Collision with a total unique index |
| :--- | :--- | :--- |
| Answer row | `resolution IS NULL`, `type` = a declared decision id | none — this is the row to constrain |
| Governance row | `resolution IS NOT NULL`, written per decision act (COMP-530/COMP-681) | **collides**: it carries the *same* `type` as the answer, so an approve would be refused |
| Signed T&C row | `resolution IS NULL`, `type = 'terms-and-conditions-signed'` ([TDR-CORE-0014](TDR-CORE-0014-terms-and-conditions-signed-attribute.md)) | **collides**: unsigning soft-deletes the row and re-signing mints a fresh one |

The constraint is therefore the partial unique index `uq_onboarding_decision_attribute_live` on
`onboarding_request_decision_attribute (onboarding_request_id, type) WHERE live` — "at most one *live* join row per
request per type". Since COMP-1045 the request reference lives on that join, not on the attribute, and the join's `live`
flag is what the predicate reads: it is false for a governance row and for a soft-deleted one. The index therefore still
covers the answer rows and the signed T&C row, which are the rows an upsert must not duplicate, and still leaves the
append-only governance trail alone.

### Consequences

- **Positive**: A change of mind is one call, one row and one audit entry. The single-row invariant is enforced by the
  schema, so `findAnswer` can use `singleResultOptional` and a duplicate surfaces instead of being silently picked
  between. The signed T&C row gets the same protection for free.
- **Negative**: The answer's history is only in the audit trail; a future "show me how this judgement moved" read has
  to query it. Two trust policies now coexist in `AttributeTrust`. The upsert is a read-then-insert, so two callers
  answering the same unanswered decision at once race: the index turns the loser's insert into a rollback, and the
  writer retries it once in a fresh transaction, where it revises the winner's row instead.
- **Negative**: A database that already holds duplicate live rows — which the previous `firstResult` reader tolerated —
  would fail the index creation at startup, so the changelog soft-deletes all but the newest live row per key first.
- **Neutral**: Answering a decision no longer returns 409 for "already answered" — 409 now means only that the request
  is no longer open. The published OpenAPI descriptions say so.

## Implementation Plan

1. **Phase 1** (COMP-896, done): `AttributeTrust.decisionAnswer`, the retrying upsert in `transitionDecision`, the
   `003-decision-attribute-uniqueness` changelog (de-dup, then the index), and the schema test that pins the index by
   name and each of the three collisions above.
2. **Phase 2** (COMP-896, done): the admin Decision panel writes each Yes/No through the decision verify/reject
   endpoints and seeds every row from the evaluation's own `validationStatus`, so an answer survives leaving the
   screen. The panel offers no un-answer: a second click on the standing answer re-affirms it and writes nothing,
   because no verb returns a decision to Pending. The historical implementation's coupling of an acceptance answer
   to an `identifier.verified` action was later removed; Marketplace's [TDR-MARKETPLACE-0056](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0056-per-scheme-identifier-verification-checks.md)
   is an example of a downstream per-scheme verification design, not an authority for this Core answer policy.
3. **Phase 3**: if a "how did this judgement move?" read is ever wanted, serve it from the audit trail rather than
   re-introducing answer rows.

## Related Documents

- [TDR-CORE-0008: Move Validation Status to AttributeWithEvidence](TDR-CORE-0008-move-validation-status-to-attribute-with-evidence.md)
- [TDR-CORE-0014: Terms and Conditions Signed Attribute](TDR-CORE-0014-terms-and-conditions-signed-attribute.md)
- [TDR-CORE-0016: OnboardingDecision: per-country admin-acceptance grouping](TDR-CORE-0016-onboarding-decision-per-country-admin-acceptance-grouping.md)
- [TDR-MARKETPLACE-0056: Per-Scheme Legal Entity Identifier Verification Checks](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0056-per-scheme-identifier-verification-checks.md) — downstream historical context
- [ADR-00031: Onboarding approval promotes to Participant](../00031-onboarding-approval-promotes-to-participant.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-31 | Accepted | Supersedes COMP-896's one-way simplification, which the ticket left open as a separate decision |
| 2026-12-07 | Accepted | Factual correction (COMP-333): clarified that the Marketplace per-scheme design is downstream context, not authority for this Core answer policy; decision unchanged. |
