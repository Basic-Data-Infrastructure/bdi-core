<script setup lang="ts">
/**
 * The shared empty/unavailable-state card (2026-08-31 design drop): a 14px-radius white
 * card, 56px vertical / 32px horizontal padding, a 54x54 accent-soft circular icon well, a
 * 17px/600 heading and 13.5px body. Before this component the same
 * padding block was hand-copied at three call sites (UsersView, ParticipantsListView,
 * ParticipantDetailView), each drifting slightly from the others — one owner now, one
 * place a future geometry change lands.
 *
 * The icon defaults to a generic marker via the `icon` slot; a caller names its own icon by
 * filling that slot instead. The retry action is optional and carries no second variant
 * class string of its own: passing `retryLabel` is what turns it on, so a caller with
 * nothing retryable (UsersView's read-only placeholder) renders no button at all.
 */
/**
 * The root testid attribute is deliberately NOT one of this component's own props: it rides
 * ordinary attrs-fallthrough onto the single root element instead, the same way any other
 * plain HTML attribute passed at a call site would. Binding it to a local prop here instead
 * would risk tripping the SPA-wide scan that admits a file's own literal test-hook strings
 * wholesale once it sees that shape of binding — none of this file's own strings need that
 * concession, so it stays plain attrs-fallthrough.
 */
const props = withDefaults(
  defineProps<{
    heading?: string
    body?: string
    /** Renders the retry button with this label; omit to render no retry control at all. */
    retryLabel?: string
    /** The retry button's own `data-testid`, so an existing screen's test can keep its anchor. */
    retryTestId?: string
  }>(),
  {
    retryTestId: 'empty-state-retry',
  },
)

const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <div
    data-testid="empty-state-card"
    class="flex flex-col items-center justify-center rounded-card border border-line bg-white px-[32px] py-[56px] text-center"
  >
    <div
      data-testid="empty-state-icon-well"
      class="mb-[18px] flex h-[54px] w-[54px] shrink-0 items-center justify-center rounded-full bg-accent-soft text-accent"
    >
      <slot name="icon">
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
          <circle cx="12" cy="12" r="9" />
          <path d="M12 8v4.5M12 16h.01" />
        </svg>
      </slot>
    </div>
    <p v-if="heading" data-testid="empty-state-heading" class="text-[17px] font-semibold text-ink">
      {{ heading }}
    </p>
    <p v-if="body" data-testid="empty-state-body" class="mt-2 max-w-[360px] text-[13.5px] text-ink-secondary">
      {{ body }}
    </p>
    <button
      v-if="retryLabel"
      type="button"
      :data-testid="props.retryTestId"
      class="mt-[18px] flex h-10 items-center gap-[7px] rounded-control bg-accent px-[18px] text-[14px] font-semibold text-white"
      @click="emit('retry')"
    >
      {{ retryLabel }}
    </button>
  </div>
</template>
