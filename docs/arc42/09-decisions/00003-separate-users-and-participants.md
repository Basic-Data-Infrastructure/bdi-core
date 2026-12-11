---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00003: Separate login identities (users) from participant organisations

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Approved | 2026-05-29 |
| Technical Advisory Board | Approved | 2026-07-08 |
| Steering Committee | Not Required | 2026-07-08 |
| BDI Conformance Team | Proposed | 2026-07-08 |
| BDI Framework Team | Pending | — |

## Terminology (read this first)

Two words in this ADR mean something specific. To avoid confusion:

- **User** = a *login identity* (an account that can authenticate), **not necessarily a person**. A user is either:
  - a **person** logging in on behalf of an organisation (a "human-to-machine" or H2M login — for example an employee using the participant portal), or
  - a **system/application** logging in without a human (a "machine-to-machine" or M2M login — for example another company's IT system calling the API).
- **Participant** = an **organisation** (a legal entity, e.g. a company) that has been registered in an association's Association Register. A participant is *not* a person; people and systems act **on behalf of** a participant.

So the relationship is: one **participant** (organisation) has one or more **users** (people and/or systems) that act for it.

> Terminology note: the reference association no longer uses the word "member"; the correct term for an onboarded organisation is **participant** (see [ADR-00004: Naming follows glossary](00004-naming-follows-glossary.md) and the [glossary](../12-glossary/bdi-glossary.md)). "Member" survives only as a Keycloak role name (`admin / member / signatory`) within a participant.

## Context and Problem Statement

The Association Register (ASR) has to keep track of two different kinds of things: **users** (login identities — people or systems, see Terminology above) and **participants** (the organisations they act for). These are fundamentally different: a login identity is about *authentication* ("who is signing in?"), while a participant is about *business registration* ("which verified organisation is this?").

Keycloak has been selected as the identity and access management (IAM) solution (see [ADR-00002](00002-define-a-preferred-stack.md)). The question this ADR answers is: **where do we store user data, and where do we store participant data?** We want a clean separation of concerns, minimal data duplication, and no fragile synchronisation logic between Keycloak and the ASR service — without constraining the ASR's own participant logic and onboarding workflows.

## Considered Options

### Option 1: Clean Separation (Users in Keycloak, participants in ASR)
- **Description**: Store all user-related identification and authentication data in Keycloak. Store all participant-related data in the ASR service's database. Link them using unique identifiers (e.g., Keycloak User IDs).
- **Pros**: 
    - Clean separation of concerns.
    - No data synchronization required between systems.
    - Leverages Keycloak's strengths in identity management.
    - ASR service remains focused on participant logic.
- **Cons**: Requires cross-referencing between two systems for certain operations.

### Option 2: Unified Storage in ASR
- **Description**: Store both users and participants in the ASR service database, using Keycloak only for authentication.
- **Pros**: All entity data is in one place.
- **Cons**: Duplicates user data that Keycloak already manages. Increases complexity in the ASR service.

### Option 3: Unified Storage in Keycloak
- **Description**: Store participant data as attributes or groups within Keycloak.
- **Pros**: Single source of truth for all entities.
- **Cons**: Keycloak is not designed as a general-purpose participant registry. Management of complex participant hierarchies and metadata would be cumbersome and limited.

## Decision Outcome

**Chosen option**: Option 1: Clean Separation. We store **login identities (users)** in Keycloak and **participant organisations** in the ASR, linked by ID.

### Rationale
This approach follows the principle of using the right tool for the job. Keycloak is excellent for identity and authentication, while the ASR service is specifically designed to manage participant structures and business logic.

By separating them, we achieve several key benefits:
- **Avoiding Pollution**: We prevent Keycloak from being cluttered with ASR-specific metadata, complex participant hierarchies, and domain-specific logic that doesn't belong in an IAM solution.
- **Scalability**: A separate ASR service can be scaled independently of Keycloak, allowing us to handle high volumes of participant data and complex queries without impacting the performance of the authentication system.
- **Custom Onboarding**: A dedicated service allows us to implement custom onboarding workflows for participants (e.g., verification steps, business rule checks) that go beyond the standard user registration and IAM onboarding flows.
- **Reduced Complexity**: By linking them via IDs and avoiding synchronization, we reduce system complexity and the risk of data inconsistency. This aligns with our goal of keeping the architecture clean and maintainable.

The clean separation pattern was validated in an earlier ASR prototype (final delivery review, 2026-03-27): the Keycloak integration itself was assessed as solid (single-writer pattern, service-account provisioning, BFF cookie auth, rollback compensation). The issues that surfaced in that prototype (fabricated EORI numbers in tokens, missing trust levels, unpredictable claim structure, profile mutation dead-ends) were not caused by the separation itself but by violations of it — pushing business identifiers and verification status into Keycloak as attributes instead of treating Keycloak as identity-only. The scope rules below codify those lessons.

### ID Ownership and Linking
To maintain a clear boundary, we define strict ownership of identifiers:
- **User IDs** are owned and generated by **Keycloak**. These are the unique identifiers used across the system to refer to a specific identity.
- **Participant IDs** are owned and generated by the **ASR service**.

### Scope of Data per System
The separation is only meaningful if both sides respect what each system is for. The following rules apply:

| Lives in **Keycloak** (identity) | Lives in **ASR** (participants) |
|---|---|
| User credentials, MFA, password reset state | Participant entity (legal entity record) |
| Minimal user profile (email, name) | Business identifiers: KVK / KBO / HRB, EUID, LEI, EORI, VAT |
| Authentication sessions, refresh tokens | Verification records and their status (Pending / Approved / Rejected / Revoked) |
| Role / group membership for authentication purposes | Trust level and any derived assurance score |
| | Participant↔user membership and per-participant roles (admin / member / signatory) |
| | Onboarding workflow state, uploaded documents, audit trail |

**Anti-pattern (from an earlier prototype, to avoid):** writing business identifiers or verification status into Keycloak as user/organization attributes so they "come along for free" in the access token. This duplicates the source of truth in ASR, invites drift, and — as the prototype demonstrated — leads to fabricated values being presented as authoritative in tokens. Token enrichment with participant attributes is a separate concern: claims should be composed from ASR at token-issuance or token-exchange time, not by mirroring ASR data into Keycloak storage. (As built, verified identifiers are also written to a Keycloak Organization attribute — see Amendment 1.)

### Use of Keycloak Organizations
Keycloak 26.6 ships a first-class **Organizations** feature with hierarchical **Organization Groups** (per-organization isolated, no realm-level collisions), per-organization IdP linking, a built-in `organization` token scope, and a dedicated Admin REST API. This is complementary to — not a replacement for — the separation defined above. We adopt it for the IAM-side concerns that would otherwise require us to reinvent membership and federation in ASR:

| Concern | Implementation |
|---|---|
| User-to-participant membership | A Keycloak Organization exists per ASR participant. The user's membership of that Keycloak Organization *is* the membership relation. ASR does not maintain a parallel join table. |
| Per-participant role (admin / member / signatory) | Modeled as Keycloak Organization Groups (e.g. `/admin`, `/signatory`). Surfaced in tokens via the Organization Group Membership mapper. (Not built — see Amendment 1.) |
| Per-participant identity federation (e.g. the participant's own Entra ID, eHerkenning, eIDAS) | A federated IdP linked to the Keycloak Organization, with Hardcoded Group or Advanced Claim to Group mappers as needed. The federation strategy per participant type is defined in [TDR-CORE-0108](tdr/TDR-CORE-0108-external-idp-federation-strategy.md). |
| Linking back to ASR | The Keycloak Organization's `alias` (or a dedicated attribute) carries the ASR participant ID; the ASR participant record stores the Keycloak Organization ID. This is the only cross-system reference; no other duplication. |

**Reinforced anti-patterns specific to Keycloak Organizations:**
1. **No business identifiers as Keycloak Organization attributes.** KVK / KBO / HRB / EUID / LEI / EORI / VAT remain authoritative in ASR. Putting them on the Keycloak Organization recreates an earlier prototype's class of bug (fabricated values, drift, no verification context). (Not observed as built: admission writes the Organization attribute `legal_identifiers` — see Amendment 1.)
2. **The built-in `organization` claim shape is alias-as-key** (`{"organization": {"acme-corp": {...}}}`). This is the same anti-pattern as M17 from the prototype review — consumers cannot rely on a predictable JSON path. A separate ADR will decide whether we accept this shape and document the convention, or emit a custom claim structure via a protocol mapper.

**Known limitation:** Keycloak Organization Groups cannot be used directly in Keycloak's own authorisation policies. Fine-grained authorisation is owned by the data provider; the reference association's 2026 solution strategy (§3) is an example of that deployment approach. When a separate PDP service is introduced in a later phase it would consume the same Keycloak claims.

### Mutation Paths
Because participant-side data does not live in Keycloak, the ASR service must expose explicit endpoints for any data the user is allowed to change that crosses the boundary:
- User-owned identity fields (name, email, password) are mutated via ASR endpoints that proxy to the Keycloak Admin API. The portal does not call Keycloak directly.
- Participant data is mutated via ASR endpoints, with authorization scoped to the participant the user belongs to.
- Membership and per-participant role assignments are mutated via the Keycloak Organizations Admin REST API, fronted by ASR endpoints so that authorization, audit, and business rules (e.g. "cannot remove the last admin") remain in one place.

This avoids the "profile is read-only" dead-end observed in the prototype.

#### Addressing the Chicken-and-Egg Problem
A potential "chicken-and-egg" problem arises during the onboarding of a new participant by a new user: does the user exist before the participant, or vice versa?

We resolve this by defining the following flow:
1. **User Identity First**: The natural person must first be registered in Keycloak to establish a verifiable identity.
2. **Participant Creation**: Once authenticated, the user (now possessing a Keycloak User ID) can initiate the participant onboarding process in the ASR service.
3. **Linking**: The ASR service creates the participant record and stores the Keycloak User ID as the "owner" or "initial administrator" of that participant.

This ensures that we always have a valid identity to attribute participant actions to, avoiding orphan participants or unauthenticated registration attempts.

### Consequences
- **Positive**:
    - Reduced architectural complexity by avoiding sync logic.
    - Improved data integrity by having a single source of truth for each entity type (Keycloak for identity, ASR for participants and verifications).
    - Scalable approach for both user and participant management.
    - Verification status and trust level remain authoritative in ASR — avoids the "fabricated identifier in token" class of bug seen in the prototype.
- **Negative**:
    - Application logic must handle the resolution of IDs between Keycloak and ASR when both user and participant details are needed.
    - ASR must expose explicit endpoints for any identity-side mutation the user is allowed to perform (proxying to Keycloak Admin API), rather than relying on Keycloak's account console.
    - Token enrichment with participant claims requires a deliberate composition step (subject of a future ADR) instead of falling out of Keycloak storage automatically.
- **Neutral**:
    - Internal APIs will need to support fetching details by ID across service boundaries.

## Implementation Plan

1. **Phase 1**: Design the ASR database schema to include participant entities with references to Keycloak User IDs where necessary.
2. **Phase 2**: Implement the ASR service to manage participant CRUD operations.
3. **Phase 3**: Configure Keycloak to provide User IDs in tokens or via APIs for the ASR service to consume.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Amendment 1 (2026-11-14): as-built alignment — Organization attribute `legal_identifiers`, no organization groups

### Context

The body above forbids business identifiers as Keycloak Organization attributes and models the per-participant role as Keycloak Organization Groups. The code on `main` does neither as written. Until now only the 2026-09-10 Status History row hinted at this. This amendment records what is built, so that a reader of this ADR is not misled; it changes no decision.

### As built

1. **Admission writes verified identifiers to the Keycloak Organization.** [`KeycloakParticipantOrganizations.bareOrganization`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/keycloak/KeycloakParticipantOrganizations.java) sets the multi-valued Organization attribute `legal_identifiers` to the identifier URIs it is given. Its only caller, [`ParticipantAdmissionImpl`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/internal/ParticipantAdmissionImpl.java), passes only the identifiers whose validation status is `Verified`. This follows [TDR-CORE-0039](tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md), which contradicts "Reinforced anti-pattern 1" above without superseding it.
2. **The attribute is written once and never updated.** The port [`ParticipantOrganizations`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/ParticipantOrganizations.java) offers create, add-member and delete only. An identifier that is verified, rejected or replaced after admission does not reach the Organization, so the copy can drift from ASR — the risk the anti-pattern names.
3. **The `legal_identifiers` token claim does not read that attribute.** In the participant realm export (`asr-participant-realm.json`, in the association application's dev services) the `legal_identifiers` client scope carries one mapper, `external-claims-mapper`, which calls ASR at token-mint time ([`ParticipantInfoResource`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/participant/rest/ParticipantInfoResource.java), `/v1/participantinfo`). That is the composition this ADR asks for. The Organization attribute reaches a token only through the built-in `organization` scope, whose membership mapper is configured with `addOrganizationAttributes: true`. Systems (M2M clients) get no copy at all: [`KeycloakSystemProvisioner`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/system/internal/keycloak/KeycloakSystemProvisioner.java) only assigns the scope, where TDR-CORE-0039 describes a client attribute.
4. **No organization groups are created.** `bareOrganization` creates the Organization without groups, and the port's contract says so: Organization Groups carry no role assignment in Keycloak 26 (the "Known limitation" above). No production code reads `/admin` or `/signatory` group membership. The owner is added as a plain unmanaged member (`addUnmanagedMember`). The per-participant roles admin / member / signatory of the table above are therefore not implemented. The seeded organizations in the dev realm export do carry `/admin` and `/signatory` groups; those are seed data, not something admission produces.
5. **Unchanged and built as decided.** One Keycloak Organization per participant; membership of it is the membership relation and ASR keeps no parallel join table; the Organization alias `participant-{uuid}` carries the ASR participant ID ([TDR-CORE-0054](tdr/TDR-CORE-0054-stable-organization-mapping.md)) and the participant record stores `keycloakOrganizationId`.

### What this amendment does not decide

- **Whether a Keycloak Organization should carry business identifiers at all.** The attribute exists as built and anti-pattern 1 still forbids it. Either the anti-pattern is relaxed for verified identifiers (and then the write-once drift of point 2 needs an answer), or the attribute is removed now that the claim is composed from ASR (point 3). Ratifying one or the other remains with the governance bodies listed under Approval Status.
- **How per-participant roles are modelled.** Organization Groups are not built and the "Known limitation" argues against them; no replacement is decided here.
- **TDR-CORE-0039's own text.** Its mapper and client-attribute description no longer matches point 3; bringing that record in line is separate work.

## Related Documents
- [00002-define-a-preferred-stack.md](00002-define-a-preferred-stack.md)
- [00006-token-claim-composition.md](00006-token-claim-composition.md) (decides the claim shape for participant context — addresses the alias-as-key issue raised here)
- [tdr/TDR-CORE-0107-identity-mutation-proxy.md](tdr/TDR-CORE-0107-identity-mutation-proxy.md) (defines the ASR endpoints that proxy to Keycloak for identity-side mutations)
- [tdr/TDR-CORE-0108-external-idp-federation-strategy.md](tdr/TDR-CORE-0108-external-idp-federation-strategy.md) (per-participant-type federation: Entra ID / eHerkenning / local)
- [00031-onboarding-approval-promotes-to-participant.md](00031-onboarding-approval-promotes-to-participant.md) (onboarding admission mints Keycloak organization with stable alias and metadata)
- [TDR-CORE-0039: Access Token Design and Keycloak Mapping for legal_identifiers Claim](tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md)
- [TDR-CORE-0054: Stable Mapping of Participants to Keycloak 26 Organizations](tdr/TDR-CORE-0054-stable-organization-mapping.md)
- an earlier ASR prototype's Final Delivery Review, 2026-03-27 (findings C9, M16, M17, M21 informed the scope and mutation-path sections of this ADR).
- Keycloak blog, "Organization Groups: Structure Your Organizations with Hierarchical Group Management" (2026-04-29): <https://www.keycloak.org/2026/04/org-groups>

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-05-28 | Proposed | Initial proposal |
| 2026-05-29 | Proposed | Reinforced with lessons from an earlier prototype review: explicit scope-of-data rules and mutation-path guidance added |
| 2026-05-29 | Proposed | Added "Use of Keycloak Organizations" section adopting Keycloak 26.6 Organizations + Organization Groups for membership, per-participant roles, and per-participant IdP federation |
| 2026-09-10 | Proposed | Clarification: noted verified identifier synchronization to Keycloak organization attribute per TDR-CORE-0039 and stable mapping per TDR-CORE-0054 |
| 2026-11-14 | Proposed | Amendment 1: as-built alignment — admission writes the Organization attribute `legal_identifiers` (TDR-CORE-0039), no organization groups are created; ratification of the attribute and the role model left open |
| 2026-12-07 | Proposed | Factual correction (COMP-333): updated as-built source links to the modularized Core runtime; decision unchanged. |
