---
owner: CORE
lastUpdate: 2026-12-07
status: Superseded by 00041
---

# ADR-00032: Attributes, Evidence and Attestations — the onboarding verification model

*Date: 2026-09-23*
*Status: Superseded by 00041*
*Deciders: the reference association's architects (model as relayed to the build team on 2026-09-23)*

## Context and Problem Statement

The ASR verifies facts about an applicant before promoting it to a Participant, and keeps using the verified facts
afterwards (a verified legal identifier is put into tokens). The code grew this capability ticket by ticket, and the
pieces do not line up:

- **Evidence points at exactly one attribute.** `Evidence` carries two nullable attribute foreign keys
  (`legalEntityIdentifier`, `onboardingDecisionAttribute`) — an exclusive arc — plus a third,
  `termsAndConditionsSignature`, that is really the evidence's payload rather than an attribute.
  [TDR-CORE-0053](tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) names that arc a cycle
  generator. One KvK register extract cannot back both the KvK identifier (presence) and "Terms & conditions properly
  signed" (authority).
- **An evidence verdict does not reach the attribute.** Evidence has its own `Pending/Approved/Rejected/Expired`
  lifecycle; nothing propagates an accepted evidence to the attributes it supports.
- **Checks find evidence ad hoc.** Every check is `evaluate(OnboardingRequest)` and looks up the evidence it
  wants by type (`RegisterExtracts.latestFor`, `EvidenceService.latestByIdentifiersAndType`).
  [TDR-CORE-0059](tdr/TDR-CORE-0059-check-declares-its-own-evidence.md) lets a check *declare* what it read,
  after the fact.
- **Provenance and verdict are mixed.** `Evidence.Source.Automatic` is read as "this identifier was derived" by
  `DerivedIdentifierPolicy.isOverwritable` and by the approval auto-verify of
  [TDR-CORE-0060](tdr/TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md).
- **The Onboarding Decision Attribute is not alive during review.** The admin-decision rows are written only when
  the admin accepts or rejects the request, one row per decision act — they record a judgement, not a fact about the
  organization. Only the `terms-and-conditions-signed` row exists earlier (created at signing).
- **Promotion carries over only part of it.** `ParticipantAdmissionImpl.giveAttributesTo` hands the identifiers and
  the T&C row to the Participant; the admin-decision attributes stay behind with the request.
- **Evaluators only advise; promotion verifies by special case.** [ADR-00024](00024-onboarding-evaluator-seam.md)
  evaluators never move an attribute. Promotion ([ADR-00031](00031-onboarding-approval-promotes-to-participant.md))
  copies attributes; the verification of the primary identifier, its derivations and the T&C is bolted on by
  TDR-CORE-0060 and [TDR-CORE-0061](tdr/TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md).
- **An enrichment conflict does not stop the run.**
  The [ADR-00030](00030-assembled-enricher-guard-recorder-in-result.md)
  fixpoint loop lets a guard *filter* a write, but the run carries on, and no check can see an enricher's outcome.

The architects have stated one model that covers all of these. This record captures it so the code, the glossary and
the backlog can be aligned to it.

## Considered Options

### Option 1: Keep the current shape, patch per feature

- **Description**: add a fourth evidence FK for the next attribute kind; keep per-case auto-verify on approval.
- **Pros**: no migration.
- **Cons**: every new attribute kind adds an FK and a cycle edge (TDR-CORE-0053); a document can never back two
  attributes; the evidence verdict and the attribute verdict stay unconnected.

### Option 2: Attributes, typed Evidence and Attestations (the architects' model)

- **Description**: see Decision Outcome.
- **Pros**: one join replaces the exclusive arc; evidence acceptance has a defined effect; checks read a declared
  relation instead of searching; promotion becomes configuration.
- **Cons**: a schema migration of every evidence row; every check changes signature; the backlog must be reshaped.

### Option 3: Drop evidence, keep only attribute status

- **Description**: record only the attribute verdict and an audit trail.
- **Pros**: smallest model.
- **Cons**: loses *why* an attribute was verified, which the admin review and re-verification both need.

## Decision Outcome

**Chosen option**: Option 2.

### 1. Attribute

An **Attribute** is a property of an Onboarding Request and/or a Participant that has to be validated by some process.
Attributes are the concrete properties used in **daily operations** (e.g. verified legal identifiers inserted into
tokens, authorization claims, participant directory lookups) without ongoing dependency on raw evidence artefacts.

An Attribute has its **own, isolated lifecycle** (`Pending → Verified | Rejected`, governed via `AttributeLifecycle`).
Transitions are strictly separated from evidence mutations:

- In **the reference association**, attribute transitions are ultimately decided by the **Association Admin**, who evaluates advice and
  explicitly accepts or rejects the attribute.
- In other associations, attribute transitions may be executed automatically by configured **business rules**.

Two attribute types exist today:

- **Onboarding Decision Attribute** — a boolean, high-level onboarding criterion gating promotion to `Participant`.
  Three canonical decision attributes answer whether an applicant can be onboarded:
    1. *Company registration is valid* (`valid-registered-company`) — verifies that the organization exists, is actively
       registered, locatable, and in good standing.
    2. *Identity of the contact person* (`contact-person-identity`) — verifies the identity of the human applicant /
       representative.
    3. *Terms & conditions signed* (`terms-and-conditions-accepted`) — verifies
       that the consortium terms have been bindingly agreed to by an authorized representative.
       They live for the whole review, not only at the decision moment.
- **Legal Entity Identifier** — one attribute per legal identifier that may be used in operation (KvK, KBO, EUID, LEI,
  VAT).

#### Signatory vs. Contact Person: Decoupled Authentication & Decision Gates

The onboarding verification model explicitly distinguishes between two human roles:

- **Contact Person** (applicant / prospective Participant Administrator) — the operational actor who submits the
  intake data, manages communications, and receives initial Keycloak admin privileges upon promotion.
- **Signatory** (legal representative) — the legal actor who possesses statutory or delegated representation authority
  to bind the organization to the consortium terms.

These two roles contribute to **two separate Onboarding Decision Attributes** and are governed by **distinct
authentication controls**:

| Dimension                   | Contact Person (`contact-person-identity`)                                                                         | Signatory (`terms-and-conditions-accepted`)                                                                                                      |
|-----------------------------|--------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------|
| **Objective**               | Verify operational applicant identity and corporate affiliation.                                                   | Legally bind the organization to consortium Terms & Conditions.                                                                                  |
| **Downstream Effect**       | Provisions the initial Participant Administrator account.                                                          | Enforceable contract establishing participant obligations and liabilities.                                                                       |
| **Assurance Required**      | Operational / Substantial (proof of identity and corporate affiliation).                                           | Statutory / High (proof of legal power of attorney or commercial register director authority).                                                   |
| **Authentication Controls** | Manual admin judgement (no check). Later: eHerkenning with a name match, or a KYC provider. Never an ID scan.   | Qualified Electronic Signature (QES), statutory eHerkenning (eH3/eH4 matching register extract), or signed Power of Attorney (mandate document). |

**Operational Scenarios:**

- **Unified flow (Contact Person ≡ Signatory):** In owner-operated SMEs, the managing director completes intake and
  signs the terms. A single high-assurance session (e.g. eHerkenning with statutory authority) delivers attestations
  satisfying `terms-and-conditions-accepted` (`signatory` + `accepted`); it attests `identity` to
  `contact-person-identity` only once the session carries the person's name and it matches (§3).
- **Delegated / Asynchronous flow (Contact Person ≠ Signatory):** In larger enterprises, administrative or technical
  staff initiate intake while legal directors execute T&C asynchronously via a dedicated signing invitation. Decoupling
  the decision attributes prevents intake bottlenecks and ensures that subsequent operational changes to contact persons
  do not invalidate existing executed contracts.

### 2. Evidence, typed and predefined

**Evidence** is a typed artefact with its own lifecycle (`Pending / Approved / Rejected / Expired`). Evidence types
are **predefined**, and each type comes with the attestations it is known to make. Three evidence kinds exist today:

- **Document Evidence** — a manually uploaded document (e.g. a *mandate* PDF).
- **Register Extract** — data extracted from a business register (e.g. KvK).
- **T&C Signature** (`TermsAndConditionsSignature` — who signed which version, when).

*Terms & conditions signed* is an Onboarding Decision Attribute, backed by evidence of type
`TermsAndConditionsSignature` attesting `accepted` to it. Today the requestor signs with a button;
the planned asynchronous path, where someone else (e.g. the requestor's manager) signs later, delivers signature
evidence with a different signer to the same attribute and needs no new concept.

### 3. Attestation — the n:m link

Evidence links to attributes **n:m** through an **Attestation**, which attests one **Attestation Type** for one
attribute:

- A *mandate* Document Evidence attests `signatory` to *Terms & conditions signed*. It does not attest
  `identity`: no document — mandate, ID scan or similar — is ever proof of the contact person's identity (privacy law).
- An `EHerkenning` step-up evidence attests `signatory` to *Terms & conditions signed* when statutory
  representation claims are verified. It attests `identity` to *Identity of the contact person* if and only if the
  acting person's name matches the contact person; the step-up claims carry a pseudonym and no name, so no evidence
  attests `identity` yet.
- A KvK Register Extract attests `present` and `active` to the KvK Legal Entity Identifier, and may attest `signatory`
  to *Terms & conditions signed* when statutory representation matches.
- A `TermsAndConditionsSignature` evidence attests `accepted` to *Terms & conditions signed*.

An attestation has **no status of its own**: it counts as its evidence's status. **Accepting evidence accepts all
of its attestations.** To take back one claim of an otherwise good evidence, the admin **removes that attestation**:
a KvK extract may attest `present` and `active` to the KvK number *and* the business address; when the address is
clipped or unreadable, the admin removes the address attestation and the number's attestations stand. Individual
attestations can likewise be added in advanced cases.

**Rejecting evidence withdraws its support; it does not reject attributes.** A rejected evidence supports none of
the attributes it attested to, so they no longer have that evidence — their checks fall back to
`MISSING`, and the applicant has to supply something better. The attribute's own status is left to its evaluator or
the admin.

### 4. Check — bound to an attribute, reads attestations

A **Check** is a pure, side-effect-free function linked to an attribute. It inspects current attributes and evidences
(via the attestation types delivered to *that* attribute), and reports a **Check Outcome** (verdict, e.g. `SATISFIED`,
`MISSING`, `FAILED`, `PENDING`, `AWAITING_JUDGEMENT`, `NOT_APPLICABLE`). A Check performs no state transitions and has
no
side effects.

For example, the two person-related Onboarding Decision Attributes evaluate distinct checks:

- *Identity of the contact person* evaluates **no checks** in milestone 1.0: the Association Admin judges it
  manually, and the reference association's evaluators (NL, BE, DE) declare it with an empty check group. Its requirements — an
  eHerkenning name match, a KYC provider — are defined for milestone 1.1. An email-domain match is not a requirement.
- *Terms & conditions signed* evaluates:
    1. `terms.signed` (`TermsSignedCheck`) — checks for an accepted `accepted` attestation delivered by
       `TermsAndConditionsSignature` evidence (confirming contractual consent and execution).
    2. `terms.signatory-authorized` (`TermsSignatoryAuthorizedCheck`) — checks for an accepted `signatory` attestation
       delivered by a mandate document, commercial register extract, or statutory eHerkenning step-up (confirming legal
       representation authority).

While evidence is Pending the outcome is `AWAITING_JUDGEMENT`; once the admin or automated verification accepts the
evidence, the attestations are accepted and the check outcome becomes `SATISFIED`. Decoupling the checks under their
respective decision attributes keeps operational applicant verification, contractual consent, and statutory authority
lifecycles independent (e.g. replacing a contact person or re-signing a new terms version does not invalidate statutory
authority).

### 5. Evaluator — combines outcomes to advise or trigger business rules

An **Evaluator** groups checks (with a severity per check, as in ADR-00024) and combines their outcomes to produce
structured **Advice** (stoplight rollup, requirement checklist, missing prerequisites):

- In **the reference association**, the advice is presented to the **Association Admin**, who retains ultimate decision authority to
  transition attributes (`Pending → Verified | Rejected`).
- In other associations, the advice may directly feed an automated policy engine that transitions attributes based on
  configured **business rules**.

The Evaluator itself is an analytical aggregator; it separates evaluation (advisory computation) from the actual state
transition (decision execution).

#### Admin Overrides, Override Ceilings, and Audit Trail

When an admin decides against check advice (for instance, approving an attribute or request despite non-satisfied
checks):

- **Audit Logging**: Any decision where an admin overrides or decides against checks is recorded as an **audit log**
  (`AuditRecorder` / audit trail) capturing the admin actor, the overridden check (s), the timestamp, and the mandatory
  override reason. This guarantees accountability, institutional traceability, and historical auditability.
- **`approvalOverrideCeiling` Boundaries**: An admin's authority to override checks is bounded by the country
  evaluator's
  `approvalOverrideCeiling`:
    - Depending on the configured `approvalOverrideCeiling` (`ADVISORY` vs `BLOCKS`), an admin can override `ADVISORY`
      or
      `BLOCKS` (blocking) checks.
    - **For the reference association, the ceiling is `BLOCKS`**, enabling the Association Admin to override advisory or blocking checks with
      an
      explicit justification.
    - **Technical blocks (`BLOCKS_TECHNICAL`) can never be overruled**, regardless of any ceiling setting (e.g. an
      identifier already held by an active Participant), guaranteeing that foundational system and data integrity
      constraints remain absolute.

### 6. Enricher and Enrichment Run

An **Enricher** is a fine-grained process that adds attributes, adds evidence, or changes the state of evidence (one
derives an EUID from a KvK number; another verifies a pending EUID once its KvK is verified). An **Enrichment Run**
runs a list of enrichers until a **Guard** detects a conflict, **which ends the run**, or until a pass changes nothing.

### 7. Configuration per association and country

Every variable part is configured per (association × country):

- the evidence types and their attestations (*mandate* for the reference association's NL flow is a Document Evidence of type `mandate`
  attesting `signatory`);
- the evaluator: which checks, at which severity, and the override ceiling (`<Association>NlOnboardingEvaluator`, with
  `approvalOverrideCeiling` set to `BLOCKS` for the reference association);
- the enrichers per trigger (`<Association>NlSubmissionEnricher`).

### 8. Promotion verifies a configured attribute set

Promoting an Onboarding Request to a Participant sets a **configured set of attributes** to Verified. Whether
promotion requires them to be verified first, or verifies them itself, is an association-level UX decision. **For
the reference association, promotion verifies all Onboarding Decision Attributes, the primary Legal Entity Identifier and all of its
derivations.** All of an Onboarding Request's attributes carry over to the Participant — its identifiers, e-mail and
Onboarding Decision Attributes alike; the attribute rows are shared (TDR-CORE-0053), not copied.

### Naming

The word **Attestation** is taken by this model. `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` previously used it (as a candidate) for the
persisted eHerkenning Verified Claim Set, but that result is already stored as `Evidence` of type `EHerkenning`, so it
is simply an evidence type whose attestations are, for example, `identity` and `signatory`. Code names that use
"attestation" in the old sense (`AttestationPersister`, `EHerkenningAttestationPersister`) are renamed. "Mandaat" in
the system-mandate sense (a delegation between Participants) is unrelated to the *mandate* evidence type.

The legacy **`AttributeTrust`** class is retired and split to align with the `OnboardingLifecycle` and
`EvidenceLifecycle` conventions:

- **`AttributeLifecycle`** governs the pure state machine topology (`Pending → Verified | Rejected`, manual transitions,
  and revisable admin decision answers).
- **`DerivedIdentifierPolicy`** governs identifier-specific trust inheritance and overwrite protection rules.

### Rationale

- **Business alignment**: the admin judges documents; the association judges attributes; operations use attributes.
  The model gives each its own lifecycle and a single, explicit link between them.
- **Technical**: the Attestation join removes the exclusive arc and its cycle edges (TDR-CORE-0053), and makes "which
  evidence backs this attribute" a query rather than a per-check search.
- **Risk**: the change touches every check and every evidence row; phasing it (below) keeps each step shippable.

### Consequences

- **Positive**: one document can back several attributes; accepting a document has a defined effect; promotion rules
  become configuration instead of TDR-CORE-0060/0061 special cases; enricher output becomes visible to checks as
  attestations.
- **Negative**: a data migration of all evidence rows into attestations; all checks move from
  `evaluate(OnboardingRequest)` to an attribute-bound signature; admin-review DTOs change.
- **Neutral**: the Evidence satellites (`DocumentEvidence`, `RegisterExtract`) stay; `AttributeLifecycle` stays the only
  authority on attribute status transitions.

### Settled with the architects (2026-09-23)

1. **Attestation status**: none of its own — an attestation counts as its evidence's status, and a single claim is
   taken back by removing its attestation (§3). A separate status was considered and dropped as not needed yet.
2. **Terms and Conditions signed**: an Onboarding Decision Attribute backed by `TermsAndConditionsSignature` evidence
   (§2)
   and authority attestations (§4).
3. **The three Onboarding Decision Attributes**: *Company registration is valid*, *Identity of the contact person*, and
   *Terms & conditions signed* gate promotion (§1). Authority to sign is an evidentiary check under *Terms &
   conditions signed*, not an independent top-level attribute.
4. **Signatory vs. Contact Person**: Authenticating the Signatory (legal contract execution) and authenticating the
   Contact Person (operational applicant / prospective Participant Admin) are distinct concerns with different
   authentication controls, contributing to two separate Onboarding Decision Attributes (§1).
5. **Rejected evidence**: withdraws its support; attributes are not rejected (§3).
6. **Attribute scope**: every attribute, including Onboarding Decision Attributes, carries over on promotion (§8).
7. **The catalogue** of evidence types and their attestations lives in **code**, per association and country, like
   the evaluators and enrichers.
8. **Admin overrides and audit logging**: Deciding against checks (overriding check advice) is recorded in an audit log
   with a mandatory reason. The admin can override `ADVISORY` or `BLOCKS` checks up to the evaluator's
   `approvalOverrideCeiling` (for the reference association: `BLOCKS`), while hard technical blocks (`BLOCKS_TECHNICAL`) can never be
   overruled (§5).
9. **Identity of the contact person** (2026-09-24): no checks in milestone 1.0; no email-domain match; never an ID
   scan or similar document; eHerkenning attests `identity` only on a name match (§3, §4).

## Implementation Plan

Each phase is shippable alone; none adds an evidence FK or a new type-searching check in the meantime.

1. **Phase 1 — the join.** Introduce `Attestation` (evidence × attribute × attestation type) and an evidence-type
   catalogue per association and country; migrate the two attribute FKs on evidence into attestation rows (the signature
   FK stays as payload); rename the eHerkenning `*AttestationPersister` classes. Checks read an attestation's status
   from its evidence; an admin can remove a single attestation. Provenance ("derived by an enricher") moves off
   `Evidence.Source.Automatic` onto the producing evidence type.
2. **Phase 2 — attribute-bound checks.** Onboarding Decision Attributes are created when a request is submitted and
   live through review, one per declared attribute rather than one per decision act; promotion joins all of them to
   the Participant. Checks bind to an attribute and read its attestations; TDR-CORE-0059's `evaluatedEvidence` becomes
   the attestations the check read (TDR-CORE-0070). Evaluators advise; attribute transitions stay with the admin or, outside the reference association,
   with configured business rules (§5).
3. **Phase 3 — enrichment and promotion.** Enrichers write evidence plus attestations; a guard conflict ends the
   run and is recorded on the run; checks can see the run's outcome. Promotion verifies the configured attribute
   set through `AttributeLifecycle`, replacing the TDR-CORE-0060/0061 special cases. The promotion half is built as a
   per-association `PromotionPolicy` ([TDR-CORE-0071](tdr/TDR-CORE-0071-promotion-policy-per-association.md)).

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated (admin-review DTOs, Keycloak organization provisioning at promotion)
- [ ] Documentation updated (`bdi-core/docs/arc42/12-glossary/GLOSSARY.md` candidates; arc42 glossary entries *Evidence*, *Promotion*)
- [ ] Stakeholder approval obtained

## Related Documents

- [ADR-00024](00024-onboarding-evaluator-seam.md) — Evaluator seam; amended by §4–5 on acceptance.
- [ADR-00026](00026-onboarding-enricher-seam.md) and
  [ADR-00030](00030-assembled-enricher-guard-recorder-in-result.md) — Enricher seam and fixpoint loop; amended by §6.
- [ADR-00031](00031-onboarding-approval-promotes-to-participant.md) — Promotion; amended by §8.
- [TDR-CORE-0053](tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md) — the `attribute` module that
  will own `Attestation`.
- [TDR-CORE-0059](tdr/TDR-CORE-0059-check-declares-its-own-evidence.md),
  [TDR-CORE-0060](tdr/TDR-CORE-0060-auto-verify-primary-and-derived-identifiers-on-approval.md),
  [TDR-CORE-0061](tdr/TDR-CORE-0061-auto-verify-terms-and-conditions-on-approval.md) — to be
  superseded as the phases land; TDR-CORE-0060 and TDR-CORE-0061 are superseded by
  [TDR-CORE-0071](tdr/TDR-CORE-0071-promotion-policy-per-association.md) — §8's promotion policy.
- The reference association's own decision that a valid registered-company judgement supersedes the KvK-verified check (in its repository) — an NL/BE judgement-composition example; that association owns any change to or supersession of that decision.

## Status History

| Date       | Status   | Notes                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
|------------|----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-09-23 | Proposed | Initial proposal, recording the architects' model and mapping it onto the current code; the five open questions settled with the architects the same day; attestation status dropped (no status of its own, YAGNI)                                                                                                                                                                                                                                                                                                                                                                                        |
| 2026-09-24 | Proposed | Align naming with onboarding request lifecycle: split AttributeTrust into AttributeLifecycle and DerivedIdentifierPolicy; define the three canonical Onboarding Decision Attributes and composite T&C checks; decouple Signatory and Contact Person authentication controls and decision attributes; make explicit the isolation of evidence vs attribute lifecycles, pure read-only check verdicts, evaluator advice vs admin/rule decision authority, audit logging of admin decisions against checks, and approvalOverrideCeiling boundaries (reference association ceiling: BLOCKS; BLOCKS_TECHNICAL never overridable) |
| 2026-09-24 | Proposed | Pin the T&C decision attribute id to `terms-and-conditions-accepted` and its attestation type to `accepted`; align the Phase 2 plan with §5 (evaluators advise, they do not transition) (COMP-1230)                                                                                                                                                                                                                                                                                                                                                                                                       |
| 2026-09-24 | Accepted | *Identity of the contact person* has no checks in milestone 1.0; drop `contact.email-domain-match` and every document-based `identity` attestation; eHerkenning attests `identity` only on a name match (§1, §3, §4, §7) |
| 2026-09-28 | Accepted | Label the T&C decision attribute *Terms & conditions signed*; it is built as one row (`terms-and-conditions-accepted`) created at signing and answered on the decision route (COMP-1249) |
| 2026-09-28 | Accepted | Phase 3's promotion built as a per-association `PromotionPolicy` (TDR-CORE-0071), superseding TDR-CORE-0060 and TDR-CORE-0061 (COMP-1240) |
| 2026-10-16 | Accepted | Factual correction (COMP-1666): the condensed glossary file `CONTEXT.md` was renamed to `GLOSSARY.md` to follow mattpocock-skills 1.3; path updated, decision unchanged. |
| 2026-12-07 | Accepted | Factual clarification (COMP-333): identified the reference association's registered-company judgement decision as an association-specific example rather than a Core supersession target; decision unchanged. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded ADR keeps its file; only its
status changes to `Superseded by NNNNN`.*

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
