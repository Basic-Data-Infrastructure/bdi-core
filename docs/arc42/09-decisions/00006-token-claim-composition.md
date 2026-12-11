---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# ADR-00006: Token Claim Composition for Participant Context

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-05-29 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Proposed | 2026-07-08 |
| BDI Framework Team | Pending | — |

## Context and Problem Statement

[ADR-00003](00003-separate-users-and-participants.md) split the data between two systems:

- **Keycloak** (the login system) stores everything about a **user's login** (their identity as an account that can sign in).
- The **ASR** (the Association Register, the association's own back-end service) is the authoritative record for **participant data** — the registered organisations, their business identifiers (such as KVK or LEI numbers) and their verification status (whether those identifiers have been checked).

ADR-00003 also decided that Keycloak keeps track of **which users belong to which participant** and **what role** each user has there — using its built-in *Organizations* feature (version 26.6), one Keycloak Organization per participant.

Service providers and connectors that receive an access token need to know:
1. **Which participant** the user is acting for (and which alternative participants the user could switch to).
2. **What role** the user holds within that participant (admin / member / signatory).
3. **Which business identifiers** identify the participant authoritatively (EUID, KVK, LEI, EORI, VAT — only those that are verified).

Of these, (1) and (2) are pure IAM concerns and can come from Keycloak directly. (3) is authoritative in ASR and must not be mirrored into Keycloak attributes (per ADR-00003).

Two prior issues from an earlier ASR prototype review (2026-03-27) directly shape this decision:
- **M17 — EUID used as attribute key**: Keycloak's built-in `organization` claim emits `{"organization": {"acme-corp": {...}}}` with the alias as key. Consumers cannot rely on a predictable JSON path.
- **M16 — Trust level missing from tokens**: verification status existed in the prototype's database but was never reflected in tokens. Service providers could not distinguish a fully verified organization from a minimally registered one.

This ADR decides **how participant context is composed into the token**.

## Considered Options

### Option 1: Keycloak built-in `organization` scope only
- **Description**: Use the built-in `organization` scope and the Organization Group Membership mapper. No ASR-side enrichment. Business identifiers are not in the token; consumers fetch them from an ASR endpoint if needed.
- **Pros**: Zero custom code in Keycloak. Token stays small. ASR remains single source of truth — token never goes stale relative to ASR.
- **Cons**: Token carries no business identifiers — every consumer needs a second call. Alias-as-key shape (M17) remains. Requires a published ASR introspection-style endpoint.

### Option 2: Custom Keycloak protocol mapper that calls ASR at token issuance
- **Description**: A custom protocol mapper (Java SPI or JavaScript mapper) in Keycloak that, during token issuance, calls an internal ASR endpoint to fetch participant claims and merges them into the token under a predictable schema (e.g. `participant.euid`, `participant.identifiers.kvk`).
- **Pros**: Predictable JSON paths for consumers. Single token round-trip. Claims always reflect current ASR state at issuance.
- **Cons**: Couples Keycloak to ASR availability at token-issuance time. Custom mapper is operational surface (deploy, upgrade, test). Latency added to every token issuance.

### Option 3: Token exchange — minimal Keycloak token, ASR-issued participant token
- **Description**: Keycloak issues a baseline identity token (sub, email, org membership, role). Client exchanges it at an ASR token endpoint for a second token that carries participant claims, signed by ASR. Consumers validate both, or only the ASR token for participant-scoped APIs.
- **Pros**: Clean separation — ASR is the issuer for participant claims, matching the storage boundary. ASR can apply business rules (e.g. only emit claims for participants where verifications are current). No Keycloak customization.
- **Cons**: Two tokens to manage. Consumers need to understand which token they are validating. More moving parts; documentation burden.

### Option 4: Userinfo-style enrichment — keep token minimal, fetch on demand
- **Description**: Token from Keycloak carries only identity and org membership. ASR exposes a `/participant/context` endpoint that returns the participant payload for the authenticated user. Consumers fetch when they need it; can cache for the token lifetime.
- **Pros**: No Keycloak customization. Token always small. ASR claims always fresh. Easy to evolve the payload without breaking token consumers.
- **Cons**: Every consumer must implement the second call. Cache invalidation on the consumer side. Performance impact for high-volume APIs.

## Decision Outcome

**Chosen option**: TBD.

### Rationale
TBD.

### Consequences
- **Positive**: TBD.
- **Negative**: TBD.
- **Neutral**: TBD.

## Open Questions
- Should business identifiers in the token be limited to those with `Approved` verifications, or include all known identifiers with a status field?
- What is the desired token TTL relative to verification-status change frequency?
- Do connectors / external dataspaces have a preferred claim schema we should align with (BDI, iSHARE, eIDAS-related profiles)?
- For Option 2 or 3: how do we handle the case where a user is a member of multiple participants — one token per participant, or one token with an array?

## Implementation Plan

1. **Phase 1**: Inventory token consumers (connectors, service providers, internal services) and document their claim needs.
2. **Phase 2**: Evaluate the four options against those needs; pick one.
3. **Phase 3**: Specify the concrete claim schema and update this ADR with the decision.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Amendment (COMP-385): the multi-participant mechanism, not the outcome

*Records the resolution of Open Question #4 and the choice among Options 1–4, graduated from map
COMP-380 via COMP-385/COMP-396. This amendment settles the **mechanism** the build now runs on; it
is not the governance decision this ADR is still `Proposed` pending — see below.*

Open Question #4 asked, for Option 2 or 3, "how do we handle a user who is a member of multiple
participants — one token per participant, or one token with an array?" COMP-385/T1 answered the
mechanism half test-confirmed, for the shape this codebase actually builds (Options 1 and 4, not 2
or 3):

1. **One token, several organizations.** A multi-participant user requests the `organization:*`
   scope and receives a single token whose `organization` claim names every organization they
   belong to, with Keycloak's `addOrganizationId` switch on so each entry carries its id. Bare
   `organization` is never requested — for a multi-participant user it returns nothing at all, a
   fail-open-to-nothing trap. There is no per-participant token.
2. **The `organization` claim answers "who am I acting as," matched on `Participant.keycloakOrganizationId`.**
   A participant-scoped request resolves against this column, not against the alias the
   organization was minted under ([00031](00031-onboarding-approval-promotes-to-participant.md)
   already named this route; COMP-385 adopted it without departure).
3. **The selection mechanism is deliberately open.** Today a frontend selector narrows a caller to
   one organization at a time by convention, not by a narrowed token — the guard's predicate
   ("is the requested participant's organization id among the claim's ids") is already correct for
   an unnarrowed `organization:*` token, so nothing about the endpoint, the guard, or the realm
   config depends on which selection mechanism is in front of it. A stored or login-dictated
   primary organization would satisfy the same invariant without changing anything downstream.
4. **Portal reads land on Option 1 + Option 4.** The built-in `organization` scope carries the
   claim (Option 1); a plain ASR endpoint — `GET /v1/participants/{participantId}`, literally what
   Option 4 sketched as `/participant/context` — serves the payload. Option 3 (token exchange to a
   narrowed, ASR-issued token) is **deferred, not rejected**: COMP-390/R2 proved the mechanism
   works, but the endpoint, guard and routes are identical whether or not it runs, so building it
   now would risk shipping dead code against a still-open question (whether login-time selection
   makes the narrowing unnecessary).
5. **The connector / M2M case remains unsettled.** This amendment covers the portal's own
   participant-scoped reads only; how an external dataspace connector authenticates as a
   participant is untouched by COMP-385/COMP-396 and stays open here.

This amendment does not choose this ADR's **Chosen option** — that stays `TBD`, and the governance
status table above is left as-is. Picking Option 1 vs. 2 vs. 3 vs. 4 as the association's committed
architecture is a Technical Advisory Board / Steering Committee act, still `Pending`; what changed
here is that the codebase now has to run on *something*, and the mechanism it runs on is recorded
above so a later governance decision has an accurate "what do we actually do today" to react to.

## Related Documents
- [00002-define-a-preferred-stack.md](00002-define-a-preferred-stack.md)
- [00003-separate-users-and-participants.md](00003-separate-users-and-participants.md)
- [00031-onboarding-approval-promotes-to-participant.md](00031-onboarding-approval-promotes-to-participant.md)
- [TDR-CORE-0039: Access Token Design and Keycloak Mapping for legal_identifiers Claim](tdr/TDR-CORE-0039-keycloak-legal-identifiers-claim.md)
- [TDR-CORE-0054: Stable Mapping of Participants to Keycloak 26 Organizations](tdr/TDR-CORE-0054-stable-organization-mapping.md)
- an earlier ASR prototype's Final Delivery Review, 2026-03-27 (findings M16, M17, C9, m24)
- Keycloak blog, "Organization Groups" (2026-04-29): <https://www.keycloak.org/2026/04/org-groups>
- RFC 9068 — JWT Profile for OAuth 2.0 Access Tokens

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-05-29 | Proposed | Skeleton — options outlined, decision pending |
| 2026-08-04 | Proposed | Amendment (COMP-385): multi-participant mechanism settled — one `organization:*` token with several organization ids, matched on `keycloakOrganizationId`, portal reads on Options 1+4, Option 3 deferred; `Chosen option` stays `TBD` |
