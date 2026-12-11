<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import EmptyStateCard from '@/components/EmptyStateCard.vue'
import ServiceUnavailable from '@/components/ServiceUnavailable.vue'
import StatusChip from '@/components/StatusChip.vue'
import { onboardingDataSource } from '@/data'
import type { ParticipantSummary } from '@/data'
import { formatDate, regionName } from '@/lib/format'

/**
 * A read-only "Admin > Participants" list (COMP-598, four columns since
 * COMP-953): organisation, location, status and registered-since per row,
 * each navigating to the admin-facing Participant detail screen (COMP-939)
 * for that participant. Backed by GET /v1/participants
 * (listAllParticipants), the register-wide admin listing — NOT the same
 * caller-scoped `/mine` endpoint {@link useParticipantsStore} reads for the
 * nav bypass and participant guard.
 *
 * No sorting/filtering/search: rows render in the server's own order (oldest
 * `createdAt` first), matching what the endpoint promises.
 *
 * A load failure renders the shared ServiceUnavailable with a working Retry
 * (2026-09-21 drops, error pattern A: nothing on the screen loaded at all). The
 * queue screens keep their own inline QueueLoadError, which is a different case:
 * the queue store keeps showing its last rows beneath the banner.
 */
type LoadStatus = 'loading' | 'ready' | 'error'

const { t, locale } = useI18n()
const router = useRouter()
const status = ref<LoadStatus>('loading')
const participants = ref<ParticipantSummary[]>([])

async function load() {
  status.value = 'loading'
  try {
    participants.value = await onboardingDataSource.listAllParticipants()
    status.value = 'ready'
  } catch {
    status.value = 'error'
  }
}

onMounted(load)

function openDetail(participantId: string): void {
  router.push({ name: 'admin-participant-detail', params: { participantId } })
}

/** "City, Country" per the 2026-08-31 admin-portal drop; blank pieces are dropped rather than left as a stray comma. */
function location(participant: ParticipantSummary): string {
  const country = participant.countryCode ? regionName(participant.countryCode, locale.value) : ''
  return [participant.city, country].filter(Boolean).join(', ')
}
</script>

<template>
  <div class="px-[40px] py-[36px]">
    <!-- A failed load shows the card alone: its own h1 is the page's one heading. -->
    <ServiceUnavailable v-if="status === 'error'" @retry="load" />

    <template v-else>
      <h1 class="text-[26px] font-bold tracking-[-0.02em]">{{ t('participantsList.title') }}</h1>
      <p class="mt-[4px] mb-[22px] text-[14px] text-ink-secondary">{{ t('participantsList.lead') }}</p>
    </template>

    <div v-if="status === 'ready' && participants.length > 0" class="overflow-hidden rounded-card border border-line bg-white">
      <div
        role="row"
        class="grid grid-cols-[2fr_1.2fr_1fr_1fr] gap-3 border-b border-line-strong/60 px-5 py-3 font-mono text-[10.5px] font-medium uppercase tracking-[0.06em] text-ink-secondary"
      >
        <span role="columnheader">{{ t('participantsList.columns.organisation') }}</span>
        <span role="columnheader">{{ t('participantsList.columns.location') }}</span>
        <span role="columnheader">{{ t('participantsList.columns.status') }}</span>
        <span role="columnheader">{{ t('participantsList.columns.registeredSince') }}</span>
      </div>
      <button
        v-for="participant in participants"
        :key="participant.participantId"
        type="button"
        data-testid="participant-row"
        class="grid w-full grid-cols-[2fr_1.2fr_1fr_1fr] items-center gap-3 border-b border-line-soft px-5 py-4 text-left last:border-b-0 hover:bg-canvas"
        :class="participant.status === 'Suspended' ? 'bg-[#fffdf8]' : ''"
        @click="openDetail(participant.participantId!)"
      >
        <span class="text-[14px] font-semibold">{{ participant.legalName }}</span>
        <span data-testid="participant-location" class="text-[13.5px] text-ink-secondary">{{
          location(participant)
        }}</span>
        <span v-if="participant.status">
          <StatusChip :status="participant.status" data-testid="participant-status-chip" />
        </span>
        <span
          v-if="participant.createdAt"
          data-testid="participant-registered-since"
          class="text-[13px] text-ink-secondary"
          >{{ formatDate(participant.createdAt, locale) }}</span
        >
      </button>
    </div>

    <EmptyStateCard
      v-else-if="status === 'ready'"
      data-testid="empty-state"
      :heading="t('participantsList.emptyTitle')"
      :body="t('participantsList.emptyState')"
    >
      <template #icon>
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
          <path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2" />
          <circle cx="9" cy="7" r="4" />
          <path d="M23 21v-2a4 4 0 0 0-3-3.87" />
        </svg>
      </template>
    </EmptyStateCard>
  </div>
</template>
