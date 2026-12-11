<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import DocumentPreviewModal from '@/components/DocumentPreviewModal.vue'
import MoreActionsItem from '@/components/MoreActionsItem.vue'
import MoreActionsMenu from '@/components/MoreActionsMenu.vue'
import ServiceUnavailable from '@/components/ServiceUnavailable.vue'
import ParticipantDetailsGroups from '@/components/ParticipantDetailsGroups.vue'
import StatusChip from '@/components/StatusChip.vue'
import SystemActivityDialog from '@/components/SystemActivityDialog.vue'
import { useDocumentPreview } from '@/composables/useDocumentPreview'
import { onboardingDataSource } from '@/data'
import type { ParticipantActivity, ParticipantProfile } from '@/data'
import { activityLabelKey } from '@/lib/participantActivityPresentation'
import { actorLabel } from '@/lib/actorLabel'
import { formatDate } from '@/lib/format'
import { systemStatus, type SystemRef } from '@/lib/systemPresentation'
import {
  basicsSections,
  contactRows,
  documentRows,
  hasDocument,
  identifierValue,
  type DocumentRow,
} from '@/views/participant/profileRows'

/**
 * The admin-facing Participant detail view (COMP-939, restructured by
 * COMP-976): identifying info and status for a single participant, reached
 * from a row in the admin Participants list. Deliberately NOT the
 * participant's own-organization profile screen
 * ({@link ../participant/ParticipantProfileView.vue}) — that one is scoped to
 * the caller's own participant; this one reads any participant in the
 * register via {@link onboardingDataSource.getParticipantProfileForAdmin}.
 *
 * The screen is a tab strip — Details/Documents/Identifiers/Contact/Systems/
 * Activities — each tab a thin read view over already-available participant
 * data, no new fetch per tab, except Activities, which reads the participant's
 * activity feed. Details shows the shared General/Address/Other groups the
 * participant's own profile shows. Systems is read-only: each row only opens the
 * system's activity (its audit trail) — write actions on a system stay on the participant's own
 * {@link ../participant/SystemDetailView.vue}, reached only by that
 * participant, not by admin.
 *
 * An id that resolves to no participant shows a not-found state without Retry. A load
 * failure is error pattern A: the shared ServiceUnavailable with Retry, as on
 * {@link ParticipantsListView.vue}. There is no partial data on this
 * screen to keep showing while the fetch fails.
 */
const props = defineProps<{ participantId: string }>()

const { t, te, locale } = useI18n()

type LoadStatus = 'loading' | 'ready' | 'error' | 'not-found'
const status = ref<LoadStatus>('loading')
const profile = ref<ParticipantProfile | undefined>()
const activities = ref<ParticipantActivity[]>([])

const TABS = ['details', 'documents', 'identifiers', 'contact', 'systems', 'activities'] as const
const activeTab = ref<(typeof TABS)[number]>('details')

async function load(participantId: string) {
  activeTab.value = 'details'
  status.value = 'loading'
  try {
    const result = await onboardingDataSource.getParticipantProfileForAdmin(participantId)
    // A resolved-but-undefined result (backend 404 — the participant was deleted between the
    // list load and the click, or a stale/direct URL) is a definite answer, not an outage: it
    // gets its own not-found state, which has nothing to retry.
    if (!result) {
      status.value = 'not-found'
      return
    }
    profile.value = result
    activities.value = await onboardingDataSource.listParticipantActivity(participantId)
    status.value = 'ready'
  } catch {
    status.value = 'error'
  }
}

/** The event's actor: the name, or "former user ({id})" / "name currently unavailable ({id})" — never a bare id. */
function activityActor(event: ParticipantActivity): string | undefined {
  return actorLabel(t, { id: event.actor, name: event.actorName, resolution: event.actorResolution })
}

/**
 * The Suspended banner's facts card: reason/effective date/actor
 * off the newest `suspended` entry in the participant's own activity feed,
 * never derived from the profile's current status alone —
 * matching every other "recorded event, not current state" feed in this
 * codebase. `undefined` (banner renders nothing) until that entry lands, e.g.
 * transiently while the fetch is still in flight.
 */
const suspendedFacts = computed(() => activities.value.find((event) => event.kind === 'suspended'))

watch(() => props.participantId, load, { immediate: true })

/** When the participant joined the register, as the profile read carries it. */
const registeredSince = computed(() => profile.value?.createdAt)
const legalName = computed(() => profile.value?.legalEntity?.primaryLegalName ?? '')
const identifiers = computed(() => profile.value?.identifiers ?? [])

/** The Details tab: the same General/Address/Other groups the participant's own profile shows. */
const detailSections = computed(() => (profile.value ? basicsSections(t, locale.value, profile.value) : []))

/**
 * The Documents tab: the shared {@link documentRows} row-list also used by the self-service
 * {@link ../participant/ParticipantProfileView.vue}. No separate fetch: the admin-scoped profile carries the
 * same evidence shape as the self-service one, and View/Download go through the same document-access seam.
 */
const documents = computed<DocumentRow[]>(() => (profile.value ? documentRows(t, te, profile.value) : []))

const {
  previewDocumentId,
  previewDocumentName,
  open: openDocumentPreview,
  close: closeDocumentPreview,
  download: downloadDocumentRow,
} = useDocumentPreview()

const contacts = computed(() => contactRows(t, profile.value?.contacts ?? []))

const linkedSystems = computed(() => profile.value?.linkedSystems ?? { endpoints: [], m2mClients: [] })

/** The system whose activity dialog is open, if any. */
const activitySystem = ref<SystemRef | undefined>()


const showSuspendModal = ref(false)
const showReactivateModal = ref(false)
const isSuspending = ref(false)
const isReactivating = ref(false)
const suspendActionError = ref(false)
const reactivateActionError = ref(false)

/**
 * Mandatory Reason (plus Motivation for Reactivate) (COMP-975): required
 * fields with inline validation blocking submit while blank. Neither ref is
 * cleared on a failed submit — the still-open modal keeps what the admin
 * typed, so a transient API failure never costs them their reasoning.
 */
const suspendReason = ref('')
const reactivateReason = ref('')
const reactivateMotivation = ref('')

const canConfirmSuspend = computed(() => suspendReason.value.trim() !== '')
const canConfirmReactivate = computed(
  () => reactivateReason.value.trim() !== '' && reactivateMotivation.value.trim() !== '',
)

function openSuspendModal() {
  suspendReason.value = ''
  suspendActionError.value = false
  showSuspendModal.value = true
}

function openReactivateModal() {
  reactivateReason.value = ''
  reactivateMotivation.value = ''
  reactivateActionError.value = false
  showReactivateModal.value = true
}

async function confirmSuspend() {
  const participantId = profile.value?.participantId
  if (!participantId || isSuspending.value || !canConfirmSuspend.value) return
  isSuspending.value = true
  suspendActionError.value = false
  try {
    await onboardingDataSource.suspendParticipant(participantId, suspendReason.value.trim())
    if (profile.value) profile.value.status = 'Suspended'
    activities.value = await onboardingDataSource.listParticipantActivity(participantId)
    showSuspendModal.value = false
  } catch {
    suspendActionError.value = true
  } finally {
    isSuspending.value = false
  }
}

async function confirmReactivate() {
  const participantId = profile.value?.participantId
  if (!participantId || isReactivating.value || !canConfirmReactivate.value) return
  isReactivating.value = true
  reactivateActionError.value = false
  try {
    await onboardingDataSource.reactivateParticipant(
      participantId,
      reactivateReason.value.trim(),
      reactivateMotivation.value.trim(),
    )
  } catch {
    reactivateActionError.value = true
    isReactivating.value = false
    return
  }
  if (profile.value) profile.value.status = 'Active'
  showReactivateModal.value = false
  try {
    // Re-read the profile: the reactivation also moved the active-since date.
    profile.value = (await onboardingDataSource.getParticipantProfileForAdmin(participantId)) ?? profile.value
    activities.value = await onboardingDataSource.listParticipantActivity(participantId)
  } catch {
    // The reactivation itself succeeded; a failed refresh only leaves the old date until the next load.
  } finally {
    isReactivating.value = false
  }
}
</script>

<template>
  <div class="px-[40px] py-[36px]">
    <nav :aria-label="t('common.breadcrumb')" class="text-[12.5px] text-ink-secondary">
      <RouterLink to="/admin/participants" data-testid="participant-detail-back" class="text-ink-secondary">{{
        t('participantsList.title')
      }}</RouterLink>
      <template v-if="legalName"> / <span class="font-medium text-ink">{{ legalName }}</span></template>
    </nav>

    <ServiceUnavailable v-if="status === 'error'" @retry="load(props.participantId)" />

    <div
      v-else-if="status === 'not-found'"
      data-testid="participant-detail-not-found"
      class="mt-[18px] rounded-card border border-line bg-white px-6 py-8"
    >
      <h1 class="text-modal-title font-semibold text-ink">{{ t('participantDetail.notFound.title') }}</h1>
      <p class="mt-2 max-w-[52ch] text-[13.5px] leading-relaxed text-ink-secondary">
        {{ t('participantDetail.notFound.body') }}
      </p>
    </div>

    <div v-else-if="status === 'ready' && profile" class="mt-[18px]" data-testid="participant-detail">
      <div
        class="flex items-center justify-between rounded-card border border-line bg-white px-[22px] py-[18px]"
        data-testid="participant-detail-header-card"
      >
        <div>
          <h1 class="text-[26px] font-bold tracking-[-0.02em]" data-testid="participant-detail-legal-name">
            {{ legalName }}
          </h1>
          <p
            v-if="registeredSince"
            data-testid="participant-detail-registered-since"
            class="mt-[6px] text-[13.5px] text-ink-secondary"
          >
            {{ t('participantDetail.registeredSince', { date: formatDate(registeredSince, locale) }) }}
          </p>
          <p
            v-if="suspendActionError"
            data-testid="suspend-action-failed"
            class="mt-[7px] text-[12.5px] text-status-rejected"
          >
            {{ t('participant.profile.actionFailed') }}
          </p>
          <p
            v-if="reactivateActionError"
            data-testid="reactivate-action-failed"
            class="mt-[7px] text-[12.5px] text-status-rejected"
          >
            {{ t('participant.profile.actionFailed') }}
          </p>
        </div>

        <div data-testid="participant-actions" class="flex shrink-0 items-start gap-2">
          <StatusChip
            v-if="profile.status"
            :status="profile.status"
            size="large"
            data-testid="participant-detail-status-chip"
          />
          <!-- Suspend/Reactivate: only the one move legal from the current status. A successful
               action applies its result to the loaded profile rather than reloading it; a failure
               leaves profile.status untouched. -->
          <MoreActionsMenu
            v-if="profile.status === 'Active' || profile.status === 'Suspended'"
            :label="t('participantDetail.moreActions')"
            trigger-testid="participant-header-menu-toggle"
            menu-testid="participant-header-menu-panel"
          >
            <MoreActionsItem
              v-if="profile.status === 'Active'"
              data-testid="suspend-participant-button"
              tone="destructive"
              @select="openSuspendModal()"
            >
              {{ t('participantDetail.menu.suspend') }}
            </MoreActionsItem>
            <MoreActionsItem
              v-else
              data-testid="reactivate-participant-button"
              tone="accent"
              @select="openReactivateModal()"
            >
              {{ t('participantDetail.menu.reactivate') }}
            </MoreActionsItem>
          </MoreActionsMenu>
        </div>
      </div>

      <!-- Suspended banner facts card (COMP-978): reason/effective date/actor of the newest suspend event. -->
      <!-- Amber "needs attention" family (status-review), not status-rejected: Suspended is a
           reversible, temporary pause the drop deliberately distinguishes from a hard rejection. -->
      <div
        v-if="profile.status === 'Suspended' && suspendedFacts"
        data-testid="participant-suspended-banner"
        class="mt-[18px] rounded-card border border-status-review/40 bg-status-review-soft px-5 py-4"
      >
        <p class="text-[13.5px] font-semibold text-status-review">
          {{ t('participantDetail.suspendedBanner.title') }}
        </p>
        <dl class="mt-[10px] grid grid-cols-3 gap-x-6 gap-y-2 text-[12.5px]">
          <div>
            <dt class="font-mono text-[10px] uppercase tracking-[0.08em] text-status-review">
              {{ t('participantDetail.suspendedBanner.reason') }}
            </dt>
            <dd data-testid="suspended-banner-reason" class="mt-[2px] text-ink">
              {{ suspendedFacts.reason }}
            </dd>
          </div>
          <div>
            <dt class="font-mono text-[10px] uppercase tracking-[0.08em] text-status-review">
              {{ t('participantDetail.suspendedBanner.effectiveDate') }}
            </dt>
            <dd data-testid="suspended-banner-effective-date" class="mt-[2px] text-ink">
              {{ suspendedFacts.occurredAt ? formatDate(suspendedFacts.occurredAt, locale) : '' }}
            </dd>
          </div>
          <div>
            <dt class="font-mono text-[10px] uppercase tracking-[0.08em] text-status-review">
              {{ t('participantDetail.suspendedBanner.decidedBy') }}
            </dt>
            <dd data-testid="suspended-banner-decided-by" class="mt-[2px] text-ink">
              {{ activityActor(suspendedFacts) }}
            </dd>
          </div>
        </dl>
      </div>

      <div class="mt-[28px] overflow-hidden rounded-card border border-line bg-white">
        <div class="flex border-b border-line px-5" role="tablist">
          <button
            v-for="tab in TABS"
            :key="tab"
            type="button"
            role="tab"
            :aria-selected="activeTab === tab"
            :data-testid="`participant-detail-tab-${tab}`"
            class="-mb-px mr-5 cursor-pointer border-b-2 px-1 py-[15px] text-[13.5px] last:mr-0"
            :class="
              activeTab === tab
                ? 'border-accent font-bold text-ink'
                : 'border-transparent font-medium text-ink-muted'
            "
            @click="activeTab = tab"
          >
            {{ t(`participantDetail.tabs.${tab}`) }}
          </button>
        </div>

        <!-- Details: the General/Address/Other groups, shared with the participant's own profile. -->
        <div v-if="activeTab === 'details'" data-testid="participant-detail-panel-details" class="flex flex-col gap-3 p-5">
          <ParticipantDetailsGroups :sections="detailSections" />
        </div>

        <!-- Identifiers -->
        <div v-else-if="activeTab === 'identifiers'" data-testid="participant-detail-panel-identifiers">
          <div class="border-b border-line-strong/60 px-5 py-3 text-[12px] font-medium text-ink-secondary">
            {{ t('participantDetail.identifiers') }}
          </div>
          <div
            v-for="identifier in identifiers"
            :key="identifier.id"
            data-testid="participant-identifier-row"
            class="flex items-center justify-between border-b border-line-soft px-5 py-4 last:border-b-0"
          >
            <span class="text-[14px]">{{ identifierValue(identifier) }}</span>
            <span class="text-[12px] text-ink-secondary">{{
              t(`participant.profile.identifierStatus.${identifier.validationStatus ?? 'Pending'}`)
            }}</span>
          </div>
        </div>

        <!-- Documents: Document-typed evidence entries only, read-only. -->
        <div v-else-if="activeTab === 'documents'" data-testid="participant-detail-panel-documents">
          <p v-if="documents.length === 0" class="p-6 text-[13px] leading-relaxed text-ink-secondary">
            {{ t('participant.profile.empty.documents') }}
          </p>
          <div v-else class="flex flex-col gap-[10px] p-5">
            <div
              v-for="document in documents"
              :key="document.key"
              data-testid="document-row"
              class="flex items-center gap-[13px] rounded-row border border-line px-4 py-[14px]"
            >
              <span class="min-w-0 flex-1">
                <span class="block text-[13.5px] font-semibold text-ink">{{ document.name }}</span>
                <span class="block text-[11px] text-ink-muted"
                  >{{ t('participant.profile.documentsType') }}: {{ document.type }}</span
                >
              </span>
              <button
                v-if="hasDocument(document)"
                type="button"
                data-testid="document-view-button"
                class="shrink-0 cursor-pointer text-[12.5px] font-medium text-accent underline"
                @click="openDocumentPreview(document)"
              >
                {{ t('participant.profile.documentsView') }}
              </button>
              <button
                v-if="hasDocument(document)"
                type="button"
                data-testid="document-download-button"
                class="shrink-0 cursor-pointer text-[12.5px] font-medium text-accent underline"
                @click="downloadDocumentRow(document)"
              >
                {{ t('participant.profile.documentsDownload') }}
              </button>
            </div>
          </div>
        </div>

        <!-- Contact: read-only contact rows. -->
        <div v-else-if="activeTab === 'contact'" data-testid="participant-detail-panel-contact" class="p-5">
          <p v-if="contacts.length === 0" class="max-w-[56ch] text-[13px] leading-relaxed text-ink-secondary">
            {{ t('participant.profile.empty.contacts') }}
          </p>
          <div v-else class="flex flex-col gap-[10px]">
            <div v-for="row in contacts" :key="row.key" class="rounded-row border border-line px-4 py-[14px]">
              <div class="text-[12px] font-mono uppercase tracking-[0.06em] text-ink-muted">{{ row.label }}</div>
              <div class="mt-[4px] text-[13px] text-ink">{{ row.value }}</div>
            </div>
          </div>
        </div>

        <!-- Systems: read-only; a row only opens its activity — write actions stay on the participant's own SystemDetailView. -->
        <div v-else-if="activeTab === 'systems'" data-testid="participant-detail-panel-systems" class="p-5">
          <p
            v-if="(linkedSystems.m2mClients?.length ?? 0) === 0"
            class="max-w-[56ch] text-[13px] leading-relaxed text-ink-secondary"
          >
            {{ t('participantDetail.systems.empty') }}
          </p>
          <div v-else class="flex flex-col gap-[10px]">
            <div
              v-for="system in linkedSystems.m2mClients"
              :key="system.id"
              data-testid="participant-detail-system-row"
              class="flex items-center justify-between rounded-row border border-line px-4 py-[14px]"
            >
              <span class="flex items-center gap-[10px]">
                <span class="text-[13.5px] font-semibold text-ink">{{ system.name }}</span>
                <span data-testid="participant-detail-system-status">
                  <StatusChip :status="systemStatus(system)" />
                </span>
              </span>
              <span class="flex items-center gap-[12px]">
                <span class="font-mono text-[11px] text-ink-muted">{{ system.clientId }}</span>
                <button
                  type="button"
                  data-testid="participant-detail-system-activity"
                  class="h-[30px] cursor-pointer rounded-control border border-line px-3 text-[12.5px] font-medium text-ink-secondary hover:text-ink"
                  @click="activitySystem = system"
                >
                  {{ t('systemActivity.open') }}
                </button>
              </span>
            </div>
          </div>
        </div>

        <!-- Activities: the participant's own recorded events, newest as the service returns them. -->
        <div v-else-if="activeTab === 'activities'" data-testid="participant-detail-panel-activities" class="p-5">
          <p v-if="activities.length === 0" class="max-w-[56ch] text-[13px] leading-relaxed text-ink-secondary">
            {{ t('participantDetail.activity.empty') }}
          </p>
          <div v-else class="flex flex-col gap-[10px]">
            <div
              v-for="(event, index) in activities"
              :key="index"
              data-testid="participant-activity-event"
              class="rounded-row border border-line px-4 py-[14px]"
            >
              <div class="text-[13.5px] font-semibold text-ink">{{ t(activityLabelKey(event.kind)) }}</div>
              <div v-if="event.reason" class="mt-0.5 text-meta text-ink-secondary">{{ event.reason }}</div>
              <div
                v-if="event.motivation"
                data-testid="participant-activity-motivation"
                class="mt-0.5 text-meta text-ink-secondary"
              >
                {{ t('participantDetail.activity.motivation', { motivation: event.motivation }) }}
              </div>
              <div class="mt-[4px] text-[11.5px] text-ink-muted">
                <template v-if="activityActor(event)">
                  {{ t('participantDetail.activity.by', { actor: activityActor(event) }) }} ·
                </template>
                {{ event.occurredAt ? formatDate(event.occurredAt, locale) : '' }}
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- SUSPEND MODAL: PrimeVue Dialog owns the modal-dialog contract (focus trap, Escape,
         mask-click and focus restore); this component only toggles `visible`. -->
    <Dialog
      :visible="showSuspendModal"
      modal
      dismissable-mask
      append-to="self"
      :draggable="false"
      :show-header="false"
      data-testid="suspend-participant-modal"
      :pt="{
        mask: { 'data-testid': 'suspend-participant-modal-mask', class: 'items-start justify-center pt-[48px] px-[24px] pb-[24px]' },
      }"
      class="w-full max-w-[480px] rounded-modal p-[28px] shadow-2xl"
      @update:visible="(value: boolean) => { if (!value) showSuspendModal = false }"
    >
      <div>
        <h2 class="text-modal-title font-bold text-ink">
          {{ t('participant.profile.suspendModal.title', { name: legalName }) }}
        </h2>
        <p class="mt-2 text-[13.5px] leading-relaxed text-ink-secondary">
          {{ t('participant.profile.suspendModal.body') }}
        </p>
        <div class="mt-6 flex flex-col gap-2">
          <label for="suspend-participant-reason" class="text-[12.5px] font-medium text-ink">
            {{ t('participant.profile.suspendModal.reasonLabel') }}
          </label>
          <textarea
            id="suspend-participant-reason"
            v-model="suspendReason"
            data-testid="suspend-reason-input"
            :placeholder="t('participant.profile.suspendModal.reasonPlaceholder')"
            class="min-h-[80px] rounded-control border border-line-strong px-3 py-2 text-[13.5px] focus:border-accent focus:outline-none"
          />
        </div>
        <div class="mt-8 flex justify-end gap-3">
          <button
            type="button"
            class="h-[42px] cursor-pointer px-4 text-[13.5px] font-medium text-ink-secondary hover:text-ink"
            @click="showSuspendModal = false"
          >
            {{ t('participant.profile.suspendModal.cancel') }}
          </button>
          <button
            type="button"
            class="flex h-[42px] cursor-pointer items-center justify-center rounded-control bg-status-rejected px-6 text-[13.5px] font-semibold text-white transition-opacity hover:opacity-90 disabled:opacity-50"
            :disabled="isSuspending || !canConfirmSuspend"
            data-testid="suspend-participant-confirm"
            @click="confirmSuspend"
          >
            {{ isSuspending ? t('participant.profile.suspendModal.confirming') : t('participant.profile.suspendModal.confirm') }}
          </button>
        </div>
      </div>
    </Dialog>

    <!-- REACTIVATE MODAL: same PrimeVue Dialog contract as the suspend modal above. -->
    <Dialog
      :visible="showReactivateModal"
      modal
      dismissable-mask
      append-to="self"
      :draggable="false"
      :show-header="false"
      data-testid="reactivate-participant-modal"
      :pt="{
        mask: { 'data-testid': 'reactivate-participant-modal-mask', class: 'items-start justify-center pt-[48px] px-[24px] pb-[24px]' },
      }"
      class="w-full max-w-[480px] rounded-modal p-[28px] shadow-2xl"
      @update:visible="(value: boolean) => { if (!value) showReactivateModal = false }"
    >
      <div>
        <h2 class="text-modal-title font-bold text-ink">
          {{ t('participant.profile.reactivateModal.title', { name: legalName }) }}
        </h2>
        <p class="mt-2 text-[13.5px] leading-relaxed text-ink-secondary">
          {{ t('participant.profile.reactivateModal.body') }}
        </p>
        <div class="mt-6 flex flex-col gap-2">
          <label for="reactivate-participant-reason" class="text-[12.5px] font-medium text-ink">
            {{ t('participant.profile.reactivateModal.reasonLabel') }}
          </label>
          <textarea
            id="reactivate-participant-reason"
            v-model="reactivateReason"
            data-testid="reactivate-reason-input"
            :placeholder="t('participant.profile.reactivateModal.reasonPlaceholder')"
            class="min-h-[70px] rounded-control border border-line-strong px-3 py-2 text-[13.5px] focus:border-accent focus:outline-none"
          />
        </div>
        <div class="mt-4 flex flex-col gap-2">
          <label for="reactivate-participant-motivation" class="text-[12.5px] font-medium text-ink">
            {{ t('participant.profile.reactivateModal.motivationLabel') }}
          </label>
          <textarea
            id="reactivate-participant-motivation"
            v-model="reactivateMotivation"
            data-testid="reactivate-motivation-input"
            :placeholder="t('participant.profile.reactivateModal.motivationPlaceholder')"
            class="min-h-[70px] rounded-control border border-line-strong px-3 py-2 text-[13.5px] focus:border-accent focus:outline-none"
          />
          <span data-testid="reactivate-motivation-hint" class="text-[11.5px] leading-snug text-ink-muted">
            {{ t('participant.profile.reactivateModal.motivationHint') }}
          </span>
        </div>
        <div class="mt-8 flex justify-end gap-3">
          <button
            type="button"
            class="h-[42px] cursor-pointer px-4 text-[13.5px] font-medium text-ink-secondary hover:text-ink"
            @click="showReactivateModal = false"
          >
            {{ t('participant.profile.reactivateModal.cancel') }}
          </button>
          <button
            type="button"
            class="flex h-[42px] cursor-pointer items-center justify-center rounded-control bg-accent px-6 text-[13.5px] font-semibold text-white transition-opacity hover:opacity-90 disabled:opacity-50"
            :disabled="isReactivating || !canConfirmReactivate"
            data-testid="reactivate-participant-confirm"
            @click="confirmReactivate"
          >
            {{ isReactivating ? t('participant.profile.reactivateModal.confirming') : t('participant.profile.reactivateModal.confirm') }}
          </button>
        </div>
      </div>
    </Dialog>

    <SystemActivityDialog :system="activitySystem" @close="activitySystem = undefined" />

    <DocumentPreviewModal
      v-if="previewDocumentId"
      :document-id="previewDocumentId"
      :file-name="previewDocumentName"
      @close="closeDocumentPreview"
    />
  </div>
</template>
