---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0072: Self-Service Applicant Claims the Account via Email OTP, Not a Mailed Set-Password Link

*Date: 2026-09-30*  
*Status: Proposed*  
*Deciders: oadham*

## Context and Problem Statement

[TDR-CORE-0110](TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md) chose to mint the
applicant's Keycloak account at intake and to credential it out-of-band: on create, Keycloak mails a set-password
(`executeActions` / `UPDATE_PASSWORD` action-token) link, and the applicant sets a password from that mail.

COMP-1014 changed the self-service path. After a successful intake the SPA leaves for the BFF's `/reset-credentials`,
which redirects into Keycloak's `login-actions/reset-credentials` for the just-provisioned account (selected by its
`sub` through the `reset-credentials-user-by-id` authenticator). The realm's reset-credentials flow mails a six-digit
access code (`ext-email-otp`, keycloak-magic-link); the applicant types it into the same tab, sets a first password and
returns to the request's wizard signed in.

Until COMP-1304 the intake still also fired the TDR-CORE-0110 set-password mail, so a self-service applicant got two mails
for one account: the access code they were waiting for, and an activation link that no longer led anywhere they needed
to go. The admin-invitation path (bulk import) has no browser session to hand off, so it still needs the mailed link.

This record states which path gets which mail, because TDR-CORE-0110's text no longer describes the self-service path.

## Considered Options

### Option 1: Keep the mailed set-password link for everyone
- **Description**: Drop the reset-credentials hand-off; every applicant, self-service or invited, activates from the
  mailed action-token link (TDR-CORE-0110 as written).
- **Pros**: One activation path; no Keycloak extensions needed.
- **Cons**: The self-service applicant must leave the tab they submitted in, find the mail, and open a link — which
  Keycloak guards against mail-client prefetch with an extra "Click here to proceed" page. Action-token completion
  leaves no SSO session, so the applicant then has to sign in again.

### Option 2: Email OTP in the same tab for self-service, mailed link for admin invitations *(chosen)*
- **Description**: Intake records who started it (`AccountOrigin`). A self-service intake mails no set-password link;
  the applicant claims the account through the reset-credentials email-OTP hand-off. An admin invitation keeps the
  TDR-CORE-0110 set-password mail.
- **Pros**: Exactly one mail per applicant. The self-service applicant never leaves the tab and lands signed in. The
  invited applicant, who has no session to continue, still gets a link with invitation copy.
- **Cons**: Two claim paths to keep working. The self-service path depends on two Keycloak provider jars
  (keycloak-magic-link, `reset-credentials-user-by-id`) and on the realm's `resetCredentialsFlow` being the
  email-OTP flow — every Keycloak that serves the flow, including test DevServices, must map them.

### Option 3: Email OTP for everyone
- **Description**: Admin invitations also send the applicant to the email-OTP flow.
- **Pros**: One claim path.
- **Cons**: An invited applicant starts from a mail, not a browser session; they would need a mailed link to *start*
  the OTP flow, which then mails a second message — the double mail again, now on the other path.

## Decision Outcome

**Chosen option**: Option 2 — the claim path follows who started the intake; each applicant receives exactly one mail.

### Rationale
The self-service applicant is already in a browser tab at the moment of submission; continuing there is shorter and
ends in a real SSO session. The invited applicant is not, so a link is the only way in. Deciding by `AccountOrigin`
rather than by the account's state keeps the rule visible at the one place intake announces `Created`.

### Consequences
- **Positive**: No duplicate onboarding mail (COMP-1304). The self-service applicant lands signed in on the request's
  wizard without a second login.
- **Negative**: TDR-CORE-0110's "set-password email on create" now holds only for admin invitations; until the PO folds
  this record into it, the two must be read together. The self-service path fails if a Keycloak lacks the two
  provider jars — the symptom is a stock reset-credentials screen or no access-code mail.
- **Neutral**: The unclaimed/claimed distinction and the `sub` as the request↔account link are unchanged.

## Implementation Plan

1. **Phase 1** (COMP-1014): BFF `/reset-credentials` redirect; realm reset-credentials flow with email OTP;
   SPA hand-off after intake.
2. **Phase 2** (COMP-1304): intake carries `AccountOrigin` on the `Created` event; `ApplicantSetPasswordListener` mails
   only an `ADMIN_INVITATION`. The self-service browser e2e becomes `SelfServiceIntakeEmailOtpBrowserE2EIT`, proving
   the real access-code round-trip.
3. **Phase 3**: PO to decide whether to promote this into, or supersede part of, TDR-CORE-0110.

## Related Documents

- [TDR-CORE-0110](TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md) — account provisioned
  at intake; its set-password mail now applies to admin invitations only
- [ADR-00025](../00025-bulk-import-all-or-nothing-intake-grade-gate.md) — bulk import, the
  admin-invitation path
- [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) — why the SPA reaches Keycloak only via a BFF redirect

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-30 | Proposed | Initial proposal (COMP-1304), recording the self-service switch made under COMP-1014 |
| 2026-10-12 | Proposed | Admin-invitation path superseded by [TDR-CORE-0076](TDR-CORE-0076-invited-applicant-claims-account-via-email-otp-from-asr-sent-invitation.md) (COMP-1523); self-service decision unchanged |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
