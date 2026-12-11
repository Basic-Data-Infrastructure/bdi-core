<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'

import EmptyStateCard from '@/components/EmptyStateCard.vue'
import ServiceUnavailable from '@/components/ServiceUnavailable.vue'
import StatusChip from '@/components/StatusChip.vue'
import SystemActivityDialog from '@/components/SystemActivityDialog.vue'
import { onboardingDataSource } from '@/data'
import type { System } from '@/data'
import { formatDate } from '@/lib/format'
import { systemStatus, type SystemStatus } from '@/lib/systemPresentation'

/**
 * "Admin > Systems": every system in the register and the participant it may act for, with its relationship
 * type, status and validity (GET /v1/systems without participantId). A system is an own system, acting only for
 * the participant that operates it; its validity runs from registration until its archive, and each row opens the
 * system's audit trail as the history behind that authority.
 *
 * Each system carries its participant's name and its status; the participant filter offers the participants that
 * operate a listed system. Filtering is client-side over one unpaged read; archived systems are hidden until the
 * status filter asks for them. Rows are ordered by participant name, then system name.
 */
type LoadStatus = 'loading' | 'ready' | 'error'
type StatusFilter = 'current' | 'all' | Lowercase<SystemStatus>

const STATUS_FILTERS: StatusFilter[] = ['current', 'active', 'suspended', 'archived', 'all']

const { t, locale } = useI18n()
const loadStatus = ref<LoadStatus>('loading')
const systems = ref<System[]>([])
const participantFilter = ref('')
const statusFilter = ref<StatusFilter>('current')
const activitySystem = ref<System | undefined>()

async function load() {
  loadStatus.value = 'loading'
  try {
    systems.value = await onboardingDataSource.listAllSystems()
    loadStatus.value = 'ready'
  } catch {
    loadStatus.value = 'error'
  }
}

onMounted(load)

function participantName(system: System): string {
  return system.participantName ?? ''
}

/** The participants that operate a listed system, alphabetically: the participant filter's choices. */
const participantOptions = computed(() => {
  const byId = new Map(systems.value.map((system) => [system.participantId, participantName(system)]))
  return [...byId]
    .map(([participantId, legalName]) => ({ participantId, legalName: legalName || (participantId ?? '') }))
    .sort((a, b) => a.legalName.localeCompare(b.legalName, locale.value))
})

function matchesStatus(system: System): boolean {
  const current = systemStatus(system)
  if (statusFilter.value === 'all') return true
  if (statusFilter.value === 'current') return current !== 'Archived'
  return current.toLowerCase() === statusFilter.value
}

const visibleSystems = computed(() =>
  systems.value
    .filter((system) => participantFilter.value === '' || system.participantId === participantFilter.value)
    .filter(matchesStatus)
    .sort(
      (a, b) =>
        participantName(a).localeCompare(participantName(b), locale.value) ||
        (a.name ?? '').localeCompare(b.name ?? '', locale.value),
    ),
)

function relationshipLabel(system: System): string {
  return system.relationshipType ? t(`systemsList.relationshipTypes.${system.relationshipType}`) : ''
}

function dateOrDash(iso: string | undefined): string {
  return iso ? formatDate(iso, locale.value) : '—'
}

const GRID = 'grid grid-cols-[1.6fr_1.6fr_1fr_1fr_1fr_1fr_auto] items-center gap-3'
</script>

<template>
  <div class="px-[40px] py-[36px]">
    <!-- A failed load shows the card alone: its own h1 is the page's one heading. -->
    <ServiceUnavailable v-if="loadStatus === 'error'" @retry="load" />

    <template v-else>
      <h1 class="text-[26px] font-bold tracking-[-0.02em]">{{ t('systemsList.title') }}</h1>
      <p class="mt-[4px] mb-[22px] max-w-[80ch] text-[14px] text-ink-secondary">{{ t('systemsList.lead') }}</p>
    </template>

    <template v-if="loadStatus === 'ready'">
      <div class="mb-[16px] flex flex-wrap gap-4">
        <label class="flex flex-col gap-1 text-[12.5px] font-medium text-ink">
          {{ t('systemsList.filters.participantLabel') }}
          <select
            v-model="participantFilter"
            data-testid="systems-participant-filter"
            class="h-[38px] min-w-[240px] rounded-control border border-line-strong bg-white px-3 text-[13.5px]"
          >
            <option value="">{{ t('systemsList.filters.allParticipants') }}</option>
            <option v-for="participant in participantOptions" :key="participant.participantId" :value="participant.participantId">
              {{ participant.legalName }}
            </option>
          </select>
        </label>
        <label class="flex flex-col gap-1 text-[12.5px] font-medium text-ink">
          {{ t('systemsList.filters.statusLabel') }}
          <select
            v-model="statusFilter"
            data-testid="systems-status-filter"
            class="h-[38px] min-w-[200px] rounded-control border border-line-strong bg-white px-3 text-[13.5px]"
          >
            <option v-for="filter in STATUS_FILTERS" :key="filter" :value="filter">
              {{ t(`systemsList.filters.status.${filter}`) }}
            </option>
          </select>
        </label>
      </div>

      <div v-if="visibleSystems.length > 0" role="table" class="overflow-hidden rounded-card border border-line bg-white">
        <div
          role="row"
          :class="GRID"
          class="border-b border-line-strong/60 px-5 py-3 font-mono text-[10.5px] font-medium uppercase tracking-[0.06em] text-ink-secondary"
        >
          <span role="columnheader">{{ t('systemsList.columns.system') }}</span>
          <span role="columnheader">{{ t('systemsList.columns.participant') }}</span>
          <span role="columnheader">{{ t('systemsList.columns.type') }}</span>
          <span role="columnheader">{{ t('systemsList.columns.status') }}</span>
          <span role="columnheader">{{ t('systemsList.columns.validFrom') }}</span>
          <span role="columnheader">{{ t('systemsList.columns.validUntil') }}</span>
          <span role="columnheader" class="sr-only">{{ t('systemsList.columns.activity') }}</span>
        </div>
        <div
          v-for="system in visibleSystems"
          :key="system.id"
          role="row"
          data-testid="system-row"
          :data-system-id="system.id"
          :class="GRID"
          class="border-b border-line-soft px-5 py-4 last:border-b-0"
        >
          <span role="cell" class="flex flex-col">
            <span data-testid="system-row-name" class="text-[14px] font-semibold">{{ system.name }}</span>
            <span class="font-mono text-[11px] text-ink-muted">{{ system.clientId }}</span>
          </span>
          <span role="cell" data-testid="system-row-participant" class="text-[13.5px]">
            <RouterLink
              :to="{ name: 'admin-participant-detail', params: { participantId: system.participantId } }"
              class="text-ink underline-offset-2 hover:underline"
            >
              <template v-if="participantName(system)">{{ participantName(system) }}</template>
              <!-- A participant with no legal name recorded yet is shown by its id. -->
              <span v-else class="font-mono text-[11px] text-ink-muted">{{ system.participantId }}</span>
            </RouterLink>
          </span>
          <span role="cell" data-testid="system-row-type" class="text-[13px] text-ink-secondary">{{
            relationshipLabel(system)
          }}</span>
          <span role="cell" data-testid="system-row-status"><StatusChip :status="systemStatus(system)" /></span>
          <span role="cell" data-testid="system-row-valid-from" class="text-[13px] text-ink-secondary">{{
            dateOrDash(system.validFrom)
          }}</span>
          <span role="cell" data-testid="system-row-valid-until" class="text-[13px] text-ink-secondary">{{
            dateOrDash(system.validUntil)
          }}</span>
          <span role="cell">
            <button
              type="button"
              data-testid="system-row-activity"
              class="h-[32px] cursor-pointer rounded-control border border-line px-3 text-[12.5px] font-medium text-ink-secondary hover:text-ink"
              @click="activitySystem = system"
            >
              {{ t('systemActivity.open') }}
            </button>
          </span>
        </div>
      </div>

      <EmptyStateCard v-else data-testid="empty-state" :heading="t('systemsList.emptyTitle')" :body="t('systemsList.emptyState')">
        <template #icon>
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
            <rect x="3" y="4" width="18" height="12" rx="2" />
            <path d="M8 20h8M12 16v4" />
          </svg>
        </template>
      </EmptyStateCard>
    </template>

    <SystemActivityDialog :system="activitySystem" @close="activitySystem = undefined" />
  </div>
</template>
