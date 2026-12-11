---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0071: Promotion Policy per Association

*Date: 2026-09-28*  
*Status: Proposed*  
*Deciders: the association's architects ([ADR-00032](../00032-attributes-evidence-attestations.md) §8), as built by the ASR build team*

## Context and Problem Statement

[ADR-00041](../00041-shared-onboarding-evidence-model-with-association-owned-policy.md) proposes that Core owns the
reusable evidence model while each association owns its own policy. The promotion policy therefore sets a
**configured set of attributes** to Verified; whether promotion verifies them itself or requires them verified beforehand
is an association decision. The reference association's current policy selects all Onboarding Decision Attributes, the primary Legal Entity
Identifier and all of its derivations; this is one association's configuration, not a Core-wide required set.

Before this record, approve verified that set by two special cases:
[TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md) moved the Pending primary and derived
identifiers to Verified, and [TDR-CORE-0061](TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md) moved the Pending
terms decision to Verified through the approve fill of every unanswered decision. Neither was configurable, both
wrote a status constant rather than asking `AttributeLifecycle`, and both silently skipped an attribute the admin had
answered `Rejected` — so a request could be admitted with a Rejected decision or a Rejected primary identifier.

## Considered Options

### Option 1: A `PromotionPolicy` SPI with sealed selectors and a mode (chosen)
- **Description**: core declares `PromotionPolicy` with `selectors()` — a set drawn from the sealed
  `PromotionSelector` (`ALL_DECISION_ATTRIBUTES`, `PRIMARY_IDENTIFIER`, `DERIVED_IDENTIFIERS`) — and `mode()`
  (`VERIFY_ON_PROMOTION` or `REQUIRE_VERIFIED`). Approve resolves the selectors against the request, refuses when the
  mode refuses an attribute in the set, and otherwise promotes the set through `AttributeLifecycle`.
- **Pros**: one rule for identifiers and decisions; the association states its choice in one bean; a refusal is decided
  before anything moves; every status on the approve path comes from an `AttributeLifecycle` transition.
- **Cons**: a Rejected answer now blocks approve, which changes the admin's flow (see Consequences).

### Option 2: Keep TDR-CORE-0060/0061 and add a per-association flag
- **Description**: leave both special cases and gate each behind configuration.
- **Pros**: smallest change.
- **Cons**: two rules to keep in step, neither covering a future attribute group; the silent skip over `Rejected` stays.

## Decision Outcome

**Chosen option**: **Option 1**.

### Detailed Specification

1. **Selectors.** `PRIMARY_IDENTIFIER` selects the identifier `IdentifierRanking.forCountry(schemes,
   request.rankingCountry())` ranks primary. `DERIVED_IDENTIFIERS` selects every identifier live evidence attests
   `derived` (`AttributeWithEvidence.isAttestedAs`; evidence that is soft-deleted does not count).
   `ALL_DECISION_ATTRIBUTES` selects every decision the request's evaluator declares. A secondary intake identifier is
   in no selector's set.
2. **Modes.** Under `VERIFY_ON_PROMOTION` an attribute in the set that is `Rejected` refuses approve; every `Pending`
   one moves to `Verified`. Under `REQUIRE_VERIFIED` any attribute in the set that is not `Verified` refuses approve and
   nothing moves; a declared decision without a row reads as `Pending`.
3. **Refusal.** A refused approve raises `ApprovalBlockedException` (409), one `errors[]` entry per refused attribute:
   the identifier URI or decision id as `field`, its status in `message`. The refusal is decided after the check gate
   and before any status changes, so no participant is admitted and the request stays `NeedsReview`.
4. **Promotion.** Decisions move through the approve fill (`AttributeLifecycle.decisionAnswer`), audited as
   `OnboardingDecisionAnswer` and still needing the approve's reason when filled against their advice. Identifiers move
   through `AttributeLifecycle.transition(Pending, verify)`, audited under entity type `"LegalEntityIdentifier"`,
   `validationStatus` `Pending → Verified`; an already Verified identifier is not audited again.
5. **Beans.** Core ships `DefaultPromotionPolicy` (`VERIFY_ON_PROMOTION` over all three selectors), which works without
   a downstream bean. The reference association's assembly overrides it with `<association>.asr.<Association>PromotionPolicy`, an
   `@Alternative @Priority(1)` bean with the same selectors and mode; this is an implementation example, not a Core
   requirement.

### Consequences
- **Positive**: promotion is configuration, not special cases; a Rejected decision or a Rejected primary or derived
  identifier can no longer be admitted; the approve path writes no status constant.
- **Negative**: an admin who answered a decision No must answer it Yes (or reject the request) before approving; a
  Rejected primary or derived identifier, which stays one-way, blocks approval of that request for good. That is
  intended: the applicant cannot edit an identifier after submission, so a refused register identifier such as a KvK
  number ends the request. A rejected document is not such an end — it is Evidence, outside the promotion set, and
  the applicant replaces it by uploading another.
- **Neutral**: a Rejected secondary intake identifier does not block approve; it is outside the set.

## Related Documents

- [ADR-00031](../00031-onboarding-approval-promotes-to-participant.md) — Onboarding approval
  promotes the applicant to a Participant
- [ADR-00032](../00032-attributes-evidence-attestations.md) — §8, the configured attribute set
- [TDR-CORE-0060](TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md) — superseded by this record
- [TDR-CORE-0061](TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md) — superseded by this record
- [TDR-CORE-0055](TDR-CORE-0055-primary-business-register-identifier-precedence.md) — the primary identifier's precedence

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-28 | Proposed | Promotion policy SPI replaces TDR-CORE-0060 and TDR-CORE-0061 (COMP-1240) |
| 2026-12-08 | Proposed | Clarified that the reference association's selector set and override bean are association-specific examples; Core's default is independent. |
| 2026-12-08 | Proposed | Updated the evidence-policy reference to the proposed owner-boundary ADR. |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
