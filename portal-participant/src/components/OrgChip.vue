<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'

import { PARTICIPANT_STATUS_TONE } from '@/lib/participantStatusTone'
import { useParticipantsStore } from '@/stores/participants'
import { useDismissable } from '@/composables/useDismissable'

/**
 * The participant portal's active-organisation chip (COMP-984, 2026-08-31
 * design drop), rendered by {@link ./AppTopbar.vue} in the right-hand cluster, before the Requests icon and the avatar.
 * Display-only: KC26 has no client-side org switch
 * (COMP-670/673's org membership claim resolves the organisation at login,
 * not in the SPA), so the popover's whole point is to explain THAT absence,
 * not to fill it with a switcher this codebase does not have. The popover
 * offers "Sign out to switch", the same RP-initiated logout link as the account menu.
 *
 * The name comes from {@link useParticipantsStore}, which the shell loads
 * once the identity is known. This reads the same pinia-shared store rather than
 * issuing a second load.
 */
const { t } = useI18n()
const participants = useParticipantsStore()

/**
 * The single-holding case names one organisation unambiguously. A
 * multi-holding caller has no client-side notion of "the" active one to name
 * (COMP-670 dropped the multi-org affordance entirely), so the chip is
 * simply absent rather than guessing at the first row.
 */
const activeSummary = computed(() => participants.soleSummary)
const activeOrgName = computed(() => activeSummary.value?.legalName)
/** The dot follows the participant status, in the tones ParticipantStatusChip uses. */
const dotTone = computed(() => {
  const status = activeSummary.value?.status
  return status ? PARTICIPANT_STATUS_TONE[status].dot : undefined
})

const showInfo = ref(false)
/** The chip+popover wrapper, so a click on either reads as "inside" to the dismissal composable. */
const orgChipRef = ref<HTMLElement | null>(null)
useDismissable(showInfo, () => (showInfo.value = false), { panelRef: orgChipRef })
</script>

<template>
  <div
    v-if="activeOrgName"
    ref="orgChipRef"
    class="relative flex items-center"
  >
    <button
      type="button"
      data-testid="org-chip"
      aria-haspopup="dialog"
      :aria-expanded="showInfo"
      :aria-label="t('participant.orgChip.ariaLabel')"
      class="flex h-[34px] cursor-pointer items-center gap-2 rounded-control border bg-white px-[10px] text-[13px] font-medium text-ink"
      :class="showInfo ? 'border-accent' : 'border-line'"
      @click="showInfo = !showInfo"
    >
      <span
        data-testid="org-chip-status-dot"
        class="h-[7px] w-[7px] shrink-0 rounded-full"
        :class="dotTone"
        aria-hidden="true"
      ></span>
      <span
        class="max-w-[88px] truncate desktop:max-w-[150px] wide:max-w-[190px]"
        data-testid="org-chip-name"
        >{{ activeOrgName }}</span
      >
      <svg
        width="14"
        height="14"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        stroke-width="2.2"
        class="shrink-0 text-ink-secondary transition-transform"
        :class="showInfo ? 'rotate-180' : ''"
        aria-hidden="true"
      >
        <path d="m6 9 6 6 6-6" />
      </svg>
    </button>
    <div
      v-if="showInfo"
      data-testid="org-chip-popover"
      role="dialog"
      :aria-label="t('participant.orgChip.title', { org: activeOrgName })"
      class="absolute right-0 top-full z-20 mt-2 w-[280px] rounded-tile border border-line bg-white p-4 text-[12.5px] leading-relaxed text-ink-secondary shadow-lg"
    >
      <p class="font-semibold text-ink">{{ t('participant.orgChip.title', { org: activeOrgName }) }}</p>
      <p class="mt-1">{{ t('participant.orgChip.body') }}</p>
      <!-- A real link, as Log out is: RP-initiated logout (ADR-00027) is a full-page navigation. -->
      <a
        href="/logout"
        data-testid="org-chip-sign-out"
        class="mt-3 flex h-[42px] items-center justify-center rounded-control border border-line-strong bg-white text-[13.5px] font-medium text-ink no-underline hover:bg-canvas focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-accent"
        >{{ t('participant.orgChip.signOutToSwitch') }}</a
      >
    </div>
  </div>
</template>
