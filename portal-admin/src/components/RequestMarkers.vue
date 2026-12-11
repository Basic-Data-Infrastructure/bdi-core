<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import { DEFAULT_OVERDUE_THRESHOLD_DAYS } from '@/stores/settings'

/**
 * Zero-or-more small tinted marker icons that accompany the status pill
 * without replacing it: after the organisation name in the admin queue,
 * and beside the chip in the request detail header. It is the one component
 * every marker lands in, so a new marker (Flagged reason, Newly added)
 * coexists with Overdue by construction rather than by each caller wiring
 * its own icon.
 */
const props = defineProps<{
  /** DELTA-2026086 §3: GUI-computed, live-request-only, clears on next activity. */
  overdue: boolean
  /**
   * The backend-owned Overdue threshold in days (COMP-580), for the tooltip
   * text only — the marker's own eligibility is already decided by `overdue`.
   * Defaults to the backend's own default so a caller mid-fetch still renders
   * a sane tooltip rather than "over undefined days".
   */
  overdueThresholdDays?: number
  /** DELTA-2026086 §3: persisted by an admin (COMP-413); undefined/blank renders nothing. */
  flaggedReason?: string
  /** COMP-526: GUI-computed, `isNew` from requestMarkers.ts; nothing persisted, clears on any activity. */
  isNew?: boolean
}>()

const { t } = useI18n()

const overdueDays = computed(() => props.overdueThresholdDays ?? DEFAULT_OVERDUE_THRESHOLD_DAYS)
</script>

<template>
  <span class="inline-flex items-center gap-[4px]">
    <span
      v-if="overdue"
      data-testid="marker-overdue"
      tabindex="0"
      :title="t('markers.overdueTooltip', { days: overdueDays }, overdueDays)"
      class="group/marker relative inline-flex h-[18px] w-[18px] items-center justify-center rounded-full bg-status-sentback-soft text-status-sentback focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
      :aria-label="t('markers.overdue')"
    >
      <svg width="10" height="10" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" aria-hidden="true">
        <circle cx="12" cy="12" r="9" />
        <path d="M12 7v6l4 2" />
      </svg>
      <!-- title's own hover tooltip is native-browser-only: it never shows on
           keyboard focus, so this rendered tooltip is what a keyboard user
           actually sees. -->
      <span
        data-testid="marker-overdue-tooltip"
        role="tooltip"
        class="pointer-events-none absolute bottom-full left-1/2 mb-[6px] hidden -translate-x-1/2 whitespace-nowrap rounded-icon bg-ink px-[8px] py-[4px] text-[11px] font-medium text-white group-hover/marker:block group-focus-visible/marker:block"
        >{{ t('markers.overdueTooltip', { days: overdueDays }, overdueDays) }}</span
      >
    </span>
    <span
      v-if="isNew"
      data-testid="marker-new"
      :title="t('markers.newTooltip')"
      class="inline-flex h-[18px] w-[18px] items-center justify-center rounded-full bg-status-approved-soft text-status-approved"
      :aria-label="t('markers.new')"
    >
      <svg width="10" height="10" viewBox="0 0 24 24" fill="currentColor" stroke="none" aria-hidden="true">
        <path d="M12 2l2.6 6.9L22 11l-7.4 2.1L12 20l-2.6-6.9L2 11l7.4-2.1z" />
      </svg>
    </span>
    <span
      v-if="flaggedReason"
      data-testid="marker-flagged"
      tabindex="0"
      :title="t('markers.flaggedTooltip', { reason: flaggedReason })"
      class="group/marker relative inline-flex h-[18px] w-[18px] items-center justify-center rounded-full bg-status-rejected-soft text-status-rejected focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
      :aria-label="t('markers.flagged')"
    >
      <svg width="10" height="10" viewBox="0 0 24 24" fill="currentColor" stroke="none" aria-hidden="true">
        <path d="M5 3v18h2v-7h11l-3-4 3-4H7V3H5z" />
      </svg>
      <span
        data-testid="marker-flagged-tooltip"
        role="tooltip"
        class="pointer-events-none absolute bottom-full left-1/2 mb-[6px] hidden -translate-x-1/2 whitespace-nowrap rounded-icon bg-ink px-[8px] py-[4px] text-[11px] font-medium text-white group-hover/marker:block group-focus-visible/marker:block"
        >{{ t('markers.flaggedTooltip', { reason: flaggedReason }) }}</span
      >
    </span>
  </span>
</template>
