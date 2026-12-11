<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import Dialog from 'primevue/dialog'
import { useTermsAndConditionsStore } from '@/stores/termsAndConditions'
import { formatDate } from '@/lib/format'
import { errorMessage } from '@/lib/errorTranslations'
import { openDocumentInNewTab } from '@/lib/documentAccess'
import MoreActionsItem from '@/components/MoreActionsItem.vue'
import MoreActionsMenu from '@/components/MoreActionsMenu.vue'
import RequiredMarker from '@/components/RequiredMarker.vue'

/** The header's "Upload new version" button opens the upload dialog this tab owns. */
const uploadOpen = defineModel<boolean>('uploadOpen', { default: false })

const { t, te, locale } = useI18n()
const store = useTermsAndConditionsStore()

/** Each language in its own name, so an admin finds theirs whatever the UI language; also the table's order. */
const LANGUAGES: { code: string; label: string }[] = [
  { code: 'en', label: 'English (en)' },
  { code: 'nl', label: 'Nederlands (nl)' },
  { code: 'de', label: 'Deutsch (de)' },
]
const languageLabel = (code: string | undefined) =>
  LANGUAGES.find((language) => language.code === code)?.label ?? code ?? '-'
const languageRank = (code: string | undefined) => {
  const rank = LANGUAGES.findIndex((language) => language.code === code)
  return rank === -1 ? LANGUAGES.length : rank
}

/** Grouped by language, oldest version first, so each language's history reads top to bottom. */
const rows = computed(() =>
  [...store.terms].sort(
    (a, b) =>
      languageRank(a.locale) - languageRank(b.locale) ||
      (a.version ?? '').localeCompare(b.version ?? '', undefined, { numeric: true }),
  ),
)

const version = ref('')
const selectedLocale = ref('en')
const file = ref<File | null>(null)
const uploading = ref(false)

onMounted(() => store.load())

/**
 * The upload gate is two-tier, like the other admin forms: `version` and
 * `file` are the fields the backend needs; `selectedLocale` always carries a
 * default and so is never "empty". Submit stays reachable whatever is filled
 * in — a press with either gap missing shows the loud inline error and posts
 * nothing, never a disabled control.
 */
const versionMissing = computed(() => version.value.trim() === '')
const fileMissing = computed(() => !file.value)
const pressFailed = ref(false)
const versionInputEl = ref<HTMLInputElement | null>(null)
const fileInputEl = ref<HTMLInputElement | null>(null)
const chooseFileEl = ref<HTMLButtonElement | null>(null)

/**
 * asr-service takes Quarkus's default 10 MB request body. That limit counts the whole multipart request (the
 * version and locale fields and the part headers too), so the file itself must stay a little under it, or a PDF
 * the dropzone accepts is refused by the server.
 */
const MAX_FILE_BYTES = 10 * 1024 * 1024 - 64 * 1024

/** The last file the dropzone refused, and why; cleared by the next accepted file. */
const rejection = ref<{ reason: 'notPdf' | 'tooLarge'; name: string } | null>(null)
const dropzoneEl = ref<HTMLElement | null>(null)
/** dragenter/dragleave fire for every child the pointer crosses, so count them rather than toggle. */
const dragDepth = ref(0)
const dragging = computed(() => dragDepth.value > 0)

const fileInvalid = computed(() => !!rejection.value || (pressFailed.value && fileMissing.value))

/** "terms.pdf · 227 KB" for the chosen file, the size in the UI language's number format. */
const chosenFileMeta = computed(() => {
  if (!file.value) return ''
  const bytes = file.value.size
  const format = new Intl.NumberFormat(locale.value, { maximumFractionDigits: 1 })
  const size =
    bytes < 1024 * 1024 ? `${format.format(Math.max(1, Math.round(bytes / 1024)))} KB` : `${format.format(bytes / 1024 / 1024)} MB`
  return `${file.value.name} · ${size}`
})

/** Opens the chosen file from the browser's memory, so the admin can check it before anything is sent. */
function viewChosenFile() {
  if (!file.value) return
  const url = URL.createObjectURL(file.value)
  window.open(url, '_blank', 'noopener')
  // The new tab has its own copy once it has loaded; a minute is ample and keeps the blob from leaking.
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}

function removeChosenFile() {
  file.value = null
  if (fileInputEl.value) fileInputEl.value.value = ''
  nextTick(() => chooseFileEl.value?.focus())
}

// Every opening starts from an empty form, not from the last attempt.
watch(uploadOpen, (open) => {
  if (!open) return
  version.value = ''
  selectedLocale.value = 'en'
  file.value = null
  rejection.value = null
  dragDepth.value = 0
  pressFailed.value = false
  store.uploadError = null
})

/**
 * While the dialog is open, a file dropped beside the dropzone must not be opened by the browser (which would
 * navigate away from the admin) nor accepted: outside the dropzone the cursor says "no drop". Same rule as
 * BulkUploadPanel's dropzone.
 */
function blockStrayDrag(event: Event) {
  event.preventDefault()
  const transfer = (event as DragEvent).dataTransfer
  if (transfer && !dropzoneEl.value?.contains(event.target as Node)) transfer.dropEffect = 'none'
}

watch(uploadOpen, (open) => {
  const toggle = open ? document.addEventListener : document.removeEventListener
  toggle.call(document, 'dragover', blockStrayDrag)
  toggle.call(document, 'drop', blockStrayDrag)
})

onUnmounted(() => {
  document.removeEventListener('dragover', blockStrayDrag)
  document.removeEventListener('drop', blockStrayDrag)
})

async function handleUpload() {
  if (versionMissing.value || fileMissing.value) {
    pressFailed.value = true
    await nextTick()
    // The file input itself is hidden behind the dropzone, so focus lands on the button that opens it.
    ;(versionMissing.value ? versionInputEl.value : chooseFileEl.value)?.focus()
    return
  }
  pressFailed.value = false
  uploading.value = true
  try {
    await store.create(version.value, selectedLocale.value, file.value!)
    uploadOpen.value = false
  } catch (error) {
    console.error('Upload failed', error)
  } finally {
    uploading.value = false
  }
}

function onFileChange(e: Event) {
  const chosen = (e.target as HTMLInputElement).files?.[0]
  if (chosen) acceptFile(chosen)
}

/** A dropped file takes the same road as a chosen one, refusal rules included. */
function onDrop(event: DragEvent) {
  dragDepth.value = 0
  const dropped = event.dataTransfer?.files?.[0]
  if (dropped) acceptFile(dropped)
}

function acceptFile(chosen: File) {
  const isPdf = chosen.type === 'application/pdf' || chosen.name.toLowerCase().endsWith('.pdf')
  const reason = !isPdf ? 'notPdf' : chosen.size > MAX_FILE_BYTES ? 'tooLarge' : null
  if (reason) {
    // A refused file replaces whatever was chosen before, so Upload can never send a file the admin did not mean.
    file.value = null
    if (fileInputEl.value) fileInputEl.value.value = ''
    rejection.value = { reason, name: chosen.name }
    return
  }
  rejection.value = null
  file.value = chosen
}

async function viewTerms(documentId: string, fileName: string) {
  try {
    await openDocumentInNewTab(documentId, fileName)
  } catch (error) {
    console.error('Failed to view terms', error)
  }
}

async function setAsCurrent(id: string) {
  try {
    await store.setCurrent(id)
  } catch (error) {
    console.error('Failed to set current', error)
  }
}

const COLUMNS = 'grid grid-cols-[0.7fr_1.1fr_2fr_1fr_1fr_64px] gap-3'
</script>

<template>
  <section>
    <div
      v-if="store.loadError"
      data-testid="terms-load-error"
      class="mb-6 rounded-control bg-status-rejected-soft p-4 text-body text-status-rejected"
    >
      {{ errorMessage(t, te, store.loadError) }}
    </div>

    <div class="rounded-card border border-line bg-white">
      <div
        :class="COLUMNS"
        class="border-b border-line px-6 py-4 font-mono text-mono-table-header font-medium uppercase tracking-mono-sm text-ink-muted"
      >
        <span>{{ t('termsAndConditions.version') }}</span>
        <span>{{ t('termsAndConditions.language') }}</span>
        <span>{{ t('termsAndConditions.fileName') }}</span>
        <span>{{ t('termsAndConditions.createdAt') }}</span>
        <span>{{ t('termsAndConditions.statusColumn') }}</span>
        <span class="text-right">{{ t('termsAndConditions.actions') }}</span>
      </div>
      <div v-if="rows.length === 0" class="px-6 py-8 text-center text-body text-ink-muted">
        {{ t('termsAndConditions.list.empty') }}
      </div>
      <div
        v-for="tc in rows"
        :key="tc.id"
        :data-testid="`terms-row-${tc.id}`"
        :class="COLUMNS"
        class="relative items-center border-b border-line-soft px-6 py-4 last:border-b-0"
      >
        <span class="font-mono text-body text-ink">{{ tc.version }}</span>
        <span class="text-body text-ink">{{ languageLabel(tc.locale) }}</span>
        <button
          @click="viewTerms(tc.documentId!, tc.fileName!)"
          class="truncate text-left text-body font-medium text-accent hover:underline"
          :title="tc.fileName"
        >
          {{ tc.fileName }}
        </button>
        <span class="text-body text-ink-secondary">
          {{ tc.createdAt ? formatDate(tc.createdAt, locale) : '-' }}
        </span>
        <span>
          <span
            class="inline-flex items-center rounded-pill px-2 py-0.5 font-mono text-mono-chip font-medium uppercase"
            :class="tc.isCurrent ? 'bg-status-approved-soft text-status-approved' : 'bg-surface-muted text-ink-secondary'"
          >
            {{ tc.isCurrent ? t('termsAndConditions.isCurrent') : t('termsAndConditions.status.inactive') }}
          </span>
        </span>
        <div class="flex justify-end">
          <MoreActionsMenu
            v-if="!tc.isCurrent"
            variant="queue-row"
            :label="t('termsAndConditions.rowMenu', { version: tc.version, language: languageLabel(tc.locale) })"
            :trigger-testid="`terms-menu-${tc.id}`"
          >
            <MoreActionsItem :data-testid="`terms-set-current-${tc.id}`" @select="setAsCurrent(tc.id!)">
              {{ t('termsAndConditions.setCurrent') }}
            </MoreActionsItem>
          </MoreActionsMenu>
        </div>
      </div>
    </div>

    <!-- PrimeVue Dialog owns the modal-dialog contract (focus trap, Escape,
         mask-click and focus restore); this tab only toggles `visible`. -->
    <Dialog
      v-model:visible="uploadOpen"
      modal
      dismissable-mask
      append-to="self"
      :draggable="false"
      :show-header="false"
      data-testid="terms-upload-modal"
      class="w-full max-w-2xl rounded-modal p-8 shadow-modal"
    >
      <h2 class="mb-5 text-modal-title font-bold tracking-title-soft text-ink">{{ t('termsAndConditions.upload') }}</h2>
      <div
        v-if="store.uploadError"
        class="mb-4 rounded-control bg-status-rejected-soft p-4 text-body text-status-rejected"
        data-testid="upload-error"
      >
        {{ t('termsAndConditions.uploadFailed') }}: {{ errorMessage(t, te, store.uploadError) }}
      </div>
      <form @submit.prevent="handleUpload" class="flex flex-col gap-4">
        <div class="grid grid-cols-2 gap-4">
          <label class="flex flex-col gap-1.5 text-meta font-medium text-ink">
            <span class="flex items-center gap-2">
              {{ t('termsAndConditions.version') }}
              <RequiredMarker v-if="versionMissing" field="version" />
            </span>
            <input
              ref="versionInputEl"
              v-model="version"
              type="text"
              data-testid="field-version"
              :placeholder="t('termsAndConditions.versionPlaceholder')"
              class="h-(--control-h) rounded-control border border-line px-3 text-body focus:outline-accent"
            />
            <span
              v-if="pressFailed && versionMissing"
              data-testid="error-version"
              role="alert"
              class="text-note font-medium text-status-rejected"
            >
              {{ t('common.errors.fieldRequired') }}
            </span>
          </label>
          <label class="flex flex-col gap-1.5 text-meta font-medium text-ink">
            {{ t('termsAndConditions.locale') }}
            <select
              v-model="selectedLocale"
              class="h-(--control-h) rounded-control border border-line bg-white px-2 text-body focus:outline-accent"
            >
              <option v-for="language in LANGUAGES" :key="language.code" :value="language.code">
                {{ language.label }}
              </option>
            </select>
          </label>
        </div>
        <div class="flex flex-col gap-1.5">
          <span class="flex items-center gap-2 text-meta font-medium text-ink">
            {{ t('termsAndConditions.file') }}
            <RequiredMarker v-if="fileMissing" field="file" />
          </span>
          <!-- The whole card takes a dropped PDF, also over a chosen file to replace it. Empty, it offers the (hidden)
               file picker; with a file chosen, it confirms it and offers to view or remove it. -->
          <div
            ref="dropzoneEl"
            data-testid="terms-dropzone"
            :data-state="dragging ? 'dragging' : fileInvalid ? 'error' : file ? 'chosen' : 'empty'"
            class="flex items-center gap-4 rounded-card border px-5 py-5 transition-colors"
            :class="
              dragging
                ? 'border-dashed border-accent bg-accent-soft'
                : fileInvalid
                  ? 'border-dashed border-status-rejected bg-status-rejected-soft'
                  : file
                    ? 'border-line-strong bg-white'
                    : 'border-dashed border-line-strong bg-white'
            "
            @dragenter.prevent="dragDepth++"
            @dragleave="dragDepth = Math.max(0, dragDepth - 1)"
            @dragover.prevent
            @drop.prevent="onDrop"
          >
            <input
              ref="fileInputEl"
              type="file"
              data-testid="field-file"
              accept="application/pdf,.pdf"
              class="hidden"
              @change="onFileChange"
            />
            <template v-if="file && !dragging">
              <div
                class="flex h-12 w-12 shrink-0 items-center justify-center rounded-control bg-status-approved-soft"
                aria-hidden="true"
              >
                <svg
                  width="20"
                  height="20"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  class="stroke-status-approved"
                >
                  <path d="M5 12.5l4.5 4.5L19 7.5" />
                </svg>
              </div>
              <div class="min-w-0 flex-1">
                <div class="flex items-center gap-3">
                  <span class="truncate text-body-lg font-semibold text-ink" data-testid="terms-dropzone-title">
                    {{ t('termsAndConditions.dropzone.title') }}
                  </span>
                  <span
                    data-testid="terms-file-chosen"
                    class="inline-flex shrink-0 items-center rounded-pill bg-status-approved-soft px-2 py-0.5 font-mono text-mono-chip font-medium uppercase tracking-mono-sm text-status-approved"
                  >
                    {{ t('termsAndConditions.dropzone.ready') }}
                  </span>
                </div>
                <div class="truncate text-meta text-ink-muted" data-testid="terms-file-meta" :title="file.name">
                  {{ chosenFileMeta }}
                </div>
              </div>
              <div class="flex shrink-0 items-center gap-2">
                <button
                  type="button"
                  data-testid="terms-file-view"
                  :aria-label="t('termsAndConditions.dropzone.view', { fileName: file.name })"
                  :title="t('termsAndConditions.dropzone.view', { fileName: file.name })"
                  class="flex size-(--control-h) cursor-pointer items-center justify-center rounded-control border border-line bg-white text-ink hover:bg-canvas"
                  @click="viewChosenFile"
                >
                  <svg
                    width="18"
                    height="18"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12z" />
                    <circle cx="12" cy="12" r="3" />
                  </svg>
                </button>
                <button
                  type="button"
                  data-testid="terms-file-remove"
                  :aria-label="t('termsAndConditions.dropzone.remove', { fileName: file.name })"
                  :title="t('termsAndConditions.dropzone.remove', { fileName: file.name })"
                  class="flex size-(--control-h) cursor-pointer items-center justify-center rounded-control border border-line bg-white text-ink hover:bg-canvas"
                  @click="removeChosenFile"
                >
                  <svg
                    width="18"
                    height="18"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    aria-hidden="true"
                  >
                    <path d="M4 7h16M10 11v6M14 11v6M5 7l1 12a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2l1-12M9 7V4h6v3" />
                  </svg>
                </button>
              </div>
            </template>
            <template v-else>
              <div
                class="flex h-12 w-12 shrink-0 items-center justify-center rounded-control"
                :class="dragging ? 'bg-white' : 'border border-dashed border-line-strong bg-white'"
                aria-hidden="true"
              >
                <svg
                  width="20"
                  height="20"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  :class="dragging ? 'stroke-accent' : 'stroke-ink-muted'"
                >
                  <path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8z" />
                  <path d="M14 3v5h5" />
                </svg>
              </div>
              <div class="min-w-0 flex-1">
                <div class="truncate text-body-lg font-semibold text-ink" data-testid="terms-dropzone-title">
                  {{ dragging ? t('termsAndConditions.dropzone.dropHere') : t('termsAndConditions.dropzone.title') }}
                </div>
                <div class="text-meta text-ink-muted">{{ t('termsAndConditions.dropzone.hint') }}</div>
              </div>
              <button
                ref="chooseFileEl"
                type="button"
                data-testid="terms-choose-file"
                class="inline-flex h-(--control-h-md) shrink-0 cursor-pointer items-center gap-2 rounded-control border border-line-strong bg-white px-4 text-body font-medium text-ink hover:bg-canvas"
                @click="fileInputEl?.click()"
              >
                <svg
                  width="16"
                  height="16"
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path d="M4 20h16M12 16V4M7 9l5-5 5 5" />
                </svg>
                {{ t('termsAndConditions.dropzone.choose') }}
              </button>
            </template>
          </div>
          <span
            v-if="rejection"
            data-testid="error-file-rejected"
            role="alert"
            class="text-note font-medium text-status-rejected"
          >
            {{ t(`termsAndConditions.dropzone.${rejection.reason}`, { fileName: rejection.name }) }}
          </span>
          <span
            v-else-if="pressFailed && fileMissing"
            data-testid="error-file"
            role="alert"
            class="text-note font-medium text-status-rejected"
          >
            {{ t('common.errors.fieldRequired') }}
          </span>
        </div>
        <div class="mt-2 flex justify-end gap-2.5">
          <button
            type="button"
            data-testid="terms-upload-cancel"
            class="h-(--control-h-md) cursor-pointer rounded-control border border-line-strong bg-white px-4 text-body font-medium"
            @click="uploadOpen = false"
          >
            {{ t('details.modal.cancel') }}
          </button>
          <button
            type="submit"
            data-testid="terms-upload-submit"
            :disabled="uploading"
            class="flex h-(--control-h-md) items-center gap-2 rounded-control bg-accent px-6 text-body font-semibold text-white transition-opacity disabled:cursor-not-allowed disabled:opacity-50"
          >
            <svg v-if="uploading" class="-ml-1 mr-2 h-4 w-4 animate-spin text-white" fill="none" viewBox="0 0 24 24">
              <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="4"></circle>
              <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8V0C5.373 0 0 5.373 0 12h4zm2 5.291A7.962 7.962 0 014 12H0c0 3.042 1.135 5.824 3 7.938l3-2.647z"></path>
            </svg>
            {{ uploading ? t('termsAndConditions.uploading') : t('termsAndConditions.submit') }}
          </button>
        </div>
      </form>
    </Dialog>
  </section>
</template>
