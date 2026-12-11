---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0070: A Check Declares the Attestations It Read

*Date: 2026-09-26*
*Status: Accepted*
*Deciders: Hartmut Benz*

## Context and Problem Statement

[TDR-CORE-0059](TDR-CORE-0059-check-declares-its-own-evidence.md) gave `OnboardingCheck` a second method,
`evaluatedEvidence(OnboardingRequest)`, beside `evaluate`. The two had to agree by convention: a check could change
what `evaluate` read without changing what `evaluatedEvidence` declared, and nothing would notice. TDR-CORE-0059 recorded
that as its negative consequence.

ADR-00032 Phase 1 then moved evidence behind attestations: an attribute holds its evidence through one `Attestation`
per Attestation Type, and `AttributeWithEvidence.attestationSupport()` reads each attestation with the support its
evidence gives it (`AttestationSupport.of`: `Approved` is `Supported`, `Pending` is `AwaitingJudgement`, `Rejected`
and `Expired` are `Unsupported`). An evidence row's identity no longer says what it claimed, or whether that claim
currently holds.

The same move exposed a gap in `terms.signed`. It was `SATISFIED` as soon as the signed-terms attribute existed, so
an admin could approve a request whose signature nobody had accepted.

## Considered Options

### Option 1: Keep `evaluatedEvidence`, return attestations from it (rejected)
- **Pros**: Smallest change to the SPI.
- **Cons**: Keeps the drift TDR-CORE-0059 recorded. Two methods still have to read the same thing.

### Option 2: A recording attestation reader passed into `evaluate` (rejected)
- **Description**: `evaluate(request, reader)`. The reader records every attestation it hands out, and the
  requirement declares what was recorded.
- **Pros**: The declaration follows the read mechanically.
- **Cons**: "Looked but found nothing" has to be recorded as its own call, which a check can forget. It also adds a
  mutable collaborator to what is otherwise a pure function.

### Option 3: `evaluate` returns a finding (chosen)
- **Description**: `CheckFinding evaluate(OnboardingRequest)`, a record of the `CheckOutcome` and the
  `AttestationRead`s the check read. `OnboardingRequirement.evaluate`, the only call site that runs a check, runs it
  once and carries the finding onto `CheckResult`.
- **Pros**: One method, one value. The attestations that decided the outcome are the attestations declared, because
  they are the same local variable. The three states of TDR-CORE-0059 survive unchanged: `CheckFinding.of(outcome)` for a
  check that reads none (`null`), and `CheckFinding.of(outcome, reads)` with an empty or non-empty list.
- **Cons**: Every check's `evaluate` signature changes, including the ones that read no evidence.

## Decision Outcome

**Chosen option**: Option 3.

- `OnboardingCheck` has no evidence method. `evaluate` returns a `CheckFinding`.
- `AttestationRead(attestationId, evidenceId, evidenceType, attestationType, support)` replaces `EvidenceIdentity`,
  on `CheckResult.evidence` and on the wire in `EvaluationResp.CheckResultResp.evidence`. `evidenceId` stays so the
  admin evidence modal keeps resolving its rows. `support` is the `AttestationSupport` enum.
- The checks read through `attributeWithEvidence.attestationSupport()`, never through `isAttestedAs`, which ignores
  status. A live attestation is one whose evidence is neither soft-deleted nor superseded. Reads are ordered oldest
  evidence first.
- `terms.signed` stays the submit gate. It is `SATISFIED` when a live `TermsAndConditionsSignature` attests the
  signed-terms attribute as `accepted` and is not `Unsupported`, so a pending signature lets the applicant submit.
- `terms.signature-accepted` is new. It reads the same attestations by support: `Supported` gives `SATISFIED`,
  `AwaitingJudgement` gives `AWAITING_JUDGEMENT`, and anything else, or no signature, gives `MISSING`. The NL, BE
  and DE evaluators list it under `authorized-to-sign`, at `submitObs ADVISORY` and `acceptObs BLOCKS`. So a
  pending signature refuses approval until the admin accepts it. NL and BE raise the override ceiling to `BLOCKS`, so
  there an override with a reason also clears it. DE keeps the `ADVISORY` ceiling, so there it does not.
- The judgement checks (`terms.signatory-authorized`, `register.manual-judgement`) read the `judged` attestation in
  force on their judgement attribute. An expired verdict is not in force, so the outcome waits for a new one exactly
  as before, and the expired row is not declared.
- The `IdentifierSchemeVerifiedCheck` family declares the attestations of its own scheme's identifiers whose
  evidence is one of its verification types (TDR-MARKETPLACE-0056). Its outcome still comes from each identifier's
  `validationStatus`, so for this family the declared attestations are read alongside the outcome, not the input
  that decided it.

Evaluation is derived on every read and never persisted, so no data migration is needed.

### Consequences
- **Positive**: The declared evidence cannot drift from the read. A reviewing screen sees, per check, which claim
  each evidence made and whether it holds. The approve gate stops passing a signature nobody accepted.
- **Negative**: A request seeded with a signed-terms attribute and no signature evidence now reads `terms.signed`
  `MISSING`. Test fixtures that stood for "signed" had to gain a signature.
- **Neutral**: `OnboardingEvaluator` is unchanged in shape. TDR-CORE-0061's auto-verify of the signed-terms *attribute*
  at approval is separate from the admin's verdict on the signature *evidence*, which this check reads.

## Related Documents

- [TDR-CORE-0059](TDR-CORE-0059-check-declares-its-own-evidence.md): superseded by this record.
- [TDR-MARKETPLACE-0056](../../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0056-per-scheme-identifier-verification-checks.md): downstream implementation example, the per-scheme identifier verification checks.
- [TDR-CORE-0061](TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md): auto-verify of the signed-terms attribute.
- [TDR-CORE-0067](TDR-CORE-0067-attestation-type-vocabulary.md): the Attestation Type vocabulary.
- [ADR-00032](../00032-attributes-evidence-attestations.md): attributes, evidence and
  attestations.

## Status History

| Date       | Status   | Notes                          |
|------------|----------|--------------------------------|
| 2026-09-26 | Accepted | COMP-1236 implementation record |
| 2026-12-07 | Accepted | Factual correction (COMP-333): labeled the related Marketplace record as a downstream implementation example; decision unchanged. |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
