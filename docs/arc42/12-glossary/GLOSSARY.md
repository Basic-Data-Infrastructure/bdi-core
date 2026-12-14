---
derived-from:
  - bdi-core/docs/arc42/12-glossary/bdi-glossary.md
  - bdi-core/docs/arc42/09-decisions/00011-uri-based-legal-entity-identifier-scheme.md
  - bdi-core/docs/arc42/09-decisions/00022-module-seam-pattern.md
  - bdi-core/docs/arc42/09-decisions/00012-onboarding-request-lifecycle-transition-seam.md
  - bdi-core/docs/arc42/09-decisions/00024-onboarding-evaluator-seam.md
  - bdi-core/docs/arc42/09-decisions/00031-onboarding-approval-promotes-to-participant.md
  - bdi-core/docs/arc42/09-decisions/00032-attributes-evidence-attestations.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0002-onboarding-stores-registry-identifier-as-identifier-uri.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0006-evidence-module-carve-and-caller-resolved-ownership.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0035-applicant-locale-propagation.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0036-keycloak-user-locale-visibility.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0037-locale-synchronization.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0038-browser-locale-detection.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0042-keycloakify-translation-inlining.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0047-frontend-i18n-onboarding-refusal.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0045-decentralize-rest-error-mapping-via-embedded-problem-details.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0055-primary-business-register-identifier-precedence.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0068-build-to-test-handoff-and-mechanical-test-automation-changes.md
  - bdi-core/docs/arc42/09-decisions/tdr/TDR-CORE-0077-asynchronous-applicant-invite-dispatch.md
derived-at: e4a96a6a0
---

# CONTEXT

Condensed, AI-oriented glossary layered on the arc42 sources above. Entries marked `[candidate]` are not yet in the
canonical arc42 glossary; promote them via the normal change process and drop the marker once derived.

The [ASR service glossary](asr-service-glossary.md) supplements this summary with service-specific terminology.

## Legal-entity identification

- **Identifier Scheme** `[candidate]` — A namespace of business register identifiers (KvK, LEI, EUID, VAT, …). Under
  ADR-00011 a scheme is **data, not code**:
  identified by a Scheme URI rather than a closed enum. Distinct from _Validation Source_ (who verified an identifier) —
  a scheme is _what kind_ of identifier it is.

- **Scheme URI** `[candidate]` — The URI naming an Identifier Scheme, without a value. Two namespaces: ISO 6523-anchored
  (`urn:iso6523:<icd>`) for schemes with an ICD code, and the BDI fallback (`urn:bdi:legal-id:<token>`) for those
  without. _Avoid_: "identifier type" (the retired enum).

- **Identifier URI** `[candidate]` — A Scheme URI extended with its value, the single self-describing string that
  denotes one real-world identifier, e.g.
  `urn:iso6523:0106:68750110` (a KvK number). Globally unique: it denotes exactly one legal entity. The Scheme URI is
  its prefix, so "all identifiers of scheme X" is a prefix match.

- **Business register identifier** `[candidate]` — The *concept* of a company's official identifier issued by a business
  register, independent of country. Entered in country-native form (NL **KvK number**, BE **enterprise number**, DE
  **Handelsregister entry** = court + register type + number) and stored canonically as an **Identifier URI**
  (ADR-00011, TDR-CORE-0002). _Avoid_: "KvK number" as the generic term (NL-only); "business number" (vague — say _business
  register identifier_).

- **Primary Business Register Identifier** `[candidate]` — The designated official business register identifier entered
  during onboarding intake for a given jurisdiction (governed by `OrganizationAliasSchemes`, e.g. KvK for NL, KBO for
  BE, Handelsregister/EUID for DE; see TDR-CORE-0055). It is deterministically ordered first in API responses and flagged with
  `primary: true` on `IdentifierResp`. Distinct from secondary or derived identifiers (such as derived EUID, VAT, or
  LEI) enriched later in the lifecycle. Upon onboarding approval the association's **Promotion Policy** (TDR-CORE-0071)
  moves the primary identifier and its machine-derived identifiers from `Pending` to `Verified` to populate Keycloak
  organization claims upon admission.

- **Scheme metadata** `[candidate]` — Per-scheme data keyed by Scheme URI (display name, value-validation pattern).
  Source of the human-friendly **identifier label** (`urn:iso6523:0106:68750110` → "KvK 68750110"). First realized
  (TDR-CORE-0002) as a core reverse-display helper; a **potential SPI** as scheme handling migrates toward a marketplace,
  mirroring the onboarding provider SPI. Full per-scheme value validation is ADR-00011 phase-2.

- **Mint** `[candidate]` — To produce a canonical **Identifier URI** from a **Scheme URI** and a raw, country-native
  value, owning per-scheme value normalisation. A pure operation (no I/O — court-code / KBO / VIES lookups are
  _enrichment_, post-approval, elsewhere). The forward inverse of the scheme-keyed display (URI → label). Each
  per-country intake DTO supplies its scheme + assembled raw value; minting decides the canonical value. _Avoid_:
  "build"/"create" an Identifier URI (loses the per-scheme normalisation contract).

- **Canonical value** `[candidate]` — The normalised value part of an **Identifier URI** after minting: presentation
  separators stripped, per-scheme casing applied (ADR-00011 normalisation rules, e.g. KvK `687 501 10` → `68750110`).
  The form used for storage, exact-match lookup, and duplicate detection. Distinct from the raw country-native value the
  applicant enters.

## Systems `[candidate]`

- **System** `[candidate]` — A software system operated by a **Participant**. Each system correlates with exactly one
  client in Keycloak for authentication and authorization. A system has a name and is managed by the participant's
  admins.

- **Participant Suspension** `[candidate]` — An administrative hold placed on a **Participant** by an Association
  Administrator. All participant-initiated mutations (creating, updating, unsuspending, suspending, or archiving
  connected **Systems**) are blocked (`403 Forbidden`); not even an Association Administrator can create a **System**
  for, or unsuspend one of, a Suspended Participant (`409 Conflict`), while updating, suspending and archiving stay
  open to the administrator. All connected systems are cascaded into suspended state
  (Keycloak client disabled). Existing configurations, credentials, and audit logs remain accessible in a read-only
  capacity until reactivated by an administrator. A reactivation is a **re-admission**: the Participant's active-since
  date (`admittedAt`) moves to the reactivation. It does not rerun **Admission** — identifiers, attributes and
  connected Systems stay as the suspension left them.

- **System Suspension** `[candidate]` — A temporary state of a single **System** where it is prevented from
  authenticating or obtaining tokens (via disabling its Keycloak client), while its configuration and data remain
  preserved. Distinct from **Participant Suspension**, which operates on the whole organization aggregate.

- **System Archive** `[candidate]` — The terminal state of a single **System**: its Keycloak client is gone for good
  and the system remains only as a historical record. There is no verb out of it (no *unarchive*), and no edit or
  lifecycle verb applies to an archived system; asking for one is a conflict, even when it would change nothing.
  A system whose client was removed outside ASR is archived too, but has no archive date until an administrator
  records the archive.
  _Avoid_: treating it as a stronger **System Suspension** — suspension is reversible, archive is not.

## Profile `[candidate]`

- **Profile Attribute** `[candidate]` — One consortium-defined, evolving piece of `Participant` metadata (website)
  stored per a `Profile Attribute Schema` entry rather than a dedicated column (TDR-CORE-0050, asr-service). Distinguishes
  the consortium's own choice of what to collect from core BDI `Participant`/`LegalEntity` facts (name,
  address, `verified`, `participantId`), which stay plain typed columns. _Avoid_: confusing with **Boolean Attribute Id** /
  **Attribute Requirement** / **Onboarding Decision Attribute** (the onboarding-evaluation domain, unrelated — those are
  admin acceptance decisions, not profile metadata).

- **Profile Attribute Schema** `[candidate]` — The admin-editable (config/DB now, admin UI later) description of one
  legal **Profile Attribute**: key, label, and value type ∈ `{string, string[], enum, enum[], number, date}` — for
  `enum`/`enum[]`, a list of allowed values plus an open/closed flag (TDR-CORE-0050). Lives on `Participant`, not
  `LegalEntity`: a Legal Entity is externally verified/verifiable, whereas participation metadata (such as website) is a
  fact about the participation, not the organisation.

- **Contact** `[candidate]` — A person or desk to reach on behalf of a Legal Entity, typed `Primary`, `Billing`,
  `Technical` or `Other`. Either **account-backed** — it refers to a Keycloak user by id and its name and e-mail are
  always read live from Keycloak, never stored — or **free** — no user id, its name and e-mail stored on the row (e.g.
  `info@company.org`). Phone is stored for both kinds (TDR-CORE-0084). Admission makes the owner the account-backed
  `Primary` contact; the suspend/reactivate mail goes to the `Primary` contact. _Avoid_: copying an account's name or
  e-mail onto a contact; confusing with the onboarding request's applicant contact (name, e-mail typed at intake).

## Localization & Terminology `[candidate]`

- **Association Register (ASR)** — The core product name.
    - **Dutch**: Always use **associatieregister** (lowercase) in running text. Use **Associatieregister** (capitalized)
      only as a brand name or in titles. _Avoid_: "Verenigingsregister".
    - **German**: Always use **Assoziationsregister** (capitalized noun). _Avoid_: "Verbandsregister".

- **Translation Inlining** `[candidate]` — The requirement by Keycloakify that all custom translations must be declared
  in a single, statically evaluable object literal in `i18n.ts` (TDR-CORE-0042). This ensures that the build-time static
  analyzer can extract all keys into the theme's FreeMarker templates. _Avoid_: spread operators or external imports
  within `withCustomTranslations`.

- **ISO 6523 / ICD** `[candidate]` — ISO/IEC 6523 International Code Designator:
  a four-digit code identifying an organization-identifier scheme globally (KvK 0106, LEI 0199, GS1 GLN 0088, DUNS
  0060). The same registry Peppol uses, so interop needs no translation table. _Not_ European-only despite the Peppol
  association.

- **BDI fallback namespace** `[candidate]` — `urn:bdi:legal-id:<token>`, the BDI-governed namespace for schemes that have no ISO 6523 ICD code (currently `euid`, `eori`, `vat`, `rsin`). BDI governs only this small token vocabulary; everything else is delegated to the ISO 6523 registration authority.

## Onboarding

- **Onboarding Request** `[candidate]` — A prospective participant's initial, anonymous intake submission (no
  authentication). Captures the *minimum* needed to route it: legal name, business register identifier, applicant
  contact (name, email). Address is optional at intake. It is **not** a Participant and has **no** Legal Entity yet —
  those are created only after authentication and verification. Distinct from the later authenticated onboarding steps
  (eHerkenning step-up, document upload). _Avoid_:
  "(onboarding) application" (clashes with the software-application reading; renamed 2026-06-11), "registration", or
  conflating it with the resulting Participant. The person submitting remains the **applicant**. A request filed
  anonymously (self-service intake) or by an admin bulk import against a **Claimed account**'s email is **awaiting
  holder confirmation**: it stays `Created`, its edit and submit are refused, and the account's owner either
  confirms it (-> `InProgress`) or declines it (-> `Cancelled`
  with the holder-declined reason, distinct from the applicant's own withdrawal). The owner's first read of their list
  does not promote it.

- **Admission** / **Promotion** — Turning an approved Onboarding Request into a Participant (arc42 glossary *Admission* and *Promotion*, ADR-00031): an **Active** Participant owned by the applicant, its **Legal Entity**, its own **Keycloak organization** with the applicant seated in it (minted inside the approve transaction and deleted again on rollback), and the request's business register identifier rows now **held** by it — one row, not copied, keeping its validation status and Evidence, and keeping its reference to the request so the approved request still reads as what was approved. Before admission runs, approval promotes the attribute set the association's **Promotion Policy** names (TDR-CORE-0071) — for the reference association every Onboarding Decision Attribute, the primary identifier and its derivations — so Keycloak organization claims and the admitted participant receive them `Verified`; one of them `Rejected` refuses the approval (409). One verb, `ParticipantAdmission.admit`, in the participant module; the onboarding **approve** transition is its only caller, and it runs inside that transaction. Refuses (409) an identifier a Participant already holds. **Changing (TDR-CORE-0053, Proposed):** the one row survives but stops being *anchored to both* aggregates — an `attribute` module owns it and each side composes it through its own join entity, removing the two `CascadeType.ALL` collections and the hazard ADR-00031 §4b recorded. _Avoid_: "activation" (that is the applicant's account), saying that admission leaves the Participant without a Keycloak organization, or saying either aggregate *owns* the row.

- **Promotion Policy** `[candidate]` — An association's rule for which attributes an **Admission** promotes to
  `Verified`, and whether approval verifies them itself (`VERIFY_ON_PROMOTION`) or requires them verified beforehand
  (`REQUIRE_VERIFIED`) (ADR-00032 §8, TDR-CORE-0071). Its selectors name the groups: every Onboarding Decision Attribute,
  the primary identifier, every derived identifier. An attribute in the set whose status the mode refuses blocks the
  approval. Reference association: `VERIFY_ON_PROMOTION` over all three.

- **Supersession** — Rejecting an open Onboarding Request because an **Admission** elsewhere took the business register identifier it named. Its own lifecycle verb (**supersede**), machine-set note naming the identifier, attributed to the approving admin. This is where the COMP-15 soft-duplicate policy (duplicate open requests allowed with a warning) terminates. _Avoid_: "expire" (abandonment, a different mover and guard).

- **Intake Country** `[candidate]` — The country whose onboarding flow handled a prospective participant's Intake.
  Stamped by the system on the Onboarding Request; the applicant never chooses it directly (they choose a flow, the flow
  knows its country). **Distinct** from the applicant's optional *address*
  country — a Belgian-addressed company that walks through the Dutch flow has Intake Country NL. _Avoid_: overloading
  "countryCode" (the address field)
  for this.

- **Intake** `[candidate]` — The anonymous, public first step of onboarding. Deliberately minimal and free of external
  registry calls (no registry API call) to avoid an open cost/scrape vector; syntax validation and a local open-request
  check only — a duplicate open identifier is **allowed with a warning**, not rejected (COMP-15). External verification
  waits until after authentication and document upload. The intake *form* stays credential-free, but submission now
  triggers **applicant account provisioning** as a side-effect (TDR-CORE-0110) — the step itself remains **actor-less** (see
  _Actor_).

- **Onboarding Evaluator** `[candidate]` — The per-country component that judges an Onboarding Request against the
  consortium's admission requirements, combining **Check Outcome**s to produce structured **Advice** (an **Evaluation**).
  Selected by **Intake Country**. In the reference association, this advice informs the **Association Admin** who decides attribute transitions;
  in other associations, it may trigger automated transitions under configured business rules. When an admin decides
  against (blocking) checks, this override and its mandatory reason are recorded as an audit log. The overridability is
  governed by the evaluator's `approvalOverrideCeiling()`: depending on the ceiling, an admin can override `ADVISORY` or
  `BLOCKS` checks. For the reference association, the ceiling is `BLOCKS` (allowing admins to override advisory or blocking checks with an
  explicit justification), while technical blocks (`BLOCKS_TECHNICAL`) can never be overruled. Absorbs (retires)
  the former enrichment-completeness/resubmit gate (`OnboardingEnrichmentPolicy` — a misnamed evaluation, not
  enrichment). _Avoid_: "validator" (COMP-140's word; "validation"
  already means register verification of identifiers); "enrichment policy" (retired misnomer — Enrichment is the
  requestor's data update).

- **Evaluation** `[candidate]` — The structured result of the Onboarding Evaluator:
  the list of **Checks** with their **Check Outcome**, **Severity**, human message, plus the country's
  **Attribute Requirement** groups (TDR-CORE-0016, asr-service). Derived and recomputed, never a stored axis; an edit changes
  the **Evaluation, never Status** — so "Enrichment is not a Lifecycle verb" still holds. One Evaluation serves all
  consumers: applicant what's-missing hints (and the submit gate), the admin stoplight overview, the admin approve
  checklist, and change-detection around automatic enrichment. Replaces the retired **Validity** axis (`COMPLETE`/
  `INCOMPLETE` — never implemented). _Avoid_: "Validity"; collapsing the Evaluation to a boolean anywhere except at a
  gate.

- **Check** `[candidate]` — One reusable, read-only predicate over an Onboarding Request, its attributes, and its
  evidence/attestations (e.g. "≥1 identifier", "identifier not held by an active Participant", "identifier verified")
  computing only a **Check Outcome** (verdict). Performs no state transitions and has no side effects. A Check carries
  **no severity of its own** — assigned by the Evaluator that composes it, so the same Check can be mandatory in one
  country and advisory in another, grouped differently in each. _Avoid_: baking blocking behaviour or state mutations
  into a Check.

- **Boolean Attribute Id** `[candidate]` — The SPI identity of one country-declared, admin-facing acceptance attribute
  the admin must explicitly agree to before approving (e.g. NL: `valid-registered-company`, `contact-person-identity`,
  `terms-and-conditions-accepted` per ADR-00032; other
  countries may declare a different set) (TDR-CORE-0016, asr-service). The Evaluator groups its
  own **OnboardingRequirement**s under each Boolean Attribute Id as the checks that back it — the same requirement may
  back more than one attribute. Named for what it is, a boolean attribute, rather than for the act of deciding it.
  The rollup per attribute is **purely advisory** and deliberately **not** the same computation as the global
  rollup (ratified COMP-691, deviating from an earlier TDR-CORE-0016 draft that stated otherwise): the global rollup is
  worst-of- **Severity**
  (only `BLOCKS`+ escalates past GREEN on its `acceptObs` axis, because it gates the approve verb); the per-decision
  rollup is
  worst-of- **Outcome**, severity-blind (any not-good check, ADVISORY included, escalates past GREEN) — because several
  countries' checks (e.g. NL/BE's register and signing-authority checks) are designed to sit at
  `AWAITING_JUDGEMENT` permanently at ADVISORY severity, and the light exists to flag
  "an admin has not eyeballed this yet," not "this blocks approval." No service-side approval decision reads it, and the
  admin's actual acceptance is a separate act (COMP-530). Replaces the retired **Acceptance Criterion**
  (COMP-418/419/421 — tag-per-Check, single-valued, reconstructed client-side; superseded because it could not express a
  Check backing more than one admin-facing attribute). _Avoid_: **Onboarding Decision**, **Decision** (the pre-COMP-711
  names — they read as the act of deciding, not the attribute decided); "criterion" alone (the retired Acceptance
  Criterion).

- **Attribute Requirement** `[candidate]` — The Evaluator's grouping of the **OnboardingRequirement**s that back one
  **Boolean Attribute Id** (TDR-CORE-0016, asr-service). Carried on the **Evaluation** so an attribute with no requirement at
  all stays discoverable; one requirement may back several groups, and group order then requirement order fixes where
  its **CheckResult** lands. _Avoid_: **Decision Evidence** (the pre-COMP-711 name); calling this list "evidence" — it
  is the *requirement* stated up front, not the **Evidence** entity a check may read.

- **Onboarding Decision Attribute** `[candidate]` — The admin's *stored* answer to one **Boolean Attribute Id**, written
  when a request is accepted or rejected (COMP-530, COMP-681): one row per declared attribute per decision act. The same
  row carries the signed Terms and Conditions: the `terms-and-conditions-accepted` decision (*Terms & conditions
  signed*) is created at signing with the signature evidence, and the admin answers that same row (ADR-00032).
  Upon onboarding approval the Promotion Policy moves it to `Verified` when still Pending, like every declared decision,
  and a `Rejected` one refuses the approval (TDR-CORE-0071).
  Implements **AttributeWithEvidence**. _Avoid_: **Onboarding Decision Acceptance** (the pre-COMP-711 name); confusing
  it with the derived, never-stored **Attribute Requirement**.

- **Attestation Read** `[candidate]` — One **Attestation** a Check read while evaluating a request, with the
  **Attestation Support** its Evidence gave it at that read: attestation id, evidence id, evidence type, Attestation
  Type and support (`AttestationRead`, TDR-CORE-0070). A Check returns the ones it read together with its **Check
  Outcome**, so what it declares is what it read; they ride the wire under each **Attribute Requirement** the Check
  backs. Three states, none an error: absent (this Check reads no Attestations at all — a *static* property of the
  Check, never a per-request one), empty (it looked and found none), non-empty in a stable order. _Avoid_: **Evidence
  Identity** (the TDR-CORE-0059 predecessor, which named only the Evidence); calling it "evidence" unqualified — the
  **Evidence** entity holds the artefact and its verdict, this holds only the pointer and the support.

- **Attestation Support** `[candidate]` — Whether an **Attestation** currently supports its attribute, derived from its
  Evidence's status on every read and never stored: `Supported` (Approved), `AwaitingJudgement` (Pending),
  `Unsupported` (Rejected or Expired). `terms.signed` counts a signature that is not `Unsupported`, so a pending one
  lets the applicant submit; `terms.signature-accepted` needs it `Supported` before approval.

- **Check Outcome** `[candidate]` — What a Check found: `SATISFIED` (data present, check positive), `MISSING` (required
  data absent), `FAILED` (data present, check negative), `PENDING` (undetermined — verification in flight, a **machine**
  will resolve it), `AWAITING_JUDGEMENT` (undetermined — the **admin herself** must decide; nothing automatic will
  resolve it), `NOT_APPLICABLE`. `PENDING` vs
  `AWAITING_JUDGEMENT` is **who resolves it** (machine vs admin), emitted by the Check's *designed* resolution path, not
  by whether a verifier is deployed — this is what lets the **Rollup** separate WAITING from ATTENTION.
  "Manually-approve-only"
  is **not** a separate outcome — it is `AWAITING_JUDGEMENT`; the admin **resolves** it by accepting proof (generating
  Evidence, outcome becomes `SATISFIED`), which is distinct from an **override** (outcome stays non-good; the admin
  bypasses the gate). _Avoid_: a distinct "manual" outcome value beyond `AWAITING_JUDGEMENT`; conflating
  `PENDING` (machine) with `AWAITING_JUDGEMENT` (admin); conflating resolve with override.

- **Rollup** `[candidate]` — The single four-value stoplight the admin overview collapses an **Evaluation** to,
  answering *who acts next*: `GREEN` (approvable now),
  `ATTENTION` (the admin herself must judge), `WAITING` (a machine or the applicant must act first), `RED` (hard,
  non-overridable block — submit-blocked or failing at
  `BLOCKS_TECHNICAL` on `acceptObs`). Server-derived on demand, never persisted, never computed client-side. Worst-first with a
  **WAITING-wins** tie-break: `ATTENTION` **iff** every non-hard blocking Check is `AWAITING_JUDGEMENT`. _Avoid_:
  persisting or caching a Rollup; computing it client-side.

- **Severity** `[candidate]` — The meaning an Onboarding Evaluator assigns to a Check's outcome on one of the two
  independent axes a `CheckResult` states, `submitObs` and `acceptObs` (ADR-00024): `ADVISORY` (shown, blocks neither
  axis), `BLOCKS` (blocks the axis it is stated on; on `acceptObs` the admin may explicitly **override** it with a
  mandatory reason, honoured exactly when `acceptObs == BLOCKS` and `BLOCKS <= approvalOverrideCeiling()`),
  `BLOCKS_TECHNICAL` (blocks the axis it is stated on; **never** overridable, regardless of the country's override
  ceiling — e.g. identifier already held by an active Participant). Severity is **fully country-assigned** — the same
  Check may be mandatory in one country and advisory in another (COMP-20 landprofiel). Deciding against checks is
  recorded in the audit log. For the reference association, `approvalOverrideCeiling` is `BLOCKS` (allowing an admin to override blocking checks),
  whereas technical blocks (`BLOCKS_TECHNICAL`) can never be overruled under any circumstances. _Avoid_: a Check pinning
  its own severity floor; the retired `BLOCKS_SUBMIT`/`BLOCKS_APPROVAL_HARD`/`BLOCKS_APPROVAL` hierarchy and the "override
  applies only to exactly `BLOCKS_APPROVAL`" invariant (superseded by the two-axis model, COMP-923/ADR-00024).

- **Bulk import** `[candidate]` — An **association admin** creating many Onboarding Requests at once by uploading one
  `.xlsx` spreadsheet (the *ASR import template*), **one row → one Onboarding Request** (ADR-00025). The admin acts
  *namens de aanvrager*, so — unlike self-service **Intake** — it **has an Actor**: the admin's
  `sub` is stamped as `createdBy`, while `applicantUserId` still points at the provisioned applicant account. The gate
  is **intake-grade validation** — exactly the rules a row would face as a self-service Intake (mapping, form
  validation, no-active-participant), with the duplicate-open-identifier **warning** (COMP-15)
  staying a warning; the **Onboarding Evaluator is not consulted** at import. It is **all-or-nothing on bad data**: any
  invalid row → **nothing is persisted**
  and the upload fails with one RFC 9457 problem listing each bad row and column — repair happens in the spreadsheet and
  re-upload, never on persisted rows. A fully valid file commits **in one transaction**, with Keycloak accounts
  provisioned inside it (compensated and rolled back on failure) and **all mail strictly after commit**. Validation
  answers the upload synchronously; the commit runs as a **Background Task**, so a successful upload response means
  *accepted*, and the task's outcome — not the response — says whether the rows were created. After commit a bulk row
  behaves like a self-service Intake, with one difference:
  an unclaimed account is mailed an invitation linking into the access-code claim step, because an invited applicant
  never asked for the register and has no browser session to claim it in (see **Applicant account provisioning**). A
  spreadsheet carries many identifier columns but a request holds a **single** [Identifier URI]: import picks one by precedence (KvK→KBO→German HRB) and
  derives **Intake Country** from that matched scheme. The formerly planned distinct-workflow concepts — `source`, `batchId`, **Invitation** (withheld
  admin-sent mail), persisted failed rows for admin repair — are **retired** (ADR-00025 superseding the first association's distinct-workflow ADR; revivable
  from git). _Avoid_: per-row best-effort import (bad rows dropped, good rows created); gating bulk on the Evaluator;
  "one row → many requests" (it is 1:1); a withheld or admin-triggered invitation mail.

- **Background Task** `[candidate]` — Work an admin started that outlives the HTTP request that started it, recorded
  with its **owner** (the starting admin), its **kind**, when it started, when it finished and its **outcome** — what
  happened, named by a key the portal puts into words, never display text from the service. Only the owner sees it. A
  task is never resumed: one cut off by a restart stays unfinished, and once it is unfinished longer than the
  **stale-after** window it reads as **failed for unknown reasons** — a reading, never a recorded verdict.
  **Bulk import**'s commit is the only kind today. _Avoid_: "async task" (taken by Evaluator families and invite
  dispatch), "job" (Quarkus Scheduler, CI); auto-closing or retrying a lost task.

- **Applicant account provisioning** `[candidate]` — On intake submission, asr-service **ensures** (reuse-or-create,
  keyed by the applicant's email) a Keycloak account for the applicant and stores its `sub` in the request's
  `applicantUserId`. An account is **unclaimed** while it is newly created, or reused but never given a password
  (TDR-CORE-0110). Every unclaimed account is **claimed** by entering an **emailed access code** (a one-time code) and
  setting a first password; who started the intake decides only how the applicant reaches that step (TDR-CORE-0072,
  TDR-CORE-0076). A self-service applicant reaches it in the same browser tab, straight after submitting. An **invited
  applicant** — one whose request an admin created on their behalf (**Bulk import**, or a single admin-created request)
  — has no browser session, so they are first mailed an **invitation** with a link into the same access-code step, and
  then receive the access code as a second mail. The Keycloak `sub` — never the email — is the stable request↔account link; email is a mutable login alias. The applicant's
  **Applicant Locale** is captured during intake and stored on the Keycloak account to ensure system emails (invites,
  updates) are sent in the correct language. _Avoid_: "register the applicant" (implies a self-service form step;
  provisioning is a server-side side-effect of an anonymous submission); "activation mail" or "set-password mail" for
  either path (the password is set after the access code, never from a mailed link); "bulk-uploaded user", "bulk
  user" or "requestor" for an invited applicant (`requestor` is the Keycloak role the account is granted, not the
  person).

- **Claimed account** `[candidate]` — An applicant account whose holder has set a password or linked an identity
  provider (e.g. eHerkenning); until then it is **unclaimed**, even when it already existed before this intake. The
  anonymous intake confirmation discloses the
  account's `sub` only for an unclaimed account: the one bit "this email has a claimed account" is an accepted
  disclosure, the account's identity is not. An anonymous intake or an admin bulk-import row against a claimed account's
  email is stored as **awaiting holder confirmation** and the holder is mailed "Confirm this application" (a bulk row
  gets no invitation); an unclaimed account's intake or bulk row is never held back. _Avoid_: "existing account"
  (ambiguous between existing and claimed).

- **Linked identity provider** `[candidate]` — An external identity provider (e.g. eHerkenning) linked to the
  applicant's **account**, so the holder can log in through it. It belongs to the account, not to any onboarding
  request: editing, replacing or withdrawing a request's identifiers leaves it in place. Distinct from the
  eHerkenning step-up **Evidence** on a request, which attests one identifier and goes when that identifier is
  replaced. _Avoid_: "linked eHerkenning profile" for the step-up Evidence; "the request's eHerkenning link".

- **Applicant Locale** `[candidate]` — The preferred language and region of the applicant, captured during **Intake**
  (TDR-CORE-0110, TDR-CORE-0035). Stored as an IETF BCP 47 language tag (e.g., `en-GB`, `nl-NL`, `de-DE`). It is propagated from
  the frontend to the Keycloak user profile's `locale` attribute during account provisioning, allowing Keycloak to send
  localized emails. _Avoid_: "user language" (be specific:
  it's the _Applicant Locale_).

- **Locale** `[candidate]` — The preferred language and region of a **User**, synchronized between the portal frontend
  and the Keycloak user profile's `locale`
  attribute (TDR-CORE-0037). It defaults to the **Applicant Locale** set during intake but can be updated by the user in the
  portal UI. Ensures a consistent localized experience across sessions and localized system emails. _Avoid_: "language"
  (too narrow — locale includes region and formatting preferences).

- **Lifecycle verb** `[candidate]` — A named, guarded move of an Onboarding Request between two **Onboarding Request Status** values; the only way `status` changes. The set: **activate** (Created→InProgress, the applicant's own first authenticated `/mine` read, idempotent — the one verb a read performs, COMP-410), **submit** (Created|InProgress|SentBack→NeedsReview, requestor, owner- and enrichment-guarded — the participant-portal Step-3 "agree T&C + submit"; stamps `submittedAt`, COMP-252), **sendBack** (NeedsReview→SentBack, admin), **resubmit** (SentBack→NeedsReview, requestor — the "I'm done, look again" move, sharing that edge with **submit** but keeping its own audit meaning), **approve** (NeedsReview→Approved, admin, guarded by the **Evaluation** — no failing Check at approval-blocking Severity, except explicit admin **override** of overridable ones), **reject** (NeedsReview→Declined, admin decision, has Actor — the **hard** reject: a re-application is meant to raise an evaluator warning), **archive** (Created|InProgress|SentBack|NeedsReview→Archived, admin decision, open from every open status — the **soft** counterpart of reject: this applicant will not onboard now but may simply re-apply, and **Archived** is an end-state with no verb out of it, so there is no *unarchive*; COMP-572), **expire** (Created|InProgress|SentBack→Declined, system, no Actor, clock-guarded), **supersede** (any open state→Declined, admin, note required — an **Admission** elsewhere took the identifier this request named; COMP-379/ADR-00031), **cancel** (Created|InProgress|SentBack|NeedsReview→Cancelled, requestor, owner-guarded — the applicant withdrawing their own request; never reachable from an admin-facing endpoint, and **Cancelled** is an end-state, so a fresh intake for the same identifier succeeds afterwards). Creation into **Created** is **Intake**, not a verb (ADR-00012 Amendment 1). Note that **approve** also **admits**: inside the same transaction it creates the Participant and supersedes every rival open request. Submitting lands the request in review directly: there is no separate admin claim step (COMP-410 retired **startReview**). The signatory-verification wait an applicant cannot complete alone is Milestone 2's, state and edges together. _Avoid_: "submit" for creation (intake creates a pre-review Created request; submit is the applicant's explicit queue entry); folding expiry into reject (different mover, different guard); reusing **expire** for supersession (different reason, different audit trail); treating **archive** as a queue-tidying marker that any status may carry (it was one until COMP-572, and archiving an **Approved** request would erase the **Admission** it records).

- **Enrichment** `[candidate]` — The requestor adding/correcting non-status data (documents, address, country-specific
  proof) on their own Onboarding Request via the authenticated edit page. A data update **distinct from a Lifecycle
  verb** — it does not change `status`; the requestor ends an editing round with **resubmit**. Guarded by
  requestor-editable states (Created, InProgress, SentBack). The home of post-intake country-flow divergence (NL
  eHerkenning step-up, DE document upload) — _not_ intake-DTO variation. Editable fields are the applicant-supplied ones
  (legal name, applicant name, address), plus the business register identifier while the request is still Created or
  InProgress (the company's register identity — no longer a unique key; an identifier another open request holds is
  allowed, at intake and on edit alike, since COMP-15 and COMP-2469; **Supersession** settles it at admission).
  `applicantEmail` (login alias), `intakeCountry` and `status` are read-only. _Avoid_: treating each field save as a
  transition; refusing an identifier edit because another open request holds it; the requestor editing the email.
  Note: this is the **requestor's manual** data update; the **system's automatic** derivation of admission data is a distinct concern carried by the **Enricher** / **Enrichment Run** (ADR-00026).

- **Applicant Evidence Visibility** `[candidate]` — While an Onboarding Request is in **NeedsReview** (or any terminal
  state), the applicant portal shows no evaluation feedback, failure flags, or replacement actions (the reviewer
  evaluates; the applicant waits). Amber document flags ("Needs replacing" / "Moet worden vervangen") and the Replace
  affordance are gated strictly to **SentBack** (where an admin has reviewed and requested changes). Automated checks
  (such as a rejected RegisterExtract from a KvK lookup) remain internal review signals until an admin explicitly acts.
  _Avoid_: leaking automated check failures or re-upload buttons to the applicant while a request is in review.

- **Enricher** `[candidate]` — The **assembled**, country-resolved SPI (`OnboardingEnricher`, ADR-00026, reshaped by
  ADR-00030) that **automatically derives** additional admission data for an Onboarding Request. A concrete enricher is
  one per (country × **Trigger Family**) — e.g. `<Association>NlSubmissionEnricher`,
  `<Association>BeReviewEnricher` — composing an ordered `List<`**Enrichment Step**`>`, exactly as a country **Evaluator**
  composes a `List<OnboardingRequirement>`. Discovered via CDI and resolved by **Intake Country** (the ADR-00014
  `supports()` idiom). **Never** called from the pure `getAttributeRequirements()` — it is invoked only by the
  transitions/service-layer orchestrator on a lifecycle trigger, so a checklist read never fires one. Its output
  persists as **Evidence** (`source = Automatic`), never at the Evaluator. Distinct from **Enrichment** (the
  *requestor's manual* update — a naming overlap, different actor)
  and from a **Claim Verification Provider** (which *attests an existing* value; an Enricher *derives an absent* one).
  _Avoid_: calling `enrich()` from `getAttributeRequirements()`; conflating automatic enrichment with the requestor's
  manual Enrichment.

- **Enrichment Step** `[candidate]` — The **atomic** enrich operation (`EnrichmentStep`, ADR-00030) an assembled
  **Enricher** composes: `getName()` plus
  `enrich(EnrichmentView) → EnrichmentResult` (and a default bounded overload
  `enrich(view, Duration timeout)` the fixpoint loop calls — sync steps ignore it, ADR-00030 ruling 4), and nothing
  else. It declares **no** `supports()` and **no** cost — country resolution and the **Trigger Family** live on the
  assembled enricher above it. Multi-country steps (GLEIF, VIES) are **shared** step beans composed into each supporting
  country's assembled enricher. An **external** step consults input-level idempotence
  on the read-only `EnrichmentView` it is handed (`view.hasOutputFrom(outputType, input)` /
  `view.hasDerivedIdentifierUnder(scheme)`) over the **persisted facts** before calling out, so only newly-appeared
  inputs spend a call and the fixpoint converges. A register step can emit `RegisterFacts`: `entryFound()` is true
  when `absence` is null; `NOT_FOUND` means no entry under the identifier, while `REJECTED_AS_INVALID` means the
  register refused the identifier as invalid. Both are negative answers, not failed lookups. For example, the downstream
  KvK step maps HTTP 404 to `notFound` and HTTP 400 to `rejectedAsInvalid`; see
  [TDR-MARKETPLACE-0065](../../../../bdi-marketplace/docs/arc42/09-decisions/tdr/TDR-MARKETPLACE-0065-kvk-bad-request-mapped-to-negative-evidence.md)
  for its original negative-evidence decision, which used `notFound` for 400. _Avoid_:
  putting `supports()` or a when-to-run policy on a step; making a step a standalone CDI-resolved enricher; re-emitting
  an append-only fact every pass (use `hasOutputFrom`).

- **Trigger Family** `[candidate]` — The resolution axis that **replaced the old cost tiers** (ADR-00030 ruling 1):
  `SubmissionEnricher` (fires **submit → draft**, the old FREE work) and `ReviewEnricher` (fires **review-start**, the
  old EXTERNAL work), both extending `OnboardingEnricher`. An **Enrichment Run** resolves the single enricher of the
  triggered family that `supports()` the country, **first-match** (the ADR-00014/00024 idiom). Sync-vs-async is **not**
  a family/SPI property — it is a loop concern (ADR-00030 ruling 4). _Avoid_: reintroducing a `FREE`/`EXTERNAL` cost
  enum; letting a step choose its family; treating Bulk as a third family (COMP-273: it is not).

- **Enrichment Run** `[candidate]` — One orchestrated execution of the assembled enricher (s) a lifecycle trigger
  resolves, run as a **synchronous fixpoint loop** since ADR-00030 ruling 4 (COMP-282): it repeats full sequential
  passes over the resolved enrichers' steps and **terminates on the first pass that produces no new facts** — a later
  pass sees the facts the previous one recorded, and re-derived values are dropped (by input-level idempotence in the
  step, or the B3 idempotent-drop guard), so a converged pass records nothing and stops (a `MAX_PASSES` cap bounds a
  pathological producer). It **no longer** brackets evaluate → enrich → evaluate:
  termination is bounded by **facts**, never by the Evaluator (the run has no `evaluations` dependency), and the
  enrichNow REST **EvaluationDelta** is computed at the **service call-site** around the whole run. Each enricher call
  is handed a per-call **timeout** (`asr.enrichment.step-timeout`, default 30s): sync enrichers ignore it, an enricher
  that bounds an async wait caps it and returns a **timed-out** result — a *no-change* verdict that produces nothing,
  does not block termination, and is retried next pass. The **Submission** family fires **synchronously on submit +
  resubmit**; the **Review** family fires **asynchronously after the submit transaction commits** (COMP-410 moved that
  fire off the retired `startReview`) — its fixpoint runs to a fixed point and fires no further event, so an async
  result **lands once, no loop re-entry**, a cascade waiting for the next trigger; the MANUAL "Enrich now" trigger runs
  **both** families. Every run persists an `EnrichmentRunRecord` (trigger, per-enricher outcome — OK / FAILED /
  NOTHING_TO_RUN / TIMED_OUT — blocked writes); its data outputs are **Evidence**. _Avoid_: treating a run as a
  **Lifecycle verb** (it changes data, not
  `status`); consulting the Evaluator for termination; re-entering the loop on an async completion.

- **Guard (GuardEvaluator)** `[candidate]` — A first-class guard on the enrichment write path (COMP-19 "verplichte
  guards", ADR-00030 ruling 2): it **vets the PROPOSED Enrichment Facts before any are written** and returns the
  **survivors** — allow (all), block (none), or filter (a subset). Assembled and **country-resolved** exactly like an
  **Evaluator**: a concrete guard composes an ordered list of atomic **guard steps**, resolved by **Intake Country**
  (`supports()` first-match). The **B3 verified-identifier write-guard** (TDR-CORE-0113) is now one such guard step —
  extracted out of the writer, which is degraded to a plain, non-judging pen the core hands in **after** the guard — so
  the write-guard is enforced **once, structurally**, before any write. Item 5's
  "one-identifier-value-per-company" narrowing of a convert-all output is another guard step, not enricher logic.
  Reshapes (does not reverse) ADR-00026's single write-gatekeeper and ADR-00029's guard-in-the-writer. A guard filters
  **output**; a redundant external **call** is prevented by input-level idempotence (a loop concern), not the guard.
  _Avoid_: putting the admission rule inside an enricher; a second B3 enforcement path in the writer; calling the writer
  "guarded" (it no longer judges).

- **Enricher-owned `apply` write-back** `[candidate]` — The write-back seam since ADR-00030 ruling 3, reshaped by
  COMP-291 (build COMP-292): an **EnrichmentResult** carries its facts **and the `wasTimedOut` flag only** — write-back
  is a method on the enricher,
  `apply(survivors, request)`. The **Enrichment Run** wires the triple `result =
  enrich(view)` (the `EnrichmentView`, rebuilt after a step writes) → `survivors = guard.vet(GuardView.of(request), result)` →
  `enricher.apply(survivors, request)`, so `apply` sees only the guard's survivors and the B3 write-guard still runs exactly once before any
  persistence. An enricher writes only the kinds *its own* steps emit (a foreign kind is a programming error, never
  silently ignored), using two writers it **owns as members** (no shared base class between country variants): the plain
  **EvidenceWriter**, re-typed onto the generic `AttributeWithEvidence`
  (`appendEvidence(AttributeWithEvidence on, NewEvidence)`, append-only, non-judging), and a **new-fact writer over
  `OnboardingRequest`** that attaches/overwrites derived identifiers with ADR-00026 trust inheritance and resolves an
  existing identifier to append onto. This **retired** the earlier `FactRecorder` *recorder-in-result* indirection and
  the per-kind recorders (`DerivedIdentifierRecorder`, `RegisterFactsRecorder`, `VatValidityRecorder`); the NL/BE review
  enrichers' `apply` internalise the register-extract archival those did. Openness is unchanged: an association persists
  its own custom facts in its own `apply`, from its own module; the core holds **no** fact-kind registry. _Avoid_: a
  central kind→recorder registry; a `FactRecorder` type or recorder-in-result phrasing; an
  `instanceof`-and-silently-ignore dispatch over foreign kinds; handing the writer
  `EvidenceService` or a repository past the guard.

- **Applicant / Requestor** `[candidate]` — The **same human identity** across two phases of one onboarding request,
  linked by one Keycloak `sub` (`applicantUserId`). **Applicant** is the unauthenticated submitter at _Intake_;
  **Requestor** is that same person once authenticated, editing/`resubmit`-ting via the edit page. Two phase-names, one
  person — not two parties. _Avoid_: treating applicant and requestor as different actors, or re-spelling as
  "requester". One `applicantUserId` (`sub`) owns **0..N** Onboarding Requests, not one: the open-request check is keyed
  by **Identifier URI**, not by applicant, so the same requestor can carry several open requests (one per company). The
  requestor-scoped listing of *all their own* requests is "my requests".

- **Admin-side verification** `[candidate]` — A future admin step distinct from requestor **Enrichment**: the admin
  *accepts* manually-checked proof and assigns trust/credibility level (notably the DE case, where some proofs cannot be
  electronically validated). The requestor **supplies** proof (Enrichment); the admin **accepts** it (verification) —
  different actor, different concept. Not built yet (placeholder controls on the admin review screen). _Avoid_: calling
  this "enrichment" (that is the requestor's data update, not the admin's acceptance).

## Documents

- **Document** `[candidate]` — A stored, MIME-typed file (mostly PDF) with its own identity (UUID), upload metadata, and
  an optional **expiry**, uploaded by an authenticated actor. The Document service is **general and standalone** — it is
  **not** an onboarding concept and **knows nothing about who references it**. Documents may validate a business entity
  (a registry extract proving a KvK number, a periodic re-validation upload), accept a contract, or validate **nothing**
  (pure storage). The **referrer holds the link** (a referring entity carries the `document_id`); the Document carries
  no owner/back-reference and no identifier link. _Avoid_: binding Document to Onboarding Request, Participant, or
  Identifier in its own schema; using "blob" for the domain concept (the Document *has* bytes via the object-storage
  seam, it is not "a blob"). Each Document carries a **Document Type**, and whether expiry applies is governed per type
  (see _Document Type_). Consumers such as the onboarding **Attribute** (a planned ObR field, still fuzzy — out of scope
  here) reference Documents by id. **Expiry = business-validity**: the date the *proof* is valid until (drives periodic
  re-validation — e.g. KvK re-check every _n_ months). Past it the Document still exists and stays readable; expiry is a
  queryable fact, never a storage trigger — **no auto-delete** (explicit deletion is a much-later, separate concern).
  The service owns no expiry *behavior* (reminders, forced re-upload, invalidation) — that is the referrer's job,
  consistent with the decoupling. **Write-once** (house append-only philosophy, cf. _Verified Claim Set_): bytes and intrinsic
  metadata (`content_type`, `file_name`, `size_bytes`) are set at creation and never updated; a correction or
  re-validation is a *new* Document the referrer re-points to. The **only** mutations are **admin corrections of
  `expiry_date` and `document_type`**
  (people mis-file) and the `is_deleted` soft-delete flag. No content replacement, no version chain — supersession is
  the referrer swapping which `document_id` it points at.

- **Document Type** `[candidate]` — The *business kind* of a **Document** (e.g. registry extract, power-of-attorney, ID
  proof) — **not** its MIME type, which is a separate technical field. Stored in a database-driven taxonomy (`document_type`
  table / `DocumentType` entity, TDR-CORE-0102), with well-known codes published in `DocumentTypes.java`. Each type carries its own **expiry policy**:
  one of `FORBIDDEN` / `OPTIONAL` / `REQUIRED`, deciding whether an expiry date may, may not, or must accompany an
  upload of that type. _Avoid_: conflating Document Type (what the document *is*) with MIME type (the byte format).
  Accepted MIME types are a **configurable allow-list** (default `application/pdf`,
  `image/png`, `image/jpeg`); rejected off-list at store time. Size cap is **per-MIME-type** (a config map, not one
  global ceiling), enforced in
  `DocumentService`.

- **Object storage (storage seam)** `[candidate]` — The pluggable provider, SPI **`ObjectStorageProvider`**, that owns a
  **Document**'s raw bytes (mirrors the onboarding / claim-verification provider seams). Core defines the interface; the
  first implementation stores bytes in Postgres, a later one may target an object store (MinIO/S3) **without** touching
  Document identity, metadata, or references. Contract is **streaming** (`InputStream` in/out, never `byte[]`, so a
  future S3 impl never buffers whole files in heap) and **keyed by the Document's own UUID** — no opaque locator column.
  The seam owns *bytes only*; all metadata (filename, MIME type, Document Type, expiry, refs) always lives in core
  Postgres regardless of backend. Access is **always API-mediated** — no direct download, no presigned/direct object
  URLs ever (so the contract needs no presigned-URL operation). Read authority:
  the uploader (`created_by`) and `association-admin` for certain, with an extension point for a future
  organization-scoped `OrgAdminRole`. **Forward constraint**:
  user-provided content may later need to be served from a separate origin/subdomain (untrusted-content isolation
  against XSS/same-origin attacks), so the eventual download handler must stay cleanly separable from the main API.
  _Avoid_: calling the Document itself a "blob"; object storage is the byte mechanism beneath it.

## Claim verification (eHerkenning / Interactive Step-up Bounded Context)

- **Claim Verification Provider (Interactive Evidence Verification Provider)** `[candidate]` — A pluggable source that,
  given a subject (an **Onboarding Request**'s identifier + applicant), performs an interactive step-up and returns a
  broker-specific set of claims (e.g. `EHerkenningClaims`). Confined to the **eHerkenning / external identity broker bounded context**
  (and future interactive eID/wallet step-ups); non-interactive lookups (KvK, VIES, KBO) are handled by the **Enrichment SPI** instead.
  A *marketplace SPI* (`InteractiveEvidenceVerificationProvider`), mirroring the onboarding provider SPI: core-defined
  interface, marketplace/association implementations (e.g. `EHerkenningClaimVerificationProvider`). Distinct from **Admin-side
  verification** (a human admin accepting proof). _Avoid_: "validator" (overloaded with syntactic intake validation), "KYC
  service" (narrower); assuming non-interactive registers use this seam (they use Enrichment).

- **Verified Claim Set (eHerkenning Claims / Assertion)** `[candidate]` — The inbound carrier of claims from an interactive
  broker login (such as an eHerkenning SAML/OIDC assertion translated to `EHerkenningClaims`). Relevant **strictly within the
  eHerkenning / external IdP bounded context** as the transient inbound payload, **not** as a first-class core domain entity.
  Each claim carries its own **Validation Source** (e.g. `eherkenning`) and an **assurance level** (e.g. eHerkenning LoA).
  Once ingested by core, the step-up result is recorded as **Evidence** (type `EHerkenning`) and mapped to target **Attribute**s
  via **Attestation**s (e.g. `identity`, `signatory`) per ADR-00032. The raw set's shape varies by broker/origin (e.g. native NL
  KvK + representation flag vs. foreign eIDAS legal/representative names). _Avoid_: treating "Verified Claim Set" as a core ASR domain
  entity; modelling it as a flat fixed-field DTO.

- **Attestation** `[candidate]` — The n:m link between one **Evidence** and one **Attribute**, attesting one
  **Attestation Type** for that attribute (ADR-00032; the `Attestation` entity, one `attestation` row naming exactly
  one Legal Entity Identifier or Onboarding Decision Attribute, TDR-CORE-0069). A *mandate* Document Evidence
  attests `signatory` to the Onboarding Decision Attribute *Terms & conditions signed* and never `identity`: no document
  is proof of the contact person's identity (ADR-00032 §3); a KvK **Register Extract** attests `present` and `active`
  to the KvK Legal Entity Identifier; a register extract the applicant uploads as a PDF (`RegisterExtractDocument`,
  admitted in BE only) attests only `present` to the KBO Legal Entity Identifier.
  Has **no status of its own** — it counts as its evidence's status: accepting the evidence accepts all its
  attestations, rejecting it withdraws their support (never rejects the attribute), and one claim is taken back by
  removing its attestation (a clipped address on an extract whose KvK attestations stand). Checks read attestations, never evidence types directly. A persisted eHerkenning **Verified Claim Set** is
  **Evidence** of type `EHerkenning` (attesting `signatory` to *Terms & conditions signed*, and `identity` to *Identity of the contact person* only when the acting person's name matches the contact person — the step-up claims carry no name, so none does yet), not an Attestation of its own.
  _Avoid_: the pre-ADR-00032 sense "persisted Verified Claim Set" (its writers are the `*EvidencePersister`
  classes); adding a nullable attribute FK on `Evidence` instead of an attestation.

- **Attestation Type** `[candidate]` — What an **Attestation** asserts about its attribute (`signatory`,
  `identity`, `present`, `active`, …). Each predefined **Evidence** type declares the attestation types it makes,
  configured per association and country (ADR-00032). _Avoid_: confusing it with the evidence `type` (`mandate`,
  `RegisterExtract`), which names the artefact, not the claim.

- **Attribute** `[candidate]` — A validated property of an organization used in **daily operations** (e.g. verified
  legal entity identifiers inserted into access tokens, authorization claims, participant directory lookups) without
  ongoing dependency on raw evidence artefacts. Realised in code as `AttributeWithEvidence` — it carries
  **Evidence** (via **Attestation**s) and a `Status` (Pending / Verified / Rejected) governed by its own isolated
  lifecycle. Transitions are strictly decoupled from evidence mutations: in the reference association, decided by the **Association Admin**;
  in other associations, decided by configured **business rules**. Per TDR-CORE-0053 (Proposed) the **bare word is pinned to
  this concept** and an `attribute` module owns it as an entity in its own right — never the **Participant** or the
  **Onboarding Request**, each of which merely *composes* the attributes that fit its use case. _Avoid_: using the
  unqualified word for any of the four qualified senses — **Profile Attribute**, **Boolean Attribute Id**, **Attribute
  Requirement**, **Onboarding Decision Attribute** — which must *always* appear qualified; saying that a Participant or
  a request "owns" an attribute.

- **Attribute Lifecycle** `[candidate]` — The single authority on **Attribute** status state-machine transitions
  (`Pending → Verified | Rejected`, manual transitions, and revisable admin decision answers; replacing the retired
  `AttributeTrust` per ADR-00032). Decoupled from **DerivedIdentifierPolicy** (which governs derivation trust
  inheritance and overwrite protection rules). Lives in the `attribute` module (root seam, COMP-1047, per TDR-CORE-0053).
  _Avoid_: mutating an attribute status anywhere else; confusing evidence lifecycle transitions with attribute
  lifecycle transitions.

- **Legal Entity Identifier** — One claimed business register identifier of a **Legal Entity** — KvK, KBO/BCE, EUID — held as an **Attribute**, so carrying **Evidence** and a validation verdict, with its value stored as an `IdentifierUri` (arc42 glossary *Legal Entity Identifier*; ADR-00011, TDR-CORE-0002, TDR-CORE-0053). **Not the GLEIF LEI**: the arc42 glossary defines that 20-character code separately, as *LEI (GLEIF Legal Entity Identifier)*, and the bare phrase always means the business register identifier. _Avoid_: reading it as an LEI; treating the row as owned by the Participant or the Onboarding Request that composes it.

- **Evidence** — A persisted record of a verification/check result against an **Attribute** (a KvK/LEI/VAT check, DNS or e-mail proof, an eHerkenning step-up outcome, an onboarding approval, a supporting Document). Owned by the **attribute module** (`org.bdinetwork.asr.attribute`, ADR-00022, TDR-CORE-0006, TDR-CORE-0053, COMP-1047 — the evidence module it used to be carved into on its own has dissolved into `attribute`, which now also holds the attribute types it backs, `LegalEntityIdentifier` and `OnboardingDecisionAttribute`): its `EvidenceService` seam takes **already-resolved context** — `record(LegalEntityIdentifier, …)`, `listEvidence(LegalEntityIdentifier)` — and performs **no** ownership/authorization (the caller resolves that; see _Actor_ and the caller-resolves-ownership rule). Carries a `type`, a `source` (Automatic / ByParticipant / ByAdmin) and a validation `status` (Pending / Approved / Rejected / Expired) driven by a guarded evidence lifecycle. Per ADR-00032 evidence is typed and predefined per association and country, and supports attributes n:m through **Attestation**s — `evidence` itself references no attribute; accepting it accepts its attestations. _Avoid_: reaching evidence persistence directly from another module (go through the seam); conflating "evidence" the entity with the raw **Document** it may reference (the Document is bytes+metadata; the Evidence is the check that used it).

- **Control evidence** `[candidate]` — The subset of **Evidence** that answers "did the automated control verification
  pass for this request?" (ADR-00014) — chiefly the eHerkenning step-up outcome. Surfaced on the back-office review
  screen as an
  `EvidenceDetailsResp` summary distilled to **type / matched / flagged / assurance / when / details**:
  `matched=true` is a positive control result and `flagged=true` marks a mismatch failure needing admin attention
  (fraud/mistake guard). Absence is carried by the *enclosing response*, not by the summary: a request with no control
  evidence yet omits `evidenceDetails` entirely, and a summary that is present always carries real values. Resolved per
  request by the evidence seam (`evidenceDetailsFor(requestId)`, or `latestControlEvidence(ids)` in bulk for the list
  view, which simply has no entry for a request without evidence). Distinct from generic **Evidence**: control
  evidence is the *review-facing verdict view*, not every stored check. _Avoid_: treating a `flagged`
  result as merely "not matched" (it is an active admin-attention signal, not silence); reading the summary as live
  truth (it reflects the latest recorded evidence, which can go stale — cf. _Verified Claim Set_).

- **Actor** `[candidate]` — The authenticated identity that performed an action on a record: a human user or an M2M
  service account, identified by its Keycloak user UUID (the token's `sub` claim, per ADR-00003 Keycloak owns identity).
  Only **truly anonymous public actions** (e.g. Intake) have **no**
  Actor — recorded as absent, not as a sentinel. **Scheduled/automated mutations run under a service-account Actor** (a
  real KC `sub`), not as absent: e.g. the onboarding stale-expiry sweep rejects under the expiry service account, so the
  audit answers "who" with an identity rather than "nobody". Consequence: every Onboarding **Lifecycle verb** carries a
  real, non-null Actor; only Intake is actor-less. Recorded both on the record itself (creator / last modifier) and on
  audit records (performer). Note: Intake provisioning a Keycloak account (TDR-CORE-0110) does **not** give the intake step
  an Actor — the account is created *as a result of* an anonymous action; the action stays actor-less. _Avoid_:
  "Principal" (glossary: the party taking billing responsibility for another's data access — unrelated); usernames or
  display names as actor identifiers (not stable, not unique).

- **Audit Record** `[candidate]` — One append-only row (`audit_record`) capturing a single change to a domain entity:
  the **entity type** and **entity key** it concerns, the **action** (`Added` / `Modified` / `Deleted` / `Suspended` /
  `Unsuspended` / `Viewed`), the **Actor** who performed it (`performed_by`, absent only for anonymous Intake) and the
  role they acted in, a `created_at` timestamp, an **Audit Reason** where one was given, and an **Audit Payload**
  describing what changed (TDR-CORE-0080). Written once, never updated or deleted; the history of an entity is the *set* of
  its records, retrieved by query (indexed on
  `(entity_type, entity_key)` and `created_at`), and read forensically by an administrator. _Avoid_: "audit log"
  (implies an ordered append-stream; this is a queryable set of independent records, not a log); reusing a record or
  editing it in place (a correction is a *new* record, mirroring the write-once rule for a persisted **Verified Claim Set**).

- **Audit Reason** `[candidate]` — The actor's own statement of *why* they performed an audited action, held on the
  **audit record** itself. Required for lifecycle decisions — suspend, unsuspend, archive, and onboarding decisions —
  and optional otherwise. A change that is the consequence of another decision carries the reason that explains it:
  a System suspended because its Participant was carries that suspension's reason, and a request superseded because
  its identifier was admitted elsewhere carries the system's stated cause. _Avoid_: "note" (the onboarding payload's older name for the same thing); "motivation" (the
  separate justification an admin gives when reactivating a Participant — a payload detail, not the reason).

- **Audit Payload** `[candidate]` — The free-form JSON body of an **audit record**
  (`audit_record.payload`, `JsonNode`): a *point-in-time snapshot* of what changed. A `Modified` record for a field
  edit uses a per-field diff (`{<field>: {from, to}}`, TDR-CORE-0080); any other record carries the writer's own shape, such
  as a full **representation** of the entity, modelled on Keycloak's admin-event "include representation". Not the
  carrier of the **Audit Reason**. Written once, read only by generic renderers (a change-history view pretty-prints the JSON
  tree; nothing rehydrates it into the original class). Serialized by the application default `ObjectMapper` (ISO-8601
  dates), so all payloads share one date format (TDR-CORE-0005). _Avoid_: "memento" (implies a typed round-trip back into the
  originating object — audit payloads are never restored, only displayed); storing a Java class hint for typed
  deserialization (couples the append-only table to code that gets renamed; typed reads, if ever needed, use a
  reader-owned versioned DTO dispatched on `entityType`/`action`).

## Error Handling `[candidate]`

- **ProblemDetailProvider** `[candidate]` — A shared interface that domain exceptions implement to provide the metadata
  needed for an RFC 9457 Problem Detail response (TDR-CORE-0045). It allows the **GlobalExceptionMapper** to remain generic
  and decoupled from individual domain modules. Each implementation provides a status code, a URN (often derived from
  the class name), and optional field-level **ViolationError** details.

- **ViolationError** `[candidate]` — A lightweight triple of `(field, message, key)` used to describe a specific
  failure mode, typically a field-level validation error. It is the shared vocabulary for structured errors between the
  domain and the REST layer.

- **Failures** `[candidate]` — A central utility class in `org.bdinetwork.asr.error` for standardized creation of domain
  failures, RFC 9457 URNs, and **ViolationError** details (TDR-CORE-0045). It provides helpers to derive URNs from exception
  class names and map business-rule results (like **CheckResult**) to the shared error model.

## Portal frontend

- **Portal BFF** `[candidate]` — The Backend-for-Frontend Quarkus runtime module (`bdi-portal-bff`, ADR-00028, ADR-00033) that acts as the confidential OIDC client, manages encrypted session cookies, enforces CSRF and security headers (TDR-CORE-0044), and reverse-proxies `/api/*` requests to `asr-service`. Distributed as a single reusable Jandex-indexed Maven JAR from `bdi-core` and packaged with the Vue frontend via Quinoa into a single container image.

- **Admin portal** `[candidate]` — The back-office deployable (`asr-admin-portal`) where an association administrator
  (role `association-admin`) reviews and decides **Onboarding Requests**: queue, request detail, lifecycle verbs,
  evidence verdicts, bulk upload. Signs in against the **Admin Realm** only (ADR-00033). _Avoid_:
  "backend" for this surface (it is a frontend; the backend is `asr-service`).

- **Participant portal** `[candidate]` — The applicant/participant self-service deployable (`asr-participant-portal`):
  public intake, the applicant's own requests (edit, resubmit, eHerkenning step-up; role `requestor`), and the
  participant's profile and systems. Signs in against the **Participant Realm** (ADR-00033). _Avoid_: "member portal"
  (the earlier name, from the single-app model), "user portal" (Users are the humans; the surface serves
  applicants/participants).

- **Admin Realm** `[candidate]` — The Keycloak realm `asr-admin`, holding association staff only. A person who is both
  an administrator and a participant representative has one account here and a separate one in the **Participant
  Realm**; there is no SSO between the two (ADR-00033). _Avoid_: granting `association-admin` in the Participant Realm
  (`asr-service` refuses admin authority from any other issuer).

- **Participant Realm** `[candidate]` — The Keycloak realm `asr-participant` (ADR-00033), holding
  applicants, participant representatives, the Keycloak Organizations and the eHerkenning broker. _Avoid_: "the realm"
  now that there are two.

- **Public intake** `[candidate]` — The anonymous join wizard (country-specific intake forms feeding `Intake`, no login,
  no **Actor**). A portal surface, part of the **Participant portal**, never the **Admin portal**. _Avoid_: "registration"
  (overloaded with Keycloak account registration, which Intake triggers as a side effect, TDR-CORE-0110).

- **Session-aware landing** `[candidate]` — **Public intake** is for the anonymous only: a signed-in caller who arrives
  at a public entry point is dispatched to where they belong rather than being shown the join wizard. The dispatch is
  role-derived, not a fixed target — a participant holder on their
  participant, a **Requestor** with one running request on that request (COMP-669). Rationale: ownership of an
  **Onboarding Request** follows the authenticated principal (COMP-730), while anonymous intake can only key it off the
  contact address typed into the form, so an authenticated caller reaching that form is a route that cannot produce a
  correct owner. _Avoid_: reading this as an authorization rule (the public surface stays public — this is about where a
  caller belongs, not what they may do); "logged-out landing" (the same route serves both, and only the anonymous case
  renders the wizard).

- **Authenticated application start** `[candidate]` — The **Requestor**-facing counterpart of **Public intake**: a
  signed-in caller starts a further **Onboarding Request** without restating who they are. The applicant identity is
  taken from the session, never re-entered, so the contact address is absent from the form rather than pre-filled — and
  no account provisioning or activation invitation belongs on this path, the caller having already claimed their
  account. Serves the modelled 0..N case in **Applicant / Requestor**: one identity onboarding several organisations.
  _Avoid_: "second registration" (there is one account and one identity; what is new is the request); treating it as a
  variant of **Public intake** (different audience, different inputs).

- **Status display labels** `[candidate]` — UI copy for the canonical
  `OnboardingRequest` statuses (`Created, InProgress, SentBack, NeedsReview,
  Approved, Declined` since COMP-410, plus `Cancelled` and `Archived`) lives only in i18n catalogs; code, types and
  routes use the canonical names (ADR-00004). Queue tab semantics: *Open* = NeedsReview + SentBack; *Needs review* =
  NeedsReview (a pre-submit Created or InProgress request is pre-review, COMP-252 — visible, never claimable). _Avoid_:
  inventing a numeric
  "reference number" (display the request UUID short form; the business identifier is the **Identifier URI**).

## Emailing and Plugins

- **EmailProvider** `[candidate]` — The Service Provider Interface (SPI) for sending system-generated emails. Part of
  the BDI Core (`org.bdinetwork.asr.common`) — reachable from every module, since email is used across domains.
  Core modules dispatch email requests via this seam without knowledge of the underlying transport (SMTP, Azure, etc.).

- **Marketplace Email Plugin** `[candidate]` — An implementation of the **EmailProvider**
  SPI residing in the Marketplace layer (`org.bdinetwork.marketplace.asr.email`). Allows the core email capability to be
  swapped or extended (e.g., **SmtpEmailProvider**)
  without core changes. Follows the Phase 3 migration pattern of ADR-00009.

## Build-to-test handoff `[candidate]`

Process vocabulary from TDR-CORE-0068 and TDR-CORE-0073 — how built work reaches the test engineer and the PO.

- **Testable root** `[candidate]` — The PO ticket (Story or Bug) a change traces to; for work with no PO ticket, the
  topmost Taak of the change. The handoff and the test branch hang off it.
  _Avoid_: "the feature", "the epic" — an Epic is never a testable root.
- **Test Subtask** `[candidate]` — The test engineer's Subtask under a testable root, titled
  `Create manual and automated tests for COMP-<story>`. Every delivering Taak blocks it.
- **Test handoff** `[candidate]` — The moment a Test Subtask's last blocker closes, plus the comment on it saying what
  to test, where, and which build tickets it covers. Not a label, not a status.
  _Avoid_: "ready for test" as a label; `ready-for-testing` is a different, narrower signal (fix is on preview).
- **Test branch** `[candidate]` — `test/COMP-<n>-…`, same ticket as the build branch: the branch holding agent-made
  changes to `test-automation/`, merged back into the build branch with a `Test-Branch:` trailer (TDR-CORE-0073).
- **Test-automation impact** `[candidate]` — A leaf ticket's `required` / `best-effort` / `none` classification of
  whether the tier-3 suite must stay green. Absent reads as `best-effort`.
- **Test ready PO** — Jira status on a Story or Bug: tested and passed by the test engineer, PO acceptance pending.
  Set by her, never by an agent.
- **Ticket cloud** `[candidate]` — Every ticket that delivers one parent ticket. For a Story or Bug: its children, the
  tickets that block it, and the same for each of those. For a Taak: its Subtasks. A `Relates` link puts no ticket in
  a cloud.
- **Stray** `[candidate]` — An open Taak in no ticket cloud: no parent, no `Blocks` link to another ticket, and no story
  named in its description.
  _Avoid_: "orphan".
- **Status roll-up** `[candidate]` — Moving a parent ticket's status after the tickets in its ticket cloud, bottom to
  top.
