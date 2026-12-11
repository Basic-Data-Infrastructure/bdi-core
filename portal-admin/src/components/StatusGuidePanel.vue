<script setup lang="ts">
import { onBeforeUnmount, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import { STATUS_GUIDE_KEYS } from '@/lib/requestQueue'
import { MARKER_GUIDE_KEYS } from '@/lib/requestMarkers'

/**
 * COMP-416 / DELTA-2026086 §2 & §7: the queue's Status guide, corrected against
 * the M1 prototype's own panel. That panel omitted `SENT BACK`, `Cancelled`
 * and `ARCHIVED` outright, and defined `WAITING` as a catch-all ("waiting on
 * the applicant — to activate their account, sign, or send more information").
 * The decision (§2, §7) is the opposite on both counts: every status is
 * listed, and `WAITING` names only the milestone-2 signatory wait — it is not
 * live yet (no persisted `WAITING` status exists today), so it is documented
 * here ahead of the backend, not read off `OnboardingStatus`.
 *
 * `STATUS_GUIDE_KEYS` (COMP-489) is derived from requestQueue.ts's single
 * status source of truth, not re-typed here.
 *
 * COMP-492 declared `aria-modal="true"` from the start but never implemented
 * the contract that declaration promises — focus move-in, a trap, Escape,
 * focus restore and an inert background. COMP-511 migrated the hand-rolled
 * implementation of that contract to PrimeVue's Dialog, which provides four
 * of the five for free (FocusTrap directive, closeOnEscape, and
 * saving/restoring `document.activeElement` around open/close). PrimeVue's
 * modal mask blocks pointer clicks on the background but leaves it reachable
 * to a screen reader or sequential (Shift+Tab out of the trap boundary)
 * focus, so the `#app` `inert` toggle below is still this component's own —
 * dropping it silently would be a real regression, not a trade-off.
 *
 * Decision: the mask is dismissable. This panel started with
 * `dismissable-mask="false"`, an unexplained divergence from every other
 * overlay in this stack (DocumentPreviewModal, the confirm dialogs, the
 * anchored popovers all close on an outside click) with no requirement on
 * record for the asymmetry — a pure info panel with no destructive action
 * and no in-progress input to lose has nothing an accidental outside click
 * would cost. Enabled here for consistency with the rest of the admin
 * portal's popup-dismissal contract; Escape and the explicit close button
 * keep working exactly as before.
 */
const { t } = useI18n()

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: [] }>()

/** Dialog's only close path (X button, mask click, Escape) is `update:visible`, false. */
function onVisibleChange(value: boolean) {
  if (!value) emit('close')
}

/**
 * PrimeVue's own focus restore is tied to Dialog's `visible` prop actually
 * transitioning true -> false while the component stays mounted; it does not
 * run for a full unmount (e.g. a route change while the panel is still
 * open), the same gap the hand-rolled version's own `onBeforeUnmount`
 * plugged before COMP-511. Recording the opener here on open and restoring
 * it if unmounted while still open is the one piece of the old
 * modal-dialog-contract implementation PrimeVue's Dialog does not cover.
 */
let previouslyFocused: HTMLElement | null = null

/**
 * `#app` is the whole app root outside this panel's Teleport target
 * (index.html) — inerting it while the panel is open is what makes the
 * background actually unreachable, not merely unclickable.
 */
function appRoot(): HTMLElement | null {
  return document.getElementById('app')
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      previouslyFocused = document.activeElement as HTMLElement | null
      appRoot()?.setAttribute('inert', '')
    } else {
      appRoot()?.removeAttribute('inert')
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  appRoot()?.removeAttribute('inert')
  if (!props.open) return
  previouslyFocused?.focus()
  previouslyFocused = null
})
</script>

<template>
  <Dialog
    :visible="props.open"
    modal
    :draggable="false"
    dismissable-mask
    :show-header="false"
    data-testid="status-guide-panel"
    :aria-label="t('statusGuide.title')"
    class="fixed inset-y-0 right-0 z-30 w-full max-w-[380px] overflow-y-auto rounded-none border-l border-line bg-white p-[26px] shadow-2xl"
    :pt="{ mask: { 'data-testid': 'status-guide-overlay' } }"
    @update:visible="onVisibleChange"
  >
    <div class="mb-4 flex items-start justify-between">
      <h2 class="text-modal-title font-bold tracking-[-0.01em]">{{ t('statusGuide.title') }}</h2>
      <button
        type="button"
        autofocus
        data-testid="status-guide-close"
        class="cursor-pointer text-[13px] font-medium text-ink-secondary"
        @click="emit('close')"
      >
        {{ t('statusGuide.close') }}
      </button>
    </div>
    <dl class="flex flex-col gap-[16px]">
      <div v-for="key in STATUS_GUIDE_KEYS" :key="key" :data-testid="`status-guide-entry-${key}`">
        <dt class="font-mono text-[11px] font-semibold uppercase tracking-[0.04em] text-ink">
          {{ t(`status.${key}`) }}
        </dt>
        <dd
          :data-testid="`status-guide-description-${key}`"
          class="mt-[2px] text-[13px] leading-relaxed text-ink-secondary"
        >
          {{ t(`statusGuide.entries.${key}`) }}
        </dd>
      </div>
    </dl>
    <h3 class="mt-[20px] mb-[12px] text-[13px] font-bold tracking-[-0.01em]">
      {{ t('statusGuide.markersHeading') }}
    </h3>
    <dl class="flex flex-col gap-[16px]">
      <div v-for="key in MARKER_GUIDE_KEYS" :key="key" :data-testid="`status-guide-marker-entry-${key}`">
        <dt class="font-mono text-[11px] font-semibold uppercase tracking-[0.04em] text-ink">
          {{ t(`markers.${key.toLowerCase()}`) }}
        </dt>
        <dd class="mt-[2px] text-[13px] leading-relaxed text-ink-secondary">
          {{ t(`statusGuide.markerEntries.${key}`) }}
        </dd>
      </div>
    </dl>
  </Dialog>
</template>
