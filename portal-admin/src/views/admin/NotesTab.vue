<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'

import { useOnboardingRequestsStore } from '@/stores/onboardingRequests'
import RequiredMarker from '@/components/RequiredMarker.vue'
import { requiredMarkerId } from '@/components/requiredMarker'
import { onboardingDataSource, type OnboardingNote } from '@/data'
import { errorMessage } from '@/lib/errorTranslations'
import { actorLabel } from '@/lib/actorLabel'
import { formatDate } from '@/lib/format'

/**
 * The request-detail screen's Notes tab (COMP-423): free-text admin notes,
 * distinct from the decision's own note (lastDecisionNote) — a note never
 * changes the request's status, and every admin sees every note, not only
 * its author. Loads on mount and re-lists locally after a successful add, so
 * a new note appears without a full page reload.
 */
const props = defineProps<{ requestId: string }>()

/** The note textarea's field name: its test id, its element id and its marker's id all derive from it. */
const NOTE_FIELD = 'note-text'

const emit = defineEmits<{
  success: []
}>()

const requests = useOnboardingRequestsStore()
const { t, te, locale } = useI18n()

const notes = ref<OnboardingNote[]>([])
const loaded = ref(false)
const text = ref('')
/** Why the last add failed, as the caught error; the template translates it, so it follows a language switch. */
const error = ref<unknown>(null)
const submitting = ref(false)

async function load() {
  notes.value = await onboardingDataSource.listNotes(props.requestId)
  loaded.value = true
}

onMounted(load)

/** "Author · date": the author by name, as a former user or as currently unavailable; never the bare sub or a time of day. */
function noteMeta(note: OnboardingNote): string {
  const date = note.createdAt ? formatDate(note.createdAt, locale.value) : ''
  const author = actorLabel(t, { id: note.authorSub, name: note.authorName, resolution: note.authorResolution })
  return [author, date].filter(Boolean).join(' · ')
}

/**
 * "There is nothing to send", in one place (COMP-826): the marker's visibility,
 * the control's aria-describedby and the submit no-op all read this, so none of
 * them can drift into disagreeing about what counts as empty.
 */
const isBlank = computed(() => text.value.trim() === '')

/** The marker takes the error's place, so it shows only while there is no error. */
const showsMarker = computed(() => !error.value && isBlank.value)

/** The marker's id while the marker is rendered; nothing once it is gone. */
const markerDescribedBy = computed(() =>
  showsMarker.value ? requiredMarkerId(NOTE_FIELD) : undefined,
)

/**
 * An empty textarea leaves the button reachable and makes the press a silent
 * no-op — no request, no message — rather than disabling the control
 * (COMP-793). The quiet RequiredMarker is what tells the reader why nothing
 * happened.
 */
async function submit() {
  if (submitting.value || isBlank.value) return
  const trimmed = text.value.trim()
  submitting.value = true
  error.value = null
  try {
    const note = await requests.addNote(props.requestId, trimmed)
    notes.value = [note, ...notes.value]
    text.value = ''
    emit('success')
  } catch (caught) {
    error.value = caught
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="flex flex-col gap-4 p-5">
    <form class="flex flex-col gap-2" @submit.prevent="submit">
      <!-- The label is a real one, only visually hidden: the placeholder already
           carries the same sentence on screen, so naming the control for
           assistive technology must not repeat it visibly (COMP-826). -->
      <label :for="NOTE_FIELD" class="sr-only">{{ t('details.notes.label') }}</label>
      <!-- The test id stays a plain literal while the id/label/marker share the
           NOTE_FIELD constant: the e2e test-id guard (COMP-825) reads a test-id
           bound to a bare identifier as "this file computes its own ids" and then
           admits every testid-shaped literal in the file, class names included. -->
      <textarea
        :id="NOTE_FIELD"
        v-model="text"
        data-testid="note-text"
        rows="3"
        aria-required="true"
        :aria-describedby="markerDescribedBy"
        class="rounded-control border border-line-strong p-3 text-[13px]"
        :placeholder="t('details.notes.placeholder')"
      ></textarea>
      <div class="flex items-center justify-between">
        <p v-if="error" data-testid="note-error" class="text-[12px] text-status-rejected" role="alert">
          {{ errorMessage(t, te, error) }}
        </p>
        <RequiredMarker v-else-if="showsMarker" :field="NOTE_FIELD" />
        <span v-else></span>
        <button
          type="submit"
          data-testid="note-submit"
          class="h-9 cursor-pointer self-end rounded-control bg-accent px-4 text-[13px] font-medium text-white disabled:cursor-not-allowed disabled:opacity-50"
          :disabled="submitting"
        >
          {{ t('details.notes.add') }}
        </button>
      </div>
    </form>

    <p
      v-if="loaded && notes.length === 0"
      data-testid="notes-empty"
      class="text-[13px] text-ink-secondary"
    >
      {{ t('details.notes.empty') }}
    </p>

    <div
      v-for="note in notes"
      :key="note.id"
      data-testid="note-row"
      class="flex flex-col gap-1 rounded-control border border-line p-3"
    >
      <p class="whitespace-pre-wrap text-[13px] text-ink">{{ note.text }}</p>
      <p data-testid="note-meta" class="font-mono text-[11px] text-ink-faint">
        {{ noteMeta(note) }}
      </p>
    </div>
  </div>
</template>
