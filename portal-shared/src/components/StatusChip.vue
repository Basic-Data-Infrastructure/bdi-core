<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import type { OnboardingStatus } from '../data'
import { toneFor, type StatusTone } from '../lib/requestQueue'

/**
 * The one status chip for the canonical statuses (DESIGN-FEEDBACK #2).
 * Metrics match the design's request-row chips exactly — mono 10px, 3px/9px
 * padding, pill radius, no added letter-spacing (the COMP-234 probe's 0.12em
 * tracked wider than the design).
 */
/**
 * `size` (2026-08-31 admin-portal drop): the Request-details header needs a
 * visually heavier chip (34px height, 11px, 0.06em tracking, 20px radius)
 * than the list-row chip this component started as. Defaults to the
 * original list-sized rendering, so every existing call site — including
 * every row in RequestsListView — is unchanged.
 */
const props = withDefaults(
  defineProps<{ status: OnboardingStatus | 'Active' | 'Archived' | 'Suspended'; size?: 'default' | 'large' }>(),
  { size: 'default' },
)

const { t } = useI18n()

/** This chip's own tone-to-class map — requestQueue.ts owns the tone, not the class. */
const TONE_CLASSES: Record<StatusTone, string> = {
  neutral: 'bg-surface-muted text-ink-secondary',
  active: 'bg-surface-muted text-ink-secondary',
  warning: 'bg-status-review-soft text-status-review',
  info: 'bg-status-sentback-soft text-status-sentback',
  positive: 'bg-status-approved-soft text-status-approved',
  danger: 'bg-status-rejected-soft text-status-rejected',
}

/** Active/Archived/Suspended are presentation-only (the System has archived / suspended flags, no state), so they aren't in STATUS_META. */
const toneOf = (status: OnboardingStatus | 'Active' | 'Archived' | 'Suspended'): StatusTone => {
  if (status === 'Active') return 'positive'
  if (status === 'Archived') return 'neutral'
  if (status === 'Suspended') return 'warning'
  return toneFor(status)
}

const colorClasses = computed(() => TONE_CLASSES[toneOf(props.status)])
</script>

<template>
  <span
    class="inline-flex items-center rounded-pill font-mono font-medium uppercase"
    :class="[
      colorClasses,
      size === 'large' ? 'h-[34px] px-[14px] text-[11px] tracking-[0.06em]' : 'px-[9px] py-[3px] text-[10px]',
    ]"
    >{{ t(`status.${status}`) }}</span
  >
</template>
