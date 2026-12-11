<script setup lang="ts">
import { useToasts } from '@/composables/useToasts'

// `Toast` alone trips vue/multi-word-component-names; kept as the file name the
// drop's own file list names, disambiguated here instead of renaming the file.
defineOptions({ name: 'AppToast' })

/**
 * Renders whatever {@link useToasts} currently holds, stacked bottom-right —
 * any admin screen can mount this once and every `push()` call from anywhere
 * shows up here, since the queue itself lives in the composable, not in this
 * component's own state.
 *
 * `role="status"`/`aria-live="polite"` (rather than `alert`/`assertive`):
 * these are confirmations of something the admin just did themselves, not an
 * interruption that needs to preempt whatever they are doing — `alert` is
 * reserved for the existing inline failure banners this deliberately stays
 * visually distinct from.
 *
 * The live-region role sits on the always-rendered `toast-region` wrapper,
 * not on the per-toast `v-for` nodes: assistive technology only announces
 * mutations *inside* a region that already existed, so a node that is itself
 * freshly inserted — role and message together — is commonly not announced
 * at all. The wrapper is present from mount; toasts arrive as content
 * mutations inside it.
 */
const { toasts, dismiss } = useToasts()
</script>

<template>
  <div
    data-testid="toast-region"
    role="status"
    aria-live="polite"
    aria-atomic="false"
    class="pointer-events-none fixed bottom-[24px] right-[24px] z-[60] flex flex-col gap-[8px]"
  >
    <div
      v-for="toast in toasts"
      :key="toast.id"
      :data-testid="`toast-${toast.id}`"
      class="pointer-events-auto flex max-w-[360px] items-center gap-[10px] rounded-control border px-[14px] py-[10px] text-[13px] font-medium shadow-lg"
      :class="
        toast.kind === 'success'
          ? 'border-status-approved/30 bg-white text-status-approved'
          : 'border-status-rejected/30 bg-white text-status-rejected'
      "
    >
      <span class="flex-1">{{ toast.message }}</span>
      <button
        type="button"
        data-testid="toast-dismiss"
        class="shrink-0 cursor-pointer text-ink-muted hover:text-ink"
        @click="dismiss(toast.id)"
      >
        ✕
      </button>
    </div>
  </div>
</template>
