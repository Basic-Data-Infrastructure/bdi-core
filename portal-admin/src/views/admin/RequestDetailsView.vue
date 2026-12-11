<script lang="ts">
import { onboardingDataSource } from '@/data'

/**
 * Module-scope, not component-scope (COMP-422): keyed by requestId so two
 * instances of this view mounted against the same request — a rapid
 * re-open, or a second mount while the first enrichNow is still in flight —
 * share one in-flight call instead of piling up concurrent runs.
 */
const enrichInFlight = new Map<string, Promise<void>>()

function ensureEnrichedOnce(requestId: string): Promise<void> {
  let inFlight = enrichInFlight.get(requestId)
  if (!inFlight) {
    inFlight = onboardingDataSource
      .enrichNow(requestId)
      .finally(() => enrichInFlight.delete(requestId))
    enrichInFlight.set(requestId, inFlight)
  }
  return inFlight
}
</script>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import type {
  AdminOnboardingRequest,
  AdmissionSummary,
  EnrichmentRun,
  Evaluation,
  Evidence,
  OnboardingActivity,
} from '@/data'
import { enrichmentFailureReason, enrichmentStepLabel } from '@/lib/enrichmentStepLabel'
import { actorLabel } from '@/lib/actorLabel'
import { formatDate, regionName, shortRef } from '@/lib/format'
import { REGISTRATION_COUNTRIES, registerIdField, type RegistrationCountryCode } from '@/lib/registrationCountries'
import {
  EVIDENCE_STATUS_TEXT,
  evidenceProvenanceLine,
  evidenceReasonRow,
  evidenceTypeLabel,
  legalEvidenceVerdicts,
  type EvidenceVerdict,
} from '@/lib/evidenceVocabulary'
import { isMarkerAlreadyApplied, markerErrorMessage, type MarkerVerb } from '@/lib/markerErrors'
import { errorMessage } from '@/lib/errorTranslations'
import { activityDot, activityLabel, activityVerdictReason } from '@/lib/activityPresentation'
import { downloadDocumentAs } from '@/lib/documentAccess'
import { presentationFor } from '@/lib/presentationFor'
import { isArchivable, isNew, isOverdue } from '@/lib/requestMarkers'
import { termsAcceptance, termsSignatureVersion, type TermsAcceptanceState } from '@/lib/signedTermsVersion'
import { hasMatchedStepUp, hasUploadOnFile } from '@/lib/wizardVerification'
import { useOnboardingRequestsStore } from '@/stores/onboardingRequests'
import { useSettingsStore } from '@/stores/settings'
import DocumentPreviewModal from '@/components/DocumentPreviewModal.vue'
import EvidenceDetailsModal from '@/components/EvidenceDetailsModal.vue'
import MoreActionsItem from '@/components/MoreActionsItem.vue'
import MoreActionsMenu from '@/components/MoreActionsMenu.vue'
import RequestMarkers from '@/components/RequestMarkers.vue'
import StatusChip from '@/components/StatusChip.vue'
import DecisionPanel from './DecisionPanel.vue'
import ReasonPromptDialog, { type ReasonTone } from './ReasonPromptDialog.vue'
import NotesTab from './NotesTab.vue'
import Dialog from 'primevue/dialog'

/**
 * Request-details screen: intake facts, the evidence documents, the live
 * evaluation checklist and the admin decisions. Actions are gated on status
 * exactly like the API's transitions (only UnderReview can be decided, only
 * Submitted can enter review), and reject/send-back demand the decision note
 * the contract requires — the design omitted that input, the contract wins.
 */
const props = defineProps<{ requestId: string }>()

const { t, te, locale } = useI18n()
const requests = useOnboardingRequestsStore()
const settings = useSettingsStore()
const router = useRouter()

const liveRequest = computed(() => requests.byId(props.requestId))
/**
 * COMP-908: stable request ref. During a store refresh, the shared list may
 * briefly miss the current request, causing the computed `liveRequest` to become
 * undefined for a tick. We hold onto the last known request object while
 * loading to prevent the whole view from unmounting and wiping local state
 * (like NotesTab input or open modals).
 */
const request = ref<AdminOnboardingRequest | undefined>(liveRequest.value)
watch(
  () => props.requestId,
  (newId) => {
    request.value = requests.byId(newId)
    // The byId view belongs to the previous request; drop it so its documents never show here.
    requestDetail.value = undefined
    // Evaluation, activity feed and enrichment run likewise belong to the previous request.
    evaluation.value = undefined
    activities.value = []
    enrichmentRun.value = undefined
  },
)
watch(liveRequest, (val) => {
  if (val || !requests.loading) {
    request.value = val
  }
})

const evaluation = ref<Evaluation | undefined>()
const enrichmentRun = ref<EnrichmentRun | undefined>()

/**
 * One display line per FAILED enricher outcome — `<step display name>: <its own failureReason>`
 * — so an admin sees which step actually broke. Empty when the run recorded no FAILED outcomes, in
 * which case the banner falls back to a generic message with no reason: the run-level
 * `failureReason` is the joined enricher-level summary and can carry a raw `getName()` value, which
 * the banner never shows.
 */
const failedEnrichmentLines = computed<string[]>(() =>
  (enrichmentRun.value?.enricherOutcomes ?? [])
    .filter((outcome) => outcome.outcome === 'FAILED')
    .map((outcome) => `${enrichmentStepLabel(t, te, outcome)}: ${enrichmentFailureReason(t, te, outcome)}`),
)
/**
 * The read-one view of this request, source of the evidence rows. The shared queue store's
 * request (`request` above) carries the admin-list projection, which never populates an
 * evidence's `details` — only this byId read enriches `Document` evidence with `documentId`.
 * Refreshed on the same trigger as the evaluation/enrichment read below, so it does not need its
 * own store's COMP-908 stability guard: that watch key already holds steady while the queue
 * store is mid-refresh.
 */
const requestDetail = ref<AdminOnboardingRequest | undefined>()
/**
 * The request's real, recorded activity feed (COMP-424) — read from the audit trail and the
 * notes table, never derived from the request's current status: an Approved request whose feed
 * still names an earlier send-back renders that event, which a status-derived timeline could not.
 */
const activities = ref<OnboardingActivity[]>([])

onMounted(() => {
  requests.load()
  settings.load()
})

/**
 * Enriches once per mount, on the first tick the request is known (COMP-422)
 * — not on every later status change, so a decision doesn't re-trigger it —
 * then reads the evaluation (now reflecting the fresh run) and the run
 * report. Later ticks (a decision, an evidence verdict, a reminder) take one
 * of two paths. When a store write has left a read matching the request's
 * `updatedAt`, the view shows that read (`requests.readBack`) and re-reads
 * only the activity list. Otherwise it falls back to re-reading both the
 * evaluation and the byId request view, plus the activity list. A switch to
 * another request also reads that request's run report, without enriching it.
 *
 * The enrich call is best-effort: a transport-level failure (expired
 * session, 403, 500, dropped connection) must not stop the evaluation read
 * that follows — this screen showed the stale-but-present evaluation before
 * this ticket, and "fresh rather than stale" must not regress to "nothing
 * rather than stale". A FAILED *run* (the enrichment completed but a check
 * errored) is unaffected: EnrichmentRun.run catches enricher failures and
 * the endpoint still answers 200, so it never reaches this catch.
 */
let enrichedThisMount = false
// A read a store write left before this mount belongs to that earlier visit: the evaluation and evidence
// rows have moved on since, and `updatedAt` does not say so.
requests.forgetRead(props.requestId)
/**
 * The request whose enrichment run was last requested; a watcher tick for any
 * other request reads that request's run.
 */
let enrichmentRunReadFor: string | undefined
watch(
  () => [props.requestId, request.value?.updatedAt],
  async ([id]) => {
    if (!id) {
      if (!requests.loading) {
        evaluation.value = undefined
      }
      return
    }
    const firstTick = !enrichedThisMount
    if (firstTick) {
      enrichedThisMount = true
      try {
        await ensureEnrichedOnce(props.requestId)
        await readEnrichmentRun(props.requestId)
      } catch (error) {
        console.error('enrichNow failed; falling back to the existing evaluation', error)
      }
    } else if (enrichmentRunReadFor !== id) {
      await Promise.all([
        readEnrichmentRun(props.requestId).catch((error) =>
          console.error('getLatestEnrichmentRun failed; the enrichment banner stays empty', error),
        ),
        refreshEvaluationAndActivity(),
        refreshRequestDetail(),
      ])
      return
    }
    // A store write has just read this request and its evaluation: show that read, refresh only the feed.
    if (!firstTick && showStoreRead(request.value?.updatedAt)) {
      await refreshActivity()
      return
    }
    await Promise.all([refreshEvaluationAndActivity(), refreshRequestDetail()])
  },
  { immediate: true },
)

/** Reads a request's latest enrichment run; a read for a request the view has since left is dropped. */
async function readEnrichmentRun(id: string) {
  enrichmentRunReadFor = id
  const run = await onboardingDataSource.getLatestEnrichmentRun(id)
  if (id === props.requestId) enrichmentRun.value = run
}

// COMP-419's Review card (DecisionPanel) covers the per-decision criteria view, and Company
// details/Documents are now always-visible cards rather than tabs (design/admin-portal
// 2026-08-17) — only Activity and Notes remain tabbed, in the bottom-right card.
const TABS = ['activities', 'notes'] as const
const activeTab = ref<(typeof TABS)[number]>('activities')

/** The request's contact person, handed to the decision panel for the mandate evidence row. */
const representative = computed(() => ({
  name: request.value?.applicantName,
  role: request.value?.representativeRole,
}))

/**
 * The register identifier the applicant's own country issues. The backend flags it and sorts it
 * first, so the fallback to entry 0 only carries a payload predating the flag.
 */
const primaryIdentifier = computed(
  () => request.value?.identifiers?.find((i) => i.primary) ?? request.value?.identifiers?.[0],
)

/**
 * The register-identifier row's label, named after the country's own identifier — KvK number,
 * Enterprise number, Register number — from the same table the public register form reads. A
 * country outside that table keeps the generic label.
 */
const registerIdentifierLabel = computed(() => {
  const country = request.value?.intakeCountry as RegistrationCountryCode | undefined
  const config = country ? REGISTRATION_COUNTRIES[country] : undefined
  const labelKey = config ? registerIdField(config)?.labelKey : undefined
  return t(labelKey ?? 'details.company.registerIdentifier')
})

/**
 * The intake's own business-register identifier, shown as its own Company details row
 * (design/admin-portal 2026-08-17) — the raw URI value where present, falling back to the
 * label the identifier already carries for the header subtitle.
 */
const registerIdentifierValue = computed(
  () => primaryIdentifier.value?.identifierUri?.value || primaryIdentifier.value?.label || '—',
)

/** The T&C row's word for each {@link termsAcceptance} state. */
const TERMS_ACCEPTANCE_LABEL: Record<TermsAcceptanceState, string> = {
  Pending: 'participant.profile.identifierStatus.Pending',
  Verified: 'participant.profile.identifierStatus.Verified',
  Rejected: 'participant.profile.identifierStatus.Rejected',
  Signed: 'details.termsSigned',
  SignatureRejected: 'details.termsSignatureRejected',
  SignatureExpired: 'details.termsSignatureExpired',
}

/**
 * The T&C row: the acceptance in one word ({@link termsAcceptance}), followed by the version the
 * signature that word is about records. The state comes from the live queue read, which carries
 * every evidence row (only without its `details`), so it always describes the request on screen,
 * also before or after a byId read that failed. The byId read only adds the version, of that very
 * signature, matched by id — never of another signature or another request.
 */
const termsAndConditionsStatus = computed(() => {
  const acceptance = request.value ? termsAcceptance(request.value) : undefined
  if (!acceptance) return '—'
  const label = t(TERMS_ACCEPTANCE_LABEL[acceptance.state])
  const signatureId = acceptance.signature?.id
  const detailed = signatureId
    ? requestDetail.value?.termsAndConditionsSigned?.evidences?.find((evidence) => evidence.id === signatureId)
    : undefined
  const version = detailed ? termsSignatureVersion(detailed) : undefined
  return version ? `${label} · ${t('details.termsVersion', { version })}` : label
})

/**
 * How the contact person proved they may act for the company, by the rules the wizard gates Step 2
 * on: a matched step-up ({@link hasMatchedStepUp}), an uploaded authorisation document the review
 * has not flagged ({@link hasUploadOnFile}), or both. A step-up is named by its type — eHerkenning
 * is the only one today — and one that did not match names no method here. Read from the live
 * queue read, like the T&C row.
 */
const verificationMethod = computed(() => {
  const methods: string[] = []
  const stepUp = request.value?.evidenceDetails
  if (stepUp && hasMatchedStepUp(request.value)) {
    methods.push(
      stepUp.type === 'EHerkenning'
        ? t('details.company.verificationMethods.eHerkenning')
        : evidenceTypeLabel(t, te, stepUp.type, 'register'),
    )
  }
  if (hasUploadOnFile(request.value)) methods.push(t('details.company.verificationMethods.documents'))
  return methods.length > 0 ? methods.join(', ') : '—'
})

const documents = computed<Evidence[]>(() => {
  if (!requestDetail.value) return []
  const identifierEvidence = (requestDetail.value.identifiers ?? []).flatMap(
    (identifier) => identifier.evidences ?? [],
  )
  const termsEvidence = requestDetail.value.termsAndConditionsSigned?.evidences ?? []
  const all = [...identifierEvidence, ...termsEvidence]
  const seen = new Set<string>()
  return all.filter((evidence) => {
    if (!evidence.id || seen.has(evidence.id)) return false
    seen.add(evidence.id)
    return true
  })
})

/**
 * What the evidence modal resolves a check's evidence references against: the documents, plus
 * the administrators' recorded judgements. A judgement is not a document the applicant supplied,
 * so it stays off the Documents card, but a judged check references its row and the modal reads
 * who judged it, when and why from there.
 */
const evidencePool = computed<Evidence[]>(() => [...documents.value, ...(requestDetail.value?.judgements ?? [])])

// The evidence vocabulary lives in the neutral top-level `evidence.*`
// namespace (COMP-397), shared with the participant's own profile — not the
// admin-only `details.*` namespace this view used to key off. The 'register'
// voice keeps this view's long-standing behaviour of showing the raw constant
// for an unmapped type: an admin triaging one needs to see which type it was.
const evidenceLabel = (evidence: Evidence) => evidenceTypeLabel(t, te, evidence.type, 'register')

/**
 * A document row's meta line: who provided it and when, then — for a T&C
 * signature — the accepted version, joined by one rule so no separator dangles
 * when a part is missing.
 */
function documentRowMeta(evidence: Evidence): string {
  const version = termsSignatureVersion(evidence)
  return [evidenceProvenanceLine(t, evidence, locale.value), version ? t('details.termsVersion', { version }) : '']
    .filter((part) => part !== '')
    .join(' · ')
}

/**
 * The backing document of an evidence row. Only a real DocumentEvidence carries `details.documentId`
 * — evidence kinds that never stored a file (e.g. an EHerkenning step-up) have none, so callers must
 * check {@link hasDocument} before calling this.
 *
 * Kept local rather than reconciled onto `useDocumentPreview`/`DocumentRow`: this screen gates on the
 * raw `Evidence` shape (`evidence.details.documentId`), not the flattened `DocumentRow` the
 * participant-profile Documents tabs build via `documentRows`. Reshaping the row here to fit that
 * composable's gate would need a mapping step this screen has no other use for, for a shape the rest
 * of this view already keys everything else off.
 */
function evidenceDocumentId(evidence: Evidence): string {
  return (evidence.details as { documentId?: string } | undefined)?.documentId ?? ''
}

/** Whether this evidence row has a stored document to view or download. */
function hasDocument(evidence: Evidence): boolean {
  return evidenceDocumentId(evidence) !== ''
}

/** Whether this evidence row has inspectable electronic structured details to view. */
function hasInspectableEvidence(evidence: Evidence): boolean {
  if (hasDocument(evidence)) return false
  if (evidenceReasonRow(t, te, evidence)) return true
  const details = evidence.details as Record<string, unknown> | undefined
  if (!details) return false
  return Object.values(details).some((val) => val !== null && val !== undefined && val !== '')
}

/** The stored file name, falling back to the row's own type label so a download is never named "document". */
function evidenceFileName(evidence: Evidence): string {
  return (evidence.details as { fileName?: string } | undefined)?.fileName ?? evidenceLabel(evidence)
}

const previewEvidence = ref<Evidence | null>(null)
const inspectEvidence = ref<Evidence | null>(null)

/**
 * View and Download are offered whatever the validation status (COMP-720): reading a document or inspecting
 * evidence is how an admin decides its verdict, so gating it on the verdict would invert the workflow.
 */
function openEvidenceView(evidence: Evidence) {
  if (hasDocument(evidence)) {
    previewEvidence.value = evidence
  } else if (hasInspectableEvidence(evidence)) {
    inspectEvidence.value = evidence
  }
}

function closeDocumentPreview() {
  previewEvidence.value = null
}

function closeEvidenceDetails() {
  inspectEvidence.value = null
}

async function downloadEvidenceDocument(evidence: Evidence) {
  actionError.value = null
  try {
    await downloadDocumentAs(evidenceDocumentId(evidence), evidenceFileName(evidence))
  } catch (error) {
    actionError.value = errorMessage(t, te, error)
  }
}

/**
 * The eHerkenning control-evidence summary: states derived from `evidenceDetails`, distinct from the review card's
 * per-criterion Yes/No panel — this reads the step-up broker's own matched/flagged verdict, not an admin's manual
 * identifier decision. The row renders only for an EHerkenning summary; an absent summary or any other
 * control-evidence type renders nothing, whatever the intake country.
 *
 * `evidenceDetails` says matched only for an Approved step-up and flagged only for a Rejected one, so a step-up an
 * admin expired has neither; its own `status` says Expired. Anything else that is neither — a step-up still Pending,
 * which the broker does not record today — reads not-yet-verified, never matched: the Verification method row beside
 * this one counts only a matched step-up, and the two must not disagree.
 */
type ControlEvidenceState = 'matched' | 'flagged' | 'expired' | 'notYetVerified'
const controlEvidenceState = computed<ControlEvidenceState | null>(() => {
  const details = request.value?.evidenceDetails
  if (details?.type !== 'EHerkenning') return null
  if (details.matched) return 'matched'
  if (details.flagged) return 'flagged'
  return details.status === 'Expired' ? 'expired' : 'notYetVerified'
})

/**
 * Per-evidence-item admin verdicts (COMP-524): approve/reject/expire, each legal only from the status
 * `LEGAL_EVIDENCE_VERDICTS` names for the row's current one — the same 409 boundary the backend's
 * `EvidenceLifecycle` enforces, so a disabled affordance here never contradicts a live one there.
 */
async function runEvidenceVerdict(evidence: Evidence, verdict: EvidenceVerdict, reason: string): Promise<boolean> {
  if (!request.value?.id || !evidence.id) return false
  actionError.value = null
  try {
    await requests.recordEvidenceVerdict(request.value.id, evidence, verdict, reason)
    return true
  } catch (error) {
    actionError.value = errorMessage(t, te, error)
    return false
  }
}

/**
 * The reason prompt every assessment write goes through: an evidence verdict or an identifier verify/reject is
 * never sent without the admin's typed, non-blank reason, which the backend records on the audit trail and the
 * Activity event. It opens as a modal naming the action (`title`) and the document or identifier it applies to
 * (`subject`), so it is in view wherever the action was chosen; there is only ever one. `run` is the write
 * itself; it only runs once the reason is confirmed, and resolves `true` when the write landed. A failed write
 * leaves the prompt open with the typed reason and shows the error inside it.
 */
interface ReasonPrompt {
  readonly title: string
  readonly subject: string
  readonly tone: ReasonTone
  readonly run: (reason: string) => Promise<boolean>
}
const reasonPrompt = ref<ReasonPrompt | null>(null)
const promptReason = ref('')
const promptPending = ref(false)
const promptError = ref<string | null>(null)

function askReason(prompt: ReasonPrompt) {
  promptReason.value = ''
  promptError.value = null
  reasonPrompt.value = prompt
}

const EVIDENCE_VERDICT_TONE: Record<EvidenceVerdict, ReasonTone> = { approve: 'approve', reject: 'reject', expire: 'neutral' }

function askEvidenceVerdict(evidence: Evidence, verdict: EvidenceVerdict) {
  askReason({
    title: t(`details.evidenceVerdict.${verdict}`),
    subject: evidenceLabel(evidence),
    tone: EVIDENCE_VERDICT_TONE[verdict],
    run: (reason) => runEvidenceVerdict(evidence, verdict, reason),
  })
}

function askIdentifierAction(identifier: NonNullable<AdminOnboardingRequest['identifiers']>[number], action: 'verify' | 'reject') {
  askReason({
    title: t(`details.identifierActions.${action}`),
    subject: identifier.identifierUri?.value || identifier.label || identifier.id || '',
    tone: action === 'verify' ? 'approve' : 'reject',
    run: (reason) => runIdentifierAction(identifier.id!, action, reason),
  })
}

function cancelReasonPrompt() {
  reasonPrompt.value = null
  promptReason.value = ''
  promptError.value = null
}

async function confirmReasonPrompt() {
  const prompt = reasonPrompt.value
  const reason = promptReason.value.trim()
  if (!prompt || reason === '' || promptPending.value) return
  promptPending.value = true
  promptError.value = null
  try {
    if (await prompt.run(reason)) cancelReasonPrompt()
    else promptError.value = actionError.value
  } finally {
    promptPending.value = false
  }
}

// The actor is named, a former user or currently unavailable (TDR-CORE-0051), never a bare `sub`.
// null covers the one actor-less event: an anonymous applicant's own intake.
function activityActor(event: OnboardingActivity): string | null {
  const actor = actorLabel(t, { id: event.actor, name: event.actorName, resolution: event.actorResolution })
  return actor ? t('details.activity.actor', { actor }) : null
}

// COMP-410 folded the admin's separate startReview claim step into submit:
// a request reaches NeedsReview straight from the applicant's own submit,
// so there is no more intermediate "reviewable but not yet claimed" state.
const decidable = computed(() => request.value?.status === 'NeedsReview')

// COMP-572: archived is the `Archived` status itself, not the tab-level
// "closed more than 14 days ago" concept (requestQueue's isArchived) — the
// backend's delete guard reads the status, so a request that only aged into the
// Archived tab is not deletable and shows no archived banner.
const archived = computed(() => request.value?.status === 'Archived')
// COMP-775: legality is read from the backend-derived edge table via
// `isArchivable`, not hand-restated here — see `lib/onboardingLifecycle.ts`.
const archivable = computed(() => request.value !== undefined && isArchivable(request.value))

// The status-to-visual/copy table lives in `lib/presentationFor.ts`; every status except
// NeedsReview carries a banner there.
const banner = computed(() =>
  request.value?.status ? presentationFor(request.value.status, 'adminDetails', request.value.cancellationReason).banner : undefined,
)

// Approve/reject/sendBack moved into DecisionPanel (COMP-419) — they own
// their own mandatory-reason modal now. This modal only serves the
// marker/lifecycle verbs below.
type Decision = 'archive' | 'delete' | 'flag' | 'unflag'
const modal = ref<Decision | null>(null)
const note = ref('')
// COMP-413: flag's reason is mandatory — same modal shape, same
// disabled-until-filled confirm.
const noteRequired = computed(() => modal.value === 'flag')
const confirmDisabled = computed(() => noteRequired.value && note.value.trim() === '')
// Delete is the one irreversible verb (COMP-412): its own modal styling reads
// as a warning rather than a routine confirm, distinct from archive.
const isDestructive = computed(() => modal.value === 'delete')

function openModal(decision: Decision) {
  modal.value = decision
  note.value = ''
}

const actionError = ref<string | null>(null)

/**
 * What the last successful approve admitted. Approving is the one decision
 * with consequences beyond this request — a participant now exists, and rival
 * requests for the same identifier lost — so it is confirmed on screen.
 */
const admission = ref<AdmissionSummary | null>(null)

/**
 * Buttons are gated on status, but the real queue is shared: another admin may
 * have moved the request first and asr-service answers 409. Surface the
 * backend's own words instead of swallowing the rejection. Every remaining
 * decision here is a marker/lifecycle verb — approve/reject/sendBack moved
 * into DecisionPanel (COMP-419) and report their own errors via `error`.
 */
async function runAction(action: () => Promise<void>, decision: Decision) {
  actionError.value = null
  try {
    await action()
  } catch (error) {
    actionError.value = markerErrorMessage(t, te, error, decision as MarkerVerb)
    // Already applied means nothing changed on THIS call, but another admin
    // may have applied it first — the row and queue are stale, so refresh
    // them. A not-applicable refusal changed nothing to refresh for.
    if (isMarkerAlreadyApplied(error)) await requests.load({ force: true })
  }
}

async function confirmDecision() {
  if (!modal.value || !request.value?.id) return
  const id = request.value.id
  const decision = modal.value
  await runAction(async () => {
    if (decision === 'archive') await requests.archive(id)
    if (decision === 'flag') await requests.flag(id, note.value.trim())
    if (decision === 'unflag') await requests.unflag(id)
    if (decision === 'delete') {
      await requests.deleteRequest(id)
      // The row is gone the instant delete succeeds — leave the now-404 detail
      // screen for the queue rather than render "not found" underneath it.
      await router.push('/admin/requests')
      return
    }
  }, decision)
  modal.value = null
}

/** DecisionPanel's own approve/reject/sendBack errors, surfaced the same way. */
function onDecisionError(message: string) {
  actionError.value = message
}

/**
 * A verdict or judgement landed inside the Decision panel's evidence modal. Both refreshes
 * are needed and neither substitutes for the other: the evaluation carries the check outcome
 * the judgement moved, while the byId read carries the evidence rows whose `validationStatus`
 * an evidence verdict moved and the judgement rows — and both feed the modal's own evidence pool.
 * Without this the modal's in-place update is the only record of the write on this screen,
 * and reopening it renders the stale pool.
 */
async function onVerdictRecorded() {
  await refreshAfterWrite()
}

/**
 * Shows what the store's last single-row refresh of this request read (its byId view and its
 * evaluation), so a write is not followed by the same two reads a second time. With `updatedAt`
 * given, the read is used only when it is of that very version of the row. False when the store
 * holds no usable read — a failed re-read drops it — and the caller reads for itself.
 */
function showStoreRead(updatedAt?: string): boolean {
  const read = requests.readBack(props.requestId)
  if (!read) return false
  if (updatedAt !== undefined && read.request.updatedAt !== updatedAt) return false
  requestDetail.value = read.request
  evaluation.value = read.evaluation
  return true
}

/** After a store write on this request: its own re-read already covers the request and evaluation. */
async function refreshAfterWrite() {
  if (showStoreRead()) await refreshActivity()
  else await Promise.all([refreshRequestDetail(), refreshEvaluationAndActivity()])
}

async function refreshActivity() {
  const id = props.requestId
  if (!id) return
  try {
    const activityVal = await onboardingDataSource.listActivity(id)
    if (id === props.requestId) activities.value = activityVal
  } catch (error) {
    console.error('listActivity failed', error)
  }
}

/**
 * Reads the byId view for its enriched evidence `details`. Best-effort like the evaluation
 * read beside it: a transport failure here must not crash the whole view — it only means the
 * document actions stay unavailable until the next refresh.
 */
async function refreshRequestDetail() {
  const id = props.requestId
  if (!id) return
  try {
    const detail = await onboardingDataSource.getOnboardingRequest(id)
    // A read for a request the view has since left must not overwrite the current one's detail.
    if (id === props.requestId) requestDetail.value = detail
  } catch (error) {
    console.error('getOnboardingRequest failed; evidence document actions may be unavailable', error)
  }
}

async function refreshEvaluationAndActivity() {
  const id = props.requestId
  if (!id) return
  try {
    const [evalVal, activityVal] = await Promise.all([
      onboardingDataSource.getEvaluation(id),
      onboardingDataSource.listActivity(id),
    ])
    // Reads for a request the view has since left must not overwrite the current one's.
    if (id !== props.requestId) return
    evaluation.value = evalVal
    activities.value = activityVal
  } catch (error) {
    // A transport-level failure on the auxiliary reads must not crash the
    // whole view — enrichment/evaluation are best-effort, the request
    // itself is the primary record.
    console.error('refreshEvaluationAndActivity failed', error)
  }
}

const EVIDENCE_VERDICT_BUTTON: Record<EvidenceVerdict, string> = {
  approve: 'bg-status-approved-soft text-status-approved hover:bg-status-approved/20',
  reject: 'bg-status-rejected-soft text-status-rejected hover:bg-status-rejected/20',
  expire: 'border border-line-strong bg-white text-ink-secondary hover:bg-line-soft',
}

const IDENTIFIER_STATUS_STYLE: Record<string, string> = {
  Verified: 'border-status-approved/30 bg-status-approved-soft text-status-approved',
  Pending: 'border-status-review/30 bg-status-review-soft text-status-review',
  Rejected: 'border-status-rejected/30 bg-status-rejected-soft text-status-rejected',
}

async function runIdentifierAction(identifierId: string, action: 'verify' | 'reject', reason: string): Promise<boolean> {
  if (!request.value?.id) return false
  actionError.value = null
  try {
    if (action === 'verify') {
      await requests.verifyIdentifier(request.value.id, identifierId, reason)
    } else {
      await requests.rejectIdentifier(request.value.id, identifierId, reason)
    }
    await refreshAfterWrite()
    return true
  } catch (error) {
    actionError.value = errorMessage(t, te, error)
    return false
  }
}
</script>

<template>
  <div class="relative px-[40px] py-[32px]">
    <p class="text-[12.5px] text-ink-secondary">
      <RouterLink to="/admin/requests" data-testid="details-back" class="text-ink-secondary">{{
        t('details.back')
      }}</RouterLink>
      <template v-if="request"> / <span class="font-medium text-ink">{{ request.legalName }}</span></template>
    </p>

    <!--
      COMP-908: transient guard. If the request list is refreshing, request.value may
      become undefined for a tick. We stay mounted if we were already loaded,
      distinguishing a background refresh from a genuine "not found" (which only
      shows once the refresh finishes and the request is still missing).
    -->
    <template v-if="request || requests.loading">
      <div
        v-if="request"
        data-testid="details-head-card"
        class="mt-3 mb-[22px] flex items-start justify-between gap-5 rounded-card border border-line bg-white px-6 py-5"
      >
        <div>
          <h1 class="text-[24px] font-bold tracking-[-0.02em]">{{ request.legalName }}</h1>
          <p
            data-testid="details-subtitle"
            class="mt-[6px] text-[13.5px] text-ink-secondary"
          >
            <span data-testid="details-ref" class="font-mono">{{
              t('details.head.ref', { ref: shortRef(request.id) })
            }}</span>
            <span>{{ ' • ' }}{{ regionName(request.intakeCountry, locale) }}</span>
            <span v-if="request.createdAt" data-testid="details-head-created"
              >{{ ' • ' }}{{ t('details.head.created') }} {{ formatDate(request.createdAt, locale) }}</span
            >
            <span v-if="request.updatedAt" data-testid="details-head-updated"
              >{{ ' • ' }}{{ t('details.head.lastUpdate', { date: formatDate(request.updatedAt, locale) }) }}</span
            >
          </p>
        </div>

        <!-- Approve/Decline/Send back moved into the Decision panel (COMP-419),
             right beside the per-criterion Yes/No answers they follow. -->

        <!-- The status pill and the Flag/Archive/Delete kebab menu sit together in the
             top-right corner (design/admin-portal 2026-08-17), replacing the three plain
             buttons this used to render side by side. -->
        <div class="flex shrink-0 items-start gap-2">
          <RequestMarkers
            :overdue="isOverdue(request, new Date(), settings.overdueThresholdDaysFor(request.status))"
            :overdue-threshold-days="settings.overdueThresholdDaysFor(request.status)"
            :flagged-reason="request.flaggedReason"
            :is-new="isNew(request)"
          />
          <StatusChip v-if="request.status" :status="request.status" size="large" data-testid="details-status-chip" />
          <MoreActionsMenu
            :label="t('details.menu.more')"
            trigger-testid="header-menu-toggle"
            menu-testid="header-menu"
          >
            <!-- COMP-413: flag/unflag are legal on any status, independent of archive. -->
            <MoreActionsItem
              v-if="!request.flaggedAt"
              data-testid="action-flag"
              :hint="t('details.menu.flagHint')"
              @select="openModal('flag')"
            >
              {{ t('details.flag') }}
            </MoreActionsItem>
            <MoreActionsItem v-else data-testid="action-unflag" @select="openModal('unflag')">
              {{ t('details.unflag') }}
            </MoreActionsItem>
            <!-- COMP-572: Archive is the soft reject, offered only under review; an
                 archived request offers Delete alone — there is no way back out. -->
            <MoreActionsItem
              v-if="archivable"
              data-testid="action-archive"
              :hint="t('details.menu.archiveHint')"
              @select="openModal('archive')"
            >
              {{ t('details.archive') }}
            </MoreActionsItem>
            <MoreActionsItem
              v-if="archived"
              data-testid="action-delete"
              tone="destructive"
              :hint="t('details.menu.deleteHint')"
              @select="openModal('delete')"
            >
              {{ t('details.delete') }}
            </MoreActionsItem>
          </MoreActionsMenu>
        </div>
      </div>

      <!-- Full-width, with an icon and a working Dismiss control, per the
           2026-08-31 admin-portal drop — previously a narrow strip squeezed
           beside the header, with no way to clear it before the next action. -->
      <div
        v-if="actionError"
        data-testid="action-error"
        class="mb-[22px] flex w-full items-center gap-3 rounded-row border border-status-rejected/30 bg-status-rejected-soft px-[18px] py-[14px]"
        role="alert"
      >
        <svg
          class="h-[18px] w-[18px] shrink-0 text-status-rejected"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          stroke-width="2"
          aria-hidden="true"
        >
          <circle cx="12" cy="12" r="9" />
          <path d="M12 8v5" stroke-linecap="round" />
          <circle cx="12" cy="16" r="0.5" fill="currentColor" stroke="none" />
        </svg>
        <span data-testid="action-error-message" class="flex-1 text-[13px] font-medium text-status-rejected">{{
          actionError
        }}</span>
        <button
          type="button"
          data-testid="action-error-dismiss"
          class="shrink-0 cursor-pointer text-[12.5px] font-semibold text-status-rejected underline"
          @click="actionError = null"
        >
          {{ t('details.actionError.dismiss') }}
        </button>
      </div>

      <div
        v-if="admission"
        data-testid="admission-confirmation"
        class="mb-[22px] rounded-row border border-status-approved/25 bg-status-approved-soft px-[18px] py-[14px]"
        role="status"
      >
        <p
          data-testid="admission-participant"
          class="text-[13.5px] font-semibold text-status-approved"
        >
          {{
            t('details.admission.participant', {
              name: request?.legalName,
              participantId: shortRef(admission.participantId),
            })
          }}
        </p>
        <p
          v-if="admission.superseded?.length"
          data-testid="admission-superseded"
          class="mt-[6px] text-[13px] text-ink-secondary"
        >
          {{ t('details.admission.superseded') }}
          <span v-for="(rival, index) in admission.superseded" :key="rival.requestId">
            <template v-if="index > 0">, </template>{{ rival.legalName }} ({{
              (rival.identifiers ?? []).join(', ')
            }})
          </span>
        </p>
      </div>

      <div
        v-if="banner"
        data-testid="details-banner"
        class="mb-[22px] flex items-center gap-3 rounded-row border px-[18px] py-[14px]"
        :class="banner.soft"
      >
        <span class="h-[9px] w-[9px] shrink-0 rounded-full" :class="banner.dot" aria-hidden="true"></span>
        <span data-testid="details-banner-title" class="text-[13.5px] font-semibold" :class="banner.text">{{
          t(banner.titleKey)
        }}</span>
        <span data-testid="details-banner-text" class="text-[13px] text-ink-secondary">
          {{ t(banner.textKey) }}
          <template v-if="request?.lastDecisionNote"> “{{ request.lastDecisionNote }}”</template>
        </span>
      </div>

      <div v-if="request" class="grid grid-cols-[1.55fr_1fr] items-start gap-5">
        <!-- Left column: Company details, then Documents — both always visible, no tabs
             (design/admin-portal 2026-08-17). -->
        <div class="flex flex-col gap-4">
          <!-- Company details merges the former separate address/representative cards with the
               intake's register identifier and T&C status. Two design rows (website, verification
               method) have no field on the wire yet (COMP-711 review) — they render '—' until
               their own ticket adds them. -->
          <section data-testid="company-details" class="rounded-card border border-line bg-white">
            <h3 data-testid="company-details-header" class="border-b border-line px-5 py-[14px] text-[15px] font-bold text-ink">
              {{ t('details.company.title') }}
            </h3>
            <dl class="flex flex-col gap-[9px] p-5 text-[13.5px]">
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="company-registered-name">
                <dt class="text-ink-secondary">{{ t('details.company.registeredName') }}</dt>
                <dd class="font-medium text-ink">{{ request.legalName || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="company-register-identifier">
                <dt class="text-ink-secondary">{{ registerIdentifierLabel }}</dt>
                <dd class="font-medium text-ink">{{ registerIdentifierValue }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="company-country">
                <dt class="text-ink-secondary">{{ t('details.company.country') }}</dt>
                <dd class="font-medium text-ink">{{ regionName(request.intakeCountry, locale) || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="address-street">
                <dt class="text-ink-secondary">{{ t('details.address.street') }}</dt>
                <dd class="font-medium text-ink">{{ request.street || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="address-house-number">
                <dt class="text-ink-secondary">{{ t('details.address.houseNumber') }}</dt>
                <dd class="font-medium text-ink">{{ request.houseNumber || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="address-addition">
                <dt class="text-ink-secondary">{{ t('details.address.addition') }}</dt>
                <dd class="font-medium text-ink">{{ request.addition || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="address-postal-code">
                <dt class="text-ink-secondary">{{ t('details.address.postalCode') }}</dt>
                <dd class="font-medium text-ink">{{ request.postalCode || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="address-city">
                <dt class="text-ink-secondary">{{ t('details.address.city') }}</dt>
                <dd class="font-medium text-ink">{{ request.city || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="company-website">
                <dt class="text-ink-secondary">{{ t('details.company.website') }}</dt>
                <dd class="font-medium text-ink">{{ request.website || '—' }}</dd>
              </div>
              <div class="my-[4px] border-t border-line"></div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="representative-name">
                <dt class="text-ink-secondary">{{ t('details.representative.name') }}</dt>
                <dd class="font-medium text-ink">{{ request.applicantName || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="representative-role">
                <dt class="text-ink-secondary">{{ t('details.representative.role') }}</dt>
                <dd class="font-medium text-ink">{{ request.representativeRole || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="representative-email">
                <dt class="text-ink-secondary">{{ t('details.representative.email') }}</dt>
                <dd class="font-medium text-ink">{{ request.applicantEmail || '—' }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="representative-phone">
                <dt class="text-ink-secondary">{{ t('details.representative.phone') }}</dt>
                <dd class="font-medium text-ink">{{ request.representativePhone || '—' }}</dd>
              </div>
              <div class="my-[4px] border-t border-line"></div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="company-verification-method">
                <dt class="text-ink-secondary">{{ t('details.company.verificationMethod') }}</dt>
                <dd class="font-medium text-ink">{{ verificationMethod }}</dd>
              </div>
              <div class="grid grid-cols-[190px_1fr] gap-x-3" data-testid="company-terms">
                <dt class="text-ink-secondary">{{ t('details.company.terms') }}</dt>
                <dd class="font-medium text-ink">{{ termsAndConditionsStatus }}</dd>
              </div>
            </dl>
          </section>

          <section data-testid="documents-card" class="rounded-card border border-line bg-white">
            <h3 data-testid="documents-card-header" class="border-b border-line px-5 py-[14px] text-[15px] font-bold text-ink">
              {{ t('details.tabs.documents') }}
            </h3>
            <div class="flex flex-col gap-[10px] p-5">
              <div
                v-if="controlEvidenceState"
                data-testid="control-evidence-summary"
                class="rounded-row border border-line px-4 py-[14px] text-[13px]"
              >
                <span class="font-semibold">{{ t('details.controlEvidence.heading') }}</span>
                <span
                  :data-testid="`control-evidence-${controlEvidenceState}`"
                  class="ml-2 font-mono text-[10.5px] font-medium uppercase"
                >
                  {{ t(`details.controlEvidence.${controlEvidenceState}`) }}
                </span>
              </div>
              <div
                v-for="evidence in documents"
                :key="evidence.id"
                data-testid="document-row"
                class="flex items-center gap-[13px] rounded-row border border-line px-4 py-[14px]"
              >
                <span
                  class="flex h-[34px] w-[34px] shrink-0 items-center justify-center rounded-icon bg-line-soft"
                  aria-hidden="true"
                >
                  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" class="stroke-ink-secondary" stroke-width="2">
                    <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                    <path d="M14 2v6h6" />
                  </svg>
                </span>
                <span class="flex-1">
                  <span class="block text-[13.5px] font-semibold">{{ evidenceLabel(evidence) }}</span>
                  <span data-testid="document-row-meta" class="block text-note text-ink-muted">
                    {{ documentRowMeta(evidence) }}
                  </span>
                  <!-- The predecessor a Replace superseded (COMP-528) is kept, not deleted, so the
                       admin still sees what was overwritten and when. -->
                  <span
                    v-if="evidence.supersededAt"
                    data-testid="evidence-superseded"
                    class="block text-[11.5px] text-ink-faint"
                  >
                    {{ t('details.evidenceReplaced', { date: formatDate(evidence.supersededAt, locale) }) }}
                  </span>
                </span>
                <span
                  v-if="evidence.validationStatus"
                  data-testid="evidence-status"
                  class="flex items-center gap-[5px] font-mono text-[10.5px] font-medium uppercase"
                  :class="EVIDENCE_STATUS_TEXT[evidence.validationStatus]"
                >
                  <svg
                    v-if="evidence.validationStatus === 'Approved'"
                    data-testid="evidence-approved-check"
                    width="12"
                    height="12"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="3"
                    aria-hidden="true"
                  >
                    <path d="M20 6 9 17l-5-5" />
                  </svg>
                  {{ t(`evidence.status.${evidence.validationStatus}`) }}
                </span>
                <!-- COMP-720: View and Download are the row's primary, always-enabled actions for
                     evidence that has a stored document or inspectable electronic details; the COMP-524 verdicts sit behind the kebab
                     beside them, since each applies to only one of the row's possible states. -->
                <span class="flex shrink-0 items-center gap-[6px]">
                  <button
                    v-if="hasDocument(evidence) || hasInspectableEvidence(evidence)"
                    type="button"
                    :data-testid="`document-view-${evidence.id}`"
                    :aria-label="t('details.documentActions.view')"
                    :title="t('details.documentActions.view')"
                    class="flex h-[32px] w-[32px] cursor-pointer items-center justify-center rounded-icon border border-line text-ink-secondary"
                    @click="openEvidenceView(evidence)"
                  >
                    <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                      <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7z" />
                      <circle cx="12" cy="12" r="3" />
                    </svg>
                  </button>
                  <button
                    v-if="hasDocument(evidence)"
                    type="button"
                    :data-testid="`document-download-${evidence.id}`"
                    :aria-label="t('details.documentActions.download')"
                    :title="t('details.documentActions.download')"
                    class="flex h-[32px] w-[32px] cursor-pointer items-center justify-center rounded-icon border border-line text-ink-secondary"
                    @click="downloadEvidenceDocument(evidence)"
                  >
                    <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
                      <path d="M12 3v12" />
                      <path d="m7 10 5 5 5-5" />
                      <path d="M4 21h16" />
                    </svg>
                  </button>
                  <!-- The verdicts legal from the row's current status, as buttons beside View and
                       Download: Approve and Reject on a pending row, Expire on an approved one. -->
                  <button
                    v-for="verdict in legalEvidenceVerdicts(evidence, request.status)"
                    :key="verdict"
                    type="button"
                    :data-testid="`evidence-${verdict}-${evidence.id}`"
                    class="h-8 cursor-pointer rounded-icon px-2.5 text-note font-semibold"
                    :class="EVIDENCE_VERDICT_BUTTON[verdict]"
                    @click="askEvidenceVerdict(evidence, verdict)"
                  >
                    {{ t(`details.evidenceVerdict.${verdict}`) }}
                  </button>
                </span>
              </div>
              <div
                v-if="documents.length === 0"
                data-testid="documents-empty"
                class="flex flex-col items-center gap-[10px] rounded-row border-2 border-dashed border-line px-6 py-10 text-center"
              >
                <span
                  class="flex h-[38px] w-[38px] items-center justify-center rounded-full bg-line-soft text-ink-secondary"
                  aria-hidden="true"
                >
                  <svg width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5">
                    <path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" />
                    <path d="M14 2v6h6" />
                  </svg>
                </span>
                <p class="text-[13.5px] font-semibold text-ink">{{ t('details.noDocuments') }}</p>
              </div>
            </div>
          </section>

          <!-- Identifiers card: allows verifying / rejecting individual legal entity identifiers -->
          <section data-testid="identifiers-card" class="rounded-card border border-line bg-white p-5">
            <h2 class="text-[14.5px] font-semibold tracking-[-0.01em]">
              {{ t('details.identifiers.title') }}
            </h2>
            <div class="mt-4 flex flex-col gap-3">
              <div
                v-for="identifier in request.identifiers ?? []"
                :key="identifier.id"
                data-testid="identifier-row"
                class="flex items-center justify-between border-b border-line pb-3 last:border-b-0 last:pb-0"
              >
                <div class="flex flex-col gap-0.5">
                  <span class="font-mono text-[13.5px] font-medium text-ink">
                    {{ identifier.identifierUri?.value || identifier.label || identifier.id }}
                  </span>
                  <span class="text-[12px] text-ink-muted">
                    {{ identifier.label || identifier.identifierUri?.scheme || '' }}
                  </span>
                </div>
                <div class="flex items-center gap-3">
                  <span
                    v-if="identifier.validationStatus"
                    data-testid="identifier-status"
                    class="rounded-full border px-2.5 py-0.5 text-[11px] font-semibold"
                    :class="IDENTIFIER_STATUS_STYLE[identifier.validationStatus] ?? 'border-line text-ink-muted'"
                  >
                    {{ t(`participant.profile.identifierStatus.${identifier.validationStatus}`) }}
                  </span>
                  <div v-if="decidable && identifier.validationStatus === 'Pending'" class="flex items-center gap-1.5">
                    <button
                      type="button"
                      :data-testid="`identifier-verify-${identifier.id}`"
                      class="cursor-pointer rounded-icon bg-status-approved-soft px-2.5 py-1 text-[12px] font-semibold text-status-approved hover:bg-status-approved/20"
                      @click="askIdentifierAction(identifier, 'verify')"
                    >
                      {{ t('details.identifierActions.verify') }}
                    </button>
                    <button
                      type="button"
                      :data-testid="`identifier-reject-${identifier.id}`"
                      class="cursor-pointer rounded-icon bg-status-rejected-soft px-2.5 py-1 text-[12px] font-semibold text-status-rejected hover:bg-status-rejected/20"
                      @click="askIdentifierAction(identifier, 'reject')"
                    >
                      {{ t('details.identifierActions.reject') }}
                    </button>
                  </div>
                </div>
              </div>
              <p
                v-if="!request.identifiers || request.identifiers.length === 0"
                class="py-2 text-[13px] text-ink-muted"
              >
                {{ t('details.noIdentifiers') }}
              </p>
            </div>
          </section>
        </div>

        <!-- Right column: Review (DecisionPanel), then Activity/Notes tabbed.
             design/admin-portal 2026-08-31: sticky so Approve/Decline/Send-back stay reachable
             while the (usually taller) left column scrolls. `items-start` on the grid above is
             what stops this column stretching to the left column's height — sticky positioning
             needs that, not `items-stretch`.
             The drop calls this "sticky on desktop, static on narrow/mobile", but the
             admin console has no narrow layout to fall back to — TDR-CORE-0048 keeps admin
             desktop-only by decision, and responsiveBreakpoint.spec.ts denies any
             responsive variant under asr-admin-portal/. Applying the sticky utilities
             unprefixed satisfies the drop's intent (sticky whenever admin renders, which is
             always desktop-width) without introducing a responsive variant this surface is
             deliberately without.
             The page keeps two scroll areas besides the page itself: this column (max-h +
             overflow-y-auto), which keeps the sticky column inside the viewport when the checks list
             is taller than the screen, and the Activity/Notes tab body below (see its own note). The
             decision confirm dialog and the check-evidence modal append to the document body, so
             neither overflow clips or traps their masks. Keyboard: the decision buttons are plain
             focusable buttons, and Tab scrolls the column to them; the tab body is a focusable
             tabpanel (both asserted in RequestDetailsView.spec.ts). -->
        <div
          data-testid="review-column"
          class="flex flex-col gap-4 sticky top-[14px] max-h-[calc(100vh-28px)] overflow-y-auto"
        >
          <!-- COMP-422: the fresh mount-time Enrichment Run failed outright — a register poll
               error, not any one check's outcome — so it is surfaced here rather than folded
               into a stoplight. No "still checking" indicator is built (explicit non-goal).
               A CONFLICT run (a guard blocked a write and ended the run) says so, since the steps
               after the conflict never ran, and it can also carry a FAILED enricher outcome, so the
               failure lines show whenever one is recorded, whatever the status. -->
          <div
            v-if="enrichmentRun?.status === 'FAILED' || enrichmentRun?.status === 'CONFLICT' || failedEnrichmentLines.length > 0"
            data-testid="enrichment-run-failure"
            class="rounded-card border border-status-rejected/30 bg-status-rejected-soft px-[18px] py-[14px] text-[13px] font-medium text-status-rejected"
            role="alert"
          >
            <p v-if="enrichmentRun?.status === 'CONFLICT'" data-testid="enrichment-run-conflict">
              {{ t('details.enrichmentConflict') }}
            </p>
            <template v-if="failedEnrichmentLines.length > 0">
              <p v-for="(line, index) in failedEnrichmentLines" :key="index">{{ line }}</p>
            </template>
            <p v-else-if="enrichmentRun?.status !== 'CONFLICT'">{{ t('details.enrichmentFailed') }}</p>
          </div>

          <DecisionPanel
            :request-id="request.id ?? ''"
            :legal-name="request.legalName ?? ''"
            :evaluation="evaluation"
            :decidable="decidable"
            :identifiers="request.identifiers"
            :representative="representative"
            :evidence-pool="evidencePool"
            :status="request.status"
            :last-decision-note="request.lastDecisionNote"
            :activities="activities"
            :cancellation-reason="request.cancellationReason"
            @approved="(summary) => (admission = summary)"
            @error="onDecisionError"
            @verdict="onVerdictRecorded"
          />

          <section
            data-testid="details-tabs-card"
            class="flex min-h-72 flex-col overflow-hidden rounded-card border border-line bg-white"
          >
            <div class="flex shrink-0 border-b border-line px-5" role="tablist">
              <button
                v-for="tab in TABS"
                :key="tab"
                role="tab"
                :data-testid="`details-tab-${tab}`"
                :aria-selected="activeTab === tab"
                class="-mb-px mr-5 cursor-pointer border-b-2 px-1 py-[15px] text-[13.5px] last:mr-0"
                :class="
                  activeTab === tab
                    ? 'border-accent font-semibold text-ink'
                    : 'border-transparent font-medium text-ink-secondary'
                "
                @click="activeTab = tab"
              >
                {{ t(`details.tabs.${tab}`) }}
              </button>
            </div>

            <!-- Second scroll area, inside the review column: it stays so a long Activity or Notes
                 list scrolls on its own and keeps the card's tab bar in view. It is a focusable
                 tabpanel, so a keyboard user can Tab into it and scroll it with the arrow keys,
                 whichever browser decides whether a bare scroller is focusable. -->
            <div
              data-testid="details-tab-body"
              role="tabpanel"
              tabindex="0"
              :aria-label="t(`details.tabs.${activeTab}`)"
              class="min-h-0 flex-1 overflow-y-auto focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-accent"
            >
              <div v-if="activeTab === 'activities'" class="flex flex-col gap-3 p-5">
                <div
                  v-for="(event, index) in activities"
                  :key="`${event.kind}-${event.occurredAt}-${index}`"
                  data-testid="activity-event"
                  class="flex items-stretch gap-[10px]"
                >
                  <!-- Ring-style dot (a white ring around the fill, per the 2026-08-31 drop) plus a
                       connecting line down to the NEXT entry — absent after the last one, since
                       there is nothing below it to connect to. -->
                  <span class="flex shrink-0 flex-col items-center">
                    <span
                      data-testid="activity-event-dot"
                      class="mt-[5px] h-[7px] w-[7px] shrink-0 rounded-full ring-[3px] ring-white"
                      :class="activityDot(event)"
                    ></span>
                    <span
                      v-if="index < activities.length - 1"
                      data-testid="activity-event-connector"
                      class="mt-[2px] w-[1.5px] flex-1 bg-line-strong"
                      aria-hidden="true"
                    ></span>
                  </span>
                  <div>
                    <div class="text-[13px]">{{ activityLabel(t, event) }}</div>
                    <div v-if="activityVerdictReason(t, event)" data-testid="activity-event-reason" class="text-[12.5px] text-ink-secondary">
                      {{ activityVerdictReason(t, event) }}
                    </div>
                    <div class="font-mono text-[11.5px] text-ink-faint">
                      {{ event.occurredAt ? formatDate(event.occurredAt, locale) : '' }}
                      <span v-if="activityActor(event)" data-testid="activity-event-actor">
                        · {{ activityActor(event) }}
                      </span>
                    </div>
                  </div>
                </div>
                <p v-if="activities.length === 0" data-testid="activity-empty" class="text-[13px] text-ink-secondary">
                  {{ t('details.activity.empty') }}
                </p>
              </div>

              <NotesTab v-else :request-id="request.id ?? ''" />
            </div>
          </section>
        </div>
      </div>

      <!-- Decision confirm modal: PrimeVue Dialog owns the modal-dialog contract (focus trap,
           Escape, mask-click and focus restore) — this component only toggles `visible`. -->
      <Dialog
        :visible="!!modal"
        modal
        dismissable-mask
        append-to="self"
        :draggable="false"
        :show-header="false"
        data-testid="header-action-modal"
        :pt="{ mask: { 'data-testid': 'header-action-modal-mask' } }"
        class="w-full max-w-[420px] rounded-modal p-[30px] shadow-2xl"
        @update:visible="(value: boolean) => { if (!value) modal = null }"
      >
        <div v-if="modal">
          <div
            class="mb-[18px] flex h-12 w-12 items-center justify-center rounded-card"
            :class="isDestructive ? 'bg-status-rejected-soft' : 'bg-status-review-soft'"
            aria-hidden="true"
          >
            <svg
              v-if="isDestructive"
              width="22"
              height="22"
              viewBox="0 0 24 24"
              fill="none"
              class="stroke-status-rejected"
              stroke-width="2"
            >
              <path d="M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2m3 0-1 14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2L4 6" />
            </svg>
            <svg
              v-else
              width="22"
              height="22"
              viewBox="0 0 24 24"
              fill="none"
              class="stroke-status-review"
              stroke-width="2"
            >
              <path d="M12 9v4M12 17h.01" />
              <path d="M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z" />
            </svg>
          </div>
          <h2 class="mb-2 text-[19px] font-bold tracking-[-0.01em]">
            {{ t(`details.modal.${modal}.title`) }}
          </h2>
          <p class="mb-6 text-[14px] leading-relaxed text-ink-secondary">
            {{ t(`details.modal.${modal}.text`, { name: request?.legalName }) }}
          </p>
          <label v-if="noteRequired" class="mb-6 flex flex-col gap-[6px] text-[12.5px] font-medium">
            {{ t('details.modal.noteLabel') }}
            <textarea
              v-model="note"
              data-testid="modal-note"
              rows="3"
              class="rounded-control border border-line-strong p-3 text-[14px] font-normal"
              :placeholder="t('details.modal.notePlaceholder')"
            ></textarea>
          </label>
          <div class="flex justify-end gap-[10px]">
            <button
              data-testid="modal-cancel"
              class="h-[42px] cursor-pointer rounded-control border border-line-strong bg-white px-[18px] text-[14px] font-medium"
              @click="modal = null"
            >
              {{ t('details.modal.cancel') }}
            </button>
            <button
              data-testid="modal-confirm"
              class="h-[42px] cursor-pointer rounded-control px-5 text-[14px] font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
              :class="isDestructive ? 'bg-status-rejected' : 'bg-accent'"
              :disabled="confirmDisabled"
              @click="confirmDecision"
            >
              {{ t(`details.modal.${modal}.confirm`) }}
            </button>
          </div>
        </div>
      </Dialog>
    </template>

    <p v-else-if="requests.loaded && !requests.loading" class="mt-6 text-[14px] text-ink-secondary">
      {{ t('details.notFound') }}
    </p>

    <ReasonPromptDialog
      v-if="reasonPrompt"
      v-model="promptReason"
      :title="reasonPrompt.title"
      :subject="reasonPrompt.subject"
      :tone="reasonPrompt.tone"
      :pending="promptPending"
      :error="promptError"
      @cancel="cancelReasonPrompt"
      @confirm="confirmReasonPrompt"
    />

    <DocumentPreviewModal
      v-if="previewEvidence"
      :document-id="evidenceDocumentId(previewEvidence)"
      :file-name="evidenceFileName(previewEvidence)"
      @close="closeDocumentPreview"
    />

    <EvidenceDetailsModal
      v-if="inspectEvidence"
      :evidence="inspectEvidence"
      @close="closeEvidenceDetails"
    />
  </div>
</template>

