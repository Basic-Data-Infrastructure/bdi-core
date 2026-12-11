<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'

import { openDocumentPreview, type DocumentPreviewHandle } from '../lib/documentAccess'
import { formatFileSize } from '../lib/format'

/**
 * Preview-without-download for an uploaded document (COMP-428, DELTA-2026086
 * §8), reachable from both the applicant wizard's upload step and the
 * member-portal status page. Fetches the document as a blob through the
 * data-source seam, renders a PDF inline in an iframe (the browser's own PDF
 * viewer chrome), and degrades any other content type to a download-only
 * panel rather than attempting an inline render nothing can show.
 *
 * Dismissal works three ways (close button, backdrop click, Escape) and, on
 * close, returns keyboard focus to whichever element had it when the modal
 * opened — the row/button that triggered the preview — never dropping it to
 * `<body>`.
 *
 * COMP-511 migrates this from a hand-rolled dialog to PrimeVue's Dialog,
 * which owns Escape-to-close and save/restore of `document.activeElement`
 * around open/close, instead of a second, diverging re-implementation of the
 * same contract StatusGuidePanel already hand-rolled.
 */
const props = defineProps<{
  /** The document to preview, fetched via {@link openDocumentPreview}. */
  documentId: string
  /** The name offered on the download link/fallback; falls back to a generic name. */
  fileName?: string
}>()

const emit = defineEmits<{ close: [] }>()

const { t, locale } = useI18n()

const blobUrl = ref<string | null>(null)
const isPdf = ref(false)
const loadError = ref(false)
const sizeBytes = ref<number | null>(null)
let preview: DocumentPreviewHandle | null = null

const downloadName = () => props.fileName || 'document'

/** The uppercase file-extension badge shown in the header, derived from the offered filename —
 *  the same source `downloadName()` already uses, so the badge and the download always agree. */
const fileTypeBadge = computed(() => {
  const name = downloadName()
  const dot = name.lastIndexOf('.')
  return dot > 0 && dot < name.length - 1 ? name.slice(dot + 1).toUpperCase() : t('documentPreview.genericFileType')
})

/** The header's meta line: file type + size, once the blob has loaded — absent while loading or on error. */
const metaLine = computed(() => {
  if (sizeBytes.value === null) return null
  return t('documentPreview.metaLine', { type: fileTypeBadge.value, size: formatFileSize(sizeBytes.value, locale.value) })
})

async function load() {
  loadError.value = false
  try {
    preview = await openDocumentPreview(props.documentId)
    isPdf.value = preview.isPdf
    blobUrl.value = preview.url
    sizeBytes.value = preview.sizeBytes
  } catch {
    loadError.value = true
  }
}

function close() {
  emit('close')
}

/** Dialog's only close path (X button, mask click, Escape) is `update:visible`, false. */
function onVisibleChange(value: boolean) {
  if (!value) close()
}

/**
 * Whoever had keyboard focus right before the modal took it. Every real
 * close path here (close button / backdrop / Escape) ends with the parent
 * `v-if`-removing this component outright rather than toggling Dialog's own
 * `visible` prop, so PrimeVue's own Transition-driven focus restore (tied to
 * a `visible: true -> false` transition) never actually runs — this
 * component's own `onBeforeUnmount` is the one focus-restore path that does.
 */
let opener: HTMLElement | null = null

onMounted(() => {
  opener = document.activeElement as HTMLElement | null
  load()
})

onBeforeUnmount(() => {
  preview?.revoke()
  opener?.focus()
})
</script>

<template>
  <!--
    The sizing chain lives on PrimeVue's own content element via `pt`, not on the Dialog
    root: the slot renders inside `.p-dialog-content`, so a flex chain on the root has
    nothing to grow within and the iframe falls back to its intrinsic height. `p-0` there
    drops Aura's `padding: 0 1.25rem 1.25rem`, which is what inset the frame and left a
    dead strip beneath it. Each panel that replaces the iframe therefore owns its inset
    (`p-6` below) rather than inheriting one from the wrapper.
  -->
  <Dialog
    :visible="true"
    modal
    dismissable-mask
    :draggable="false"
    :show-header="false"
    data-testid="document-preview-modal"
    :aria-label="t('documentPreview.title')"
    class="relative flex h-full max-h-[90vh] w-full max-w-[540px] flex-col rounded-modal bg-white shadow-2xl"
    :pt="{
      mask: { 'data-testid': 'document-preview-backdrop' },
      content: { class: 'flex h-full min-h-0 flex-1 flex-col p-0' },
    }"
    @update:visible="onVisibleChange"
  >
    <div class="flex items-center gap-3 border-b border-line px-[26px] py-[18px]">
      <span
        data-testid="document-preview-type-badge"
        class="flex h-[30px] shrink-0 items-center justify-center rounded-icon bg-accent-soft px-[8px] font-mono text-[10.5px] font-bold uppercase text-accent"
      >
        {{ fileTypeBadge }}
      </span>
      <div class="min-w-0 flex-1">
        <h2 class="truncate text-modal-title font-bold tracking-[-0.01em] text-ink">
          {{ downloadName() }}
        </h2>
        <p
          v-if="metaLine"
          data-testid="document-preview-meta"
          class="truncate text-[12px] text-ink-secondary"
        >
          {{ metaLine }}
        </p>
      </div>
    </div>

    <p
      v-if="loadError"
      data-testid="document-preview-error"
      class="flex-1 p-6 text-[13.5px] text-danger"
    >
      {{ t('documentPreview.loadError') }}
    </p>
    <iframe
      v-else-if="isPdf && blobUrl"
      :src="blobUrl"
      data-testid="document-preview-frame"
      :title="t('documentPreview.title')"
      class="w-full min-h-0 flex-1"
    ></iframe>
    <div
      v-else-if="blobUrl"
      data-testid="document-preview-download-fallback"
      class="flex flex-1 flex-col items-center justify-center gap-3 p-6 text-center text-[13.5px] text-ink-secondary"
    >
      <p>{{ t('documentPreview.notPreviewable') }}</p>
    </div>

    <!-- Download and Close moved here from the header (2026-08-31 design drop): a footer bar,
         not header actions, so the header stays free for the file-type badge, filename and
         meta line above. -->
    <div
      class="flex shrink-0 items-center justify-end gap-3 rounded-b-modal border-t border-line px-[26px] py-[16px]"
    >
      <a
        v-if="blobUrl"
        :href="blobUrl"
        :download="downloadName()"
        data-testid="document-preview-download"
        class="h-[36px] rounded-control border border-line-strong px-[16px] text-[13px] font-medium leading-[34px] text-ink"
      >
        {{ t('documentPreview.download') }}
      </a>
      <button
        type="button"
        autofocus
        data-testid="document-preview-close"
        class="h-[36px] rounded-control bg-accent px-[16px] text-[13px] font-semibold text-white"
        @click="close"
      >
        {{ t('documentPreview.close') }}
      </button>
    </div>
  </Dialog>
</template>
