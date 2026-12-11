<script setup lang="ts">
import { useI18n } from 'vue-i18n'

/**
 * One labelled credential on the System detail page: a monospace value, an
 * optional action (the secret's Reveal/Hide toggle) and a Copy button.
 * The copied text may differ from the displayed one, because a masked secret
 * still copies the real value. The caller owns the clipboard write and reacts
 * to `copy`.
 */
const props = defineProps<{
  label: string
  displayValue: string | undefined
  copyValue: string | undefined
  copyLabel: string
  /** When set, Copy is disabled and this text is its tooltip and accessible label. */
  copyDisabledReason?: string
  valueTestId?: string
  copyTestId: string
}>()

const emit = defineEmits<{ copy: [value: string | undefined] }>()

const { t } = useI18n()

const buttonClass =
  'rounded-[8px] border border-line px-3 py-2 text-[12.5px] font-medium text-ink-secondary hover:text-ink disabled:cursor-not-allowed disabled:opacity-50'
</script>

<template>
  <div>
    <label class="mb-1 block text-[12px] font-medium text-ink-secondary">{{ props.label }}</label>
    <div class="flex items-center gap-2">
      <div
        :data-testid="props.valueTestId"
        class="flex-1 rounded-[8px] bg-canvas px-3 py-2 font-mono text-[13px] text-ink"
      >
        {{ props.displayValue }}
      </div>
      <slot name="actions" :button-class="buttonClass" />
      <button
        :data-testid="props.copyTestId"
        :aria-label="props.copyDisabledReason ?? props.copyLabel"
        :title="props.copyDisabledReason"
        :disabled="props.copyDisabledReason !== undefined"
        :class="buttonClass"
        @click="emit('copy', props.copyValue)"
      >
        {{ t('common.copy') }}
      </button>
    </div>
    <slot name="hint" />
  </div>
</template>
