<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import type { Evidence } from '../data'
import { actorLabel } from '../lib/actorLabel'
import {
  evidenceDetailActor,
  evidenceFieldLabel,
  evidenceProvenanceLine,
  evidenceReasonRow,
  evidenceTypeLabel,
  isActorIdEcho,
} from '../lib/evidenceVocabulary'
import { formatDate } from '../lib/format'

/**
 * Inspection modal for structured electronic evidence records (e.g. RegisterExtract,
 * KvkCheck, eHerkenning, etc.) without an uploaded binary document (TDR-MARKETPLACE-0074).
 * Renders key/value pairs dynamically from `evidence.details`, headed by the
 * evidence's own reason when it carries one.
 */
const props = defineProps<{
  /** The electronic evidence row being inspected. */
  evidence: Evidence
}>()

const emit = defineEmits<{ close: [] }>()

const { t, te, locale } = useI18n()

/** The catalog namespace this modal's field labels live in. */
const FIELD_NAMESPACE = 'evidenceDetails.fields'

const title = computed(() => evidenceTypeLabel(t, te, props.evidence.type, 'register'))

interface RenderedField {
  key: string
  label: string
  value: string
  isList: boolean
  listItems: string[]
}

const fields = computed<RenderedField[]>(() => {
  const result: RenderedField[] = []
  const reason = evidenceReasonRow(t, te, props.evidence)
  if (reason) {
    result.push({ key: 'reason', label: evidenceFieldLabel(t, te, FIELD_NAMESPACE, 'reason'), value: reason, isList: false, listItems: [] })
  }

  const details = props.evidence.details as Record<string, unknown> | undefined
  if (!details) return result

  // Defined display order of known register fields; unknown keys follow alphabetically.
  const KNOWN_FIELD_ORDER = [
    'registrationNumber',
    'officialName',
    'statutoryName',
    'legalForm',
    'establishmentNumber',
    'address',
    'registrationStartDate',
    'registrationEndDate',
    'alternativeNames',
  ]

  const keys = Object.keys(details).sort((a, b) => {
    const idxA = KNOWN_FIELD_ORDER.indexOf(a)
    const idxB = KNOWN_FIELD_ORDER.indexOf(b)
    if (idxA !== -1 && idxB !== -1) return idxA - idxB
    if (idxA !== -1) return -1
    if (idxB !== -1) return 1
    return a.localeCompare(b)
  })

  for (const key of keys) {
    if (isActorIdEcho(details, key)) continue
    const actor = evidenceDetailActor(details[key])
    const rawVal = actor ? actorLabel(t, actor) : details[key]
    if (rawVal === null || rawVal === undefined || rawVal === '') continue

    const label = evidenceFieldLabel(t, te, FIELD_NAMESPACE, key)

    if (key === 'alternativeNames' && typeof rawVal === 'string' && rawVal.includes('\n')) {
      const items = rawVal
        .split('\n')
        .map((s) => s.trim())
        .filter(Boolean)
      result.push({
        key,
        label,
        value: rawVal,
        isList: true,
        listItems: items,
      })
    } else if (Array.isArray(rawVal)) {
      result.push({
        key,
        label,
        value: rawVal.join(', '),
        isList: true,
        listItems: rawVal.map(String),
      })
    } else {
      let displayVal = String(rawVal)
      if (
        (key === 'registrationStartDate' || key === 'registrationEndDate') &&
        /^\d{4}-\d{2}-\d{2}$/.test(displayVal)
      ) {
        displayVal = formatDate(displayVal, locale.value)
      }
      result.push({
        key,
        label,
        value: displayVal,
        isList: false,
        listItems: [],
      })
    }
  }
  return result
})

function close() {
  emit('close')
}

function onVisibleChange(value: boolean) {
  if (!value) close()
}

let opener: HTMLElement | null = null

onMounted(() => {
  opener = document.activeElement as HTMLElement | null
})

onBeforeUnmount(() => {
  opener?.focus()
})
</script>

<template>
  <Dialog
    :visible="true"
    modal
    dismissable-mask
    :draggable="false"
    :show-header="false"
    data-testid="evidence-details-modal"
    :aria-label="title"
    class="relative flex h-full max-h-[90vh] w-full max-w-[560px] flex-col rounded-modal bg-white shadow-2xl"
    :pt="{
      mask: { 'data-testid': 'evidence-details-backdrop' },
      content: { class: 'flex h-full min-h-0 flex-1 flex-col p-0' },
    }"
    @update:visible="onVisibleChange"
  >
    <div class="flex items-center gap-3 border-b border-line px-[26px] py-[18px]">
      <span
        data-testid="evidence-details-type-badge"
        class="flex h-[30px] shrink-0 items-center justify-center rounded-icon bg-accent-soft px-[8px] font-mono text-[10.5px] font-bold uppercase text-accent"
      >
        {{ t('evidenceDetails.badge') }}
      </span>
      <div class="min-w-0 flex-1">
        <h2 class="truncate text-modal-title font-bold tracking-[-0.01em] text-ink">
          {{ title }}
        </h2>
        <p
          data-testid="evidence-details-meta"
          class="truncate text-note text-ink-secondary"
        >
          {{ evidenceProvenanceLine(t, evidence, locale) }}
        </p>
      </div>
    </div>

    <div class="flex-1 overflow-y-auto p-6">
      <dl v-if="fields.length > 0" class="text-[13.5px]">
        <div
          v-for="field in fields"
          :key="field.key"
          :data-testid="`evidence-field-${field.key}`"
          class="grid grid-cols-[180px_1fr] gap-x-3 border-b border-line py-[10px] first:pt-0 last:border-b-0 last:pb-0"
        >
          <dt class="font-medium text-ink-secondary">{{ field.label }}</dt>
          <dd class="text-ink">
            <ul v-if="field.isList" class="list-disc pl-4 space-y-0.5">
              <li v-for="(item, idx) in field.listItems" :key="idx">{{ item }}</li>
            </ul>
            <span v-else class="font-medium break-words">{{ field.value }}</span>
          </dd>
        </div>
      </dl>
      <p v-else data-testid="evidence-details-empty" class="text-center text-[13.5px] text-ink-secondary">
        {{ t('evidenceDetails.noDetails') }}
      </p>
    </div>

    <div
      class="flex shrink-0 items-center justify-end gap-3 rounded-b-modal border-t border-line px-[26px] py-[16px]"
    >
      <button
        type="button"
        autofocus
        data-testid="evidence-details-close"
        class="h-[36px] rounded-control bg-accent px-[16px] text-[13px] font-semibold text-white"
        @click="close"
      >
        {{ t('evidenceDetails.close') }}
      </button>
    </div>
  </Dialog>
</template>
