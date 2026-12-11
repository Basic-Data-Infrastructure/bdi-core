---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0084: An account-backed contact refers to its Keycloak user and never copies its name or e-mail

*Date: 2026-10-21*  
*Status: Proposed*  
*Deciders: ASR backend builders (COMP-1694)*

## Context and Problem Statement

A legal entity's `Contact` held a name, e-mail and phone, all stored on the row, and no production code ever wrote
one. Admission created none, so every participant admitted through onboarding had no `Primary` contact: the
suspend/reactivate mail, which goes only to the `Primary` contact, was skipped for all of them, and their Contact tab
was empty.

The obvious fix, copying the registration e-mail onto a new contact at admission, stores a second copy of identity data
Keycloak owns. ADR-00003 keeps login identities in Keycloak and participant organisations in ASR; TDR-CORE-0107 routes every
identity-side change through Keycloak. A copied e-mail goes stale the moment the owner changes it in Keycloak, and the
mail then reaches an address the owner no longer uses.

## Considered Options

### Option 1: Copy the owner's name and e-mail at admission
- **Description**: Admission writes a free contact with the registration name and e-mail.
- **Pros**: No Keycloak call on profile read or mail.
- **Cons**: A second copy of Keycloak-owned identity data (ADR-00003) that drifts silently; keeping it fresh needs a
  sync nobody owns.

### Option 2: A polymorphic contact, account-backed or free
- **Description**: `contact.keycloak_user_id` is nullable. A row that carries it is **account-backed**: its name and
  e-mail are read from Keycloak on every use and never stored. A row without it is **free** (a reception desk,
  `info@company.org`): name and e-mail are stored. Phone and `other_contact` are stored for both kinds, since Keycloak
  does not hold them.
- **Pros**: One source of truth per fact; an owner's e-mail change reaches the next mail with no ASR write.
- **Cons**: One Keycloak request per account-backed contact on profile read and on mail.

## Decision Outcome

**Chosen option**: Option 2, a polymorphic contact.

### Rationale

Identity data stays where ADR-00003 puts it. The extra Keycloak request is accepted: profile reads and status mails are
rare, and the existing admin-client seam (`AccountLookup`, served by the applicant-account provisioner) answers it
without a second client.

### Consequences
- **Positive**: Admission writes an account-backed `Primary` contact for the owner, with the request's representative
  phone; a Liquibase backfill does the same for participants admitted earlier, skipping any that already have a
  `Primary` contact, so a re-run adds nothing. The mail's language comes from the account itself, not an e-mail search.
- **Positive**: The database enforces the rule. `ck_contact_account_backed_stores_no_identity` refuses an
  account-backed row with a stored name or e-mail; `ck_contact_free_is_reachable` refuses a free row with neither e-mail
  nor phone.
- **Negative**: Keycloak unreachable, or the user gone, leaves an account-backed contact without name or e-mail. The
  profile still renders and shows it without them; the mail is skipped with a WARN naming the participant and the user
  id. Neither fails the request that triggered it.
- **Neutral**: The profile response (`ParticipantProfileResp.ContactResp`) keeps its shape; only where the values come
  from changes.

## Implementation Plan

1. **Phase 1** (COMP-1694): column, constraints and backfill (changelog `021`), admission, mail listener and profile
   assembler.
2. **Phase 2**: any UI to add, edit or re-point contacts decides how a person picks between the two kinds.

## Related Documents

- [ADR-00003](../00003-separate-users-and-participants.md) — users and participants are separate;
  Keycloak owns the user's identity data
- [TDR-CORE-0107](TDR-CORE-0107-identity-mutation-proxy.md) — identity-side mutations go through Keycloak
- An association application's as-built data model ERD — one deployment's implementation

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-21 | Proposed | Initial proposal (COMP-1694) |
