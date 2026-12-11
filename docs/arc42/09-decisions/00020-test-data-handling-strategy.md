---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00020: Test Data Handling Strategy

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-06-15 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Pending | — |
| BDI Framework Team | Pending | — |

RdN: EB please chime in, what has been used earlier as test data?

## Context and Problem Statement

As the first association's implementation and with it, the BDI (Basic Data Infrastructure) ecosystem grows, we need a consistent strategy for handling test and mock data across different environments. We currently have a mix of real-world company data (from the first association) and various synthetic entries. Using real company data in development and early testing phases can lead to privacy concerns, confusion with actual production entities, and difficulty in remembering specific test cases.

> **Core boundary.** The reusable policy is to keep development and automated-test fixtures synthetic and to govern acceptance data according to its owner and purpose. The association's company list, named personae, and current environment refresh process below are examples from one association application, not required datasets for Core adopters.

## Considered Options

### Option 1: Use Real-world (Association) Data Everywhere
- **Description**: Use a copy of the association's actual company list in all environments (Dev, Test, Acceptance).
- **Pros**: Data is realistic and covers all production edge cases.
- **Cons**: Privacy concerns; risk of accidental actions against real entities; hard to manage specific test scenarios.

### Option 2: Use Fully Synthetic Data Everywhere
- **Description**: Generate random or semi-random data for all environments.
- **Pros**: No privacy risks; clean separation from production.
- **Cons**: Might miss realistic data patterns; Acceptance testing feels "fake" to stakeholders.

### Option 3: Tiered Approach: Synthetic Dev/Test Data, Owner-Governed Acceptance Data (Chosen)
- **Description**: Use neutral synthetic fixtures for development and automated test environments; each acceptance-test owner selects a curated dataset appropriate to its validation purpose and authorized for that environment. The first association's current acceptance set of actual companies is one example.
- **Pros**: Dev/Test is safe and predictable; acceptance data remains realistic where the owner has authorization and isolation.
- **Cons**: Requires maintaining two sets of test data.

## Decision Outcome

**Chosen option**: Option 3: Tiered Approach.

### Rationale
- **Business alignment**: An acceptance environment may need realistic data to demonstrate its service to stakeholders; the owner determines the permitted data and safeguards. The first association's familiar real-world companies are an example, not a Core requirement.
- **Technical considerations**: Development and automated testing benefit from predictable, memorable data. Using personae with alliterative names (e.g., "Anneke the Admin" for "Company A") makes it easier for developers and testers to communicate and remember specific scenarios.
- **Risk assessment**: Reduces the risk of using PII (Personally Identifiable Information) in non-production environments while maintaining a high-fidelity environment for final acceptance.

### Consequences
- **Positive**: Clearer communication during development; safer handling of data; realistic final validation in Acceptance.
- **Negative**: Overhead in maintaining the persona-based data set and ensuring it stays synchronized with schema changes.
- **Neutral**: Shift in mindset for developers to think in terms of personae rather than random strings.

## Implementation Plan

1. **Phase 1**: Define synthetic fixtures and roles for the owner's development and automated-test environments; the first association's current alliterative personae are an example.
2. **Phase 2**: Update each owner-controlled development seed to use its synthetic fixtures.
3. **Phase 3**: Establish a refresh and authorization process for acceptance data. The first association's current static company set is one association-specific example.

## Compliance and Validation

- [x] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00011: URI-based Legal Entity Identifier Scheme](00011-uri-based-legal-entity-identifier-scheme.md)
- [ADR-00014: Claim Verification Provider Seam and eHerkenning](00014-claim-verification-provider-seam-and-eherkenning.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-06-15 | Proposed | Initial proposal |
| 2026-12-08 | Proposed | Clarified that synthetic development fixtures are reusable policy while association acceptance data and personae are examples. |

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
