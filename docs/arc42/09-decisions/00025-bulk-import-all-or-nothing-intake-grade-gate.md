---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00025: Bulk Import is All-or-Nothing at the Intake-Grade Gate, with a Single-Transaction Persist, an In-Transaction Account Saga and Post-Commit Mail

*Date: 2026-07-09*
*Status: Proposed*
*Deciders: Hartmut Benz*

## Context and Problem Statement

Bulk import (an association admin uploading one `.xlsx`, one row → one Onboarding Request, *namens de aanvrager*) has
had three competing designs:

1. **The demo-era implementation** (the first association's spreadsheet bulk-import decision, still the code on `main`):
   per-row best-effort. Each row runs Bean Validation plus
   `OnboardingRequestService.save(req, adminSub)` in its own transaction; bad rows are reported transiently in
   `ImportResultResp.failed[]` and lost; good rows are created — provisioning the applicant's Keycloak account **and**
   sending the set-password mail immediately, exactly like self-service intake.
2. **The first association's distinct-workflow ADR / REQ-20260625** (Proposed, never built): a distinct workflow — failed rows *persisted* for admin repair,
   per-row independence as an explicit NFR ("one bad row cannot abort the batch"), a `source` /
   `batchId` / `invitedAt` schema, mail withheld until a deliberate admin **Invitation** action. ADR-00024 already
   retired its Validity half.
3. **ADR-00024's Phase-3 sketch** (deferred to "a future ADR" — this one):
   all-or-nothing gated by the **Onboarding Evaluator**, requiring checks that accept a transient, unpersisted
   aggregate.

The stakeholder ruling of 2026-07-09 (this record's driver; REQ-20260625's premises are withdrawn, no replacement REQ)
resolves the competition: keep the Excel format, validate every row with **the same rules a self-service intake faces**,
create **nothing** when any row is invalid, and — when every row is valid — process rows the same way self-service
intake does. A successful response must mean *fully* successful: no hidden post-response failures such as Keycloak
account creation.

## Considered Options

### Option 1: Distinct admin-owned workflow (the first association's earlier ADR)

- **Description**: Persist failed rows as repairable incomplete requests; defer first contact to an admin-triggered
  Invitation; add
  `source`/`batchId`/`invitedAt` columns and admin-scoped editing.
- **Pros**: Admin repairs in the back office; deliberate first contact; uploads traceable and groupable.
- **Cons**: Large schema + lifecycle surface for an unproven need; relaxed invariants (nullable identifier) erode the
  flat lifecycle core; repair in a web form duplicates what the spreadsheet already is — the natural repair medium.
  Never implemented.

### Option 2: Evaluator-gated all-or-nothing (ADR-00024 Phase-3 sketch)

- **Description**: Run the per-country Onboarding Evaluator on each prospective row pre-commit; commit only when no row
  has a submit-blocking Check failing.
- **Pros**: One judgement seam for everything; per-country strictness applies to bulk automatically.
- **Cons**: Holds bulk rows to a *stricter* bar than the applicant's own anonymous intake, although the admin acts
  *namens de aanvrager*;
  `OnboardingEvaluator.getAttributeRequirements(OnboardingRequest)` operates on persisted aggregates — transient
  evaluation is new machinery; self-service intake is deliberately *not* evaluator-wired (ADR-00024), so bulk would
  diverge from the path it claims to replicate.

### Option 3 (chosen): Intake-grade all-or-nothing, single transaction, account saga, mail last

- **Description**: Gate each row with exactly the self-service intake rules; any invalid row fails the whole upload with
  nothing persisted; a fully valid file is committed in one transaction with Keycloak provisioning inside it
  (compensated on failure) and every mail strictly after commit.
- **Pros**: One validation bar shared with intake (DRY); repair medium is the spreadsheet itself; green response cannot
  lie; no new schema.
- **Cons**: A Keycloak outage mid-batch needs a manual compensation saga; a deferred-invitation flow, if UX ever wants
  it, must be revived from git.

## Decision Outcome

**Chosen option**: Option 3.

1. **Gate = intake-grade validation, evaluator stays out.** Per row: owner-supplied import mapping (the first association's spreadsheet
   mapping is an example, not a Core requirement), Bean
   Validation on the canonical
   `CreateOnboardingReq`, and the no-active-participant rule. A duplicate *open* request for an identifier remains
   **allowed with a warning**
   (COMP-15) — bulk matches the applicant's own bar, no more, no less. The Onboarding Evaluator is not consulted (its
   gates apply later in the lifecycle, as for any request).
2. **All-or-nothing on bad data.** Any invalid row → **HTTP 400**, one RFC 9457 `ProblemDetails` (the service-wide error
   contract), `errors[]`
   entries addressing rows as `field: "row[N].<column>"`. Active-participant conflicts are reported as row errors like
   any other, never as a mid-batch
    409. Whole-file problems (not `.xlsx`, missing headers) keep their existing plain 400. Repair happens in the
         spreadsheet and re-upload — never on persisted rows.
3. **No per-row Keycloak pre-check.** Under the reuse-existing-account policy no per-row lookup can fail (exists →
   reuse; absent → create), and any check is TOCTOU; the in-transaction saga is the real guarantee. A single liveness
   probe before the transaction fails fast with 503 when Keycloak is down.
4. **Success = 200 `{created, warnings[]}`.** `warnings[]` carries the COMP-15 duplicate-open-request rows
   (`{row, message}`); an empty list means clean. The best-effort `failed[]`/`RowProblemResp` machinery is retired. (Superseded on the response shape by Amendment 1: an upload is answered `202` and commits as a background task.)
5. **One deep seam method**:
   `OnboardingIntake.importAll(List<IntakeRow>, UUID createdBy)`, each `IntakeRow` carrying its real sheet row. Behind
   the ADR-00022 seam it re-validates all rows (throwing one aggregate exception the `GlobalExceptionMapper` renders as
   the 400 above), then runs the persist + provision saga and returns created count + warnings.
   `BulkImportService` reduces to parse → map → `importAll` → respond. The one exception: a sheet with an unmappable
   row never reaches `importAll`; `BulkImportService` runs the same gate through the non-persisting
   `OnboardingIntake.validateRows` and reports its errors together with the mapping errors in one 400.
   `save()` is refactored internally to share the persist/provision parts; the self-service path's behaviour is
   unchanged.
6. **Single transaction with an in-transaction account saga, mail last.**
   Persist all rows in one transaction; still inside it, provision all Keycloak accounts (**no mails**), stamping
   `applicantUserId`. Any provisioning failure → compensating deletion of the accounts *created by this batch* (never
   pre-existing reused ones) → the transaction rolls back — zero rows, zero mails (all `Submitted` listeners are
   `TransactionPhase.AFTER_SUCCESS`). Only after commit do the confirmation mails fire and the set-password mails go out
   for newly created accounts. This deviates from TDR-CORE-0110's per-request provisioning order *inside the bulk path
   only*; its invariant — no committed request with a null
   `applicantUserId` — is preserved, batch-wide. (The set-password mail is superseded by Amendment 1: an ASR-sent invitation and an email-OTP account claim; rows land in `Created`.)
7. **Compensation is best-effort, the system self-heals.** An undeletable orphan account is WARN-logged (email + sub,
   with mitigation text). The root sting — a later intake reusing a password-less orphan and therefore never mailing
   set-password — is fixed at the source: the account provisioner's reuse path treats an account **without any password
   credential** as newly created and sends the set-password mail. This also repairs the pre-existing lost-mail gap for
   ordinary reused accounts. (Superseded on the mail by Amendment 1: an unclaimed reused account is invited again; no set-password mail exists.)
8. **Retired** (revivable from git when UX asks for deferred invites):
   `source`, `batchId`, `invitedAt`, the admin **Invitation** action, persisted-failed-row repair, per-row independence.
   Bulk provenance, where needed, is `createdBy != null`.

### Rationale

- **Business alignment**: the admin acts *namens de aanvrager* — the row must clear exactly the bar the applicant would
  clear alone; a green upload the admin can trust beats a partially-created batch needing forensics.
- **Technical considerations**: reuses the existing validation, seam and RFC 9457 conventions; the AFTER_SUCCESS
  listener design already makes
  "mail only on commit" free once provisioning stops mailing mid-transaction.
- **Risk assessment**: the manual saga is the cost of green-means-green; its failure mode (orphan accounts) is rare (two
  Keycloak outages in one request), logged, and self-healing via the credentials-aware reuse path.
- **Cost/benefit**: deletes speculative schema and a second create path; the only new machinery is the aggregate
  row-error exception and the compensation loop.

### Consequences

- **Positive**: green response cannot hide failures; nothing to repair in the back office; one validation bar, one seam
  method, one transaction boundary.
- **Negative**: very large uploads hold one long transaction incl. N remote Keycloak calls (acceptable at current
  volumes; revisit if batches grow); deferred-invitation UX requires reviving retired concepts.
- **Neutral**: The first association's distinct-workflow ADR is superseded; ADR-00024's Phase-3 bulk item and the glossary's distinct-workflow terms
  (*Source*, *Invitation*, *Import batch*)
  are withdrawn.

## Implementation Plan

1. Extract `save()` internals into shared persist / provision parts; add
   `OnboardingRequestService.importAll(...)` with the aggregate row-error exception and its 400 mapping.
2. Rework `BulkImportService` + response DTOs (`{created, warnings[]}`); remove `failed[]`/`RowProblemResp`; add the
   Keycloak liveness probe.
3. Implement the in-transaction provisioning saga with compensating deletes and WARN logging; move set-password mailing
   after commit.
4. Fix the account provisioner's reuse path: no password credential → treat as created (set-password mail).
5. Update `bdi-core/docs/arc42/12-glossary/GLOSSARY.md` (rewrite *Bulk import*; drop *Source*, *Invitation*, *Import batch*) and ADR-00024's bulk
   references; repurpose Jira COMP-175.

## Compliance and Validation

- [ ] Security review completed
- [ ] Performance impact assessed
- [ ] Integration impact evaluated
- [ ] Documentation updated
- [ ] Stakeholder approval obtained

## Amendment 1 (2026-11-14): as-built alignment — email-OTP account claim replaces the set-password mail; background commit

### Context

Rulings 6 and 7 speak of set-password mails. That mail no longer exists on any path: [TDR-CORE-0072](tdr/TDR-CORE-0072-self-service-applicant-claims-account-via-email-otp.md) replaced it for self-service applicants and [TDR-CORE-0076](tdr/TDR-CORE-0076-invited-applicant-claims-account-via-email-otp-from-asr-sent-invitation.md) for invited (bulk-imported) applicants. Both records cite this ADR; this ADR cited neither. While checking, two further divergences came up: the response contract of ruling 4 and the status name in ruling 6. This amendment records the as-built state. The decision — all-or-nothing at the intake-grade gate, one transaction, an account saga inside it, mail only after commit — stands.

### As built

1. **No set-password mail (rulings 6 and 7).** `ApplicantAccountProvisioner.triggerSetPassword` is gone. A bulk-imported applicant is an [`AccountOrigin.ADMIN_INVITATION`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/AccountOrigin.java) and receives an invitation that ASR itself sends ([`ApplicantInvitationListener`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/ApplicantInvitationListener.java)). Its link leads through the participant portal BFF into Keycloak's reset-credentials flow, which mails a six-digit access code; entering the code claims the account (TDR-CORE-0076). An invited applicant therefore gets two mails, and the link does not expire.
2. **Mail is still strictly after commit, but asynchronous.** The invitation is recorded as `QUEUED` in the audit trail inside the import transaction and dispatched after commit on a bounded executor ([TDR-CORE-0077](tdr/TDR-CORE-0077-asynchronous-applicant-invite-dispatch.md)), so a failed send is reported in the audit trail (`FAILED`), not in the import's response. A rolled-back import sends nothing, as decided.
3. **The self-healing rule of ruling 7 is kept in a new form.** [`ApplicantAccountProvisioner.ensureAccount`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ApplicantAccountProvisioner.java) reports a reused account as `created` when it has no password credential and no linked identity provider, that is, when it was never claimed ([`ProvisionedAccount`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/ProvisionedAccount.java)); such an account is invited again. Compensation deletes only accounts this import `minted`, never a reused one ([`MintedAccountsRollbackCompensation`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/MintedAccountsRollbackCompensation.java)).
4. **Status name and confirmation mail (ruling 6).** Imported rows land in `Created`, not `Submitted` ([ADR-00012](00012-onboarding-request-lifecycle-transition-seam.md) Amendment 2). Intake into `Created` sends no confirmation mail ([`EmailOnboardingRequestListener`](../../../bdi-core-runtime/src/main/java/org/bdinetwork/asr/onboarding/internal/EmailOnboardingRequestListener.java)); the only mail an imported applicant gets at import time is the invitation, or a confirm-application mail when the request awaits confirmation by the holder of an already claimed account.
5. **Response contract (ruling 4).** A valid file is answered `202 {taskId, total}` and the all-or-nothing commit runs as a Background Task; created ids and duplicate-open warnings are read from the task's outcome ([TDR-CORE-0085](tdr/TDR-CORE-0085-background-tasks-status-table-no-resume-stale-on-read.md), `BulkImportService` in the association application). A bad file is still answered at once with the 400 of ruling 2. The synchronous `200 {created, warnings[]}` of ruling 4 no longer exists for an upload.
6. **Unchanged and built as decided.** The intake-grade gate (rulings 1 and 2), the Keycloak liveness probe (ruling 3), the seam `OnboardingIntake.importAll` and `validateRows` (ruling 5), and the retirements of ruling 8.

### What this amendment does not decide

- **Whether "a successful response must mean fully successful" still holds.** With TDR-CORE-0085 the upload's response is an acceptance, and success is learned from the task. TDR-CORE-0085 also records that a server killed mid-commit leaves the minted accounts behind, unclaimed and without a request. Whether that is an acceptable reading of the 2026-07-09 stakeholder ruling remains with the decider of this ADR; TDR-CORE-0085 does not cite this ADR.
- **The claim mechanism itself.** Email OTP, the non-expiring link and its unthrottled code mail are decided, with their accepted risks, in TDR-CORE-0072 and TDR-CORE-0076, both `Proposed`. This amendment only points to them.

## Related Documents

- The first association's earlier ADR (bulk import as a distinct source with orthogonal validity) — superseded by this record
- [TDR-CORE-0110](tdr/TDR-CORE-0110-applicant-keycloak-account-provisioned-at-intake.md) — provisioning-at-intake; bulk-path ordering
  deviation recorded here
- [ADR-00022](00022-module-seam-pattern.md) — the seam `importAll` lives behind
- [ADR-00024](00024-onboarding-evaluator-seam.md) — evaluator seam; its Phase-3 bulk item is withdrawn in favour of this
  record
- `REQ-20260625-COMP-bulk-import-distinct-workflow.md` (removed from the repository on 2026-07-28, recoverable from git history) — prior requirement whose premises the
  2026-07-09 ruling withdrew
- Association implementation example: the first association's spreadsheet bulk-import decision (in its repository) — spreadsheet-to-request mapping
- COMP-140, COMP-175, COMP-15 (Jira)

## Status History

| Date       | Status   | Notes                                                                                       |
|------------|----------|---------------------------------------------------------------------------------------------|
| 2026-07-09 | Proposed | Captured from the grill-with-docs session on the stakeholder's 2026-07-09 bulk-flow ruling. |
| 2026-10-08 | Proposed | Amended (COMP-1490): the seam takes `IntakeRow`s carrying their real sheet row, and a sheet with an unmappable row is gated before the seam via `validateRows`, so mapping and gate errors arrive in one report. A clean sheet still goes straight to `importAll`, keeping its 503-first Keycloak probe. The decision is unchanged |
| 2026-11-14 | Proposed | Factual correction: the link to the prior REQ document pointed at a file removed on 2026-07-28; turned into a plain reference. Decision unchanged. |
| 2026-11-14 | Proposed | Amendment 1: as-built alignment — the set-password mail of rulings 6–7 is replaced by an ASR-sent invitation and an email-OTP account claim (TDR-CORE-0072, TDR-CORE-0076), dispatched asynchronously after commit (TDR-CORE-0077); an upload answers `202` and commits as a background task (TDR-CORE-0085). Decision unchanged |
| 2026-12-08 | Proposed | Clarified that the Core intake gate is independent of the association's spreadsheet mapping, which is an implementation example. |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded ADR keeps its file; only its
status changes to `Superseded by NNNNN`.*
