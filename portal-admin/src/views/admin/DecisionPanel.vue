<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import CheckOutcomeIcon from '@/components/CheckOutcomeIcon.vue'
import CheckEvidenceModal from './CheckEvidenceModal.vue'
import ReviewGuide from './ReviewGuide.vue'
import ReviewGuideDrawer from './ReviewGuideDrawer.vue'
import { useDismissable } from '@/composables/useDismissable'
import {
  type AdmissionSummary,
  type CheckResult,
  type AttributeRequirement,
  type Evaluation,
  type Evidence,
  type Identifier,
  type OnboardingActivity,
  type OnboardingRequest,
  type OnboardingStatus,
} from '@/data'
import { actorLabel } from '@/lib/actorLabel'
import { formatDate, formatTime } from '@/lib/format'
import { markerErrorMessage } from '@/lib/markerErrors'
import { hasRejectedIdentifier } from '@/lib/requestMarkers'
import { isEnforcedAtSubmission, overridableApprovalBlocks, visibleDecisionChecks } from '@/lib/checkSeverityRules'
import { evaluateReview, type ReviewAnswer, type ReviewAnswers, type ReviewState } from '@/lib/reviewDecision'
import { awaitingStepText } from '@/lib/enrichmentStepLabel'
import { failedCheckReason } from '@/lib/checkEvidence'
import { errorMessage } from '@/lib/errorTranslations'
import { checkLabel } from '@/lib/checkLabel'
import { useOnboardingRequestsStore } from '@/stores/onboardingRequests'

/**
 * The request-detail screen's own Decision panel (COMP-419): one row per
 * acceptance decision published on the evaluation response — not one row per
 * raw check — rendering each decision's own evidence straight from that
 * payload, with no regrouping or recomputation here (COMP-656). Each decision
 * is answerable Yes/No, and the answer is persisted through the decision
 * verify/reject endpoints and read back from the evaluation's own
 * `validationStatus` (COMP-896), so an admin who leaves the screen and returns
 * finds her judgement where she left it. An answer against the decision's
 * advice is an override and asks for a reason before it posts; beyond that,
 * only the check severities the service already enforces gate approval.
 * Answering a decision writes that decision's own verdict and nothing else: no
 * identifier write rides along with it (the Identifiers card verifies identifiers).
 * Approve, Decline and Send back live here too, each behind its own mandatory-reason
 * confirmation modal, since they are the decisions this panel exists to
 * collect. The Approve and Reject cards additionally name the acceptance
 * decisions being overridden (COMP-682) — one field for the whole action, and
 * the specific negative decisions spelled out, rather than a reason per
 * check.
 *
 * Every decision row stays answerable, and its answer revisable, for as long as
 * the request is decidable; `answerLocked()` gates on that alone.
 */
const props = defineProps<{
  requestId: string
  legalName: string
  evaluation: Evaluation | undefined
  decidable: boolean
  /** The request's identifiers, passed on to the evidence modal; undefined/empty when the request carries none. */
  identifiers?: Identifier[]
  /** The request's contact person, passed on to the evidence modal's mandate row. */
  representative?: { name?: string; role?: string }
  /**
   * The request-wide evidence pool the evidence modal resolves each check's own
   * evidence out of. Undefined/empty renders every check with no evidence,
   * never a crash.
   */
  evidencePool?: Evidence[]
  /**
   * The request's status. Undefined, or NeedsReview, shows the criteria; every other status
   * shows either the outcome of the decision (Approved, Declined, Cancelled, Archived) or what
   * the request is still waiting for (Created, InProgress, SentBack).
   */
  status?: OnboardingStatus
  /** The request's last decision note, shown in the outcome panel. */
  lastDecisionNote?: string
  /** The request's recorded activity feed, from which the outcome names its actor and time. */
  activities?: OnboardingActivity[]
  /** Why a Cancelled request was cancelled when it was not the applicant's own withdrawal; selects the outcome copy. */
  cancellationReason?: OnboardingRequest['cancellationReason']
}>()

const emit = defineEmits<{
  approved: [admission: AdmissionSummary]
  error: [message: string]
  verdict: []
}>()

const { t, te, locale } = useI18n()
const requests = useOnboardingRequestsStore()

/**
 * Own copy of the evaluation, seeded from the `evaluation` prop and kept in step
 * with it.
 */
const localEvaluation = ref<Evaluation | undefined>(props.evaluation)
watch(
  () => props.evaluation,
  (value) => {
    localEvaluation.value = value
  },
)

type PanelMode = 'criteria' | 'outcome' | 'waiting'

const OUTCOME: Partial<Record<OnboardingStatus, { key: string; eventKind: string }>> = {
  Approved: { key: 'approved', eventKind: 'approved' },
  Declined: { key: 'declined', eventKind: 'declined' },
  Cancelled: { key: 'cancelled', eventKind: 'cancelled' },
  Archived: { key: 'archived', eventKind: 'archived' },
}

const WAITING_KEY: Partial<Record<OnboardingStatus, string>> = {
  Created: 'created',
  InProgress: 'inProgress',
  SentBack: 'sentBack',
}

const mode = computed<PanelMode>(() => {
  if (props.decidable || !props.status) return 'criteria'
  if (OUTCOME[props.status]) return 'outcome'
  if (WAITING_KEY[props.status]) return 'waiting'
  return 'criteria'
})

/** The latest feed event of the given kind, if the feed has one. */
function latestEvent(kind: string | undefined) {
  return (props.activities ?? [])
    .filter((event) => event.kind === kind)
    .sort((a, b) => (b.occurredAt ?? '').localeCompare(a.occurredAt ?? ''))[0]
}

/** The fill and text tokens of the outcome panel, by status: green, red, or neutral grey. */
const OUTCOME_STYLE: Record<string, { fill: string; text: string }> = {
  approved: { fill: 'bg-status-approved-soft', text: 'text-status-approved' },
  declined: { fill: 'bg-status-rejected-soft', text: 'text-status-rejected' },
  cancelled: { fill: 'bg-status-sentback-soft', text: 'text-status-sentback' },
  holderDeclined: { fill: 'bg-status-sentback-soft', text: 'text-status-sentback' },
  archived: { fill: 'bg-status-sentback-soft', text: 'text-status-sentback' },
}

/** A Cancelled request the account holder refused reads as "not recognised", not as the applicant's withdrawal. */
const outcomeKey = computed(() => {
  if (!props.status) return undefined
  if (props.status === 'Cancelled' && props.cancellationReason === 'HolderDeclined') return 'holderDeclined'
  return OUTCOME[props.status]?.key
})
const outcomeStyle = computed(() => (outcomeKey.value ? OUTCOME_STYLE[outcomeKey.value] : undefined))

/** The event's actor: the name, or "former user ({id})" / "name currently unavailable ({id})" — never a bare id. */
function actorOf(event: OnboardingActivity | undefined) {
  return event ? actorLabel(t, { id: event.actor, name: event.actorName, resolution: event.actorResolution }) : undefined
}

const outcomeLine = computed(() => {
  const key = outcomeKey.value
  if (!key) return ''
  const event = latestEvent(props.status ? OUTCOME[props.status]?.eventKind : undefined)
  const actor = actorOf(event)
  const date = event?.occurredAt
    ? `${formatDate(event.occurredAt, locale.value)} · ${formatTime(event.occurredAt, locale.value)}`
    : ''
  if (actor && date) return t(`details.outcome.${key}.byOn`, { actor, date })
  if (date) return t(`details.outcome.${key}.on`, { date })
  return t(`details.outcome.${key}.plain`)
})

const waitingKey = computed(() => (props.status ? WAITING_KEY[props.status] : undefined))

/** The lead sentence; Sent back names the date and actor of its latest sent-back event. */
const waitingLead = computed(() => {
  const key = waitingKey.value
  if (!key) return ''
  if (key !== 'sentBack') return t(`details.waiting.${key}.lead`)
  const event = latestEvent('sent-back')
  const actor = actorOf(event)
  const date = event?.occurredAt ? formatDate(event.occurredAt, locale.value) : ''
  if (actor && date) return t('details.waiting.sentBack.lead', { actor, date })
  if (date) return t('details.waiting.sentBack.leadNoActor', { date })
  return t('details.waiting.sentBack.leadPlain')
})

/** The status's item1, item2, ... in order, for as many as the locale carries. */
const waitingItems = computed(() => {
  const key = waitingKey.value
  if (!key) return []
  const items: string[] = []
  while (te(`details.waiting.${key}.item${items.length + 1}`)) {
    items.push(t(`details.waiting.${key}.item${items.length + 1}`))
  }
  return items
})

const reminderSent = ref(false)
const reminderInFlight = ref(false)
// The "reminder sent" confirmation names one request; it must not follow the panel to the next.
watch(
  () => props.requestId,
  () => {
    reminderSent.value = false
  },
)
async function sendReminder() {
  reminderInFlight.value = true
  try {
    await requests.sendReminder(props.requestId)
    reminderSent.value = true
  } catch (error) {
    emit('error', markerErrorMessage(t, te, error, 'remind'))
  } finally {
    reminderInFlight.value = false
  }
}

const CHECK_TEXT: Record<NonNullable<CheckResult['outcome']>, string> = {
  SATISFIED: '',
  PENDING: 'text-ink-muted',
  AWAITING_JUDGEMENT: 'text-ink-muted',
  MISSING: 'text-status-review',
  FAILED: 'text-status-rejected',
  NOT_APPLICABLE: 'text-ink-faint',
}

/**
 * Each decision's own status pill (design/admin-portal 2026-08-17): a read-out of the stored
 * Yes/No answer below it, not a suggestion — an unanswered decision reads "To review" even when
 * the backend's own suggestedRollup already leans one way, since the pill states what THIS admin
 * has decided, not what the register suggests. Replaces the earlier per-decision DecisionLight dot
 * and its own evidence popup (COMP-711 review) — redundant once this pill exists; DecisionLight
 * itself stays a standalone component, just unused from this row.
 */
// Outlined, not soft-filled (design/admin-portal 2026-08-31): white fill, a
// full-opacity tone border and text. A soft background here would read as the
// SATISFIED/FAILED-soft treatment CheckOutcomeIcon owns; the pill needs its own,
// distinct language.
const REVIEW_PILL: Record<ReviewState, { key: string; classes: string; dot: string }> = {
  pending: {
    key: 'details.reviewStatus.pending',
    classes: 'border-status-review bg-white text-status-review',
    dot: 'bg-status-review',
  },
  yes: {
    key: 'details.reviewStatus.confirmed',
    classes: 'border-status-approved bg-white text-status-approved',
    dot: 'bg-status-approved',
  },
  no: {
    key: 'details.reviewStatus.flagged',
    classes: 'border-status-rejected bg-white text-status-rejected',
    dot: 'bg-status-rejected',
  },
}
function reviewStateFor(decisionId: string): ReviewState {
  return reviewById.value[decisionId]?.reviewState ?? 'pending'
}

/**
 * The status pill's own popup, showing the {@link ReviewGuide} (COMP-721): the pill is where an
 * admin asks "what is this row deciding?", and the guide is the answer the design gives. At most
 * one open at a time.
 */
const openStatusPopupId = ref<string | null>(null)
const openStatusPopupRef = ref<HTMLElement | null>(null)
const statusPillRefs = new Map<string, HTMLElement>()
const statusPopupStyle = ref<ReturnType<typeof popoverFixedStyle>>({
  top: '0px',
  left: '0px',
  maxHeight: '0px',
  overflowY: 'auto',
})

function setStatusPillRef(decisionId: string, el: HTMLElement | null) {
  if (el) {
    statusPillRefs.set(decisionId, el)
  } else {
    statusPillRefs.delete(decisionId)
  }
}

function toggleStatusPopup(decisionId: string) {
  const opening = openStatusPopupId.value !== decisionId
  openStatusPopupId.value = opening ? decisionId : null
  if (opening) {
    repositionStatusPopup()
  }
}

function repositionStatusPopup() {
  const decisionId = openStatusPopupId.value
  if (!decisionId) return
  const anchor = statusPillRefs.get(decisionId)
  if (!anchor) return
  statusPopupStyle.value = popoverFixedStyle(anchor)
}

/** The "How the review works" explainer link's own state; the drawer renders {@link ReviewGuide}. */
const howReviewWorksOpen = ref(false)
const howReviewWorksButtonRef = ref<HTMLElement | null>(null)

/**
 * The status popover renders through `Teleport to="body"` in fixed coordinates computed from
 * its anchor button's own bounding box, rather than `absolute` inside its trigger: the Review
 * column that hosts it scrolls its own content internally on tall requests (see
 * RequestDetailsView.vue), and an `absolute` popup would be clipped by that same scroll
 * container the moment its anchor sits below the column's visible fold. Fixed-position plus
 * teleporting escapes that clipping the way a native `dialog` or a tooltip library would. The
 * "How the review works" explainer no longer shares this geometry: it renders as a viewport-edge
 * drawer via {@link ReviewGuideDrawer}, which needs no anchor-relative placement at all.
 */
const POPOVER_WIDTH_PX = 320
const POPOVER_GAP_PX = 4
const VIEWPORT_MARGIN_PX = 8

/**
 * The estimated content height used only to decide which side of the anchor the popover's
 * natural placement has room on. It is a guess, not a bound: `popoverFixedStyle` never relies
 * on it to keep content on-screen — every branch below also emits its own `maxHeight` computed
 * from the real viewport geometry, so a popover taller than this estimate still cannot render
 * past the viewport edge.
 */
const POPOVER_MAX_HEIGHT_PX = 320

/**
 * Right-aligns a popover under `anchor`, clamped so it never renders past the left edge of the
 * viewport — the fixed-position equivalent of the `right-0` alignment these popups used before
 * they were teleported, which relied on a positioned ancestor that a teleported node no longer has.
 *
 * Vertically, the popover renders at its natural `rect.bottom + POPOVER_GAP_PX` offset whenever
 * that leaves an estimated `POPOVER_MAX_HEIGHT_PX` of room above the viewport's bottom margin.
 * Once the anchor sits too low for that — a decision row near the fold, or a short viewport —
 * the popover is pinned to the viewport's top margin instead. Either way, the returned
 * `maxHeight` is always computed from the actual room available at the chosen `top` down to the
 * viewport's bottom margin, with `overflow-y: auto` alongside it: the estimate above only picks
 * which side to place the popover on, so it can be wrong in either direction without any content
 * ever rendering past the viewport's bottom, unreachable.
 */
function popoverFixedStyle(anchor: HTMLElement): {
  top: string
  left: string
  maxHeight: string
  overflowY: 'auto'
} {
  const rect = anchor.getBoundingClientRect()
  const left = Math.max(VIEWPORT_MARGIN_PX, rect.right - POPOVER_WIDTH_PX)
  const naturalTop = rect.bottom + POPOVER_GAP_PX
  const estimatedHeight = Math.min(POPOVER_MAX_HEIGHT_PX, window.innerHeight - 2 * VIEWPORT_MARGIN_PX)

  const top = naturalTop + estimatedHeight <= window.innerHeight - VIEWPORT_MARGIN_PX ? naturalTop : VIEWPORT_MARGIN_PX

  return {
    top: `${top}px`,
    left: `${left}px`,
    maxHeight: `${window.innerHeight - top - VIEWPORT_MARGIN_PX}px`,
    overflowY: 'auto',
  }
}

function toggleHowReviewWorks() {
  howReviewWorksOpen.value = !howReviewWorksOpen.value
}

// The drawer is fixed to the viewport edge, not anchored to a computed rect, so only the
// status popover needs repositioning on scroll/resize.
function repositionOpenPopovers() {
  repositionStatusPopup()
}

/**
 * The status popover's outside-click/Escape dismissal is delegated to the shared
 * {@link useDismissable} composable rather than hand-rolled here — its trigger element changes
 * with which decision is open, so its `triggerRef` is a computed lookup into `statusPillRefs` for
 * whichever decision `openStatusPopupId` currently names. The drawer owns its own dismissal.
 */
const openStatusPopupTriggerRef = computed(
  () => (openStatusPopupId.value ? statusPillRefs.get(openStatusPopupId.value) ?? null : null),
)
useDismissable(
  computed(() => openStatusPopupId.value !== null),
  () => (openStatusPopupId.value = null),
  { panelRef: openStatusPopupRef, triggerRef: openStatusPopupTriggerRef },
)

/**
 * Whether an activation event (click or Enter/Space keydown) originated inside one of a
 * decision card's own nested controls — the status pill, its popover, the kebab or the Yes/No
 * menu. Used to carve those controls out of the card's own click/keydown-to-open-modal handlers
 * WITHOUT calling `stopPropagation()`: stopping there would also swallow the event before it
 * ever reaches the `window` listeners above, breaking outside-click popover dismissal and the
 * Escape shortcut for any focus inside these controls. Checking the target here instead lets
 * every event keep bubbling normally.
 */
function isInsideCardControls(event: Event): boolean {
  return !!(event.target as Element | null)?.closest?.('[data-decision-card-controls]')
}

/**
 * Enter/Space activation for a decision card. Deliberately not two separate
 * `@keydown.enter.prevent`/`@keydown.space.prevent` bindings: Vue's key modifier calls
 * `preventDefault()` as soon as the key matches, before {@link isInsideCardControls} runs — which
 * would swallow a Space press on the nested status pill or kebab button (native buttons activate
 * on Space via their own default action) even though the card itself should ignore that press.
 * Checking the key and the target before calling `preventDefault()` keeps that native activation
 * intact for the nested controls.
 */
function handleCardKeydown(event: KeyboardEvent, decisionId: string) {
  if (event.key !== 'Enter' && event.key !== ' ' && event.key !== 'Spacebar') return
  if (isInsideCardControls(event)) return
  event.preventDefault()
  openEvidenceModal(decisionId)
}

onMounted(() => {
  // `true` (capture) so a scroll inside the Review column's own internal scroll container is
  // seen here too — a plain bubbling listener never fires for it, since element scroll events
  // don't bubble.
  window.addEventListener('scroll', repositionOpenPopovers, true)
  window.addEventListener('resize', repositionOpenPopovers)
})

onUnmounted(() => {
  window.removeEventListener('scroll', repositionOpenPopovers, true)
  window.removeEventListener('resize', repositionOpenPopovers)
})

/**
 * Which rows have their Yes/No kebab open (COMP-722). A set, not a single id: the kebabs toggle
 * independently, so working down four decisions in a row never costs a reopen. The status pill
 * beside it stays a first-class affordance — the kebab holds the answer, the pill reads it back.
 */
const openDecisionMenuIds = ref<Set<string>>(new Set())
function toggleDecisionMenu(decisionId: string) {
  const open = new Set(openDecisionMenuIds.value)
  if (!open.delete(decisionId)) open.add(decisionId)
  openDecisionMenuIds.value = open
}

/**
 * The decisions the evaluation publishes, in payload order — each already
 * carrying its own evidence and its own suggested rollup, so there is nothing
 * to group here. A decision with no evidence (the real evaluator declares
 * `contact-person-identity` with none) still renders its own row.
 */
const decisions = computed<AttributeRequirement[]>(
  () => localEvaluation.value?.attributeRequirements ?? [],
)

/** One decision's own evidence, in its evidence order, hiding checks enforced at submission time; empty for a decision that has none. */
function checksOf(decision: AttributeRequirement): CheckResult[] {
  return visibleDecisionChecks(decision.checks ?? [])
}

/**
 * The evidence modal, opened from a decision row: which decision's evidence is
 * currently showing, or `null` when the modal is closed. Reading and closing it
 * never touches `answers` or `note` — the modal is a pure viewer of the same
 * evaluation this panel already holds.
 */
const evidenceModalDecisionId = ref<string | null>(null)
const evidenceModalDecision = computed(() => decisions.value.find((d) => d.id === evidenceModalDecisionId.value))
function openEvidenceModal(decisionId: string) {
  evidenceModalDecisionId.value = decisionId
}
function closeEvidenceModal() {
  evidenceModalDecisionId.value = null
}

/**
 * The admin's Yes/No answers, keyed by decision id — a display of what the
 * service has stored, seeded from every evaluation the panel reads and written
 * straight back on each click (COMP-896). Held as its own state rather than
 * read off `localEvaluation` per render so a click shows immediately and can be
 * rolled back on its own when the write is refused.
 */
const answers = ref<ReviewAnswers>({})

/**
 * Every review rule this panel reads — the review-state pill, the
 * Yes-answer red warning, the overridden set and its
 * negative evidence, and the approve blockers — derived in one place by the
 * pure {@link evaluateReview}, from `localEvaluation` and the admin's own
 * `answers`. `DecisionPanel.vue` itself owns only rendering: resolving each
 * check's `t()`/`te()` copy over the raw `CheckResult`s this computed hands
 * back.
 */
const review = computed(() => evaluateReview(localEvaluation.value, answers.value))
const reviewById = computed(() => Object.fromEntries(review.value.decisions.map((d) => [d.id, d])))

watch(
  localEvaluation,
  (value) => {
    // COMP-908: transient guard. If the parent's evaluation is temporarily
    // undefined during a refresh, we keep the standing answers to avoid
    // wiping the admin's input (COMP-937).
    if (!value) return
    answers.value = Object.fromEntries(
      evaluateReview(value, {}).decisions.map((d) => [d.id, d.reviewState === 'pending' ? undefined : d.reviewState]),
    )
  },
  { immediate: true },
)

/**
 * Whether this row still takes an answer. A request that is no longer under
 * review takes none — the service refuses the write, so the buttons say so
 * rather than turning every click into an error banner. Guarding the state change
 * as well as the buttons keeps a second caller from routing around it.
 */
function answerLocked(): boolean {
  return !props.decidable
}

/**
 * Answers one decision, and stores that answer. Clicking the answer that
 * already stands does nothing at all: there is no verb that un-answers a
 * decision — an admin who is no longer sure answers the other way, she does not
 * return the row to unanswered — so a second click on the same button would
 * only re-affirm what is stored.
 *
 * Every answer carries a mandatory reason the service records on the audit
 * trail, so it opens the row's inline reason prompt instead of posting;
 * {@link confirmOverride} posts it once a reason is given. An answer against the
 * decision's advice gets the override wording on that prompt.
 */
function setAnswer(decisionId: string, value: ReviewAnswer) {
  if (answerLocked() || answers.value[decisionId] === value) return
  pendingOverride.value = { decisionId, value }
  overrideReason.value = ''
}

/**
 * Whether answering `value` goes against the decision's advice: a Yes while its
 * `suggestedRollup` is not GREEN, a No while it is. A decision without a
 * suggestion has no advice, so no answer overrides it.
 */
function overridesAdvice(decisionId: string, value: ReviewAnswer): boolean {
  const advice = decisions.value.find((decision) => decision.id === decisionId)?.suggestedRollup
  if (advice == null) return false
  return value === 'yes' ? advice !== 'GREEN' : advice === 'GREEN'
}

/** The answer whose reason prompt is open — at most one row at a time. */
const pendingOverride = ref<{ decisionId: string; value: ReviewAnswer } | null>(null)
const overrideReason = ref('')

function cancelOverride() {
  pendingOverride.value = null
  overrideReason.value = ''
}

function confirmOverride() {
  const reason = overrideReason.value.trim()
  const pending = pendingOverride.value
  if (!pending || reason === '') return
  cancelOverride()
  void postAnswer(pending.decisionId, pending.value, reason)
}

/**
 * Posts one answer, showing it at once. A refused write — including a 409 from
 * the country's override ceiling — rolls the answer back, so the row never
 * shows a judgement the service did not record.
 */
async function postAnswer(decisionId: string, value: ReviewAnswer, reason: string) {
  if (answerLocked()) return
  const previous = answers.value[decisionId]
  answers.value[decisionId] = value

  try {
    if (value === 'yes') {
      await requests.verifyDecision(props.requestId, decisionId, reason)
    } else {
      await requests.rejectDecision(props.requestId, decisionId, reason)
    }
    // The parent re-reads on the verdict event, so the checklist and the
    // activity log refresh together.
    emit('verdict')
  } catch (error) {
    // The write never landed, so the local answer must not claim otherwise.
    answers.value[decisionId] = previous
    emit('error', errorMessage(t, te, error))
  }
}

/**
 * Answering Yes on a decision whose evidence carries a red check warrants a
 * heads-up naming the check(s), reusing the shared red predicate (COMP-529),
 * via {@link evaluateReview}. Such a Yes goes against the decision's advice,
 * so it needs the override reason {@link setAnswer} asks for, and the service
 * refuses it outright over a check the country's override ceiling does not
 * admit. The heads-up clears the moment the answer stops being Yes.
 */
function redWarningFor(decisionId: string): CheckResult[] {
  return reviewById.value[decisionId]?.redWarnings ?? []
}

/**
 * The checks that hard-block approval (COMP-678), from {@link evaluateReview}. Approve is disabled
 * while any of them stands, rather than letting the admin write a reason and then take a 409 from
 * the service, which enforces the same severity rule — {@link evaluateReview} reads it via
 * `unoverridableApprovalBlocks`, so a dual-registered check (COMP-913) lands in
 * {@link waivableBlockers} instead of falsely disabling the button.
 */
const approveBlockers = computed(() => review.value.approveBlockers)

/**
 * The blocks the admin may wave through at Accept (COMP-913). Approve stays
 * enabled for these, but the confirm dialog makes each one an explicit,
 * individually-ticked decision: the service refuses the approve unless every
 * one of them is named in `overrides`, so silently sending them would only
 * turn a deliberate judgement into a 409.
 */
const waivableBlockers = computed(() =>
  overridableApprovalBlocks(localEvaluation.value?.checks ?? []),
)

/** Which waivable blocks the admin has ticked in the open dialog, by checkId. Reset on every open. */
const waived = ref<Record<string, boolean>>({})

/** Every waivable block has been ticked, so the approve the service will accept is fully specified. */
const allWaived = computed(() =>
  waivableBlockers.value.every((check) => waived.value[check.checkId ?? ''] === true),
)

/**
 * The blocked-approval alert text, naming every offending check so the admin
 * knows what to chase. Rendered in-panel rather than pushed to the parent's
 * `error` banner: that banner holds a one-shot action failure the parent clears
 * on the next action, so a standing condition placed there outlives the block
 * it describes (and is erased by an unrelated action while the block stands).
 * Derived state next to the button it explains self-corrects on both edges.
 *
 * A check whose `defaultMessage` the payload leaves empty is named by its
 * `checkId` instead: the message is the register's own prose and a new check
 * can reach the GUI before it has any, and a blank there would leave the admin
 * reading a sentence that trails off into nothing.
 */
const approveBlockedMessage = computed(() =>
  t('details.approveBlocked', {
    reasons: approveBlockers.value
      .map((check) => checkLabel(t, te, check))
      .join('; '),
  }),
)

/** Send back is not offered once any identifier is rejected; see {@link hasRejectedIdentifier}. */
const sendBackUnavailable = computed(() => hasRejectedIdentifier({ identifiers: props.identifiers }))

type Decision = 'approve' | 'reject' | 'sendBack'
const modal = ref<Decision | null>(null)
const note = ref('')
const confirmDisabled = computed(
  () => (modal.value !== 'sendBack' && note.value.trim() === '') || (modal.value === 'approve' && !allWaived.value),
)

/** Confirm button tone: approve stays the filled affirmative colour, decline is the solid
 *  destructive variant, send-back keeps the neutral accent tone. */
const modalConfirmToneClass = computed(() => {
  if (modal.value === 'approve') return 'bg-status-approved'
  if (modal.value === 'reject') return 'bg-status-rejected'
  return 'bg-accent'
})

/** The 48px action-coloured icon badge shown at the top of each confirm modal. */
const MODAL_ICON_BADGE: Record<Decision, { class: string; icon: 'check' | 'x' | 'undo' }> = {
  approve: { class: 'bg-status-approved-soft text-status-approved', icon: 'check' },
  reject: { class: 'bg-status-rejected-soft text-status-rejected', icon: 'x' },
  sendBack: { class: 'bg-status-review-soft text-status-review', icon: 'undo' },
}

/**
 * The blocked-approval explanation itself (COMP-701): a click on the
 * `aria-disabled` Approve button still dispatches, so `openModal` still runs
 * its guard and returns with nothing else observable — which reads to the
 * admin as the click having done nothing at all. Moving focus onto the
 * explanation it already points at via `aria-describedby` re-announces that
 * same text to a screen reader on every blocked click, not only the first
 * time the banner appeared, and gives a sighted admin a visible landing spot
 * too.
 */
const approveBlockedReason = ref<HTMLElement | null>(null)

/**
 * The decisions an Approve or a Reject overrides (COMP-682), from {@link evaluateReview}. Exactly
 * the set asr-service records as overridden on the acceptance it writes (COMP-681), so the card
 * names what the audit trail will say and cannot drift from it.
 */
const overriddenDecisions = computed(() =>
  review.value.decisions.filter((d) => d.overridden).map((d) => d.decision),
)

/**
 * Per overridden decision, its own not-good evidence spelled out — the specific
 * checks the admin is deciding against, in that decision's evidence order.
 * Keyed by decision id rather than flattened, so a check shared by two
 * decisions is named under each of them; computed once so the card's guard and
 * its text read one value instead of re-filtering per render.
 */
const negativeEvidenceByDecision = computed<Record<string, string>>(() =>
  Object.fromEntries(
    review.value.decisions
      .filter((d) => d.overridden)
      .map((d) => [
        d.id,
        d.negativeEvidence
          .map((check) => checkLabel(t, te, check))
          .join('; '),
      ]),
  ),
)

/**
 * Send back decides nothing — it asks the applicant for more — so it
 * overrides nothing and gets no override block.
 */
const showsOverridden = computed(
  () => (modal.value === 'approve' || modal.value === 'reject') && overriddenDecisions.value.length > 0,
)

function openModal(decision: Decision) {
  // The only thing that stops a blocked Approve: the button states
  // `aria-disabled` rather than `disabled`, so it stays focusable and its click
  // really does arrive here (COMP-692). Guarding the state change rather than
  // the event also means no other caller can route around it.
  if (decision === 'approve' && approveBlockers.value.length > 0) {
    approveBlockedReason.value?.focus()
    return
  }
  modal.value = decision
  note.value = ''
  // Every waiver is re-decided per dialog: a tick carried over from a cancelled
  // Accept would waive a check the admin never looked at this time round.
  waived.value = {}
}

async function confirm() {
  const decision = modal.value
  if (!decision) return
  const reason = note.value.trim()
  try {
    if (decision === 'approve') {
      // One override per waivable block, each carrying the same reason the admin
      // just wrote: the service records it per check on the audit record, and
      // there is one judgement here, not one per check.
      const overrides = waivableBlockers.value.map((check) => ({
        checkId: check.checkId ?? '',
        reason,
      }))
      emit('approved', await requests.approve(props.requestId, reason, overrides))
    } else if (decision === 'reject') {
      await requests.reject(props.requestId, reason)
    } else {
      await requests.sendBack(props.requestId, reason || undefined)
    }
  } catch (error) {
    emit('error', errorMessage(t, te, error))
  }
  modal.value = null
}
</script>

<template>
  <section data-testid="decision-card" class="rounded-card border border-line bg-white p-5">
    <div class="mb-[14px] flex items-baseline justify-between gap-3">
      <h3 class="text-[15px] font-bold text-ink">
        {{ t('details.reviewTitle') }}
      </h3>
      <span class="relative inline-flex">
        <button
          type="button"
          ref="howReviewWorksButtonRef"
          data-testid="how-review-works"
          class="cursor-pointer text-[12px] font-medium text-accent"
          @click="toggleHowReviewWorks"
        >
          {{ t('details.howReviewWorks.link') }}
        </button>
        <ReviewGuideDrawer
          :open="howReviewWorksOpen"
          :trigger-el="howReviewWorksButtonRef"
          @close="howReviewWorksOpen = false"
        />
      </span>
    </div>

    <div v-if="mode === 'outcome'" data-testid="decision-outcome" class="flex flex-col gap-[14px]">
      <div
        data-testid="decision-outcome-status"
        class="rounded-control px-[14px] py-3"
        :class="outcomeStyle?.fill"
      >
        <p data-testid="decision-outcome-title" class="text-[13.5px] font-bold" :class="outcomeStyle?.text">
          {{ t(`details.outcome.${outcomeKey}.title`) }}
        </p>
        <p data-testid="decision-outcome-line" class="mt-[2px] text-[12.5px] text-ink-secondary">
          {{ outcomeLine }}
        </p>
      </div>
      <div v-if="lastDecisionNote" data-testid="decision-outcome-note">
        <p
          data-testid="decision-outcome-note-label"
          class="mb-[6px] font-mono text-[11px] font-medium uppercase tracking-[0.08em] text-ink-faint"
        >
          {{ t('details.outcome.noteLabel') }}
        </p>
        <p
          data-testid="decision-outcome-note-body"
          class="whitespace-pre-line rounded-control bg-canvas px-[14px] py-3 text-[13.5px] leading-[1.5] text-ink"
        >
          {{ lastDecisionNote }}
        </p>
      </div>
    </div>

    <div v-else-if="mode === 'waiting'" data-testid="decision-waiting">
      <p
        data-testid="decision-waiting-lead"
        class="rounded-control px-4 py-[14px] text-[13px] leading-[1.55]"
        :class="waitingKey === 'sentBack' ? 'bg-status-sentback-soft text-status-sentback' : 'bg-accent-soft text-accent'"
      >
        {{ waitingLead }}
      </p>
      <p
        data-testid="decision-waiting-eyebrow"
        class="mb-2 mt-5 font-mono text-[11px] font-medium uppercase tracking-[0.08em] text-ink-faint"
      >
        {{ t('details.waiting.title') }}
      </p>
      <ul class="flex flex-col">
        <li
          v-for="item in waitingItems"
          :key="item"
          data-testid="decision-waiting-item"
          class="flex items-center gap-[10px] border-t border-line py-3 text-[13.5px] text-ink first:border-t-0"
        >
          <span class="h-2 w-2 shrink-0 rounded-full bg-line-strong" aria-hidden="true" />
          {{ item }}
        </li>
      </ul>
      <p
        v-if="reminderSent"
        data-testid="decision-reminder-sent"
        class="mt-4 text-[12.5px] font-medium text-status-approved"
      >
        {{ t('details.waiting.reminderSent', { name: legalName }) }}
      </p>
      <button
        v-else
        type="button"
        data-testid="decision-send-reminder"
        :disabled="reminderInFlight"
        class="mt-4 flex h-[42px] w-full cursor-pointer items-center justify-center rounded-control border border-line-strong bg-white px-4 text-[13.5px] font-medium text-ink disabled:cursor-not-allowed disabled:opacity-50"
        @click="sendReminder"
      >
        {{ t('details.waiting.sendReminder') }}
      </button>
    </div>

    <div v-else data-testid="acceptance-criteria">
    <div class="flex flex-col gap-[10px]">
      <div
        v-for="decision in decisions"
        :key="decision.id"
        data-testid="decision-row"
        class="rounded-card border border-line bg-canvas transition-colors hover:border-accent focus-within:border-accent"
      >
        <!--
          The wrapper div below is the click/hover/focus target for the evidence modal: it carries
          the `decision-view-evidence-<id>` testid and the whole-card activation area, but no
          `role` or `aria-label` of its own — either one collapses the accessibility tree of
          everything nested inside it down to a single labelled button, hiding the status pill,
          the kebab and the Yes/No group from assistive tech. The label is a real `<button>`,
          giving "view evidence" its own accessible name without swallowing its siblings. The
          label button, the status pill, the kebab menu and the Yes/No buttons are each marked
          with `data-decision-card-controls` (checked by {@link isInsideCardControls}) so the
          card's own click/keydown handler ignores activations that originated there, instead of
          calling `stopPropagation()` — which would also block the `window` click/keydown listeners
          above from ever seeing those events, breaking outside-click popover dismissal and Escape
          for anything focused inside them.
        -->
        <div
          tabindex="0"
          :data-testid="`decision-view-evidence-${decision.id}`"
          class="flex cursor-pointer flex-col gap-[10px] rounded-card px-4 py-[14px] outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2"
          @click="!isInsideCardControls($event) && openEvidenceModal(decision.id!)"
          @keydown="handleCardKeydown($event, decision.id!)"
        >
          <div class="flex items-start justify-between gap-3">
            <button
              type="button"
              data-decision-card-controls
              class="cursor-pointer text-left text-[13.5px] font-semibold text-ink"
              @click="openEvidenceModal(decision.id!)"
            >
              {{ te(`onboarding.evaluation.decision.${decision.id}`) ? t(`onboarding.evaluation.decision.${decision.id}`) : decision.defaultLabel }}
            </button>
            <div class="flex shrink-0 items-center gap-[8px]" data-decision-card-controls>
              <span class="relative inline-flex shrink-0">
                <button
                  type="button"
                  :ref="(el) => setStatusPillRef(decision.id!, (el as HTMLElement) ?? null)"
                  :data-testid="`decision-status-pill-${decision.id}`"
                  class="flex cursor-pointer items-center gap-[6px] rounded-full border bg-white px-[10px] py-[3px] text-[11.5px] font-semibold"
                  :class="REVIEW_PILL[reviewStateFor(decision.id!)].classes"
                  @click="toggleStatusPopup(decision.id!)"
                >
                  <span class="h-[6px] w-[6px] shrink-0 rounded-full" :class="REVIEW_PILL[reviewStateFor(decision.id!)].dot"></span>
                  {{ t(REVIEW_PILL[reviewStateFor(decision.id!)].key) }}
                </button>
                <Teleport to="body">
                  <div
                    v-if="openStatusPopupId === decision.id"
                    :ref="(el) => { if (el) openStatusPopupRef = el as HTMLElement }"
                    data-testid="decision-status-popup"
                    role="dialog"
                    class="fixed z-10 w-[320px] rounded-control border border-line bg-white p-3 shadow-lg"
                    :style="statusPopupStyle"
                  >
                    <div class="mb-3 flex items-start justify-between">
                      <h4 class="text-[14px] font-bold text-ink">{{ t('details.howReviewWorks.title') }}</h4>
                      <button
                        type="button"
                        data-testid="decision-status-popup-close"
                        class="flex h-5 w-5 cursor-pointer items-center justify-center rounded-full text-ink-secondary hover:bg-canvas hover:text-ink"
                        :aria-label="t('details.howReviewWorks.close')"
                        @click="openStatusPopupId = null"
                      >
                        <svg width="10" height="10" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3">
                          <path d="M18 6 6 18M6 6l12 12" />
                        </svg>
                      </button>
                    </div>
                    <ReviewGuide />
                  </div>
                </Teleport>
              </span>
              <!-- COMP-722: the answer moved behind this kebab. The row's own summary is the status
                   pill beside it, so an unanswered decision still reads as unanswered at a glance. -->
              <button
                type="button"
                :data-testid="`decision-menu-toggle-${decision.id}`"
                :aria-label="t('details.decisionActions.more')"
                :aria-expanded="openDecisionMenuIds.has(decision.id!)"
                class="flex h-[26px] w-[26px] shrink-0 cursor-pointer items-center justify-center rounded-icon border border-line bg-white text-[13px] font-bold text-ink-secondary"
                @click="toggleDecisionMenu(decision.id!)"
              >
                ⋮
              </button>
            </div>
          </div>
          <div
            v-if="openDecisionMenuIds.has(decision.id!)"
            :data-testid="`decision-menu-${decision.id}`"
            role="menu"
            class="flex shrink-0 justify-end gap-[6px]"
            data-decision-card-controls
          >
            <!-- COMP-788/COMP-1195: these Yes/No buttons are h-8 rectangular text buttons,
                 not 26x26px icon triggers like the kebab above — the rounded-icon safety
                 note on that button does not apply here. They already carry rounded-icon
                 (8px, ex-7px): it is the only radius token near their original literal, the
                 1px difference is not perceptible at this corner size, and it keeps the
                 pair visually consistent with the kebab they sit directly beside in the
                 same menu. -->
            <button
              type="button"
              :data-testid="`decision-yes-${decision.id}`"
              :aria-pressed="answers[decision.id!] === 'yes'"
              :disabled="answerLocked()"
              class="h-8 cursor-pointer rounded-icon border px-3 text-[12px] font-medium disabled:cursor-not-allowed disabled:opacity-[0.45]"
              :class="
                answers[decision.id!] === 'yes'
                  ? 'border-status-approved bg-status-approved-soft text-status-approved'
                  : 'border-line-strong bg-white text-ink'
              "
              @click="setAnswer(decision.id!, 'yes')"
            >
              {{ t('details.criterionYes') }}
            </button>
            <button
              type="button"
              :data-testid="`decision-no-${decision.id}`"
              :aria-pressed="answers[decision.id!] === 'no'"
              :disabled="answerLocked()"
              class="h-8 cursor-pointer rounded-icon border px-3 text-[12px] font-medium disabled:cursor-not-allowed disabled:opacity-[0.45]"
              :class="
                answers[decision.id!] === 'no'
                  ? 'border-status-rejected bg-status-rejected-soft text-status-rejected'
                  : 'border-line-strong bg-white text-ink'
              "
              @click="setAnswer(decision.id!, 'no')"
            >
              {{ t('details.criterionNo') }}
            </button>
          </div>
          <div
            v-if="pendingOverride?.decisionId === decision.id"
            :data-testid="`decision-override-${decision.id}`"
            class="flex flex-col gap-[6px]"
            data-decision-card-controls
          >
            <label :for="`decision-override-reason-${decision.id}`" class="text-[12px] font-medium text-ink">
              {{
                pendingOverride && overridesAdvice(pendingOverride.decisionId, pendingOverride.value)
                  ? t('details.decisionOverride.prompt')
                  : t('details.decisionReason.prompt')
              }}
            </label>
            <textarea
              :id="`decision-override-reason-${decision.id}`"
              v-model="overrideReason"
              :data-testid="`decision-override-reason-${decision.id}`"
              rows="2"
              class="rounded-icon border border-line-strong p-2 text-[12.5px]"
              :placeholder="t('details.modal.reasonPlaceholder')"
            ></textarea>
            <div class="flex justify-end gap-[8px]">
              <button
                type="button"
                :data-testid="`decision-override-cancel-${decision.id}`"
                class="h-7 cursor-pointer rounded-icon border border-line-strong bg-white px-[10px] text-[12px] font-medium"
                @click="cancelOverride"
              >
                {{ t('details.modal.cancel') }}
              </button>
              <button
                type="button"
                :data-testid="`decision-override-confirm-${decision.id}`"
                :disabled="overrideReason.trim() === ''"
                class="h-7 cursor-pointer rounded-icon border border-line-strong bg-white px-[10px] text-[12px] font-medium text-ink disabled:cursor-not-allowed disabled:opacity-[0.45]"
                @click="confirmOverride"
              >
                {{ pendingOverride?.value === 'yes' ? t('details.criterionYes') : t('details.criterionNo') }}
              </button>
            </div>
          </div>
          <div
            v-for="check in checksOf(decision)"
            :key="check.checkId"
            data-testid="decision-check"
            class="flex items-center gap-[8px] pl-1 text-[12.5px]"
            :class="check.outcome ? CHECK_TEXT[check.outcome] : ''"
          >
            <CheckOutcomeIcon :outcome="check.outcome" />
            {{ checkLabel(t, te, check) }}
            <span
              v-if="awaitingStepText(t, te, check.awaitingStep)"
              data-testid="decision-check-awaiting-step"
              class="font-normal text-ink-faint"
            >
              — {{ awaitingStepText(t, te, check.awaitingStep) }}
            </span>
            <span
              v-if="failedCheckReason(t, te, check, evidencePool ?? [])"
              data-testid="decision-check-failure-reason"
              class="font-normal"
            >
              — {{ failedCheckReason(t, te, check, evidencePool ?? []) }}
            </span>
            <span
              v-if="isEnforcedAtSubmission(check)"
              data-testid="decision-check-entry-gate"
              class="font-normal text-ink-faint"
            >
              — {{ t('details.entryGateBlocker') }}
            </span>
          </div>
          <p v-if="checksOf(decision).length === 0" class="pl-1 text-[12px] text-ink-faint">
            {{ t('details.criteriaNoChecks') }}
          </p>
          <p
            v-for="redCheck in redWarningFor(decision.id!)"
            :key="`warning-${redCheck.checkId}`"
            data-testid="decision-red-warning"
            class="pl-1 text-[12px] font-medium text-status-rejected"
          >
            {{ t('details.criterionRedWarning', { message: checkLabel(t, te, redCheck) }) }}
          </p>
        </div>
      </div>
    </div>

    <!--
      The explanation the Approve button points at with `aria-describedby`, so a
      keyboard user reaching the button hears why it will not go through. It has
      to live in the document rather than in a `title`: no browser announces
      `title` on focus, and a natively `disabled` button is out of the tab order
      entirely — which is why Approve stays focusable and states `aria-disabled`
      instead (COMP-692).
    -->
    <div
      v-if="decidable && approveBlockers.length > 0"
      id="approve-blocked-reason"
      ref="approveBlockedReason"
      data-testid="approve-blocked"
      role="alert"
      tabindex="-1"
      class="mt-[18px] rounded-control border border-status-rejected/30 bg-status-rejected-soft p-3 text-[12.5px] font-medium text-status-rejected focus:outline-none"
    >
      <p>{{ approveBlockedMessage }}</p>
      <p class="mt-[4px] font-normal">{{ t('details.approveNotWaivable') }}</p>
    </div>

    <div v-if="decidable" class="mt-[18px] flex flex-col gap-2">
      <div class="flex gap-2">
        <button
          data-testid="action-approve"
          :aria-disabled="approveBlockers.length > 0"
          :aria-describedby="approveBlockers.length > 0 ? 'approve-blocked-reason' : undefined"
          class="flex h-[42px] flex-1 cursor-pointer items-center justify-center gap-[6px] rounded-control bg-status-approved px-[18px] text-[13.5px] font-semibold text-white aria-disabled:cursor-not-allowed aria-disabled:opacity-[0.45]"
          @click="openModal('approve')"
        >
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" aria-hidden="true">
            <path d="M20 6 9 17l-5-5" />
          </svg>
          {{ t('details.approve') }}
        </button>
        <button
          data-testid="action-reject"
          class="flex h-[42px] flex-1 cursor-pointer items-center justify-center gap-[6px] rounded-control bg-status-rejected px-4 text-[13.5px] font-semibold text-white"
          @click="openModal('reject')"
        >
          <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" aria-hidden="true">
            <path d="M18 6 6 18M6 6l12 12" />
          </svg>
          {{ t('details.reject') }}
        </button>
      </div>
      <p v-if="sendBackUnavailable" data-testid="send-back-unavailable" class="text-[12.5px] text-ink-muted">
        {{ t('details.sendBackUnavailable') }}
      </p>
      <button
        v-else
        data-testid="action-send-back"
        class="flex h-[42px] w-full cursor-pointer items-center justify-center gap-[6px] rounded-control border border-line-strong bg-white px-4 text-[13.5px] font-medium text-ink"
        @click="openModal('sendBack')"
      >
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true">
          <path d="M3 12a9 9 0 1 0 3-6.7M3 4v5h5" />
        </svg>
        {{ t('details.sendBack') }}
      </button>
    </div>
    </div>
  </section>

  <!-- Approve/Decline/Send-back confirm: PrimeVue Dialog owns the modal-dialog contract
       (focus trap, Escape, mask-click and focus restore); this component only toggles
       `visible`. -->
  <Dialog
    :visible="!!modal"
    modal
    dismissable-mask
    append-to="body"
    :draggable="false"
    :show-header="false"
    data-testid="decision-confirm-modal"
    :pt="{ mask: { 'data-testid': 'decision-confirm-modal-mask', class: 'p-4' } }"
    class="max-h-full w-full max-w-modal rounded-modal p-7.5 shadow-2xl"
    @update:visible="(value: boolean) => { if (!value) modal = null }"
  >
    <div v-if="modal">
      <div
        data-testid="modal-icon-badge"
        class="mb-4 flex h-[48px] w-[48px] items-center justify-center rounded-full"
        :class="MODAL_ICON_BADGE[modal].class"
      >
        <svg v-if="MODAL_ICON_BADGE[modal].icon === 'check'" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true">
          <path d="M20 6 9 17l-5-5" />
        </svg>
        <svg v-else-if="MODAL_ICON_BADGE[modal].icon === 'x'" width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true">
          <path d="M18 6 6 18M6 6l12 12" />
        </svg>
        <svg v-else width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true">
          <path d="M3 12a9 9 0 1 0 3-6.7M3 4v5h5" />
        </svg>
      </div>
      <h2 class="mb-2 text-[19px] font-bold tracking-[-0.01em]">
        {{ t(`details.modal.${modal}.title`) }}
      </h2>
      <p class="mb-6 text-[14px] leading-relaxed text-ink-secondary">
        {{ t(`details.modal.${modal}.text`, { name: legalName }) }}
      </p>
      <div
        v-if="showsOverridden"
        data-testid="modal-overridden"
        class="mb-6 rounded-control border border-status-review/30 bg-status-review-soft p-3 text-[12.5px]"
      >
        <p class="mb-[6px] font-semibold">{{ t('details.modal.overriddenTitle') }}</p>
        <ul class="flex flex-col gap-[4px]">
          <li v-for="decision in overriddenDecisions" :key="decision.id" data-testid="modal-overridden-decision">
            <span class="font-medium">{{ te(`onboarding.evaluation.decision.${decision.id}`) ? t(`onboarding.evaluation.decision.${decision.id}`) : decision.defaultLabel }}</span>
            <span v-if="negativeEvidenceByDecision[decision.id!]">
              — {{ negativeEvidenceByDecision[decision.id!] }}
            </span>
          </li>
        </ul>
      </div>
      <div
        v-if="modal === 'approve' && waivableBlockers.length > 0"
        data-testid="modal-waivers"
        class="mb-6 rounded-control border border-status-review/30 bg-status-review-soft p-3 text-[12.5px]"
      >
        <p class="mb-[6px] font-semibold">{{ t('details.modal.waiveTitle') }}</p>
        <p class="mb-[8px] font-normal text-ink-secondary">{{ t('details.modal.waiveText') }}</p>
        <ul class="flex flex-col gap-[6px]">
          <li v-for="check in waivableBlockers" :key="check.checkId">
            <label class="flex items-start gap-[8px] font-normal">
              <input
                v-model="waived[check.checkId!]"
                type="checkbox"
                data-testid="modal-waive"
                :data-check-id="check.checkId"
                class="mt-[2px] cursor-pointer"
              />
              <span>{{ checkLabel(t, te, check) }}</span>
            </label>
          </li>
        </ul>
      </div>
      <label class="mb-6 flex flex-col gap-[6px] text-[12.5px] font-medium">
        <span
          >{{ t('details.modal.noteLabel') }}
          <span
            v-if="modal !== 'sendBack'"
            data-testid="modal-note-required"
            class="text-status-rejected"
            aria-hidden="true"
            >*</span
          ></span
        >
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
          class="h-[42px] cursor-pointer rounded-control px-5 text-[14px] font-semibold text-white disabled:cursor-not-allowed disabled:opacity-[0.45]"
          :class="modalConfirmToneClass"
          :disabled="confirmDisabled"
          @click="confirm"
        >
          {{ t(`details.modal.${modal}.confirm`) }}
        </button>
      </div>
    </div>
  </Dialog>

  <CheckEvidenceModal
    v-if="evidenceModalDecision"
    :request-id="requestId"
    :label="te(`onboarding.evaluation.decision.${evidenceModalDecision.id}`) ? t(`onboarding.evaluation.decision.${evidenceModalDecision.id}`) : (evidenceModalDecision.defaultLabel ?? '')"
    :review-state="reviewStateFor(evidenceModalDecision.id!)"
    :checks="checksOf(evidenceModalDecision)"
    :evidence-pool="evidencePool ?? []"
    :request-status="status"
    :identifiers="identifiers"
    :representative="representative"
    @close="closeEvidenceModal"
    @recorded="emit('verdict')"
  />
</template>
