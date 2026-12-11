<script setup lang="ts">
import { ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import { onboardingDataSource } from '@/data'
import type { SystemAuditEntry } from '@/data'
import { actorLabel } from '@/lib/actorLabel'
import { formatDate } from '@/lib/format'
import { auditReason, systemAuditActionLabel } from '@/lib/systemAuditPresentation'
import type { SystemRef } from '@/lib/systemPresentation'

/**
 * One system's activity, read from its audit trail (GET /v1/systems/{id}/audit-trail): what happened, when, who
 * did it and the reason recorded with it, newest first. This trail is the history behind a system's authority to act for its
 * participant. Opens whenever `system` is set; closing emits `close` and leaves clearing it to the parent.
 */
const props = defineProps<{ system: SystemRef | undefined }>()
const emit = defineEmits<{ close: [] }>()

const { t, locale } = useI18n()

/** Who acted: the name, or "former user ({id})" / "name currently unavailable ({id})"; nothing for an entry the reader may not see the actor of. */
function performedBy(record: SystemAuditEntry): string | undefined {
  return actorLabel(t, { id: record.performedBy, name: record.performedByName, resolution: record.performedByResolution })
}
const trail = ref<SystemAuditEntry[]>([])
const status = ref<'loading' | 'ready' | 'error'>('loading')

watch(
  () => props.system?.id,
  async (systemId) => {
    trail.value = []
    if (!systemId) return
    status.value = 'loading'
    try {
      const loaded = await onboardingDataSource.getSystemAuditTrail(systemId)
      // A trail that arrives after the dialog moved on to another system is stale: drop it.
      if (props.system?.id !== systemId) return
      trail.value = loaded
      status.value = 'ready'
    } catch {
      if (props.system?.id === systemId) status.value = 'error'
    }
  },
  { immediate: true },
)
</script>

<template>
  <Dialog
    :visible="system !== undefined"
    modal
    dismissable-mask
    append-to="self"
    :draggable="false"
    :show-header="false"
    data-testid="system-activity-dialog"
    :pt="{ mask: { class: 'items-start justify-center pt-[48px] px-[24px] pb-[24px]' } }"
    class="w-full max-w-[520px] rounded-modal p-[28px] shadow-2xl"
    @update:visible="(value: boolean) => { if (!value) emit('close') }"
  >
    <h2 class="text-modal-title font-bold text-ink">{{ t('systemActivity.title', { name: system?.name ?? '' }) }}</h2>

    <p v-if="status === 'error'" class="mt-4 text-[13.5px] text-ink-secondary">{{ t('common.serviceUnavailable.body') }}</p>
    <p
      v-else-if="status === 'ready' && trail.length === 0"
      class="mt-4 text-[13.5px] italic text-ink-secondary"
    >
      {{ t('systemActivity.empty') }}
    </p>
    <ol v-else class="mt-4 flex flex-col gap-4">
      <li
        v-for="record in trail"
        :key="record.id"
        data-testid="system-activity-entry"
        class="flex flex-col gap-1 border-l-2 border-line py-1 pl-4"
      >
        <div class="flex items-baseline justify-between gap-3">
          <span data-testid="system-activity-action" class="text-body-sm font-bold text-ink">{{ systemAuditActionLabel(record, t) }}</span>
          <span class="text-[11px] text-ink-secondary">{{ record.createdAt ? formatDate(record.createdAt, locale) : '—' }}</span>
        </div>
        <div v-if="performedBy(record)" data-testid="system-activity-actor" class="text-[12px] text-ink-secondary">
          {{ t('systemActivity.by', { name: performedBy(record) }) }}
        </div>
        <div v-if="auditReason(record)" class="text-[12px] text-ink-secondary">{{ auditReason(record) }}</div>
      </li>
    </ol>

    <div class="mt-8 flex justify-end">
      <button
        type="button"
        class="h-[42px] cursor-pointer px-4 text-[13.5px] font-medium text-ink-secondary hover:text-ink"
        @click="emit('close')"
      >
        {{ t('systemActivity.close') }}
      </button>
    </div>
  </Dialog>
</template>
