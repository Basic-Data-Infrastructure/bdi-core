<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import Checkbox from '@/components/Checkbox.vue'
import MoreActionsItem from '@/components/MoreActionsItem.vue'
import MoreActionsMenu from '@/components/MoreActionsMenu.vue'
import QueueLoadError from '@/components/QueueLoadError.vue'
import Toast from '@/components/Toast.vue'
import { useRoute, useRouter } from 'vue-router'
import { useImportTask } from '@/composables/useImportTask'
import { importResultOf } from '@/lib/bulkImportOutcome'
import { useToasts } from '@/composables/useToasts'
import RequestMarkers from '@/components/RequestMarkers.vue'
import StatusChip from '@/components/StatusChip.vue'
import StatusGuidePanel from '@/components/StatusGuidePanel.vue'
import { useOnboardingRequestsStore } from '@/stores/onboardingRequests'
import { useSettingsStore } from '@/stores/settings'
import {
  needsReview,
  requestsInTab,
  TAB_KEYS,
  type TabKey,
} from '@/lib/requestQueue'
import { applyQueueSearch } from '@/lib/queueSearch'
import { created, lastActivity, sortRequests, SORT_KEYS, type QueueSortLabels, type SortKey, type SortState } from '@/lib/queueSort'
import {
  isArchivable,
  isDeletable,
  isFlagged,
  isNew,
  isOverdue,
  isReminderEligible,
  isSendBackEligible,
} from '@/lib/requestMarkers'
import { formatDate, regionName, shortRef } from '@/lib/format'
import { useActivityTime } from '@/lib/useActivityTime'
import { isMarkerAlreadyApplied, markerErrorMessage, type MarkerVerb } from '@/lib/markerErrors'
import { errorMessage } from '@/lib/errorTranslations'
import type { AdminOnboardingRequest } from '@/data'
import type { BulkResult } from '@/stores/onboardingRequests'

/**
 * The onboarding queue with the four-tab partition fixed in DELTA-2026086 §5:
 * Needs action / Open / Recently closed / Archived, every request in exactly
 * one. This supersedes the old all/open/needsReview/approved/rejected tab set
 * and its 7-day approved-only TTL.
 */
const { t, te, locale } = useI18n()
const { push: pushToast } = useToasts()
const requests = useOnboardingRequestsStore()
const settings = useSettingsStore()
const activityTime = useActivityTime()

const route = useRoute()
const router = useRouter()
const importTask = useImportTask()

// The import filter needs the background-task list; the notice waits for it so an import that is merely not read
// yet is not reported as unknown.
const importTasksRead = ref(false)

onMounted(() => {
  requests.load({ force: true })
  settings.load()
})

/** The route's `?import=<taskId>`, mapped to a filter below; it follows the route, so leaving the query leaves the filter. */
const importId = computed(() => {
  const raw = route.query.import
  const id = Array.isArray(raw) ? raw[0] : raw
  return id ? id : null
})

/**
 * Each import asked for reads the background-task list, also when the list is already on screen (the progress pill
 * links here from every page). On a later import the requests are read again too, since that import created rows the
 * list has not seen.
 */
watch(
  importId,
  (id, previous) => {
    if (!id) return
    if (previous !== undefined) requests.load({ force: true })
    importTasksRead.value = false
    void importTask.load().finally(() => {
      if (importId.value === id) importTasksRead.value = true
    })
  },
  { immediate: true },
)

/** The ids a succeeded import created; null when no import is asked for or it did not succeed (or is not known). */
const importCreatedIds = computed<Set<string> | null>(() => {
  if (!importId.value) return null
  const task = importTask.taskById(importId.value)
  const result = task ? importResultOf(task) : null
  return result ? new Set(result.created) : null
})

/**
 * True while the first full list read is pending, or while an import filter is asked for and the requests (or,
 * without a known task, the task list) are still being read. A list that has loaded once never returns to the
 * first state, so its rows stay on screen during a reload.
 */
const queueLoading = computed(() => {
  if (requests.firstLoadPending) return true
  if (!importId.value) return false
  if (requests.loading) return true
  return !importCreatedIds.value && !importTasksRead.value
})

/** The filter notice: a loading line while the reads are pending, then the import's request count or the one-line "unknown import". */
const importNotice = computed<'loading' | 'filtered' | 'unknown' | null>(() => {
  if (!importId.value) return null
  if (queueLoading.value) return 'loading'
  if (importCreatedIds.value) return 'filtered'
  return 'unknown'
})

/** Leaves the import filter; the remembered tab is untouched. */
function showAllRequests() {
  const query = { ...route.query }
  delete query.import
  void router.replace({ path: route.path, query })
}

// COMP-1016: the active tab lives on the store, not a view-local ref, so the
// back-link from an OBR detail page — an unmount/remount of this view —
// restores whichever tab was active instead of always resetting to
// `needsAction`.
const activeTab = computed({
  get: () => requests.activeTab,
  set: (tab: TabKey) => {
    requests.activeTab = tab
  },
})

/** Picking a tab leaves the import filter, which spans every tab. */
function selectTab(tab: TabKey) {
  if (importId.value) showAllRequests()
  activeTab.value = tab
}

/**
 * The requests the queue shows, and counts over: empty until a full list read has completed. A row a single-row
 * read put in the store before then is not the queue, and counting it would state one row as the queue's size.
 */
const queueRequests = computed(() => (requests.loaded ? requests.requests : []))

const now = () => new Date()
const tabCount = (tab: TabKey) =>
  requestsInTab(queueRequests.value, tab, now(), settings.overdueThresholdDaysFor).length

// Search narrows the rows on show. Normally those are the active tab's, from
// `requestsInTab`, so switching tabs never leaks a match across the partition.
// Under `?import` the rows are the import's created requests across all tabs,
// and search narrows that set.
const searchText = ref('')
/** The import's created requests that are still in the queue; one since deleted is simply absent. */
const importedRequests = computed(() => {
  const created = importCreatedIds.value
  return created ? queueRequests.value.filter((request) => request.id !== undefined && created.has(request.id)) : null
})
const tabRows = computed(
  () => importedRequests.value ?? requestsInTab(queueRequests.value, activeTab.value, now(), settings.overdueThresholdDaysFor),
)
const filteredRows = computed(() => applyQueueSearch(tabRows.value, searchText.value))

// Sortable column headers, applied last so search still
// narrows the same set that gets sorted. The sort state itself is NOT reset by
// a tab switch or a search change — it stays exactly as the
// admin left it, consistent everywhere it applies.
// `null` means "unsorted" — the queue's natural (server) order, exactly as
// before COMP-417. Clicking a header opts into a sort; a second click on the
// same header flips its direction.
const sortState = ref<SortState | null>(null)
const sortLabels = computed<QueueSortLabels>(() => ({
  locale: locale.value,
  statusLabel: (status) => t(`status.${status}`),
  countryLabel: (code) => regionName(code, locale.value),
}))
const rows = computed(() =>
  sortState.value ? sortRequests(filteredRows.value, sortState.value, sortLabels.value) : filteredRows.value,
)

function toggleSort(key: SortKey) {
  if (sortState.value?.key === key) {
    sortState.value = { key, direction: sortState.value.direction === 'asc' ? 'desc' : 'asc' }
  } else {
    sortState.value = { key, direction: 'asc' }
  }
}

function ariaSort(key: SortKey): 'ascending' | 'descending' | 'none' {
  if (sortState.value?.key !== key) return 'none'
  return sortState.value.direction === 'asc' ? 'ascending' : 'descending'
}
// null when there is at least one row to show, the queue is still loading, or no
// full list read has completed (a failed one shows its error instead); otherwise the message key —
// 'imported' when the import filter is on and none of its created requests is
// left in the queue, the tab's own empty state when the tab itself is empty, or
// 'filtered' when there are rows but the search narrowed them all out.
const emptyStateKey = computed<TabKey | 'filtered' | 'imported' | null>(() => {
  if (rows.value.length > 0 || queueLoading.value || !requests.loaded) return null
  if (tabRows.value.length > 0) return 'filtered'
  return importCreatedIds.value ? 'imported' : activeTab.value
})

// COMP-416: the Status guide side panel (DELTA-2026086 §2/§7).
const guideOpen = ref(false)


/**
 * The four KPI tiles of the 2026-09-21 admin drop, counted over every request the queue loaded
 * (not the active tab): the same predicates the row markers and the Needs action tab already use,
 * so a tile can never disagree with the chips a row shows. "Newly added" counts requests created since
 * the start of today (local time): the overdue logic has no creation window to reuse. Until a full list read
 * has completed a tile shows a dash and the tabs show no count, as the dashboard shows no count chip.
 */
const kpis = computed(() => {
  const all = queueRequests.value
  const at = now()
  const startOfToday = new Date(at.getFullYear(), at.getMonth(), at.getDate()).getTime()
  return [
    {
      key: 'newlyAdded',
      count: all.filter((request) => {
        const createdAt = created(request)
        return !!createdAt && new Date(createdAt).getTime() >= startOfToday
      }).length,
    },
    { key: 'needsReview', count: all.filter(needsReview).length },
    {
      key: 'overdue',
      count: all.filter((request) =>
        isOverdue(request, at, settings.overdueThresholdDaysFor(request.status)),
      ).length,
    },
    { key: 'flagged', count: all.filter(isFlagged).length },
  ]
})

function isRecent(request: AdminOnboardingRequest): boolean {
  const iso = lastActivity(request)
  return !!iso && Date.now() - new Date(iso).getTime() < 2 * 24 * 60 * 60 * 1000
}

const countryName = (request: AdminOnboardingRequest) => regionName(request.intakeCountry, locale.value)

// COMP-417: sendBack is a status transition, not a marker verb (mirrors
// RequestDetailsView's own Decision/MARKER_VERBS split) — its note
// travels through the same compact confirm dialog as flag's.
type RowDecision = MarkerVerb | 'sendBack'
const modal = ref<{ decision: RowDecision; request: AdminOnboardingRequest } | null>(null)
const actionError = ref<string | null>(null)
const showsNote = computed(
  () => modal.value?.decision === 'flag' || modal.value?.decision === 'sendBack',
)
const noteRequired = computed(
  () => modal.value?.decision === 'flag',
)
const noteText = ref('')
const confirmDisabled = computed(() => noteRequired.value && noteText.value.trim() === '')

function openModal(request: AdminOnboardingRequest, decision: RowDecision) {
  noteText.value = ''
  modal.value = { decision, request }
}

/**
 * The confirmation naming key per successful row action (2026-08-31 admin-portal
 * drop): every `RowDecision` this modal handles maps to one `requests.toast.*` key,
 * so a future verb added to `RowDecision` shows as a missing translation rather than
 * silently surfacing no confirmation at all.
 */
const ROW_DECISION_TOAST_KEY: Record<RowDecision, string> = {
  flag: 'requests.toast.flagged',
  unflag: 'requests.toast.unflagged',
  archive: 'requests.toast.archived',
  delete: 'requests.toast.deleted',
  remind: 'requests.toast.reminderSent',
  sendBack: 'requests.toast.sentBack',
}

async function confirmModal() {
  const current = modal.value
  const requestId = current?.request.id
  if (!current || !requestId) return
  const { decision, request } = current
  actionError.value = null
  try {
    if (decision === 'archive') await requests.archive(requestId)
    if (decision === 'delete') await requests.deleteRequest(requestId)
    if (decision === 'flag') await requests.flag(requestId, noteText.value.trim())
    if (decision === 'unflag') await requests.unflag(requestId)
    if (decision === 'remind') await requests.sendReminder(requestId)
    if (decision === 'sendBack') await requests.sendBack(requestId, noteText.value.trim() || undefined)
    pushToast(t(ROW_DECISION_TOAST_KEY[decision], { name: request.legalName }))
  } catch (error) {
    // sendBack is a status transition, not a marker verb — it refuses with a
    // plain ApiError message, the same fallback RequestDetailsView uses for
    // its own non-marker decisions (approve/reject/sendBack).
    actionError.value =
      decision === 'sendBack' ? errorMessage(t, te, error) : markerErrorMessage(t, te, error, decision)
    // Already applied means nothing changed on THIS call, but another admin may
    // have applied it first — the row and queue are stale, so refresh them. A
    // not-applicable refusal changed nothing to refresh for.
    if (isMarkerAlreadyApplied(error)) await requests.load({ force: true })
  }
  modal.value = null
}

// COMP-415/417: row selection drives the bulk Send reminder / Archive /
// Delete actions, offered alongside the per-row ones. Selection is keyed by
// request id so it survives a queue refresh (a stale id simply drops out of
// `rows`) and a sort change (sorting only reorders `rows`, it never narrows
// them, so `selectedIds` is untouched by it). Any row is selectable — the
// three bulk actions each run only over the selected rows that are legal for
// them; an ineligible row surfaces its own per-row failure rather than
// blocking the rest (mirrors `runBulk`).
//
// A tab switch or a search DOES narrow
// `rows` — and selection is pruned to match, below. Without that prune a
// bulk action could reach a row the admin can no longer see (and, before
// COMP-494, no longer even remembers selecting).
const selectedIds = ref<Set<string>>(new Set())
const allRowsSelected = computed(
  () => rows.value.length > 0 && rows.value.every((request) => selectedIds.value.has(request.id!)),
)
/** The select-all checkbox's indeterminate state (2026-08-31 admin-portal drop): some, but not
 *  all, of the currently visible rows are selected. */
const someRowsSelected = computed(
  () => !allRowsSelected.value && rows.value.some((request) => selectedIds.value.has(request.id!)),
)

// COMP-495: prune `selectedIds` down to whatever is currently visible in
// `rows` whenever that set changes — a tab switch, a search narrowing,
// or the rows landing from an async refetch. Intersecting (not clearing)
// means an id that stays visible across the change survives the prune.
const visibleRequestIds = computed(() => new Set(rows.value.map((request) => request.id!)))
watch(visibleRequestIds, (visible) => {
  if (selectedIds.value.size === 0) return
  const pruned = new Set([...selectedIds.value].filter((id) => visible.has(id)))
  if (pruned.size !== selectedIds.value.size) {
    selectedIds.value = pruned
  }
})

function toggleRowSelection(requestId: string) {
  const next = new Set(selectedIds.value)
  if (next.has(requestId)) {
    next.delete(requestId)
  } else {
    next.add(requestId)
  }
  selectedIds.value = next
}

function clearSelection() {
  selectedIds.value = new Set()
}

function toggleSelectAll() {
  selectedIds.value = allRowsSelected.value
    ? new Set()
    : new Set(rows.value.map((request) => request.id!))
}

// COMP-494: each bulk button is disabled unless at least one SELECTED row is
// legal for that action — selection itself stays unrestricted (every row is
// selectable), the legality gate moves to the action bar instead of the row
// checkbox. Mirrors the same predicates the row menu already gates its own
// per-row actions with.
const selectedRequests = computed(() =>
  rows.value.filter((request) => selectedIds.value.has(request.id!)),
)
const canSendBulkReminder = computed(() => selectedRequests.value.some(isReminderEligible))
const canBulkArchive = computed(() => selectedRequests.value.some(isArchivable))
const canBulkDelete = computed(() => selectedRequests.value.some(isDeletable))

const bulkReminderResults = ref<BulkResult[] | null>(null)
const bulkArchiveResults = ref<BulkResult[] | null>(null)
const bulkDeleteResults = ref<BulkResult[] | null>(null)
const bulkInFlight = ref(false)
const bulkDeleteModalOpen = ref(false)

async function runBulkSelection(action: (ids: string[]) => Promise<BulkResult[]>): Promise<BulkResult[]> {
  // Derived from `selectedRequests` (visible rows ∩ selectedIds), not
  // `selectedIds` directly (COMP-515): the COMP-495 pruning watcher runs on
  // `visibleRequestIds` and is not guaranteed to have flushed before this
  // click handler does, so `selectedIds` alone could still name a row that
  // has already left the visible set. `selectedRequests` is the same gate
  // scope the three canBulk* computeds above already use, so the buttons'
  // legality and the ids actually submitted can never diverge.
  const ids = selectedRequests.value.map((request) => request.id!)
  bulkInFlight.value = true
  try {
    return await action(ids)
  } finally {
    bulkInFlight.value = false
    selectedIds.value = new Set()
  }
}

async function sendBulkReminder() {
  if (selectedIds.value.size === 0) return
  bulkArchiveResults.value = null
  bulkDeleteResults.value = null
  bulkReminderResults.value = await runBulkSelection((ids) => requests.sendReminderBulk(ids))
}

async function bulkArchive() {
  if (selectedIds.value.size === 0) return
  bulkReminderResults.value = null
  bulkDeleteResults.value = null
  bulkArchiveResults.value = await runBulkSelection((ids) => requests.archiveBulk(ids))
}

// COMP-417: bulk Delete is confirmed separately from bulk Archive, worded as
// permanent — exactly like the single-row modal's own delete/archive split.
function openBulkDeleteModal() {
  if (selectedIds.value.size === 0) return
  bulkDeleteModalOpen.value = true
}

async function confirmBulkDelete() {
  bulkDeleteModalOpen.value = false
  bulkReminderResults.value = null
  bulkArchiveResults.value = null
  bulkDeleteResults.value = await runBulkSelection((ids) => requests.deleteBulk(ids))
}
</script>

<template>
  <div class="px-[40px] py-[36px]">
    <div class="mb-[22px] flex items-start justify-between">
      <div>
        <h1 class="text-[26px] font-bold tracking-[-0.02em]">{{ t('requests.title') }}</h1>
        <p data-testid="requests-lead" class="mt-[4px] text-[14px] text-ink-secondary">
          {{ t('requests.lead') }}
          <button
            type="button"
            data-testid="status-guide-open"
            class="cursor-pointer font-semibold text-accent"
            @click="guideOpen = true"
          >
            {{ t('requests.statusGuideButton') }}
          </button>
        </p>
        <QueueLoadError class="mt-3" />
      </div>
      <RouterLink
        to="/admin/requests/new"
        data-testid="new-request"
        class="flex h-10 items-center gap-[7px] rounded-control bg-accent px-[18px] text-[14px] font-semibold text-white"
      >
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true">
          <path d="M12 5v14M5 12h14" />
        </svg>
        {{ t('requests.newRequest') }}
      </RouterLink>
    </div>

    <div class="mb-[22px] grid grid-cols-4 gap-4" data-testid="kpi-tiles">
      <div
        v-for="kpi in kpis"
        :key="kpi.key"
        :data-testid="`kpi-tile-${kpi.key}`"
        class="flex flex-col gap-[6px] rounded-card border border-line bg-white px-5 py-4"
      >
        <span class="text-[12.5px] text-ink-secondary">{{ t(`requests.kpi.${kpi.key}`) }}</span>
        <span data-testid="kpi-value" class="text-[24px] font-bold tracking-[-0.02em]">{{
          requests.loaded ? kpi.count : '–'
        }}</span>
      </div>
    </div>

    <div class="mb-[18px] flex items-end justify-between gap-4 border-b border-line-strong/60">
      <div class="flex gap-[6px]" role="tablist">
        <button
          v-for="tab in TAB_KEYS"
          :key="tab"
          role="tab"
          :data-testid="`tab-${tab}`"
          :aria-selected="activeTab === tab"
          class="-mb-px mr-[14px] cursor-pointer border-b-2 px-1 py-[9px] text-[13.5px] last:mr-0"
          :class="
            activeTab === tab
              ? 'border-accent font-semibold text-ink'
              : 'border-transparent font-medium text-ink-secondary hover:text-ink'
          "
          @click="selectTab(tab)"
        >
          {{ t(`requests.tabs.${tab}`) }}
          <span
            v-if="requests.loaded"
            :data-testid="`tab-count-${tab}`"
            :class="searchText.trim() !== '' ? 'font-bold text-accent' : 'font-normal text-ink-faint'"
            >{{ tabCount(tab) }}</span
          >
        </button>
      </div>

      <!-- Search, scoped to the active tab's rows only. There is deliberately
           no status filter: the tabs already partition by lifecycle stage. -->
      <div class="flex items-center gap-[10px] pb-[6px]">
        <div class="relative h-[38px] w-[200px]">
          <svg
            class="pointer-events-none absolute left-[12px] top-1/2 h-[14px] w-[14px] -translate-y-1/2 text-ink-muted"
            viewBox="0 0 16 16"
            fill="none"
            stroke="currentColor"
            stroke-width="1.5"
            aria-hidden="true"
          >
            <circle cx="7" cy="7" r="5" />
            <path d="M11 11l3.5 3.5" stroke-linecap="round" />
          </svg>
          <input
            v-model="searchText"
            type="search"
            data-testid="search-input"
            :placeholder="t('requests.filter.searchPlaceholder')"
            :aria-label="t('requests.filter.searchLabel')"
            class="h-[38px] w-full rounded-tile border border-line-strong pl-[34px] pr-3 text-[13px]"
          />
        </div>
      </div>
    </div>

    <p
      v-if="importNotice"
      data-testid="import-filter-notice"
      class="mb-3 flex items-center gap-3 rounded-control border border-line bg-white px-3 py-2.5 text-label text-ink-secondary"
    >
      <span>{{
        importNotice === 'loading'
          ? t('requests.importFilter.loading')
          : importNotice === 'filtered'
            ? t('requests.importFilter.showing', { count: importedRequests?.length ?? 0 }, importedRequests?.length ?? 0)
            : t('requests.importFilter.unknown')
      }}</span>
      <button
        type="button"
        data-testid="import-filter-clear"
        class="cursor-pointer font-semibold text-accent"
        @click="showAllRequests"
      >
        {{ t('requests.importFilter.showAll') }}
      </button>
    </p>

    <p
      v-if="actionError"
      data-testid="row-action-error"
      class="mb-3 rounded-control border border-status-rejected/30 bg-status-rejected-soft px-[13px] py-[10px] text-[12.5px] font-medium text-status-rejected"
      role="alert"
    >
      {{ actionError }}
    </p>

    <!-- COMP-415/417: per-row success/failure from the last bulk action. -->
    <ul
      v-if="bulkReminderResults"
      data-testid="bulk-reminder-results"
      class="mb-3 flex flex-col gap-1 text-[12.5px]"
    >
      <li
        v-for="result in bulkReminderResults"
        :key="result.requestId"
        :data-testid="`bulk-reminder-result-${result.requestId}`"
        :class="result.ok ? 'text-status-approved' : 'text-status-rejected'"
      >
        {{ result.ok ? t('requests.bulk.rowSuccess') : t('requests.bulk.rowFailure', { error: errorMessage(t, te, result.error) }) }}
      </li>
    </ul>
    <ul
      v-if="bulkArchiveResults"
      data-testid="bulk-archive-results"
      class="mb-3 flex flex-col gap-1 text-[12.5px]"
    >
      <li
        v-for="result in bulkArchiveResults"
        :key="result.requestId"
        :data-testid="`bulk-archive-result-${result.requestId}`"
        :class="result.ok ? 'text-status-approved' : 'text-status-rejected'"
      >
        {{ result.ok ? t('requests.bulk.rowArchived') : t('requests.bulk.rowFailure', { error: errorMessage(t, te, result.error) }) }}
      </li>
    </ul>
    <ul
      v-if="bulkDeleteResults"
      data-testid="bulk-delete-results"
      class="mb-3 flex flex-col gap-1 text-[12.5px]"
    >
      <li
        v-for="result in bulkDeleteResults"
        :key="result.requestId"
        :data-testid="`bulk-delete-result-${result.requestId}`"
        :class="result.ok ? 'text-status-approved' : 'text-status-rejected'"
      >
        {{ result.ok ? t('requests.bulk.rowDeleted') : t('requests.bulk.rowFailure', { error: errorMessage(t, te, result.error) }) }}
      </li>
    </ul>

    <div
      data-testid="applications-table"
      class="rounded-card border border-line bg-white"
      role="table"
    >
      <div
        role="row"
        class="grid grid-cols-[24px_1.8fr_1fr_1.1fr_1fr_1fr_1.1fr_40px] items-center gap-3 rounded-t-card border-b border-line bg-canvas px-5 py-3 font-mono text-mono-table-header font-medium uppercase tracking-mono-sm text-ink-muted"
      >
        <span role="columnheader" class="contents">
          <Checkbox
            data-testid="select-all-rows"
            :model-value="allRowsSelected"
            :indeterminate="someRowsSelected"
            :disabled="rows.length === 0"
            @update:model-value="toggleSelectAll"
          />
        </span>
        <div
          v-for="key in SORT_KEYS"
          :key="key"
          role="columnheader"
          :data-testid="`column-header-${key}`"
          :aria-sort="ariaSort(key)"
          class="text-left"
          @click="toggleSort(key)"
        >
          <button type="button" class="cursor-pointer text-left uppercase tracking-[0.06em]">
            {{ t(`requests.columns.${key}`) }}
            <span
              v-if="sortState?.key === key"
              :data-testid="`sort-indicator-${key}`"
              aria-hidden="true"
              >{{ sortState.direction === 'asc' ? '↑' : '↓' }}</span
            >
            <span v-if="sortState?.key === key" class="sr-only">{{
              t(sortState.direction === 'asc' ? 'requests.sort.ascending' : 'requests.sort.descending')
            }}</span>
          </button>
        </div>
        <span role="columnheader" class="sr-only">{{ t('requests.rowMenu.trigger') }}</span>
      </div>
      <p
        v-if="queueLoading && rows.length === 0"
        data-testid="queue-loading"
        role="presentation"
        class="px-5 py-6 text-center text-body-sm text-ink-muted"
      >
        {{ t('requests.loadingState') }}
      </p>
      <p
        v-else-if="emptyStateKey"
        data-testid="empty-state"
        role="presentation"
        class="px-5 py-6 text-center text-body-sm text-ink-muted"
      >
        {{ t(`requests.emptyState.${emptyStateKey}`) }}
      </p>
      <div
        v-for="request in rows"
        :key="request.id"
        role="row"
        tabindex="0"
        data-testid="request-list-row"
        class="relative grid grid-cols-[24px_1.8fr_1fr_1.1fr_1fr_1fr_1.1fr_40px] items-center gap-3 border-b border-line-soft px-5 py-4 last:rounded-b-card last:border-b-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-inset"
        :class="selectedIds.has(request.id!) ? 'bg-accent-soft' : 'hover:bg-canvas focus-visible:bg-canvas'"
      >
        <span role="cell" class="contents">
          <Checkbox
            data-testid="row-select"
            :data-request-id="request.id"
            :model-value="selectedIds.has(request.id!)"
            @update:model-value="toggleRowSelection(request.id!)"
          />
        </span>
        <span role="cell" class="contents">
          <RouterLink
            :to="`/admin/requests/${request.id}`"
            data-testid="request-row"
            class="col-span-6 grid grid-cols-[1.8fr_1fr_1.1fr_1fr_1fr_1.1fr] items-center gap-3"
          >
            <span class="flex min-w-0 items-center gap-[6px]">
              <span
                data-testid="request-name"
                class="min-w-0 truncate text-[14px] font-semibold"
                :title="request.legalName"
                >{{ request.legalName }}</span
              >
              <RequestMarkers
                data-testid="request-markers"
                class="shrink-0"
                :overdue="isOverdue(request, now(), settings.overdueThresholdDaysFor(request.status))"
                :overdue-threshold-days="settings.overdueThresholdDaysFor(request.status)"
                :flagged-reason="request.flaggedReason"
                :is-new="isNew(request)"
              />
            </span>
            <span class="text-[13.5px] text-ink-secondary">{{ countryName(request) }}</span>
            <span data-testid="request-ref" class="font-mono text-[12px] text-ink-secondary">{{
              shortRef(request.id)
            }}</span>
            <span data-testid="request-status-cell" class="whitespace-nowrap">
              <StatusChip v-if="request.status" :status="request.status" />
            </span>
            <span data-testid="request-created" class="text-[13px] text-ink-muted">{{
              created(request) ? formatDate(created(request)!, locale) : ''
            }}</span>
            <span
              class="text-[13px]"
              :class="isRecent(request) ? 'font-medium text-ink' : 'text-ink-muted'"
              :title="lastActivity(request) ? formatDate(lastActivity(request)!, locale) : undefined"
              >{{ activityTime(lastActivity(request)) }}</span
            >
          </RouterLink>
        </span>
        <div role="cell" class="flex justify-end">
          <MoreActionsMenu
            variant="queue-row"
            :label="t('requests.rowMenu.trigger')"
            trigger-testid="row-menu-trigger"
            menu-testid="row-menu"
          >
            <MoreActionsItem :to="`/admin/requests/${request.id}`" data-testid="row-menu-view">
              {{ t('requests.rowMenu.view') }}
            </MoreActionsItem>
            <MoreActionsItem
              v-if="isArchivable(request)"
              data-testid="row-menu-archive"
              @select="openModal(request, 'archive')"
            >
              {{ t('requests.rowMenu.archive') }}
            </MoreActionsItem>
            <MoreActionsItem
              v-if="isDeletable(request)"
              data-testid="row-menu-delete"
              tone="destructive"
              @select="openModal(request, 'delete')"
            >
              {{ t('requests.rowMenu.delete') }}
            </MoreActionsItem>
            <MoreActionsItem
              v-if="isReminderEligible(request)"
              data-testid="row-menu-remind"
              @select="openModal(request, 'remind')"
            >
              {{ t('requests.rowMenu.remind') }}
            </MoreActionsItem>
            <MoreActionsItem
              v-if="isSendBackEligible(request)"
              data-testid="row-menu-send-back"
              @select="openModal(request, 'sendBack')"
            >
              {{ t('requests.rowMenu.sendBack') }}
            </MoreActionsItem>
            <MoreActionsItem v-if="!request.flaggedAt" data-testid="row-menu-flag" @select="openModal(request, 'flag')">
              {{ t('requests.rowMenu.flag') }}
            </MoreActionsItem>
            <MoreActionsItem v-else data-testid="row-menu-unflag" @select="openModal(request, 'unflag')">
              {{ t('requests.rowMenu.unflag') }}
            </MoreActionsItem>
          </MoreActionsMenu>
        </div>
      </div>
    </div>
    <p class="mx-[2px] mt-3 text-[12px] text-ink-muted">{{ t('requests.footnote') }}</p>

    <!-- The bulk toolbar: a dark pill that sticks to the bottom of the content pane (this view's own scroll
         container) and centres on it, because it sits in the view's flow rather than being fixed to the
         viewport or teleported to <body>. It follows the table in the page flow, so it floats over the
         rows it acts on while the table is in view. -->
    <div
      v-if="selectedIds.size > 0"
      data-testid="bulk-action-bar"
      class="sticky bottom-[26px] z-[25] mx-auto mt-6 flex w-fit items-center gap-[6px] rounded-card bg-sidebar py-2 pl-[18px] pr-[10px] shadow-[0_18px_40px_-12px_rgba(0,0,0,0.5)]"
    >
      <span
        data-testid="bulk-selection-count"
        class="mr-2 whitespace-nowrap text-[13px] font-medium text-sidebar-ink-active"
        >{{ t('requests.bulk.selected', { count: selectedIds.size, total: rows.length }) }}</span
      >
      <button
        type="button"
        data-testid="bulk-send-reminder"
        class="inline-flex h-9 cursor-pointer items-center gap-[7px] rounded-icon px-[14px] text-[13px] font-medium disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:bg-transparent text-sidebar-ink-active hover:bg-sidebar-raised"
        :disabled="bulkInFlight || !canSendBulkReminder"
        :title="!canSendBulkReminder ? t('requests.bulk.reminderIneligible') : undefined"
        :aria-describedby="!canSendBulkReminder ? 'bulk-send-reminder-hint' : undefined"
        @click="sendBulkReminder"
      >
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
          <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
          <path d="M13.73 21a2 2 0 0 1-3.46 0" />
        </svg>
        {{ t('requests.bulk.sendReminder') }}
      </button>
      <span v-if="!canSendBulkReminder" id="bulk-send-reminder-hint" class="sr-only">{{
        t('requests.bulk.reminderIneligible')
      }}</span>
      <button
        type="button"
        data-testid="bulk-archive"
        class="inline-flex h-9 cursor-pointer items-center gap-[7px] rounded-icon px-[14px] text-[13px] font-medium disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:bg-transparent text-sidebar-ink-active hover:bg-sidebar-raised"
        :disabled="bulkInFlight || !canBulkArchive"
        :title="!canBulkArchive ? t('requests.bulk.archiveIneligible') : undefined"
        :aria-describedby="!canBulkArchive ? 'bulk-archive-hint' : undefined"
        @click="bulkArchive"
      >
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
          <path d="M21 8v13H3V8M1 3h22v5H1zM10 12h4" />
        </svg>
        {{ t('requests.bulk.archive') }}
      </button>
      <span v-if="!canBulkArchive" id="bulk-archive-hint" class="sr-only">{{
        t('requests.bulk.archiveIneligible')
      }}</span>
      <button
        type="button"
        data-testid="bulk-delete"
        class="inline-flex h-9 cursor-pointer items-center gap-[7px] rounded-icon px-[14px] text-[13px] font-medium disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:bg-transparent text-danger-on-dark hover:bg-danger-on-dark-soft"
        :disabled="bulkInFlight || !canBulkDelete"
        :title="!canBulkDelete ? t('requests.bulk.deleteIneligible') : undefined"
        :aria-describedby="!canBulkDelete ? 'bulk-delete-hint' : undefined"
        @click="openBulkDeleteModal"
      >
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true">
          <path d="M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6" />
        </svg>
        {{ t('requests.bulk.delete') }}
      </button>
      <span v-if="!canBulkDelete" id="bulk-delete-hint" class="sr-only">{{
        t('requests.bulk.deleteIneligible')
      }}</span>
      <div class="mx-[2px] h-[22px] w-px bg-sidebar-raised" aria-hidden="true"></div>
      <button
        type="button"
        data-testid="bulk-clear-selection"
        class="flex h-[34px] w-[34px] cursor-pointer items-center justify-center rounded-icon text-sidebar-ink hover:bg-sidebar-raised"
        :aria-label="t('requests.bulk.clearSelection')"
        :title="t('requests.bulk.clearSelection')"
        @click="clearSelection"
      >
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" aria-hidden="true">
          <path d="M18 6 6 18M6 6l12 12" />
        </svg>
      </button>
    </div>

    <!-- Archive/delete confirm — delete's is worded as irreversible
         (shared with details.modal.* so the wording matches the detail screen).
         PrimeVue Dialog owns the modal-dialog contract (focus trap, Escape,
         mask-click and focus restore); this component only toggles `visible`. -->
    <Dialog
      :visible="!!modal"
      modal
      dismissable-mask
      append-to="self"
      :draggable="false"
      :show-header="false"
      data-testid="row-action-modal"
      :pt="{ mask: { 'data-testid': 'row-action-modal-mask' } }"
      class="w-full max-w-[420px] rounded-modal p-[30px] shadow-2xl"
      @update:visible="(value: boolean) => { if (!value) modal = null }"
    >
      <div v-if="modal">
        <div
          data-testid="row-modal-icon-well"
          class="mb-4 flex h-11 w-11 items-center justify-center rounded-full"
          :class="modal.decision === 'delete' ? 'bg-status-rejected-soft' : 'bg-line-soft'"
          aria-hidden="true"
        >
          <svg
            v-if="modal.decision === 'delete'"
            width="20"
            height="20"
            viewBox="0 0 24 24"
            fill="none"
            class="stroke-status-rejected"
            stroke-width="2"
          >
            <path d="M3 6h18M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2m3 0-1 14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2L4 6" />
          </svg>
          <svg
            v-else
            width="20"
            height="20"
            viewBox="0 0 24 24"
            fill="none"
            class="stroke-ink-secondary"
            stroke-width="2"
          >
            <path d="M12 9v4M12 17h.01" />
            <circle cx="12" cy="12" r="9" />
          </svg>
        </div>
        <h2 class="mb-2 text-[19px] font-bold tracking-[-0.01em]">
          {{ t(`details.modal.${modal.decision}.title`) }}
        </h2>
        <p class="mb-6 text-[14px] leading-relaxed text-ink-secondary">
          {{ t(`details.modal.${modal.decision}.text`, { name: modal.request.legalName }) }}
        </p>
        <label
          v-if="showsNote"
          class="mb-6 flex flex-col gap-[6px] text-[12.5px] font-medium"
        >
          <span
            >{{ t('details.modal.noteLabel') }}
            <span
              v-if="noteRequired"
              data-testid="row-modal-note-required"
              class="text-status-rejected"
              aria-hidden="true"
              >*</span
            ></span
          >
          <textarea
            v-model="noteText"
            data-testid="row-modal-reason"
            rows="3"
            class="rounded-control border border-line-strong p-3 text-[14px] font-normal"
            :placeholder="t('details.modal.notePlaceholder')"
          ></textarea>
        </label>
        <div class="flex justify-end gap-[10px]">
          <button
            data-testid="row-modal-cancel"
            class="h-[42px] cursor-pointer rounded-control border border-line-strong bg-white px-[18px] text-[14px] font-medium"
            @click="modal = null"
          >
            {{ t('details.modal.cancel') }}
          </button>
          <button
            data-testid="row-modal-confirm"
            class="h-[42px] cursor-pointer rounded-control px-5 text-[14px] font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
            :class="modal.decision === 'delete' ? 'bg-status-rejected' : 'bg-accent'"
            :disabled="confirmDisabled"
            @click="confirmModal"
          >
            {{ t(`details.modal.${modal.decision}.confirm`) }}
          </button>
        </div>
      </div>
    </Dialog>

    <!-- COMP-417: bulk Delete's own confirm, worded as permanent — kept
         separate from bulk Archive, exactly like the single-row modal. -->
    <Dialog
      :visible="bulkDeleteModalOpen"
      modal
      dismissable-mask
      append-to="self"
      :draggable="false"
      :show-header="false"
      data-testid="bulk-delete-modal"
      :pt="{ mask: { 'data-testid': 'bulk-delete-modal-mask' } }"
      class="w-full max-w-[420px] rounded-modal p-[30px] shadow-2xl"
      @update:visible="(value: boolean) => { if (!value) bulkDeleteModalOpen = false }"
    >
      <div v-if="bulkDeleteModalOpen">
        <h2 class="mb-2 text-[19px] font-bold tracking-[-0.01em]">
          {{ t('requests.bulk.deleteModalTitle', { count: selectedIds.size }) }}
        </h2>
        <p class="mb-6 text-[14px] leading-relaxed text-ink-secondary">
          {{ t('requests.bulk.deleteModalText') }}
        </p>
        <div class="flex justify-end gap-[10px]">
          <button
            data-testid="bulk-delete-modal-cancel"
            class="h-[42px] cursor-pointer rounded-control border border-line-strong bg-white px-[18px] text-[14px] font-medium"
            @click="bulkDeleteModalOpen = false"
          >
            {{ t('details.modal.cancel') }}
          </button>
          <button
            data-testid="bulk-delete-modal-confirm"
            class="h-[42px] cursor-pointer rounded-control bg-status-rejected px-5 text-[14px] font-semibold text-white"
            @click="confirmBulkDelete"
          >
            {{ t('requests.bulk.deleteModalConfirm') }}
          </button>
        </div>
      </div>
    </Dialog>

    <StatusGuidePanel :open="guideOpen" @close="guideOpen = false" />
    <Toast />
  </div>
</template>
