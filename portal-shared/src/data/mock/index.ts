import {
  ImportFileError,
  ImportValidationError,
  type FieldOption,
  type IntakeCountry,
  type IntakeDescriptor,
  type OnboardingDataSource,
} from '..'
import { ApiError, ConflictError, ValidationError } from '../api'
import type {
  AdminOnboardingRequest,
  AdmissionSummary,
  CheckOverride,
  CheckResult,
  AttributeRequirement,
  EnrichmentRun,
  Evaluation,
  Evidence,
  EvidenceUploadKind,
  Identifier,
  BackgroundTask,
  ImportAccepted,
  Judgement,
  JudgementVerdict,
  OnboardingActivity,
  OnboardingNote,
  OnboardingRequest,
  OnboardingSettings,
  ParticipantActivity,
  ParticipantProfile,
  ParticipantSummary,
  RecentActivity,
  Rollup,
  TermsAndConditions,
  System,
  SystemDetails,
  SystemAuditEntry,
} from '../types'

import {
  approvalBlocks,
  isNotGood,
  overridableApprovalBlocks,
} from '../../lib/checkSeverityRules'
import { statesAllowing } from '../../lib/onboardingLifecycle'
import { isPendingDecision } from '../../lib/requestQueue'
import { isReminderEligible } from '../../lib/requestMarkers'
import { systemAuditPayload } from '../../lib/systemAuditPresentation'
import { IMPORT_OUTCOME } from '../../lib/bulkImportOutcome'
import { MANDATE_EVIDENCE_TYPE, REGISTER_EXTRACT_DOCUMENT, registerExtractIdentifierId } from '../../lib/wizardVerification'

import {
  buildAwaitingHolderRequest,
  buildHolderDeclinedRequest,
  buildOnboardingRequestFixtures,
  type MockQueueRow,
} from './fixtures'
import {
  ALL_PARTICIPANT_SUMMARIES,
  PARTICIPANT_ACTIVITY_FIXTURE,
  PARTICIPANT_PROFILES_BY_ID,
  PARTICIPANT_SUMMARIES_SINGLE,
} from './participantFixtures'

/** The deterministic participant id the mock admits every applicant as. */
const MOCK_PARTICIPANT_ID = '00000000-0000-4000-8000-000000000001'

/** The deterministic admin id the mock stamps every flag with (COMP-413). */
const MOCK_ADMIN_USER_ID = '00000000-0000-4000-8000-000000000002'
const MOCK_ADMIN_NAME = 'Admin User'

/**
 * Mock implementation of the onboarding data seam (TDR-CORE-0010 Phase 1): an
 * in-memory queue seeded from the static fixtures so admin-portal screens can
 * be built — and their lifecycle flows exercised — before asr-service is wired
 * up. Kept behind the seam so it also serves as the Playwright fixture point
 * after coupling. Guards mirror the contract's 409s: illegal transitions
 * reject instead of silently succeeding, so screens are forced to gate their
 * actions on status exactly like they will against the real API.
 */

const clone = <T>(value: T): T => structuredClone(value)

const daysAgo = (days: number) =>
  new Date(Date.parse('2026-08-04T09:00:00Z') - days * 86_400_000).toISOString()

/**
 * The mock's one backing store, admin-shaped: it stands in for the real
 * database row, which every role reads a projection of. The applicant
 * (`mine`/byId-as-owner/intake) surface must never leak the flag trio or the
 * reminder pair, so those reads go through {@link toApplicantView} rather
 * than returning a queue row directly, mirroring the backend's
 * `OnboardingReqResp`/`AdminOnboardingReqResp` factories.
 */
let queue: MockQueueRow[] = buildOnboardingRequestFixtures()

/** Strips the admin-only annotations a queue row carries, for the applicant-facing reads. */
function toApplicantView(row: MockQueueRow): OnboardingRequest {
  return {
    id: row.id,
    status: row.status,
    createdAt: row.createdAt,
    submittedAt: row.submittedAt,
    updatedAt: row.updatedAt,
    lastDecidedAt: row.lastDecidedAt,
    legalName: row.legalName,
    identifiers: row.identifiers,
    applicantName: row.applicantName,
    applicantEmail: row.applicantEmail,
    street: row.street,
    houseNumber: row.houseNumber,
    addition: row.addition,
    postalCode: row.postalCode,
    city: row.city,
    countryCode: row.countryCode,
    intakeCountry: row.intakeCountry,
    participantId: row.participantId,
    applicantUserId: row.applicantUserId,
    lastDecisionNote: row.lastDecisionNote,
    warning: row.warning,
    termsAndConditionsSigned: row.termsAndConditionsSigned,
    evidenceDetails: row.evidenceDetails,
    rollup: row.rollup,
    representativeRole: row.representativeRole,
    representativePhone: row.representativePhone,
    website: row.website,
    awaitingHolderConfirmation: row.awaitingHolderConfirmation ?? false,
    cancellationReason: row.cancellationReason,
  }
}

/**
 * Requests an enrichNow (COMP-422) has run against — evaluationFor reads this
 * to move `sanctions.screening` SATISFIED regardless of status, so a
 * stale-vs-fresh evaluation is genuinely observable rather than merely
 * asserted on the call.
 */
let enrichedRequestIds = new Set<string>()

/**
 * Old Harbour Traders NV — the one fixture request whose Enrichment Run is always FAILED, with a `failedStep` on its
 * outcome, so dev mode shows the enrichment-failure banner rendering a localized step name rather than a raw
 * `getName()` value. Chosen because it is never mounted or asserted on by a vitest spec: every other fixture request
 * is, and a spec that mounts a request drives {@link enrichNow} on mount, so giving one of those a standing FAILED
 * result would flip an existing, unrelated assertion.
 */
const FAILED_ENRICHMENT_REQUEST_ID = '88888888-8888-8888-8888-888888888888'

/** The always-FAILED Enrichment Run {@link enrichNow} records for {@link FAILED_ENRICHMENT_REQUEST_ID}. */
function failedEnrichmentRunFixture(): EnrichmentRun {
  return {
    id: mintEnrichmentRunId(),
    trigger: 'MANUAL',
    status: 'FAILED',
    failureReason: 'BeReviewEnricher: register unreachable',
    blockedWrites: [],
    enricherOutcomes: [
      {
        enricher: 'BeReviewEnricher',
        outcome: 'FAILED',
        failureReason: 'register unreachable',
        failedStep: 'BeKboEnricher',
      },
    ],
    ranAt: new Date().toISOString(),
  }
}

let enrichmentRuns = new Map<string, EnrichmentRun>()

/** A request's free-text admin notes (COMP-423), newest first, keyed by request id; `[]`/unset when none. */
let notesByRequestId = new Map<string, OnboardingNote[]>()

/**
 * The live admin judgement per request and check id: at most one per pair,
 * exactly like the service's own single live judgement row —
 * `expireJudgement` clears the slot, `recordJudgement` refuses while one
 * already stands (a `ConflictError`, mirroring the real expire-then-record
 * rule) and fills it otherwise. A check's own outcome (`evaluationFor` below)
 * is derived from this map, never persisted as a separate "outcome" field —
 * recording a judgement is the only write; the checklist's outcome always
 * follows it.
 */
let judgementsByRequest = new Map<string, Map<string, Judgement>>()

/** The administrator every mock judgement is recorded by, named the way the service's identity resolver names one. */
const MOCK_JUDGE = { id: '8f1a0b2c-3d4e-5f60-8712-93a4b5c6d7e8', name: 'Mock Admin', resolution: 'Known' } as const

/**
 * A request's live judgements as the admin read carries them: one `AdminJudgement` evidence row
 * each, with the details the service's `AdminJudgementEvidenceDetailsProvider` fills in.
 */
function judgementRows(requestId: string): Evidence[] {
  return [...(judgementsByRequest.get(requestId)?.values() ?? [])].map((judgement) => ({
    id: judgement.evidenceId,
    type: 'AdminJudgement',
    validationStatus: judgement.verdict,
    source: 'ByAdmin',
    createdAt: judgement.judgedAt,
    createdBy: MOCK_JUDGE,
    details: { judgedBy: MOCK_JUDGE, judgedAt: judgement.judgedAt, rationale: judgement.rationale },
  }))
}

/**
 * The admin's answers to the acceptance decisions, per request and decision id
 * (COMP-896). Held here rather than derived from the checks: the answer is the
 * admin's own judgement, persisted between visits and revisable, so the mock
 * has to remember it exactly like the `onboarding_decision_attribute` row the
 * service upserts. A decision absent from the inner map is unanswered, which
 * the evaluation reads out as `Pending`.
 */
let decisionAnswers = new Map<string, Map<string, 'Verified' | 'Rejected'>>()

/**
 * A request's real, recorded activity feed (COMP-424), newest first, keyed by request id — genuinely recorded
 * events, not values re-derived from the request's current status (the real backend's own distinction). Every
 * lifecycle/marker verb below pushes its own entry; {@link listActivity} seeds the one baseline `created` entry on
 * first read for a request nothing else has touched yet.
 */
let activityLog = new Map<string, OnboardingActivity[]>()

/** Records one activity event (COMP-424), newest first. Test-only seam: {@link setMockActivity}. */
function recordActivity(
  requestId: string,
  kind: string,
  reason?: string,
  override?: Pick<OnboardingActivity, 'overrideReason' | 'overriddenCheckIds' | 'verdictReason'>,
): void {
  const log = activityLog.get(requestId) ?? []
  log.unshift({
    kind,
    actor: MOCK_ADMIN_USER_ID,
    actorName: MOCK_ADMIN_NAME,
    actorResolution: 'Known',
    occurredAt: new Date().toISOString(),
    reason,
    ...override,
  })
  activityLog.set(requestId, log)
}

/**
 * A participant's real, recorded activity feed (COMP-977), newest first, keyed by participant id — seeded from
 * {@link PARTICIPANT_ACTIVITY_FIXTURE} for a participant already `Suspended` at fixture load time, then extended by
 * {@link suspendParticipant}/{@link reactivateParticipant} below.
 */
let participantActivityLog = seedParticipantActivity()

function seedParticipantActivity(): Map<string, ParticipantActivity[]> {
  return new Map(Object.entries(clone(PARTICIPANT_ACTIVITY_FIXTURE)))
}

/** Records one participant activity event (COMP-977), newest first. */
function recordParticipantActivity(
  participantId: string,
  kind: string,
  reason?: string,
  motivation?: string,
): void {
  const log = participantActivityLog.get(participantId) ?? []
  log.unshift({
    kind,
    actor: MOCK_ADMIN_USER_ID,
    actorName: MOCK_ADMIN_NAME,
    actorResolution: 'Known',
    occurredAt: new Date().toISOString(),
    reason,
    motivation,
  })
  participantActivityLog.set(participantId, log)
}

/** A real transition's own kind: its target status, lowercased and hyphenated, mirroring the backend's mapping. */
function kindFromStatus(status: OnboardingRequest['status']): string {
  return (status ?? '').toLowerCase().replace(/_/g, '-')
}

let mintedNotes = 0
const mintNoteId = () => `44444444-0000-4000-8000-${String(++mintedNotes).padStart(12, '0')}`

let mintedEnrichmentRuns = 0
const mintEnrichmentRunId = () =>
  `55555555-0000-4000-8000-${String(++mintedEnrichmentRuns).padStart(12, '0')}`

/** One current version per language, plus an older inactive one, so the admin table shows both states. */
const seedTerms = (): TermsAndConditions[] => [
  {
    id: '77777777-0000-4000-8000-000000000001',
    version: '1.0.0',
    locale: 'en',
    isCurrent: true,
    documentId: '66666666-0000-4000-8000-000000000001',
    fileName: 'terms_en_1.0.0.pdf',
    createdAt: new Date('2026-01-01T00:00:00Z').toISOString(),
  },
  {
    id: '77777777-0000-4000-8000-000000000002',
    version: '1.0.0',
    locale: 'nl',
    isCurrent: true,
    documentId: '66666666-0000-4000-8000-000000000002',
    fileName: 'voorwaarden_nl_1.0.0.pdf',
    createdAt: new Date('2026-01-01T00:00:00Z').toISOString(),
  },
  {
    id: '77777777-0000-4000-8000-000000000003',
    version: '1.0.0',
    locale: 'de',
    isCurrent: true,
    documentId: '66666666-0000-4000-8000-000000000003',
    fileName: 'agb_de_1.0.0.pdf',
    createdAt: new Date('2026-01-01T00:00:00Z').toISOString(),
  },
  {
    id: '77777777-0000-4000-8000-000000000101',
    version: '0.9.0',
    locale: 'en',
    isCurrent: false,
    documentId: '66666666-0000-4000-8000-000000000101',
    fileName: 'terms_en_0.9.0.pdf',
    createdAt: new Date('2025-10-01T00:00:00Z').toISOString(),
  },
  {
    id: '77777777-0000-4000-8000-000000000102',
    version: '0.9.0',
    locale: 'nl',
    isCurrent: false,
    documentId: '66666666-0000-4000-8000-000000000102',
    fileName: 'voorwaarden_nl_0.9.0.pdf',
    createdAt: new Date('2025-10-01T00:00:00Z').toISOString(),
  },
  {
    id: '77777777-0000-4000-8000-000000000103',
    version: '0.9.0',
    locale: 'de',
    isCurrent: false,
    documentId: '66666666-0000-4000-8000-000000000103',
    fileName: 'agb_de_0.9.0.pdf',
    createdAt: new Date('2025-10-01T00:00:00Z').toISOString(),
  },
]

let terms = seedTerms()

/** Audit records the system verbs wrote since the last reset, newest first, as the API orders them. */
let systemAuditLog: SystemAuditEntry[] = []

/**
 * Records a system verb the way the API does: the reason on the record, and again as the payload `{ reason }`.
 * The mock cannot tell who is calling, so it records the verb as the participant's own, never an association admin's.
 * Like every system audit entry the mock serves, it carries no `performedBy`: the mock models the requestor's
 * view, in which the API never names the actor.
 */
function recordSystemAudit(systemId: string, action: 'Suspended' | 'Unsuspended' | 'Deleted', reason: string): void {
  systemAuditLog.unshift({
    id: crypto.randomUUID(),
    createdAt: new Date().toISOString(),
    entityType: 'System',
    entityKey: systemId,
    action,
    performedByAdmin: false,
    reason,
    payload: systemAuditPayload({ reason }),
  })
}

/** The rows every mock bulk import creates: legal name, applicant e-mail, applicant name. */
const MOCK_IMPORT_ROWS = [
  ['Waalhaven Stevedoring B.V.', 'mia@waalhaven.example', 'Mia Visser'],
  ['Twente Cargo Coöperatie', 'jan@twentecargo.example', 'Jan Smit'],
  ['Maasvlakte Container Services', 'eva@mcs.example', 'Eva Bakker'],
] as const

/** The caller's Background Tasks, newest first, each with how often the list has shown it running. */
let backgroundTasks: { task: BackgroundTask; readsWhileRunning: number }[] = []

/** Commits a mock bulk import all at once, as the real task does, and answers with its succeeded outcome. */
function finishMockImport(task: BackgroundTask): BackgroundTask {
  const imported = MOCK_IMPORT_ROWS.map(([legalName, applicantEmail, applicantName]) =>
    mockRequestQueue.add({
      status: 'Created',
      legalName,
      applicantEmail,
      applicantName,
      intakeCountry: 'NL',
      updatedAt: new Date().toISOString(),
      rollup: 'WAITING',
    }),
  )
  return {
    ...task,
    state: 'SUCCEEDED',
    finishedAt: new Date().toISOString(),
    outcome: {
      key: IMPORT_OUTCOME.succeeded,
      created: imported.map((request) => request.id!),
      warnings: [
        {
          row: 2,
          key: 'onboarding.request.duplicateInProgress',
          column: 'KVK',
          params: { identifier: '68750110' },
        },
      ],
    },
  }
}

/** Reseeds the fixtures relative to the current clock; for tests that exercise mutations. */
export function resetMockOnboardingData(): void {
  systemAuditLog = []
  queue = buildOnboardingRequestFixtures()
  enrichedRequestIds = new Set<string>()
  enrichmentRuns = new Map<string, EnrichmentRun>()
  notesByRequestId = new Map<string, OnboardingNote[]>()
  decisionAnswers = new Map<string, Map<string, 'Verified' | 'Rejected'>>()
  judgementsByRequest = new Map<string, Map<string, Judgement>>()
  activityLog = new Map<string, OnboardingActivity[]>()
  terms = seedTerms()
  participantSummaries = clone(PARTICIPANT_SUMMARIES_SINGLE)
  allParticipantSummaries = clone(ALL_PARTICIPANT_SUMMARIES)
  participantProfiles = clone(PARTICIPANT_PROFILES_BY_ID)
  participantActivityLog = seedParticipantActivity()
  participantsWithoutSystems = new Set<string>()
  backgroundTasks = []
}

/**
 * The caller's own participants — single-holding by default (D3: that is the
 * common case, and the case the selector must never render for). Tests that
 * need the multi-holding case call {@link setMockParticipantSummaries}.
 */
let participantSummaries: ParticipantSummary[] = clone(PARTICIPANT_SUMMARIES_SINGLE)

/**
 * The participant profiles, systems included, as this mock run has changed them. A copy of the fixtures, so a
 * suspend or a system edit is undone by {@link resetMockOnboardingData}.
 */
let participantProfiles: Record<string, ParticipantProfile> = clone(PARTICIPANT_PROFILES_BY_ID)

/** The participants {@link hideMockSystems} lists no systems for, until the next reset. */
let participantsWithoutSystems = new Set<string>()

/**
 * Test-only seam into the "requests filed against my claimed account" scenario:
 * adds `count` requests awaiting the caller's confirmation to the seeded queue,
 * until the next {@link resetMockOnboardingData}.
 */
export function seedMockAwaitingHolderRequests(count: number): OnboardingRequest[] {
  const rows = Array.from({ length: count }, (_, index) => buildAwaitingHolderRequest(index + 1))
  queue.push(...rows)
  return rows.map((row) => toApplicantView(clone(row)))
}

/**
 * Test-only seam into the "the account owner refused a request" scenario: adds one `Cancelled` request that
 * carries the holder-declined reason to the seeded queue, until the next {@link resetMockOnboardingData}.
 */
export function seedMockHolderDeclinedRequest(): OnboardingRequest {
  const row = buildHolderDeclinedRequest(1)
  queue.push(row)
  return toApplicantView(clone(row))
}

/** Test-only seam into the "how many participants does this caller hold" scenario (D3/COMP-384). */
export function setMockParticipantSummaries(summaries: ParticipantSummary[]): void {
  participantSummaries = summaries
}

/** The register-wide admin listing (GET /v1/participants, COMP-598) — every participant, not just the caller's own. */
let allParticipantSummaries: ParticipantSummary[] = clone(ALL_PARTICIPANT_SUMMARIES)

/** Test-only seam into the admin Participants listing, e.g. the `[]` empty-state scenario. */
export function setMockAllParticipantSummaries(summaries: ParticipantSummary[]): void {
  allParticipantSummaries = summaries
}

/** Seam into a scenario with fewer requests: keeps only the requests with these ids, until the next reset. */
export function keepOnlyMockRequests(ids: readonly string[]): void {
  queue = queue.filter((row) => row.id !== undefined && ids.includes(row.id))
}

/** Seam into the "no systems yet" scenario: lists none for this participant, until the next reset. */
export function hideMockSystems(participantId: string): void {
  participantsWithoutSystems.add(participantId)
}

/**
 * Test-only seam to seed a request's latest Enrichment Run report (COMP-422)
 * — e.g. a FAILED run with a failureReason — without going through
 * {@link enrichNow}, which records SUCCEEDED for every request but {@link FAILED_ENRICHMENT_REQUEST_ID}.
 */
export function setMockEnrichmentRun(requestId: string, run: EnrichmentRun): void {
  enrichmentRuns.set(requestId, run)
}

/**
 * Test-only seam to seed a request's whole activity feed (COMP-424), replacing anything recorded so far — the way a
 * test proves the tab renders the feed's OWN events rather than the request's current status (e.g. an Approved
 * fixture whose feed still shows an earlier send-back, which a status-derived timeline could never render).
 */
export function setMockActivity(requestId: string, events: OnboardingActivity[]): void {
  activityLog.set(requestId, events)
}

/**
 * Keeps the request's control-evidence summary in step with a verdict on the evidence it summarises, as the backend
 * derives it afresh from that evidence: matched only when Approved, flagged only when Rejected, and its own status.
 * The backend summarises the newest control evidence of the summary's type, so a verdict on an older one leaves the
 * summary alone.
 */
function syncControlEvidenceSummary(request: OnboardingRequest, evidence: Evidence): void {
  const summary = request.evidenceDetails
  if (!summary || summary.type !== evidence.type || !evidence.validationStatus) return
  if (newestEvidenceOfType(request, evidence.type) !== evidence) return
  summary.matched = evidence.validationStatus === 'Approved'
  summary.flagged = evidence.validationStatus === 'Rejected'
  summary.status = evidence.validationStatus
}

/** The newest identifier evidence of `type` on `request` by creation instant; one without a stamp counts oldest. */
function newestEvidenceOfType(request: OnboardingRequest, type: string | undefined): Evidence | undefined {
  const instant = (evidence: Evidence) => {
    const parsed = Date.parse(evidence.createdAt ?? '')
    return Number.isNaN(parsed) ? Number.NEGATIVE_INFINITY : parsed
  }
  return (request.identifiers ?? [])
    .flatMap((identifier) => identifier.evidences ?? [])
    .filter((candidate) => candidate.type === type)
    .reduce<Evidence | undefined>((newest, candidate) => (!newest || instant(candidate) > instant(newest) ? candidate : newest), undefined)
}

/**
 * Finds one evidence row anywhere on `request` — across every identifier's evidence collection and, if present, the
 * signed-T&C attribute's own, mirroring `EvidenceRepository.findInRequest` on the real backend: an evidence verdict
 * acts on a row without knowing in advance which collection holds it.
 */
function findEvidence(request: OnboardingRequest, evidenceId: string): Evidence | undefined {
  const evidenceLists = [
    ...(request.identifiers ?? []).map((identifier) => identifier.evidences ?? []),
    request.termsAndConditionsSigned?.evidences ?? [],
  ]
  for (const evidences of evidenceLists) {
    const match = evidences.find((candidate) => candidate.id === evidenceId)
    if (match) return match
  }
  return undefined
}

/**
 * The statuses org.bdinetwork.asr.onboarding.internal.OnboardingLifecycle calls
 * terminal — the ones `isOpen` is false for, and so the ones every admin write
 * against the request refuses with a 409.
 */
const TERMINAL_STATUSES: OnboardingRequest['status'][] = ['Approved', 'Declined', 'Cancelled', 'Archived']

function requireRequest(requestId: string): MockQueueRow {
  const match = queue.find((request) => request.id === requestId)
  if (!match) throw new Error(`No onboarding request ${requestId}`)
  return match
}

/** The refusal every assessment gives a missing or blank reason, as the real endpoint's 400 does. */
function reasonRequired(): ValidationError {
  return new ValidationError('An assessment needs a reason')
}

/**
 * Records the admin's answer to one acceptance decision (COMP-896), upserting
 * it exactly like the service's own single live `onboarding_decision_attribute`
 * row: the previous answer is replaced, never appended to, and re-affirming the
 * standing answer changes nothing. Mirrors the ways the real endpoint refuses —
 * an undeclared decision id is a 404, a request past its terminal status is a
 * 409, and an answer without a reason is a 400 —
 * so a screen cannot pass here and fail there. An override lands on the
 * activity entry with its reason and, for a Yes, the not-good checks it
 * overrode. The override ceiling is not mirrored: every stub check is
 * overridable.
 */
function answerDecision(
  requestId: string,
  decisionId: string,
  answer: 'Verified' | 'Rejected',
  reason: string,
): Promise<void> {
  const request = requireRequest(requestId)
  if (!reason.trim()) return Promise.reject(reasonRequired())
  const decision = evaluationFor(request).attributeRequirements?.find((candidate) => candidate.id === decisionId)
  if (!decision) {
    return Promise.reject(new Error(`Request ${requestId} declares no acceptance decision ${decisionId}`))
  }
  if (TERMINAL_STATUSES.includes(request.status!)) {
    return Promise.reject(
      new ConflictError(`Request ${requestId} is ${request.status} and no longer open for review.`),
    )
  }
  if (decisionAnswers.get(requestId)?.get(decisionId) === answer) return Promise.resolve()
  const advice = decision.suggestedRollup
  const overrides = advice != null && (answer === 'Verified' ? advice !== 'GREEN' : advice === 'GREEN')
  const answers = decisionAnswers.get(requestId) ?? new Map<string, 'Verified' | 'Rejected'>()
  answers.set(decisionId, answer)
  decisionAnswers.set(requestId, answers)
  const overriddenCheckIds =
    overrides && answer === 'Verified'
      ? (decision.checks ?? []).filter(isNotGood).map((check) => check.checkId!)
      : []
  recordActivity(
    requestId,
    answer === 'Verified' ? 'decision-verified' : 'decision-rejected',
    decisionId,
    overrides
      ? {
          overrideReason: reason.trim(),
          overriddenCheckIds: overriddenCheckIds.length > 0 ? overriddenCheckIds : undefined,
          verdictReason: reason.trim(),
        }
      : { verdictReason: reason.trim() },
  )
  return Promise.resolve()
}

function transition(
  requestId: string,
  from: OnboardingRequest['status'][],
  to: OnboardingRequest['status'],
  note?: string,
): Promise<void> {
  const request = requireRequest(requestId)
  if (!request.status || !from.includes(request.status)) {
    return Promise.reject(
      new Error(`Illegal transition: ${request.status} → ${to} (requires ${from.join('/')})`),
    )
  }
  request.status = to
  request.updatedAt = new Date().toISOString()
  if (note !== undefined) request.lastDecisionNote = note
  recordActivity(requestId, kindFromStatus(to), note)
  return Promise.resolve()
}

/**
 * The owner's answer to a request awaiting holder confirmation: the request
 * moves to `to` and the marker clears. A request that is not awaiting, or whose
 * status refuses the move, is refused like the service's 409 and left
 * unchanged, marker included.
 */
function answerAwaitingHolder(requestId: string, to: 'InProgress' | 'Cancelled'): Promise<void> {
  const request = requireRequest(requestId)
  if (!request.awaitingHolderConfirmation) {
    return Promise.reject(new Error(`Request ${requestId} is not awaiting holder confirmation`))
  }
  return transition(requestId, ['Created'], to).then(() => {
    request.awaitingHolderConfirmation = false
    if (to === 'Cancelled') request.cancellationReason = 'HolderDeclined'
  })
}

// The mock's own decision set, mirroring the reference association's NL onboarding
// evaluator: its three decisions and their evidence groups
// (TDR-CORE-0016). `contact-person-identity` is declared with no evidence at all,
// same as the real evaluator: a decision the response publishes need not have
// any. Every check the mock produces is evidence for exactly one decision, so
// `sanctions.screening` sits under the register-standing decision whose own
// copy already claims sanction-list coverage.
type DecisionSpec = { id: string; defaultLabel: string; checkIds: string[] }

const DECISION_SPECS: DecisionSpec[] = [
  {
    id: 'valid-registered-company',
    defaultLabel: 'Valid, registered company',
    checkIds: [
      'registry.identifier',
      'representative.authorized',
      'register.active',
      'identifier.verified',
      'sanctions.screening',
    ],
  },
  { id: 'contact-person-identity', defaultLabel: "Contact person's identity", checkIds: [] },
  {
    id: 'terms-and-conditions-accepted',
    defaultLabel: 'Terms & conditions signed',
    checkIds: ['terms.signed', 'terms.signature-accepted', 'terms.signatory-authorized'],
  },
]

/**
 * The same worst-first rule as org.bdinetwork.asr.onboarding.Evaluation#rollupOf,
 * run here so the stub's `suggestedRollup` stays plausible against the checks
 * it ships. The frontend never recomputes it in production — it renders
 * whatever the response states (COMP-656); this is the stub standing in for
 * the absent backend, and nothing else may call it.
 *
 * Each side of the copy is pinned by its own test, and only by its own test —
 * nothing here observes Java, so neither test can catch the two sides drifting
 * apart. Pair them by hand when either rule changes:
 *   - this TypeScript copy: `data/__tests__/dataSeam.spec.ts` asserts the
 *     per-decision rollups it yields for the seeded fixtures as literals;
 *   - the backend rule it mirrors:
 *     `asr-service/src/test/java/org/bdinetwork/asr/spi/EvaluationRollupTest.java`
 *     (the `rollupOf_*` cases) pins ATTENTION-iff-every-not-good-check-awaits-
 *     the-admin and the RED/GREEN/WAITING branches.
 * A change to `Evaluation#rollupOf` alone therefore stays green on both sides
 * while the stub starts disagreeing with the service — so touch that method
 * and this function together.
 */
function suggestedRollupOf(checks: CheckResult[]): Rollup | undefined {
  if (checks.length === 0) return undefined
  const notGood = checks.filter(isNotGood)
  if (
    notGood.some(
      (check) => check.submitObs === 'BLOCKS' || check.acceptObs === 'BLOCKS_TECHNICAL',
    )
  )
    return 'RED'
  if (notGood.length === 0) return 'GREEN'
  return notGood.every((check) => check.outcome === 'AWAITING_JUDGEMENT') ? 'ATTENTION' : 'WAITING'
}

/**
 * The decision groups for one checklist: each decision's own checks, in its own
 * evidence order, each carrying the admin's standing answer (COMP-896) —
 * `Pending` until she has answered it.
 */
function attributeRequirementsFor(requestId: string, checks: CheckResult[]): AttributeRequirement[] {
  const answers = decisionAnswers.get(requestId)
  return DECISION_SPECS.map((spec) => {
    const own = spec.checkIds
      .map((checkId) => checks.find((check) => check.checkId === checkId))
      .filter((check): check is CheckResult => check !== undefined)
    return {
      id: spec.id,
      labelKey: `onboarding.evaluation.decision.${spec.id}`,
      defaultLabel: spec.defaultLabel,
      suggestedRollup: suggestedRollupOf(own),
      checks: own,
      validationStatus: answers?.get(spec.id) ?? 'Pending',
    }
  })
}

/**
 * Mirrors IdentifierVerifiedCheck (asr-service): a decided rejection outranks
 * an in-flight verification, so the outcome is FAILED when any identifier is
 * Rejected, PENDING while any is Pending, SATISFIED when all are Verified. A
 * request carrying no identifiers is NOT_APPLICABLE.
 */
function identifierVerifiedCheck(identifiers: Identifier[]): CheckResult {
  const outcome =
    identifiers.length === 0
      ? 'NOT_APPLICABLE'
      : identifiers.some((identifier) => identifier.validationStatus === 'Rejected')
        ? 'FAILED'
        : identifiers.some((identifier) => identifier.validationStatus === 'Pending')
          ? 'PENDING'
          : 'SATISFIED'
  return {
    checkId: 'identifier.verified',
    outcome,
    submitObs: 'ADVISORY',
    acceptObs: 'BLOCKS',
    // Every `acceptObs = BLOCKS` check this stub publishes is overridable — a
    // stub that omits the flag here would be a payload asr-service cannot
    // produce for a country whose ceiling admits `BLOCKS` (ADR-00024).
    overridableAtApproval: true,
    messageKey: 'checks.identifier.verified',
    defaultMessage: 'Registration number is verified',
  }
}

/**
 * A check the register cannot decide itself — no live judgement means
 * AWAITING_JUDGEMENT, exactly as the request submitted; recording one moves
 * the outcome straight off that judgement's own verdict, never independently.
 */
function signatoryAuthorizedCheck(requestId: string): CheckResult {
  const judgement = judgementsByRequest.get(requestId)?.get('terms.signatory-authorized')
  return {
    checkId: 'terms.signatory-authorized',
    outcome: !judgement ? 'AWAITING_JUDGEMENT' : judgement.verdict === 'Approved' ? 'SATISFIED' : 'FAILED',
    submitObs: 'ADVISORY',
    acceptObs: 'ADVISORY',
    messageKey: 'checks.terms.signatory-authorized',
    defaultMessage: 'Signatory is authorised to represent the company',
    evidence: judgement?.evidenceId
      ? [
          {
            attestationId: `attestation-${judgement.evidenceId}`,
            evidenceId: judgement.evidenceId,
            evidenceType: 'AdminJudgement',
            attestationType: 'judged',
            support: judgement.verdict === 'Approved' ? 'Supported' : 'Unsupported',
          },
        ]
      : undefined,
  }
}

/**
 * Mirrors TermsSignatureAcceptedCheck (asr-service): reads the request's
 * signature evidence by its support — Approved is SATISFIED, Pending awaits
 * the admin's verdict, anything else is MISSING — and declares each signature
 * it read, so the evidence modal resolves it by `evidenceId`. `ADVISORY` at
 * submit and `BLOCKS` at accept, as the NL/BE/DE evaluators compose it
 * (TDR-CORE-0070). It is overridable at approval except in DE, whose override
 * ceiling stays `ADVISORY`.
 *
 * Most seeded requests carry no signed-terms attribute, because the stub's own
 * `terms.signed` does not model one either. The service's `terms.signed` blocks
 * submit, so a submitted request always holds a signature: a submitted one
 * without the attribute reads as that signature awaiting the admin, an admitted
 * one as accepted, the way `sanctions.screening` settles on approval. Before
 * submit there may truly be none, which reads as MISSING, as in the service.
 */
function signatureAcceptedCheck(request: OnboardingRequest): CheckResult {
  const signatures = (request.termsAndConditionsSigned?.evidences ?? []).filter(
    (evidence) => evidence.id && !evidence.supersededAt,
  )
  const admitted = request.status === 'Approved' || request.status === 'Archived'
  const submitted = request.status !== 'Created' && request.status !== 'InProgress'
  const outcome =
    admitted || signatures.some((evidence) => evidence.validationStatus === 'Approved')
      ? 'SATISFIED'
      : (submitted && !request.termsAndConditionsSigned) ||
          signatures.some((evidence) => evidence.validationStatus === 'Pending')
        ? 'AWAITING_JUDGEMENT'
        : 'MISSING'
  return {
    checkId: 'terms.signature-accepted',
    outcome,
    submitObs: 'ADVISORY',
    acceptObs: 'BLOCKS',
    overridableAtApproval: request.intakeCountry !== 'DE',
    restatableByAdmin: true,
    messageKey: 'checks.terms.signature-accepted',
    defaultMessage: 'Terms and conditions signature is accepted',
    evidence: signatures.map((evidence) => ({
      attestationId: `attestation-${evidence.id}`,
      evidenceId: evidence.id,
      evidenceType: evidence.type,
      attestationType: 'accepted',
      support:
        evidence.validationStatus === 'Approved'
          ? 'Supported'
          : evidence.validationStatus === 'Pending'
            ? 'AwaitingJudgement'
            : 'Unsupported',
    })),
  }
}

/**
 * The evaluation is recomputed on demand server-side; the mock derives a
 * plausible checklist from the request's status so every screen state has a
 * matching acceptance-criteria card.
 */
function evaluationFor(request: OnboardingRequest): Evaluation {
  const satisfied = (checkId: string, defaultMessage: string): CheckResult => ({
    checkId,
    outcome: 'SATISFIED',
    submitObs: 'ADVISORY',
    acceptObs: 'BLOCKS',
    // See identifierVerifiedCheck: `acceptObs = BLOCKS` is overridable by
    // definition here, and the Declined/SentBack variants below inherit this
    // through the spread — which is what keeps them waivable rather than a
    // dead end (ADR-00024).
    overridableAtApproval: true,
    messageKey: `checks.${checkId}`,
    defaultMessage,
  })
  const checks: CheckResult[] = [
    satisfied('registry.identifier', 'Business registration number is present'),
    satisfied('representative.authorized', 'Authorised representative confirmed'),
    // The one check two decisions share (TDR-CORE-0016's own example), so a screen
    // spec can prove a shared check renders under both groups.
    {
      checkId: 'register.active',
      outcome: 'SATISFIED',
      submitObs: 'ADVISORY',
      acceptObs: 'ADVISORY',
      messageKey: 'checks.register.active',
      defaultMessage: 'Company is active in the business register',
    },
    {
      checkId: 'terms.signed',
      outcome: 'AWAITING_JUDGEMENT',
      submitObs: 'ADVISORY',
      acceptObs: 'ADVISORY',
      messageKey: 'checks.terms.signed',
      defaultMessage: 'Terms and conditions are signed',
    },
    signatureAcceptedCheck(request),
    signatoryAuthorizedCheck(request.id!),
    {
      checkId: 'sanctions.screening',
      // Fresh after an enrichNow (COMP-422) regardless of status — this is
      // what lets a mount spec prove the panel shows POST-enrich data, not
      // the stale submit-time result, without asserting on the call alone.
      outcome:
        request.status === 'Approved' || enrichedRequestIds.has(request.id!) ? 'SATISFIED' : 'PENDING',
      submitObs: 'ADVISORY',
      acceptObs: 'ADVISORY',
      messageKey: 'checks.sanctions.screening',
      defaultMessage: 'No sanctions match',
    },
    // Mirrors IdentifierVerifiedCheck: NOT_APPLICABLE with none, FAILED if any
    // is Rejected, PENDING while any is Pending, else SATISFIED (COMP-420) —
    // the Decision panel's identifier-decision Yes/No writes this status via
    // verifyIdentifier/rejectIdentifier, and a re-read here proves the write.
    identifierVerifiedCheck(request.identifiers ?? []),
  ]
  if (request.status === 'Declined') {
    checks[0] = {
      ...checks[0],
      outcome: 'FAILED',
      defaultMessage: 'Legal registration could not be verified',
    }
  }
  if (request.status === 'SentBack') {
    checks[0] = { ...checks[0], outcome: 'MISSING' }
  }
  return {
    rollup: request.rollup,
    checks,
    attributeRequirements: attributeRequirementsFor(request.id!, checks),
  }
}

let mintedRequests = 0
const mintRequestId = () =>
  `99999999-0000-4000-8000-${String(++mintedRequests).padStart(12, '0')}`

let mintedEvidence = 0
const mintEvidenceId = () =>
  `88888888-0000-4000-8000-${String(++mintedEvidence).padStart(12, '0')}`

/**
 * A representative slice of DE's real 116-court table (COMP-809), not the
 * design prototype's 8-entry sample — 7 of those 8 codes turned out to be
 * Charlottenburg's own F1103R with the last letter swapped, so none of it
 * belongs in source (COMP-810). Real courts, real codes.
 */
export const MOCK_REGISTER_COURTS: readonly FieldOption[] = [
  { value: 'München', label: 'Amtsgericht München', code: 'D2601V' },
  { value: 'Hamburg', label: 'Amtsgericht Hamburg', code: 'K1101R' },
  { value: 'Köln', label: 'Amtsgericht Köln', code: 'R3306' },
  { value: 'Charlottenburg', label: 'Amtsgericht Charlottenburg', code: 'F1103R' },
  { value: 'Frankfurt am Main', label: 'Amtsgericht Frankfurt am Main', code: 'M1201' },
]

/**
 * Mirrors `AdminOnboardingReqResp.forAdminList`, which maps every evidence through
 * `EvidenceResp.from(e, Map.of())`: the admin list projection never carries an evidence's
 * `details` (its `documentId`/`fileName`) — only the byId read does. Stripping it here, at read
 * time, keeps the queue itself as the one stored shape and lets both projections derive from
 * it, the way the two backend factories share one `OnboardingRequest`.
 */
function stripEvidenceDetails(evidence: Evidence): Evidence {
  const rest = { ...evidence }
  delete rest.details
  return rest
}

function toAdminListView(request: AdminOnboardingRequest): AdminOnboardingRequest {
  const view = clone(request)
  view.identifiers = (view.identifiers ?? []).map((identifier) => ({
    ...identifier,
    evidences: (identifier.evidences ?? []).map(stripEvidenceDetails),
  }))
  if (view.termsAndConditionsSigned) {
    view.termsAndConditionsSigned = {
      ...view.termsAndConditionsSigned,
      evidences: (view.termsAndConditionsSigned.evidences ?? []).map(stripEvidenceDetails),
    }
  }
  view.judgements = judgementRows(request.id ?? '').map(stripEvidenceDetails)
  return view
}

/**
 * The mock queue's write hooks for an association's own mock endpoints: its intake and edit bodies are its own, so
 * Core's mock only stores what they produce.
 */
export const mockRequestQueue = {
  /** The stored request, live: a change to it is what the next read returns. Throws for an unknown id. */
  require(requestId: string): OnboardingRequest {
    return requireRequest(requestId)
  },
  /** Stores a new request under a freshly minted id; resolves to a copy. */
  add(request: Omit<OnboardingRequest, 'id'>): OnboardingRequest {
    const created = { ...request, id: mintRequestId() }
    queue.push(created)
    return clone(created)
  },
}

export const mockOnboardingDataSource: OnboardingDataSource = {
  listOnboardingRequests(): Promise<AdminOnboardingRequest[]> {
    return Promise.resolve(queue.map(toAdminListView))
  },

  // The byId read is the one enriched with each evidence's `details` — the admin
  // request-details screen reads evidence documents from here, never from the list.
  getOnboardingRequest(requestId: string): Promise<AdminOnboardingRequest | undefined> {
    const match = queue.find((request) => request.id === requestId)
    return Promise.resolve(match ? { ...clone(match), judgements: judgementRows(requestId) } : undefined)
  },

  // The mock has no logged-in identity, so owner-scope is a no-op: the seeded
  // queue stands in for "the caller's own requests". The real owner-scoping is
  // enforced server-side and proven by the browser e2e, not the mock.
  //
  // The read promotes Created to InProgress in place, mirroring the service's
  // activation seam (COMP-410) so a mock-backed portal reaches the same states.
  listMyOnboardingRequests(): Promise<OnboardingRequest[]> {
    queue.forEach((request) => {
      if (request.status === 'Created' && !request.awaitingHolderConfirmation) {
        request.status = 'InProgress'
      }
    })
    return Promise.resolve(queue.map((request) => toApplicantView(clone(request))))
  },

  getMyOnboardingRequest(requestId: string): Promise<OnboardingRequest | undefined> {
    const match = queue.find((request) => request.id === requestId)
    return Promise.resolve(match ? toApplicantView(clone(match)) : undefined)
  },

  // The provider descriptor endpoints are country-static in the mock: every
  // registrable country maps to the SPA's own routes, exactly as the three association
  // providers declare them server-side. The real per-country dispatch is proven
  // by OnboardingUrlResourceTest against asr-service, not the mock.
  lookupIntakeEntry(country: IntakeCountry): Promise<string> {
    return Promise.resolve(`/register/${country.toLowerCase()}`)
  },

  lookupIntakeDescriptor(country: IntakeCountry): Promise<IntakeDescriptor> {
    const fieldOptions: Readonly<Record<string, readonly FieldOption[]>> =
      country === 'DE' ? { registerCourt: MOCK_REGISTER_COURTS } : {}
    return Promise.resolve({
      entryUrl: `/register/${country.toLowerCase()}`,
      fieldOptions,
    })
  },

  lookupEditRoute(): Promise<string> {
    return Promise.resolve('/my-requests/apply')
  },

  submitMyOnboardingRequest(requestId: string): Promise<void> {
    // The contract allows submit from Created or InProgress (COMP-410 folded
    // the admin's former startReview claim step into this act), stamping
    // submittedAt as the request leaves the applicant's hands and lands
    // directly in NeedsReview — no separate admin claim step.
    const request = requireRequest(requestId)
    if (request.status !== 'Created' && request.status !== 'InProgress') {
      return Promise.reject(
        new Error(`Illegal transition: ${request.status} → NeedsReview (requires Created or InProgress)`),
      )
    }
    request.status = 'NeedsReview'
    request.submittedAt = new Date().toISOString()
    request.updatedAt = request.submittedAt
    return Promise.resolve()
  },

  resubmitMyOnboardingRequest(requestId: string): Promise<void> {
    return transition(requestId, ['SentBack'], 'NeedsReview')
  },

  cancelMyOnboardingRequest(requestId: string): Promise<void> {
    return transition(
      requestId,
      ['Created', 'InProgress', 'SentBack', 'NeedsReview'],
      'Cancelled',
    )
  },

  confirmHolderOnboardingRequest(requestId: string): Promise<void> {
    return answerAwaitingHolder(requestId, 'InProgress')
  },

  declineHolderOnboardingRequest(requestId: string): Promise<void> {
    return answerAwaitingHolder(requestId, 'Cancelled')
  },

  uploadEvidenceDocument(
    requestId: string,
    identifierId: string,
    file: File,
    kind?: EvidenceUploadKind,
  ): Promise<Evidence> {
    const request = requireRequest(requestId)
    // Mirror the contract's editable-state guard: a document may be added only
    // while the request is still the owner's to change — Created/InProgress
    // included, since the wizard's own upload step runs pre-submission
    // (COMP-329, COMP-410).
    if (
      request.status !== 'Created' &&
      request.status !== 'InProgress' &&
      request.status !== 'SentBack'
    ) {
      return Promise.reject(
        new Error(`Illegal upload: a request in status ${request.status} can no longer be changed`),
      )
    }
    const identifier = (request.identifiers ?? []).find((candidate) => candidate.id === identifierId)
    if (!identifier) {
      return Promise.reject(new Error(`No identifier ${identifierId} on request ${requestId}`))
    }
    // Mirror the contract's catalogue check: only a BE request's KBO number
    // admits a register extract; anywhere else the backend answers 400.
    const registerExtract = kind === 'register-extract'
    if (registerExtract && registerExtractIdentifierId(request) !== identifierId) {
      return Promise.reject(
        new ValidationError('A register extract is not admitted on this identifier'),
      )
    }
    const evidence: Evidence = {
      id: mintEvidenceId(),
      // Typed exactly as the backend records an upload: a mandate unless the
      // kind names a register extract. The automatic register/check evidences on
      // the same identifier are neither (COMP-329).
      type: registerExtract ? REGISTER_EXTRACT_DOCUMENT : MANDATE_EVIDENCE_TYPE,
      validationStatus: 'Pending',
      source: 'ByParticipant',
      // The mock keeps no bytes; recording a documentId/fileName pair in details (the same keys the
      // real DocumentEvidenceDetailsProvider reports) makes the uploaded document observable to
      // screens — including "preview this document" — exactly like the real evidence would be.
      details: { documentId: crypto.randomUUID(), fileName: file.name },
      reason: file.name,
      createdAt: new Date().toISOString(),
      // The backend names the uploader from their sub; the mock's uploader is the applicant.
      createdBy: { id: request.applicantUserId ?? crypto.randomUUID(), name: request.applicantName, resolution: 'Known' },
    }
    // Mirror the backend's Replace behaviour: an upload supersedes the newest
    // Rejected or Expired evidence of its own type on the identifier, never one
    // of another type, so an upload cannot erase an automatic register fact.
    const predecessor = (identifier.evidences ?? [])
      .filter(
        (candidate) =>
          candidate.type === evidence.type &&
          (candidate.validationStatus === 'Rejected' || candidate.validationStatus === 'Expired') &&
          !candidate.supersededAt,
      )
      .sort((a, b) => (b.createdAt ?? '').localeCompare(a.createdAt ?? ''))[0]
    if (predecessor) {
      predecessor.supersededAt = evidence.createdAt
      predecessor.supersededByEvidenceId = evidence.id
    }
    identifier.evidences = [...(identifier.evidences ?? []), evidence]
    request.updatedAt = new Date().toISOString()
    return Promise.resolve(clone(evidence))
  },

  getEvaluation(requestId: string): Promise<Evaluation | undefined> {
    const match = queue.find((request) => request.id === requestId)
    return Promise.resolve(match ? evaluationFor(match) : undefined)
  },

  getCurrentTerms(locale?: string): Promise<TermsAndConditions> {
    const lang = (locale ?? 'en').split('-')[0]
    const match =
      terms.find((tc) => tc.isCurrent && tc.locale === lang) ??
      terms.find((tc) => tc.isCurrent) ??
      terms[0]
    return Promise.resolve(clone(match))
  },

  getCurrentTermsDocument(locale?: string): Promise<Blob> {
    const lang = (locale ?? 'en').split('-')[0]
    return Promise.resolve(
      new Blob([`mock-terms-and-conditions-${lang}`], { type: 'application/pdf' }),
    )
  },

  downloadDocument(): Promise<Blob> {
    return Promise.resolve(new Blob(['mock-document'], { type: 'application/pdf' }))
  },

  listTermsAndConditions(): Promise<TermsAndConditions[]> {
    return Promise.resolve(clone(terms))
  },

  createTermsAndConditions(version: string, locale: string, file: File): Promise<TermsAndConditions> {
    const created: TermsAndConditions = {
      id: crypto.randomUUID(),
      version,
      locale,
      isCurrent: false,
      documentId: crypto.randomUUID(),
      fileName: file.name,
      createdAt: new Date().toISOString(),
    }
    terms.push(created)
    return Promise.resolve(clone(created))
  },

  updateTermsAndConditions(id: string, version: string): Promise<TermsAndConditions> {
    const match = terms.find((t) => t.id === id)
    if (!match) throw new Error(`No T&C ${id}`)
    match.version = version
    return Promise.resolve(clone(match))
  },

  setCurrentTermsAndConditions(id: string): Promise<void> {
    const match = terms.find((t) => t.id === id)
    if (!match) throw new Error(`No T&C ${id}`)
    terms.filter((t) => t.locale === match.locale).forEach((t) => (t.isCurrent = false))
    match.isCurrent = true
    return Promise.resolve()
  },

  importOnboardingRequests(file: File): Promise<ImportAccepted> {
    if (!file.name.toLowerCase().endsWith('.xlsx')) {
      return Promise.reject(new ImportFileError('Not an .xlsx spreadsheet', 'Not an .xlsx spreadsheet'))
    }
    // Mock convention: a filename containing 'invalid' exercises the
    // all-or-nothing row-error path the contract specifies (400, nothing
    // persisted); anything else is accepted as a Background Task that imports
    // three NL rows with one duplicate-open-request warning.
    if (file.name.toLowerCase().includes('invalid')) {
      return Promise.reject(
        new ImportValidationError([
          { row: 4, column: 'KVK', message: 'Missing company identifier (KvK number).', key: 'import.row.noIdentifier' },
          {
            row: 7,
            column: 'Contact e-mail',
            message: 'Contact email address is not valid.',
            key: 'onboarding.validation.applicantEmail.email',
          },
        ]),
      )
    }
    const task: BackgroundTask = {
      id: crypto.randomUUID(),
      kind: 'BULK_IMPORT',
      label: file.name,
      total: MOCK_IMPORT_ROWS.length,
      startedAt: new Date().toISOString(),
      state: 'RUNNING',
    }
    backgroundTasks.unshift({ task, readsWhileRunning: 0 })
    return Promise.resolve({ taskId: task.id, total: task.total })
  },

  listBackgroundTasks(): Promise<BackgroundTask[]> {
    for (const entry of backgroundTasks) {
      if (entry.task.state !== 'RUNNING') continue
      // Running on the first read after the upload, finished on the next: long enough to see the pill run.
      if (entry.readsWhileRunning++ > 0) entry.task = finishMockImport(entry.task)
    }
    return Promise.resolve(clone(backgroundTasks.map((entry) => entry.task)))
  },

  downloadImportTemplate(): Promise<Blob> {
    return Promise.resolve(
      new Blob(['mock-import-template'], {
        type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
      }),
    )
  },

  async approve(
    requestId: string,
    reason: string,
    overrides: CheckOverride[] = [],
  ): Promise<AdmissionSummary> {
    const request = requireRequest(requestId)
    if (!reason || !reason.trim()) {
      return Promise.reject(new Error('reason must not be blank'))
    }
    // The service's approve gate, mirrored: every standing block above ADVISORY
    // must be cleared by an override, and only an overridable one can be. Without
    // this the stub would accept an approve the real service answers 409 to, and
    // tier 2 could not tell the two apart (COMP-913).
    const overridden = new Set(overrides.map((override) => override.checkId))
    const checks = evaluationFor(request)?.checks ?? []
    const waivable = new Set(overridableApprovalBlocks(checks).map((check) => check.checkId))
    const standing = approvalBlocks(checks).filter(
      (check) => !(waivable.has(check.checkId) && overridden.has(check.checkId)),
    )
    if (standing.length > 0) {
      return Promise.reject(
        new ConflictError(
          `Approve is blocked by failing onboarding checks that no override clears: ${standing
            .map((check) => `${check.checkId}: ${check.defaultMessage}`)
            .join(', ')}`,
          standing.map((check) => ({
            checkId: check.checkId ?? '',
            messageKey: check.messageKey,
            message: check.defaultMessage ?? '',
          })),
        ),
      )
    }
    const identifiers = (request.identifiers ?? []).map((i) => i.label ?? '')
    // A rival is any other open request naming one of the same identifiers —
    // the rule asr-service sweeps by.
    const rivals = queue
      .filter((other) => other.id !== requestId)
      .filter((other) => isPendingDecision(other))
      .filter((other) => (other.identifiers ?? []).some((i) => identifiers.includes(i.label ?? '')))
    await transition(requestId, ['NeedsReview'], 'Approved', reason.trim())
    for (const rival of rivals) {
      rival.status = 'Declined'
      rival.lastDecisionNote = `Business register identifier ${identifiers[0]} was admitted to another participant`
    }
    return {
      participantId: MOCK_PARTICIPANT_ID,
      identifiers,
      superseded: rivals.map((rival) => ({
        requestId: rival.id ?? '',
        legalName: rival.legalName ?? '',
        identifiers: (rival.identifiers ?? []).map((i) => i.label ?? ''),
      })),
    }
  },

  reject(requestId: string, note: string): Promise<void> {
    return transition(requestId, ['NeedsReview'], 'Declined', note)
  },

  // Like the service, a send back without a note clears the previous round's ask.
  sendBack(requestId: string, note?: string): Promise<void> {
    const trimmed = note?.trim() || undefined
    return transition(requestId, ['NeedsReview'], 'SentBack', trimmed).then(() => {
      requireRequest(requestId).lastDecisionNote = trimmed
    })
  },

  // COMP-572: the admin's soft reject is a real transition now, so it runs the
  // same `transition` spine as reject/sendBack beside it — which is also what
  // makes a second archive refuse, there being no edge out of Archived.
  // COMP-775: the legal from-states come from the same backend-derived edge
  // table `lib/onboardingLifecycle.ts` exposes to the views, so this guard
  // can no longer ratify a rule the real backend has moved past.
  archive(requestId: string): Promise<void> {
    return transition(requestId, [...statesAllowing('archive')], 'Archived')
  },

  flag(requestId: string, reason: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!reason || !reason.trim()) {
      return Promise.reject(new Error('reason must not be blank'))
    }
    if (request.flaggedAt) {
      return Promise.reject(
        new ConflictError('This request is already flagged.', [], 'marker-already-applied'),
      )
    }
    request.flaggedAt = new Date().toISOString()
    request.flaggedBy = MOCK_ADMIN_USER_ID
    request.flaggedReason = reason
    recordActivity(requestId, 'flagged', reason)
    return Promise.resolve()
  },

  unflag(requestId: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!request.flaggedAt) {
      return Promise.reject(
        new ConflictError('This request is already unflagged.', [], 'marker-already-applied'),
      )
    }
    const reason = request.flaggedReason
    request.flaggedAt = undefined
    request.flaggedBy = undefined
    request.flaggedReason = undefined
    recordActivity(requestId, 'unflagged', reason)
    return Promise.resolve()
  },

  verifyIdentifier(requestId: string, identifierId: string, reason: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!reason.trim()) return Promise.reject(reasonRequired())
    const identifier = (request.identifiers ?? []).find((candidate) => candidate.id === identifierId)
    if (!identifier) {
      return Promise.reject(new Error(`No identifier ${identifierId} on request ${requestId}`))
    }
    // AttributeLifecycle's legal manual edges move only Pending -> Verified/Rejected
    // (asr-service/.../attribute/AttributeLifecycle.java) — mirrored here so the
    // mock refuses exactly like the real 409 instead of silently overwriting
    // an already-decided identifier.
    if (identifier.validationStatus !== 'Pending') {
      return Promise.reject(
        new ConflictError(
          `Identifier ${identifierId} is ${identifier.validationStatus}, not Pending; verify only moves a Pending identifier.`,
        ),
      )
    }
    identifier.validationStatus = 'Verified'
    recordActivity(requestId, 'identifier-verified', identifier.label, { verdictReason: reason.trim() })
    return Promise.resolve()
  },

  rejectIdentifier(requestId: string, identifierId: string, reason: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!reason.trim()) return Promise.reject(reasonRequired())
    const identifier = (request.identifiers ?? []).find((candidate) => candidate.id === identifierId)
    if (!identifier) {
      return Promise.reject(new Error(`No identifier ${identifierId} on request ${requestId}`))
    }
    if (identifier.validationStatus !== 'Pending') {
      return Promise.reject(
        new ConflictError(
          `Identifier ${identifierId} is ${identifier.validationStatus}, not Pending; reject only moves a Pending identifier.`,
        ),
      )
    }
    identifier.validationStatus = 'Rejected'
    recordActivity(requestId, 'identifier-rejected', identifier.label, { verdictReason: reason.trim() })
    return Promise.resolve()
  },

  verifyDecision(requestId: string, decisionId: string, reason: string): Promise<void> {
    return answerDecision(requestId, decisionId, 'Verified', reason)
  },

  rejectDecision(requestId: string, decisionId: string, reason: string): Promise<void> {
    return answerDecision(requestId, decisionId, 'Rejected', reason)
  },

  approveEvidence(requestId: string, evidenceId: string, reason: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!reason.trim()) return Promise.reject(reasonRequired())
    const evidence = findEvidence(request, evidenceId)
    if (!evidence) {
      return Promise.reject(new Error(`No evidence ${evidenceId} on request ${requestId}`))
    }
    if (evidence.validationStatus !== 'Pending') {
      return Promise.reject(
        new ConflictError(
          `Evidence ${evidenceId} is ${evidence.validationStatus}, not Pending; approve only moves a Pending evidence.`,
        ),
      )
    }
    evidence.validationStatus = 'Approved'
    syncControlEvidenceSummary(request, evidence)
    recordActivity(requestId, 'evidence-approved', undefined, { verdictReason: reason.trim() })
    return Promise.resolve()
  },

  rejectEvidence(requestId: string, evidenceId: string, reason: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!reason.trim()) return Promise.reject(reasonRequired())
    const evidence = findEvidence(request, evidenceId)
    if (!evidence) {
      return Promise.reject(new Error(`No evidence ${evidenceId} on request ${requestId}`))
    }
    if (evidence.validationStatus !== 'Pending') {
      return Promise.reject(
        new ConflictError(
          `Evidence ${evidenceId} is ${evidence.validationStatus}, not Pending; reject only moves a Pending evidence.`,
        ),
      )
    }
    evidence.validationStatus = 'Rejected'
    syncControlEvidenceSummary(request, evidence)
    recordActivity(requestId, 'evidence-rejected', undefined, { verdictReason: reason.trim() })
    return Promise.resolve()
  },

  expireEvidence(requestId: string, evidenceId: string, reason: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!reason.trim()) return Promise.reject(reasonRequired())
    const evidence = findEvidence(request, evidenceId)
    if (!evidence) {
      return Promise.reject(new Error(`No evidence ${evidenceId} on request ${requestId}`))
    }
    if (evidence.validationStatus !== 'Approved') {
      return Promise.reject(
        new ConflictError(
          `Evidence ${evidenceId} is ${evidence.validationStatus}, not Approved; expire only moves an Approved evidence.`,
        ),
      )
    }
    evidence.validationStatus = 'Expired'
    syncControlEvidenceSummary(request, evidence)
    recordActivity(requestId, 'evidence-expired', undefined, { verdictReason: reason.trim() })
    return Promise.resolve()
  },

  recordJudgement(
    requestId: string,
    checkId: string,
    verdict: JudgementVerdict,
    rationale: string,
    examinedEvidenceId?: string,
  ): Promise<Judgement> {
    requireRequest(requestId)
    if (!rationale.trim()) {
      return Promise.reject(new ValidationError('A judgement requires a rationale.'))
    }
    const forRequest = judgementsByRequest.get(requestId) ?? new Map<string, Judgement>()
    if (forRequest.has(checkId)) {
      return Promise.reject(
        new ConflictError(`A live judgement already stands for check ${checkId} on request ${requestId}.`),
      )
    }
    const judgement: Judgement = {
      checkId,
      evidenceId: crypto.randomUUID(),
      verdict,
      rationale,
      examinedEvidenceId,
      judgedBy: MOCK_JUDGE.id,
      judgedAt: new Date().toISOString(),
    }
    forRequest.set(checkId, judgement)
    judgementsByRequest.set(requestId, forRequest)
    recordActivity(requestId, 'judgement-recorded', `${checkId}: ${verdict}`)
    return Promise.resolve(judgement)
  },

  expireJudgement(requestId: string, checkId: string, reason: string): Promise<void> {
    requireRequest(requestId)
    if (!reason.trim()) return Promise.reject(reasonRequired())
    const forRequest = judgementsByRequest.get(requestId)
    if (!forRequest?.has(checkId)) {
      return Promise.reject(new Error(`No live judgement for check ${checkId} on request ${requestId}`))
    }
    forRequest.delete(checkId)
    recordActivity(requestId, 'evidence-expired', undefined, { verdictReason: reason.trim() })
    return Promise.resolve()
  },

  enrichNow(requestId: string): Promise<void> {
    requireRequest(requestId)
    enrichedRequestIds.add(requestId)
    if (requestId === FAILED_ENRICHMENT_REQUEST_ID) {
      enrichmentRuns.set(requestId, failedEnrichmentRunFixture())
      return Promise.resolve()
    }
    enrichmentRuns.set(requestId, {
      id: mintEnrichmentRunId(),
      trigger: 'MANUAL',
      status: 'SUCCEEDED',
      failureReason: undefined,
      blockedWrites: [],
      enricherOutcomes: [],
      ranAt: new Date().toISOString(),
    })
    return Promise.resolve()
  },

  getLatestEnrichmentRun(requestId: string): Promise<EnrichmentRun | undefined> {
    return Promise.resolve(clone(enrichmentRuns.get(requestId)))
  },

  listNotes(requestId: string): Promise<OnboardingNote[]> {
    requireRequest(requestId)
    return Promise.resolve(clone(notesByRequestId.get(requestId) ?? []))
  },

  addNote(requestId: string, text: string): Promise<OnboardingNote> {
    requireRequest(requestId)
    if (!text.trim()) {
      return Promise.reject(new Error('note text must not be blank'))
    }
    const note: OnboardingNote = {
      id: mintNoteId(),
      authorSub: MOCK_ADMIN_USER_ID,
      authorName: MOCK_ADMIN_NAME,
      authorResolution: 'Known',
      text,
      createdAt: new Date().toISOString(),
    }
    // Newest first, matching the real listByRequestNewestFirst ordering.
    notesByRequestId.set(requestId, [note, ...(notesByRequestId.get(requestId) ?? [])])
    recordActivity(requestId, 'note-added', text)
    return Promise.resolve(clone(note))
  },

  listActivity(requestId: string): Promise<OnboardingActivity[]> {
    const request = requireRequest(requestId)
    if (!activityLog.has(requestId)) {
      activityLog.set(requestId, [
        {
          kind: 'created',
          actor: undefined,
          occurredAt: request.createdAt ?? request.updatedAt ?? new Date().toISOString(),
          reason: undefined,
        },
      ])
    }
    return Promise.resolve(clone(activityLog.get(requestId) ?? []))
  },

  /**
   * The dashboard's cross-request recent-activity feed (COMP-431): every
   * event any lifecycle/marker verb has recorded via {@link recordActivity}
   * so far, across every request — genuinely recorded events, never values
   * re-derived from a request's current status. Unlike {@link listActivity},
   * this never seeds a baseline `created` entry for a request nothing has
   * touched: an untouched request simply contributes nothing, matching the
   * real seam's audit-trail-only read.
   */
  listRecentActivity(limit: number): Promise<RecentActivity[]> {
    const events: RecentActivity[] = []
    for (const [requestId, log] of activityLog) {
      const request = queue.find((r) => r.id === requestId)
      if (!request) continue
      for (const event of log) {
        events.push({ ...event, requestId, legalName: request.legalName ?? '' })
      }
    }
    events.sort((a, b) => (b.occurredAt ?? '').localeCompare(a.occurredAt ?? ''))
    return Promise.resolve(clone(events.slice(0, limit)))
  },

  sendReminder(requestId: string): Promise<void> {
    const request = requireRequest(requestId)
    if (!isReminderEligible(request)) {
      return Promise.reject(new Error('Illegal transition: request is not live'))
    }
    request.lastReminderAt = new Date().toISOString()
    request.lastReminderBy = MOCK_ADMIN_USER_ID
    // COMP-649: today only the "activate your account" reminder is supported.
    recordActivity(requestId, 'reminder-sent', 'activate-account')
    return Promise.resolve()
  },

  deleteRequest(requestId: string): Promise<void> {
    const request = requireRequest(requestId)
    if (request.status !== 'Archived') {
      return Promise.reject(
        new ConflictError(
          `An onboarding request may only be permanently deleted once it has been archived, not while ${request.status}.`,
          [],
          'marker-not-applicable',
        ),
      )
    }
    queue = queue.filter((candidate) => candidate.id !== requestId)
    return Promise.resolve()
  },

  listMyParticipants(): Promise<ParticipantSummary[]> {
    return Promise.resolve(clone(participantSummaries))
  },

  listAllParticipants(): Promise<ParticipantSummary[]> {
    return Promise.resolve(clone(allParticipantSummaries))
  },

  getParticipantProfile(participantId: string): Promise<ParticipantProfile | undefined> {
    // Mirrors OwnParticipantGuard: only a participant among the caller's own
    // summaries resolves, even though the fixture map may hold more profiles
    // than that (the multi-holding scenario adds the second summary too).
    const held = participantSummaries.some((summary) => summary.participantId === participantId)
    if (!held) return Promise.resolve(undefined)
    const profile = participantProfiles[participantId]
    return Promise.resolve(profile ? clone(profile) : undefined)
  },

  getParticipantProfileForAdmin(participantId: string): Promise<ParticipantProfile | undefined> {
    // Unlike getParticipantProfile, not scoped to the caller's own
    // participantSummaries: an association-admin reaches any participant on
    // the register, mirroring suspendParticipant/reactivateParticipant below.
    const profile = participantProfiles[participantId]
    return Promise.resolve(profile ? clone(profile) : undefined)
  },

  suspendParticipant(participantId: string, reason: string): Promise<void> {
    if (reason.trim() === '') throw new Error('reason is required')
    const profile = participantProfiles[participantId]
    if (!profile) throw new Error(`No participant ${participantId}`)
    profile.status = 'Suspended'
    for (const summary of [...participantSummaries, ...allParticipantSummaries]) {
      if (summary.participantId === participantId) summary.status = 'Suspended'
    }
    recordParticipantActivity(participantId, 'suspended', reason)
    return Promise.resolve()
  },

  reactivateParticipant(participantId: string, reason: string, motivation: string): Promise<void> {
    if (reason.trim() === '' || motivation.trim() === '') throw new Error('reason and motivation are required')
    const profile = participantProfiles[participantId]
    if (!profile) throw new Error(`No participant ${participantId}`)
    profile.status = 'Active'
    // Like the backend, a reactivation is a re-admission: active since now.
    profile.admittedAt = new Date().toISOString()
    for (const summary of [...participantSummaries, ...allParticipantSummaries]) {
      if (summary.participantId === participantId) summary.status = 'Active'
    }
    recordParticipantActivity(participantId, 'reactivated', reason, motivation)
    return Promise.resolve()
  },

  /**
   * A participant's activity feed, newest first (COMP-977): drives the
   * Suspended-banner facts card (COMP-978), which reads this feed's newest
   * `suspended` entry for its reason/effective date/actor. `[]` when nothing
   * has touched this participant's status yet.
   */
  listParticipantActivity(participantId: string): Promise<ParticipantActivity[]> {
    return Promise.resolve(clone(participantActivityLog.get(participantId) ?? []))
  },

  /** Withholds the client secret while the owning participant is suspended, as the real read does for a member. */
  getMySystemDetails(systemId: string): Promise<SystemDetails | undefined> {
    const owner = Object.values(participantProfiles).find((p) =>
      (p.linkedSystems?.m2mClients ?? []).some((s) => s.id === systemId),
    )
    const system = owner?.linkedSystems?.m2mClients?.find((s) => s.id === systemId)
    if (!owner || !system) return Promise.resolve(undefined)
    return Promise.resolve({
      ...clone(system),
      clientId: `system-${systemId}`,
      clientSecret: owner.status === 'Suspended' ? undefined : 'mock-secret-1234567890',
    })
  },

  updateMySystem(systemId: string, name: string, note?: string): Promise<System> {
    const system = Object.values(participantProfiles)
      .flatMap((p) => p.linkedSystems?.m2mClients ?? [])
      .find((s) => s.id === systemId)
    if (!system) throw new Error(`No system ${systemId}`)
    system.name = name
    system.note = note
    return Promise.resolve(clone(system))
  },

  archiveMySystem(systemId: string, reason: string): Promise<void> {
    const system = Object.values(participantProfiles)
      .flatMap((p) => p.linkedSystems?.m2mClients ?? [])
      .find((s) => s.id === systemId)
    if (!system) return Promise.reject(new ApiError(404, `System not found: ${systemId}`))
    // Like the real API, the refusal keys on the archive record, not the archived flag: a second archive is refused
    // (409 system-archived) and writes nothing, while a system shown archived without a record is archived now, which
    // writes the missing record.
    if (systemAuditLog.some((entry) => entry.entityKey === systemId && entry.action === 'Deleted')) {
      return Promise.reject(
        new ConflictError(`System ${systemId} is archived and cannot be changed`, [], 'system-archived'),
      )
    }
    recordSystemAudit(systemId, 'Deleted', reason)
    system.archived = true
    system.status = 'ARCHIVED'
    system.validUntil ??= new Date().toISOString()
    return Promise.resolve()
  },

  unsuspendMySystem(systemId: string, reason: string): Promise<void> {
    recordSystemAudit(systemId, 'Unsuspended', reason)
    const system = Object.values(participantProfiles)
      .flatMap((p) => p.linkedSystems?.m2mClients ?? [])
      .find((s) => s.id === systemId)
    if (!system) throw new Error(`No system ${systemId}`)
    system.suspended = false
    system.suspendedByAssociation = false
    if (!system.archived) system.status = 'ACTIVE'
    return Promise.resolve()
  },

  suspendMySystem(systemId: string, reason: string): Promise<void> {
    recordSystemAudit(systemId, 'Suspended', reason)
    const system = Object.values(participantProfiles)
      .flatMap((p) => p.linkedSystems?.m2mClients ?? [])
      .find((s) => s.id === systemId)
    if (!system) throw new Error(`No system ${systemId}`)
    system.suspended = true
    // The member's own suspension, which the member may lift again.
    system.suspendedByAssociation = false
    if (!system.archived) system.status = 'SUSPENDED'
    return Promise.resolve()
  },

  listMySystems(participantId: string): Promise<System[] | undefined> {
    // Same ownership check as getParticipantProfile: only a participant among
    // the caller's own summaries resolves.
    const held = participantSummaries.some((summary) => summary.participantId === participantId)
    if (!held) return Promise.resolve(undefined)
    if (participantsWithoutSystems.has(participantId)) return Promise.resolve([])
    const profile = participantProfiles[participantId]
    return Promise.resolve(clone(profile?.linkedSystems?.m2mClients ?? []))
  },

  listAllSystems(): Promise<System[]> {
    const all = Object.values(participantProfiles).flatMap((profile) =>
      (profile.linkedSystems?.m2mClients ?? []).map((system) => ({
        ...system,
        participantName: system.participantName ?? profile.legalEntity?.primaryLegalName,
      })),
    )
    return Promise.resolve(clone(all))
  },

  createMySystem(participantId: string, name: string, note?: string): Promise<System> {
    const profile = participantProfiles[participantId]
    if (!profile) throw new Error(`No participant ${participantId}`)
    const id = crypto.randomUUID()
    const system: System = {
      id,
      participantId,
      name,
      clientId: `system-${id}`,
      keycloakClientId: crypto.randomUUID(),
      archived: false,
      suspended: false,
      suspendedByAssociation: false,
      status: 'ACTIVE',
      participantName: profile.legalEntity?.primaryLegalName,
      relationshipType: 'OWN',
      validFrom: new Date().toISOString(),
      note,
    }
    if (!profile.linkedSystems) profile.linkedSystems = { endpoints: [], m2mClients: [] }
    if (!profile.linkedSystems.m2mClients) profile.linkedSystems.m2mClients = []
    profile.linkedSystems.m2mClients.push(system)
    return Promise.resolve(clone(system))
  },

  getSystemAuditTrail(systemId: string): Promise<SystemAuditEntry[]> {
    const recorded = clone(systemAuditLog.filter((record) => record.entityKey === systemId))
    if (systemId === '00000000-0000-4000-8000-000000000c01') {
      return Promise.resolve([
        ...recorded,
        // One edit of each kind, so Recent activity shows every edit label: note only, name only, both.
        {
          id: 'a4',
          createdAt: daysAgo(1),
          entityType: 'System',
          entityKey: systemId,
          action: 'Modified',
          performedByAdmin: false,
          payload: systemAuditPayload({ note: { from: 'PO-1001', to: null } }),
        },
        {
          id: 'a1',
          createdAt: daysAgo(2),
          entityType: 'System',
          entityKey: systemId,
          action: 'Modified',
          performedByAdmin: true,
          payload: systemAuditPayload({ name: { from: 'Logiflow Beta', to: 'Logiflow' } }),
        },
        {
          id: 'a3',
          createdAt: daysAgo(4),
          entityType: 'System',
          entityKey: systemId,
          action: 'Modified',
          performedByAdmin: true,
          payload: systemAuditPayload({ name: { from: 'Old Logiflow', to: 'Logiflow Beta' }, note: { from: null, to: 'PO-1001' } }),
        },
        {
          id: 'a2',
          createdAt: daysAgo(5),
          entityType: 'System',
          entityKey: systemId,
          action: 'Added',
          performedByAdmin: false,
          payload: systemAuditPayload({ name: 'Old Logiflow' }),
        },
      ])
    }
    return Promise.resolve(recorded)
  },

  // The fixture value mirrors application.properties' defaults
  // (onboarding.lifecycle.overdue-threshold-days(-by-status)=7); the real API
  // reads the backend's own config instead (COMP-580, COMP-527).
  getOnboardingSettings(): Promise<OnboardingSettings> {
    return Promise.resolve({
      overdueThresholdDays: 7,
      overdueThresholdDaysByStatus: {
        Created: 7,
        InProgress: 7,
        SentBack: 7,
        NeedsReview: 7,
      },
    })
  },
}
