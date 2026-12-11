import type { components, paths } from './api-types.gen'

/**
 * Contract-typed aliases re-exported from the generated OpenAPI types
 * (TDR-CORE-0010). The whole UI names domain shapes through this module, so a
 * backend contract change (a renamed field, a dropped status) surfaces as a
 * TypeScript error at the seam rather than as runtime drift. Never hand-author
 * these shapes — they are the backend's by construction (ADR-00004).
 */
export type OnboardingRequest = components['schemas']['OnboardingReqResp']

/**
 * The association back office's view of an onboarding request: every
 * {@link OnboardingRequest} field plus the flag trio and the reminder
 * pair, staff's own record about an applicant. Read from the admin queue
 * (`GET /v1/onboarding-requests`) and from byId when the caller is an
 * association admin — never from `mine` or intake, which always carry the
 * applicant shape.
 */
export type AdminOnboardingRequest = components['schemas']['AdminOnboardingReqResp']

export type OnboardingStatus = components['schemas']['OnboardingRequestStatus']

export type Identifier = components['schemas']['IdentifierResp']

export type Evidence = components['schemas']['EvidenceResp']

/**
 * What an applicant's uploaded document is (the upload's optional `kind`
 * part): a mandate, or a register extract where the request's country admits
 * one on the identifier (the KBO number of a Belgian request).
 */
export type EvidenceUploadKind = NonNullable<
  paths['/v1/onboarding-requests/{requestId}/identifiers/{identifierId}/evidence']['post']['requestBody']['content']['multipart/form-data']['kind']
>

/** One created row a soft rule warned about: a translation key and the values its message names, never a sentence. */
export type RowWarning = components['schemas']['ImportRowWarningResp']

/** A Background Task the caller started, in its derived state (TDR-CORE-0085). */
export type BackgroundTask = components['schemas']['BackgroundTaskResp']

/** How a finished Background Task ended: one variant per outcome key, each carrying only the data its message needs. */
export type TaskOutcome = components['schemas']['TaskOutcomeResp']

/** A bulk import that created every row: the created request ids and the duplicate-open-request warnings. */
export type ImportSucceeded = components['schemas']['BulkImportSucceededResp']

/** The 202 of a bulk upload whose rows passed their checks: the Background Task that commits them, and their count. */
export type ImportAccepted = components['schemas']['ImportAcceptedResp']

export type Evaluation = components['schemas']['EvaluationResp']

export type CheckResult = components['schemas']['CheckResultResp']

/**
 * One attestation a check read to reach its outcome, with the support its
 * evidence gave it (TDR-CORE-0070). `evidenceId` names the evidence row the modal
 * resolves.
 */
export type AttestationRead = components['schemas']['AttestationRead']

/**
 * One per-check override the admin submits with Accept (COMP-913): the id of
 * the check to waive plus why. Honoured only for a check the evaluation reports
 * as `overridableAtApproval`; the service refuses an override naming an
 * unknown or already-good check, and the reason lands in the audit record.
 */
export type CheckOverride = components['schemas']['CheckOverrideReq']

/**
 * The latest Enrichment Run report for a request: whether it SUCCEEDED,
 * FAILED or ended at a guard CONFLICT, with its failureReason, when it ran,
 * and every identifier write the write-guard blocked. Undefined (not this type) is how
 * the seam represents "never enriched" — mirroring {@link Evaluation}'s own
 * 404-to-undefined convention.
 */
export type EnrichmentRun = components['schemas']['EnrichmentRunResp']

/** One check outcome an Enrichment Run moved (COMP-422): `{checkId, before, after}`. */
export type OutcomeChange = components['schemas']['OutcomeChange']

/**
 * A free-text admin note on a request (COMP-423) — distinct from
 * {@link OnboardingRequest.lastDecisionNote}, which a decision (reject/
 * sendBack) overwrites. Visible to every admin, not only its author; adding
 * one never changes the request's status.
 */
export type OnboardingNote = components['schemas']['OnboardingNoteResp']

/** How far the register could name an actor: named, a former user, or not answerable right now. */
export type NameResolution = components['schemas']['NameResolution']

/**
 * One recorded event on a request's activity feed (COMP-424): a real status
 * transition, a marker/lifecycle act (flag/unflag/archive/unarchive/
 * delete), a reminder sent, or a note added — read from the audit trail and
 * the notes table, never derived from the request's current status.
 * `kind` is one of: `created`, `in-progress`, `needs-review`, `sent-back`,
 * `approved`, `declined`, `cancelled` (a real transition, its target status
 * lowercased/hyphenated), or `flagged`, `unflagged`, `archived`,
 * `unarchived`, `deleted`, `reminder-sent`, `note-added`, or a completed
 * eHerkenning step-up, `eherkenning-verified` or `eherkenning-mismatch`.
 */
export type OnboardingActivity = components['schemas']['OnboardingActivityResp']

/**
 * One event in the admin dashboard's cross-request recent-activity feed
 * (GET /v1/onboarding-requests/activity, @RolesAllowed(association-admin),
 * COMP-431): the same recorded-event vocabulary as {@link OnboardingActivity},
 * carrying the owning request's id and legal name so the dashboard can render
 * and link to it without a second read per row.
 */
export type RecentActivity = components['schemas']['RecentActivityResp']

/**
 * One acceptance decision a country requires, with the evidence behind it
 * (TDR-CORE-0016): the label, the decision's own checks in requirement order, and
 * the backend's `suggestedRollup` advisory light. The Decision panel renders
 * one row per entry — never one row per raw check, and never a light it
 * computed itself. A decision may carry no evidence at all, and a check
 * backing two decisions appears under both.
 */
export type AttributeRequirement = components['schemas']['AttributeRequirementResp']

export type Rollup = components['schemas']['Rollup']

/**
 * A recorded admin judgement on a check the register cannot decide itself
 * (e.g. `register.manual-judgement`, `terms.signatory-authorized`): the
 * verdict, its mandatory rationale, who judged it and when, and the evidence
 * examined to reach it where the admin named one. A judgement is not a
 * per-check outcome the service persists — the check's own outcome stays
 * derived from the request and its evidence; this is the audit record behind
 * an `AWAITING_JUDGEMENT` check moving off that outcome.
 */
export type Judgement = components['schemas']['JudgementResp']

/** The verdict a judgement records: `Approved` or `Rejected` — a two-state enum, distinct from an evidence row's own four-state `validationStatus`. */
export type JudgementVerdict = components['schemas']['Verdict']

/**
 * What an approve answers with: the participant the applicant was admitted
 * as, the identifiers that participant now holds, and the rival open requests
 * the admission rejected. No Keycloak organization id — promotion grants none.
 */
export type AdmissionSummary = components['schemas']['ApproveOnboardingResp']

export type SupersededRequest = components['schemas']['SupersededRequestResp']
export type TermsAndConditions = components['schemas']['TermsAndConditionsResp']

/**
 * The caller's own-organization profile (GET /v1/participants/{id}, COMP-397).
 * One aggregate per D4/COMP-385 Q7: legal entity, identifiers, T&C signature,
 * contacts and linked systems, read-only.
 */
export type ParticipantProfile = components['schemas']['ParticipantProfileResp']

/** One row of the caller's own participants (GET /v1/participants/mine) — enough to pick one for the profile read. */
export type ParticipantSummary = components['schemas']['ParticipantSummaryResp']

/**
 * One event on a participant's activity feed (GET
 * /v1/participants/{participantId}/activities, COMP-977): a suspend/
 * reactivate of the participant itself, or a suspend/unsuspend of one of its
 * connected systems. `kind` is one of `suspended`, `reactivated`,
 * `system-suspended`, `system-unsuspended`. Used by the Suspended-banner
 * facts card (COMP-978) to show reason/effective date/actor for the most
 * recent `suspended` entry.
 */
export type ParticipantActivity = components['schemas']['ParticipantActivityResp']

/**
 * A participant identifier as it appears in {@link ParticipantProfile}. Its
 * `validationStatus` is `AttributeWithEvidence.Status` (Pending/Verified/
 * Rejected) — a DIFFERENT enum from {@link Evidence}'s own `validationStatus`
 * (Pending/Approved/Rejected/Expired). Never conflate the two.
 */
export type ParticipantIdentifier = NonNullable<ParticipantProfile['identifiers']>[number]

export type ParticipantTermsAndConditions = NonNullable<ParticipantProfile['termsAndConditions']>

export type ParticipantContact = NonNullable<ParticipantProfile['contacts']>[number]

export type LinkedSystems = NonNullable<ParticipantProfile['linkedSystems']>

/** `AttributeWithEvidence.Status` — the identifier/T&C validation verdict, distinct from an evidence row's own status. */
export type AttributeValidationStatus = NonNullable<ParticipantIdentifier['validationStatus']>
/** `Participant.Status` — active/suspended participation, distinct from the onboarding-request lifecycle. */
export type ParticipantStatus = NonNullable<ParticipantProfile['status']>

export type System = components['schemas']['SystemResp']
export type SystemDetails = components['schemas']['SystemDetailsResp']

export type AuditRecord = components['schemas']['AuditRecordResp']
/** One entry of a system's audit trail: an audit record plus the resolved name of whoever acted. */
export type SystemAuditEntry = components['schemas']['SystemAuditEntryResp']
export type AuditAction = components['schemas']['Action']

/**
 * The onboarding lifecycle's backend-owned global settings (GET
 * /v1/onboarding/settings, COMP-580): the single source of truth for policy
 * thresholds such as the Overdue marker's inactivity window, shared with the
 * (future) reminder-mail trigger so the two never disagree.
 */
export type OnboardingSettings = components['schemas']['OnboardingSettingsResp']
