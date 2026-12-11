---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00031: Onboarding approval promotes the applicant to a Participant

*Date: 2026-08-03*
*Status: Proposed*
*Deciders: Hartmut Benz*

## Context

Approving an onboarding request moved its status to `Approved` and stopped there. No
`Participant` row was ever created, anywhere in the codebase. Three consequences followed:

- The onboarding check `identifier.available` resolves "free" by looking for the business
  register identifier held by an **Active** Participant. With no Participant ever created,
  the check was permanently SATISFIED, so **a second request naming the same identifier
  could be approved as well** — the double-admission hole.
- The COMP-15 soft-duplicate policy (duplicate open requests are allowed at intake, with a
  warning) had no terminating event. Rival requests simply stayed open forever.
- The applicant's business register identifiers, their validation verdicts and their
  evidence stayed attached to a terminal onboarding request, with nothing carrying them into
  the participant register the ASR exists to serve.

## Decision

### 1. Promotion runs inside the approve transaction

`OnboardingTransitions.approve` calls the admission verb after its existing guards and its
persist, before it fires `OnboardingStatusChangedEvent`. The verb declares no transaction of
its own, so it joins approve's. A failure while admitting rolls the decision back whole: the
request stays `UnderReview`, no Participant exists, no identifier is held, and no rival was
rejected.

*Rejected alternative:* an after-commit listener or a saga. Both allow a window in which the
request reads `Approved` while no Participant holds its identifier — precisely the state the
hole consists of. A compensating saga becomes necessary only once admission spans a second
system (the Keycloak organization, COMP-388), and that is where it belongs.

### 2. The seam is one verb in the participant module

`org.bdinetwork.asr.participant.ParticipantAdmission.admit(OnboardingRequest, Actor)` is the
whole participant-module seam today; its implementation is hidden in `participant.internal`.
The onboarding approve transition is its only caller.

The behaviour graph therefore carries a single edge `onboarding -> participant`. The reverse
never appears: admission only *reads* `onboarding.entity`, which is a data-graph edge, and
the two graphs are judged independently (ADR-00022 Amendment 1).

*Rejected alternative:* a promotion service inside the onboarding module. It would put
participant-shaped writes in the module that is supposed to hand off to the participant
module, and would have to be moved again the moment `Participant` migrates out of the
`model` parking package.

### 3. Sibling supersession stays in onboarding, outside the promotion seam

Rejecting the rival requests is an *onboarding lifecycle* act, so it runs through the
onboarding lifecycle's own new verb `supersede`, orchestrated by the approve transition.
Putting it inside `admit` would force `participant -> onboarding` behaviour and cycle the
graph that is enforced from this module's birth.

`supersede` is a new lifecycle action with edges from all four open states
(`Draft`, `Submitted`, `ChangesRequested`, `UnderReview`) to `Rejected`, and it takes a
required note. `expire` is deliberately **not** reused: abandonment and losing a contested
identifier are different reasons, and each keeps its own audit trail and its own mail.

The rivals are found with the **existing** open-request duplicate query
(`OpenRequestDuplicates`), widened from a boolean to the matching rows. There is one
definition of "another open request holds this identifier", shared by intake's warning, the
edit guard's refusal and this sweep.

### 4. One attribute row, held by the Participant and still read through the request

*Amended by COMP-1040 — see [TDR-CORE-0053](tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md).
The "one row" ruling holds and is strengthened; the **shared-anchor mechanism** below does not. The row no longer
belongs to either aggregate: an `attribute` module owns it, and `Participant` and `OnboardingRequest` each
compose it through their own join entity. The two `CascadeType.ALL` collections described here — and the hazard
§4b records — are removed with them. What survives unchanged is the reason this section exists: there is one row
per business register identifier, it is never copied, it keeps its id, its `validationStatus` and its evidence,
and the approved request still reads as what was approved.*

Admission sets `participant` on each `LegalEntityIdentifier` row and **leaves its
`onboardingRequest` reference in place**. There is one row per business register identifier,
keeping its id, its `validationStatus` and its evidence; the Participant holds it, and the
request it was applied for still shows it. A signed Terms and Conditions attribute is held
the same way when there is one.

Both `participant_id` and `onboarding_request_id` are separate nullable columns with no
mutual-exclusion check constraint, so a row anchoring to both is a legal state and needs no
migration. All three readers of "who holds this identifier" stay correct:

- `identifier.available` asks for a row whose `participant` is Active.
- `OnboardingRequestServiceImpl.hasActiveParticipant`, intake's hard conflict, asks the same.
- `OpenRequestDuplicates` only counts rows whose request is still **open**, which an approved
  request no longer is.

*Rejected alternative:* re-point the row, nulling `onboardingRequest`. Reviewing an approved
request then shows an empty husk with no identifier, no validation verdict and no evidence —
the record of what was actually approved is gone from the request that was approved.

*Rejected alternative:* copy the identifier onto the Participant and keep the request's own
row. Two rows for one business register identifier make "who holds this identifier"
ambiguous exactly where `identifier.available` asks it, and the evidence chain would have to
be duplicated with it.

Two readers had to learn about the shared row:

- The approve transition writes the admitted Participant to `OnboardingRequest.participant`,
  the column that was already declared and documented for exactly this and that nothing
  ever set. The approved request now names what it became.
- `identifier.available` ignores a holder that is *this request's own* participant.
  Otherwise an approved request's checklist would report the identifier it was approved on
  as taken — by itself. A rival, whose `participant` is null or another participant, still
  reports FAILED.

### 4a. Admission refuses an identifier a Participant already holds

`admit` throws `IdentifierAlreadyHeldException` (rendered 409) when any of the request's
identifiers is already held by a Participant, rolling the calling approve back.

*Rejected alternative:* return the existing Participant, treating admission as idempotent by
identifier. The approve would then report success while handing the applicant a Participant
belonging to somebody else — a silent double admission, which is the very failure this ADR
exists to close. Idempotency is not needed: the from-state guard makes a second approve of
one request impossible, and a rival request is stopped earlier by `identifier.available` at
`BLOCKS_APPROVAL_HARD`.

### 4b. The onboarding surface stops writing the attributes once the decision lands

Keeping the row reachable through the approved request also keeps it reachable through the
onboarding module's **write** verbs, which resolved an attribute by its `onboardingRequest`
reference and were previously no-ops after approval because that reference had been nulled.
Left alone, an admin could retract a live Participant's verified identifier through a closed
request. So `transitionIdentifier`, `transitionDecision` and `enrichManually`
now refuse a request that has reached a terminal state (`OnboardingNotEditableException`,
409). Every open state, `UnderReview` included, is unaffected — that is where these verbs
belong.

*Hazards this creates:*

- The request and the Participant both map their attribute collections with
  `orphanRemoval = true` **and** `CascadeType.ALL`, so removing a shared row from either
  collection — or hard-deleting either aggregate — takes the other's row with it. No caller
  does today: requests are only ever soft-deleted, and the one remover is the identifier
  edit, which refuses outside `Draft`.
- Any *new* onboarding verb that writes an attribute has to make the same terminal-state
  judgement §4b makes. The reference no longer disappears at approval to make that decision
  for it.

### 5. No Keycloak organization, no roles, no placeholder

*Amended by COMP-388 — see section 6. The organization half of this section no longer holds;
the no-placeholder and no-roles rulings do.*

The admitted Participant's `keycloakOrganizationId` stayed **null** and no `ParticipantRole`
was seeded. A placeholder organization id would be a lie in a column whose whole purpose is
to be the cross-system reference.

The approve response (`ApproveOnboardingResp`) carries the participant id, the identifiers
now held, and the superseded rivals named by request id, legal name and identifiers — enough
for the admin screen to say what happened without a second lookup. It still carries no
Keycloak organization id, so no client depends on one.

### 6. The organization is minted by the same verb (amendment, COMP-388)

*Rulings on alias derivation, gate enforcement, and bare organizations are amended by COMP-574 — see section 7.*

`admit` now also creates the participant's own Keycloak organization, through a **second
participant-module port**, `ParticipantOrganizations` (create / add unmanaged member /
delete). The port is owned here rather than borrowed from onboarding's
`ApplicantAccountProvisioner`: that one provisions *users* and belongs to intake, so reusing
it would point the participant module at the onboarding seam and reintroduce a cycle. It has
the same trio of implementations as its user-level sibling — live Keycloak adapter,
`@DefaultBean` fail-fast unconfigured implementation, test fake.

The rulings that follow from it:

- **No new seam and no new verb.** The organization is minted inside the existing `admit`,
  inside the approve transaction. There is no pre-flight liveness probe: reuse-or-create does
  not apply here, and a probe would only add a race.
- **The alias is configuration.** It is derived from the *single* identifier of the intake
  country's configured scheme (`asr.participant.organization.alias-scheme.<country>`; NL =
  KvK, BE = KBO/BCE, DE = EUID), escaping every `_` as `__` and then mapping every `:` to
  `_`, so `urn:iso6523:0106:68750110` becomes `urn_iso6523_0106_68750110`. That keeps the
  alias out of trouble inside an `organization:<alias>` scope string, where a raw URN's colons
  would be misread as the separator. The escape step makes the mapping **reversible** — a lone
  `_` was a colon, `__` a literal underscore — which a bare substitution is not, because
  `urn:bdi:legal-id:euid` already contains the `-` that a colon-to-hyphen mapping would
  introduce. Nothing decodes an alias today; resolution matches on the organization id, which
  the claim carries once Keycloak's `addOrganizationId` switch is on. Reversibility is kept
  because it is nearly free and because the alias is durable: an organization minted under one
  derivation cannot be re-derived under another, so this is set deliberately, once.
- **The rule is enforced at the gate, not in admission.** A new country-profile check,
  `identifier.alias-scheme`, requires exactly one identifier of the configured scheme
  (SATISFIED for one, MISSING for none or an unconfigured country, FAILED for several) at
  `BLOCKS_APPROVAL_HARD` in the NL, BE, DE and default profiles. Admission keeps only a
  defensive assertion.
- **The organization is bare.** No e-mail domain (it would silently claim every account with
  a matching address) and no `/admin` or `/signatory` groups: Keycloak 26 organization groups
  carry no role assignment (ADR-00003 §108), so the dev realm's seeded groups are design
  residue. The applicant is added as an `UNMANAGED` member — the account exists in its own
  right and outlives the organization.
- **Compensation is a transaction synchronization.** The approve transaction outlives the
  admission call, so the compensating delete is registered on it and fires on any
  non-committed outcome. A compensation that itself fails is logged at WARN with the
  organization's id and alias and swallowed; it must never replace the failure that caused
  the rollback.
- **Membership implies administration, for now.** Keycloak 26 has no organization-scoped
  roles, so a realm `participant-admin` role could name the verb but never the row; none is
  added to `Roles`. The deferred design is **multi-organization**: a user may sit in several
  participants' organizations, which is why the bare `organization` scope is never requested
  (for a multi-organization user it returns nothing at all) and why a **primary
  organization** — one selected membership that answers "who am I acting as?" — is the idea
  to pick up first. Which claim carries it is ADR-00006 Open Question #4 / COMP-385.
- **The privilege is realm-wide.** The Organizations Admin API requires
  `realm-management: manage-realm`; the grant lands in both realm exports and its accepted
  consequence is recorded in TDR-CORE-0107.

### 7. Stable organization alias and recognizable metadata (amendment, COMP-574)

*Amends section 6's rulings on organization alias derivation and organization attributes (see [TDR-CORE-0054](tdr/TDR-CORE-0054-stable-organization-mapping.md)).*

The organization minting in `admit` is revised to decouple the technical organization alias from volatile business identifiers:

- **Stable alias format**: The Keycloak organization `alias` is standardized as `participant-{uuid}` (derived from `Participant.id`), providing durable machine handles for OIDC `organization:<alias>` scopes and token claim keys that never break upon legal name or identifier changes.
- **Rich metadata in Keycloak**: The organization is no longer bare:
  - `name` is set to the participant's `legalName` disambiguated by their primary business register identifier (e.g. `North Sea Logistics B.V. (KvK 12345678)`).
  - `description` carries the admission context (e.g. `Admitted from onboarding request {id}`).
  - `legal_identifiers` attribute receives the participant's verified identifiers (implementing the provisioning side of [TDR-CORE-0039](tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md)).
- **Repurposed country scheme gate**: The country profile check `identifier.alias-scheme` (`AliasSchemeIdentifierCheck`) no longer drives alias derivation. It is retained at the gate to ensure that onboarding requests carry a primary legal identifier (e.g. KvK) for metadata quality.

### 8. Approve promotes the association's configured attribute set (amendment, COMP-1240)

*Implements [ADR-00032](00032-attributes-evidence-attestations.md) §8 (see
[TDR-CORE-0071](tdr/TDR-CORE-0071-promotion-policy-per-association.md)).*

Before admission, inside the same transaction, approve promotes the attribute set the association's
`PromotionPolicy` names — for the reference association every Onboarding Decision Attribute, the primary identifier and all of its
derivations — through `AttributeLifecycle`, so admission hands the Participant `Verified` attributes. An attribute in
that set whose status the policy's mode refuses (for the reference association, `Rejected`) refuses the approve with a 409 before anything
moves: the request stays `NeedsReview` and no Participant is admitted.

## Consequences

- The double-admission hole is closed: after an approve, a rival request's
  `identifier.available` reports FAILED, and because that check sits at
  `BLOCKS_APPROVAL_HARD` no admin override clears it.
- The COMP-15 soft-duplicate policy now terminates. Duplicate open requests are still
  allowed with a warning at intake; the first approve settles the contest.
- Participants now hold their own Keycloak organization from the moment they are admitted,
  with the applicant seated in it. Nobody can yet be *promoted* to administer it: membership
  implies administration until Keycloak grows organization-scoped roles.
- Organization handles in Keycloak are permanent UUID-based aliases (`participant-{uuid}`),
  decoupling them from business register identifier changes while human-readable metadata
  (`legalName`, `legal_identifiers`) is synchronized for recognizability (COMP-574,
  [TDR-CORE-0054](tdr/TDR-CORE-0054-stable-organization-mapping.md)).
- No backfill exists: Participants admitted before COMP-388 keep a null
  `keycloakOrganizationId`. A repair migration would have to invent aliases, so it is
  deliberately not written.
- `Participant`, `LegalEntity` and `LegalEntityIdentifier` are still written where they live
  today, in the `model`/`repository` parking packages. Migrating them into
  `participant.internal.persistence` is tracked separately; this ADR fixes only where the
  *behaviour* lives. **Amended by COMP-1040:** that migration turned out to be blocked on the
  ownership of the identifier row itself, not on packaging — `LegalEntityIdentifier` moves into
  an `attribute` module rather than into `participant.internal.persistence`. See
  [TDR-CORE-0053](tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md).

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-08-03 | Proposed | Initial proposal — approval promotes the applicant to a Participant |
| 2026-08-03 | Proposed | Amendment §6 (COMP-388): the Keycloak organization is minted by the same verb, through a second participant-module port |
| 2026-09-10 | Proposed | Amendment §4 (COMP-1040): the shared-anchor mechanism is replaced by an `attribute`-module-owned row composed by both aggregates; §4b's double-cascade hazard removed with it. TDR-CORE-0053. |
| 2026-09-11 | Proposed | Amendment §7 (COMP-574): the organization alias becomes the stable `participant-{uuid}` and Keycloak carries recognizable metadata; the country `identifier.alias-scheme` check is repurposed as a metadata-quality gate. TDR-CORE-0054. |
| 2026-09-28 | Proposed | Amendment §8 (COMP-1240): approve promotes the association's configured attribute set and refuses over a Rejected attribute in it (ADR-00032 §8). TDR-CORE-0071. |

## Related Documents

- [TDR-CORE-0054: Stable Mapping of Participants to Keycloak 26 Organizations](tdr/TDR-CORE-0054-stable-organization-mapping.md)
- [TDR-CORE-0053: An `attribute` Module Owns Evidence-Carrying Facts](tdr/TDR-CORE-0053-attribute-module-owns-evidence-carrying-facts.md)
- [TDR-CORE-0039: Access Token Design and Keycloak Mapping for legal_identifiers Claim](tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md)
- [00003-separate-users-and-participants.md](00003-separate-users-and-participants.md)
- [00006-token-claim-composition.md](00006-token-claim-composition.md)
- [tdr/TDR-CORE-0107-identity-mutation-proxy.md](tdr/TDR-CORE-0107-identity-mutation-proxy.md)
