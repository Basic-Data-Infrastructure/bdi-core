---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0076: Invited Applicant Claims the Account via Email OTP, From an ASR-Sent Invitation

*Date: 2026-10-12*  
*Status: Proposed*  
*Deciders: oadham*

## Context and Problem Statement

[TDR-CORE-0072](TDR-CORE-0072-self-service-applicant-claims-account-via-email-otp.md) split account claiming by who started the
intake: a self-service applicant claims through the reset-credentials email-OTP hand-off in the same tab, while an
**invited applicant** (an admin created the request on their behalf — bulk import or a single admin-created request,
`AccountOrigin.ADMIN_INVITATION`) keeps the
[TDR-CORE-0110](TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md) set-password mail.
That mail is sent by Keycloak itself: after the intake commits, `ApplicantSetPasswordListener` calls
`ApplicantAccountProvisioner.triggerSetPassword`, which calls the Keycloak Admin API's `executeActionsEmail`
(`UPDATE_PASSWORD`, `UPDATE_PROFILE`). The link is a `login-actions/action-token`.

Two problems with that path:

- The action token expires. An invited applicant who opens the mail late finds a dead link (COMP-723).
- COMP-906, COMP-907 and COMP-1114 were fixed on the self-service email-OTP path only. The invited applicant's
  action-token path never received those fixes, so for them the issues remain open.

TDR-CORE-0072 considered "email OTP for everyone" (its Option 3) and rejected it because an invited applicant would receive
two mails: one to start the flow, then the access code. This record revisits that trade-off for the admin-invitation
path only (COMP-1523).

## Considered Options

### Option 1: Keep the Keycloak-sent set-password link (TDR-CORE-0072 as written)
- **Description**: No change; Keycloak mails the action-token link.
- **Pros**: One mail per applicant; no new template in ASR.
- **Cons**: The link expires (COMP-723); COMP-906, COMP-907 and COMP-1114 stay unfixed for invited applicants; two
  claim paths to keep working; the invitation copy lives in the Keycloak theme,
  steered by account attributes stamped at provisioning.

### Option 2: ASR mails an invitation linking into the email-OTP flow *(chosen)*
- **Description**: After commit, ASR sends the invitation itself through `EmailProvider`. Its link is the participant
  portal BFF's `/reset-credentials?request-id=<id>&sub=<sub>` — the same hand-off the self-service SPA navigates to.
  The BFF adds `client_id` and `redirect_uri` and redirects into Keycloak's reset-credentials flow, which mails the
  access code.
- **Pros**: One claim path for every applicant, so the COMP-906, COMP-907 and COMP-1114 fixes made on the email-OTP
  path now reach invited applicants too. The link carries no token, so it never expires; an old mail stays
  valid. The BFF stays the single source of `client_id` and `redirect_uri`, so the mail survives a later change of
  client or Keycloak host. The invitation copy lives in one ASR template.
- **Cons**: Two mails per invited applicant (invitation, then access code) — the cost TDR-CORE-0072 declined. The mail
  discloses the account `sub` (to that account's own mailbox only).

### Option 3: ASR mails a direct Keycloak `login-actions/reset-credentials` link
- **Description**: As Option 2, but the link skips the BFF and carries `client_id` and `redirect_uri` itself.
- **Pros**: One fewer hop.
- **Cons**: asr-service would hold a second copy of the client id that must agree with the BFF's; the mail would carry
  Keycloak's host, which [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) keeps
  behind the BFF; a host or client change breaks every mail already sent.

### Option 4: A signed, expiring ASR token in the link
- **Description**: As Option 2, but the BFF verifies an ASR-issued token before redirecting.
- **Pros**: The `sub` is not in plain sight.
- **Cons**: Reintroduces the expiry COMP-723 removes, and adds nothing: the access code mailed to the inbox is already
  the proof of mailbox ownership.

## Decision Outcome

**Chosen option**: Option 2 — an invited applicant claims the account through the same email-OTP step as a self-service
applicant, entered from an ASR-sent invitation whose link points at the BFF's `/reset-credentials`.

### Rationale
The second mail is accepted in exchange for a link that never expires and a single claim path — the path that already
carries the COMP-906, COMP-907 and COMP-1114 fixes, which the action-token path never had. The OTP, not the link,
proves ownership of the mailbox, so the link needs no secret; routing it through the BFF keeps client and redirect in
the one place that already owns them for self-service.

### Consequences
- **Positive**: COMP-906, COMP-907 and COMP-1114 are fixed for invited applicants, not only for self-service ones.
  Old invitation mails stay usable (COMP-723). The invited applicant lands signed in on the request's edit
  page under the BFF's client. ASR owns the invitation copy, its locale and its recipient, all read from the
  `OnboardingRequest` (`applicantEmail`, `applicantName`, `legalName`, `preferredLocale()` with the account locale as
  fallback) — the same sources `EmailOnboardingRequestListener` already uses.
- **Negative**: Two mails per invited applicant; the invitation copy says a code will follow so the second mail is
  expected. The link works after the account is claimed: it then acts as an OTP-gated password reset landing on the
  request's edit page — accepted, as it is the forgot-password flow. Invitations already sent as action-token links
  before deployment are left to expire; an admin can re-invite by re-importing (a reused unclaimed account counts as
  created). Because the link never expires, anyone holding it can make Keycloak mail the applicant a fresh access code
  as often as they open it; Keycloak does not throttle that send. The BFF cannot limit it, as it only redirects to
  Keycloak's public `login-actions/reset-credentials`, which can be called directly — the same exposure Keycloak's own
  forgot-password form has for anyone who knows the address. Accepted for now; the mitigation, if needed, is a per-IP
  rate limit on that path at the ingress.
- **Neutral**: TDR-CORE-0072's self-service decision is unchanged; only its admin-invitation half is superseded. Each
  applicant no longer receives "exactly one mail". `AccountOrigin` still decides whether intake sends an invitation.
  Keycloak's access-code mail stays generic; required actions and the realm's reset-credentials flow are realm
  configuration, outside this record.

## Implementation Plan

1. **Invitation mail (COMP-1523)**: replace `ApplicantSetPasswordListener` with an `ApplicantInvitationListener` that,
   for an `ADMIN_INVITATION` with a created or unclaimed `sub`, sends the invitation via `EmailProvider` on the import's
   own thread after commit, so the invitations are out by the time the import returns. A failed send throws, exactly as
   the Keycloak-sent mail's trigger did; the container logs an after-commit observer's exception rather than
   propagating it, so it does not reach the admin. Surfacing failed invitations in the import response is separate work. The
   new ASR template ports the current Keycloak invitation copy (nl, en, de) with the new link and one sentence
   announcing the access code.
2. **Remove the Keycloak-sent path**: drop `ApplicantAccountProvisioner.triggerSetPassword`, the
   `asr.onboarding.keycloak.activation.client-id` setting, and the invitation-steering account attributes (origin,
   organisation name) with their `ensureAccount` parameters; locale stays.
3. **Rename the portal origin setting**: `asr.onboarding.keycloak.activation.redirect-base-uri` becomes a
   portal-named setting (e.g. `asr.onboarding.participant-portal.base-uri`) across its readers, tests and the
   `infrastructure/azure-cluster` env patch and kustomize replacement. The `localhost` default moves to `%dev`/`%test`
   only, so an environment still setting the old env var fails at boot rather than mailing localhost links.
4. **Tests**: `ActivationSetPasswordBrowserE2EIT` is replaced by `InvitedApplicantEmailOtpBrowserE2EIT`, proving the
   real-stack-only claim: an ASR-sent mail's link, through the BFF and the realm flow, yields an access code and lands
   signed in on the request's edit page; the `AGENTS.md` list of kept tier-4 classes follows. Tier-3 helpers that
   match action-token links are adapted on `test/COMP-1523-<slug>` per
   [TDR-CORE-0073](TDR-CORE-0073-agents-fix-and-extend-test-automation-on-a-merged-test-branch.md).

## Related Documents

- [TDR-CORE-0072](TDR-CORE-0072-self-service-applicant-claims-account-via-email-otp.md) — self-service email OTP; its
  admin-invitation half is superseded here
- [TDR-CORE-0110](TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md) — account
  provisioned at intake; its set-password mail no longer applies to any path
- [ADR-00025](../00025-bulk-import-all-or-nothing-intake-grade-gate.md) — bulk import, mail
  strictly after commit
- [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) — the SPA (and now the mail) reaches
  Keycloak only via a BFF redirect

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-12 | Proposed | Initial proposal (COMP-1523), from a grilling session with the developer |
| 2026-10-14 | Proposed | Records the unthrottled access-code send as an accepted risk, from code review (COMP-1523) |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
