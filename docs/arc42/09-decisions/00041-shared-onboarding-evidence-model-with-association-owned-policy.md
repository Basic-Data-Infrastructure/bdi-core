---
owner: CORE
status: Proposed
lastUpdate: 2026-12-08
---

# ADR-00041: Shared Onboarding Evidence Model with Association-Owned Policy

*Date: 2026-12-08*<br>
*Status: Proposed*<br>
*Deciders: Proposed for BDI Core authority review; accountable decider to be confirmed*

## Context and Problem Statement

`ADR-00032` records the shared Attribute, Evidence, and Attestation model, but also presents particular onboarding criteria and their association-specific policy as part of the Core decision. It further says that Core phases will supersede the first association's own decision that a valid registered-company judgement supersedes the KvK-verified check. That creates a downstream dependency: Core's model appears to require one association's business rules and to govern a record owned by that association.

Core owns the reusable evidence model and its technical contracts. Each association owns the business criteria, evidence requirements, checks, and promotion policy it composes from those contracts. Core documentation may cite an association's implementation as an example, but the Core model must work without that implementation and must not supersede association-owned decisions.

## Considered Options

### Option 1: Core mandates a common set of onboarding criteria

- **Description**: Keep the shared evidence model and define a fixed set of business criteria and promotion gates for every association.
- **Pros**: Common user-facing expectations and less policy configuration.
- **Cons**: Makes association policy a Core dependency and prevents associations from expressing their own admission rules.

### Option 2: Core owns the model; associations own policy (chosen)

- **Description**: Core defines reusable Attribute, Evidence, and Attestation contracts. Each association selects and composes its own criteria and promotion policy; concrete association choices are examples only in Core records.
- **Pros**: Preserves a reusable Core model and the one-way layer boundary while allowing local policy.
- **Cons**: Associations must document and test their own policy composition; Core cannot promise identical admission criteria everywhere.

### Option 3: Move the evidence model into each association

- **Description**: Keep the model and policy together in association-owned applications, without a shared Core contract.
- **Pros**: Each association controls its entire implementation.
- **Cons**: Duplicates technical concepts and weakens reuse of the evidence model across Core consumers.

## Decision Outcome

**Chosen option**: Option 2 is proposed for BDI Core review.

- Core owns the reusable Attribute, Evidence, and Attestation concepts, persistence contracts, and generic extension seams.
- Core does not mandate business criteria, country rules, a required set of attributes, specific verification checks, or an association's promotion gates.
- Each association defines and owns its policy using Core contracts. The first association's registered-company judgement decision is one illustrative composition, not a Core requirement.
- Core changes do not supersede or amend association-owned decisions. An association decides whether its own policy changes when Core contracts evolve.
- This proposed record supersedes `ADR-00032`'s cross-owner policy and supersession claims. The accepted record remains available as historical evidence of the model's prior approval and implementation.

### Rationale

The shared model is reusable independently of any one association's legal or operational criteria. Separating the technical vocabulary from the policy that consumes it keeps Core upstream, makes ownership of future policy changes explicit, and preserves association autonomy without discarding the shared implementation model.

### Consequences

- **Positive**: Core contracts have no normative dependency on association or Marketplace policies; associations can compose different admission criteria over the same model.
- **Negative**: Core cannot claim that every association enforces the same business outcomes; each policy owner must document and validate its own composition.
- **Neutral**: The current association rule remains owned by that association; this proposal does not change it.

## Implementation Plan

1. **Governance review**: confirm the accountable Core decider and review the proposed ownership boundary.
2. **Documentation alignment**: keep generic model invariants in Core; label concrete association policy references as examples and remove any cross-owner supersession language.
3. **Association alignment**: associations review their own policy records when Core contracts change; Core does not change those records on their behalf.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00032](00032-attributes-evidence-attestations.md) — accepted predecessor, superseded for the ownership boundary and cross-owner supersession claim.
- The first association's registered-company judgement decision (in its repository) — illustrative association policy example; remains independently owned.
- [ADR-00024](00024-onboarding-evaluator-seam.md) — reusable onboarding evaluation seam.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-12-08 | Proposed | Initial proposal to clarify the Core evidence-model boundary and preserve association-owned policy. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

---

*ADR format based on Michael Nygard's template with project-specific enhancements.*