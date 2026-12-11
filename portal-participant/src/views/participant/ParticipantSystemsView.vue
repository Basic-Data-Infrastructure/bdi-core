<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'

import Alert from '@/components/Alert.vue'
import ParticipantSuspendedBanner from '@/components/ParticipantSuspendedBanner.vue'
import ServiceUnavailable from '@/components/ServiceUnavailable.vue'
import EmptyState from '@/components/EmptyState.vue'
import RequiredMarker from '@/components/RequiredMarker.vue'
import StatusChip from '@/components/StatusChip.vue'
import ValidationSummary from '@/components/ValidationSummary.vue'
import { requiredMarkerId } from '@/components/requiredMarker'
import {
  focusFirstProblem,
  requiredFieldProblems,
  type FieldProblem,
  type RequiredFieldSpec,
} from '@/lib/requiredFieldValidation'
import { onboardingDataSource } from '@/data'
import type { System } from '@/data'
import { useParticipantsStore } from '@/stores/participants'

/**
 * COMP-956 (2026-08-31 design drop): "My systems" promoted off
 * {@link ../ParticipantProfileView.vue}'s tab set onto its own route. The
 * content below is that tab's, relocated verbatim — same data-testids, same
 * add/suspend/archive-adjacent behaviour (COMP-39/COMP-42/COMP-43 themselves
 * live on SystemDetailView and are untouched) — only the loading shell and the
 * surrounding page chrome are new, matching ParticipantProfileView's own
 * loading/not-found/error states so the two screens read as one space.
 */
const props = defineProps<{ participantId?: string }>()

const { t } = useI18n()
const router = useRouter()
const participants = useParticipantsStore()

type LoadStatus = 'loading' | 'ready' | 'not-found' | 'error'
const status = ref<LoadStatus>('loading')
const systems = ref<System[]>([])

const isSuspended = computed(() => participants.isSuspended(props.participantId ?? participants.soleParticipantId))

/**
 * COMP-481: this screen only ever needed the systems list, never the rest of
 * the profile (legal entity, contacts, identifiers, T&C) — {@link
 * onboardingDataSource.listMySystems} reads exactly that through its own
 * dedicated endpoint instead of assembling the whole profile just to reach
 * `linkedSystems.m2mClients`. `undefined` means unknown/not-mine, same
 * 404/403-collapsing convention `getParticipantProfile` uses.
 */
async function load(participantId: string | undefined) {
  await participants.ensureLoaded()
  if (!participantId) {
    status.value = 'not-found'
    systems.value = []
    return
  }
  status.value = 'loading'
  try {
    const found = await onboardingDataSource.listMySystems(participantId)
    systems.value = found ?? []
    status.value = found ? 'ready' : 'not-found'
  } catch {
    status.value = 'error'
  }
}

watch(() => props.participantId, load, { immediate: true })

const systemsCount = computed(() => systems.value.length)

const showAddSystemModal = ref(false)
const newSystemName = ref('')
const newSystemNote = ref('')
const isCreatingSystem = ref(false)
const addSystemError = ref<string | null>(null)
const formEl = ref<HTMLFormElement | null>(null)

/** The system-name field: its test id, the input's element id and its marker's id derive from this. */
const ADD_SYSTEM_FIELD = 'add-system-name'

const fieldSpecs = computed<RequiredFieldSpec[]>(() => [
  {
    name: ADD_SYSTEM_FIELD,
    labelKey: 'participant.profile.addSystemModal.nameLabel',
    value: newSystemName.value,
  },
])

const localProblems = computed(() => requiredFieldProblems(fieldSpecs.value))

/**
 * "There is nothing to create", in one place (COMP-826): the marker's
 * visibility, the input's aria-describedby and the create no-op all read this,
 * so none of them can drift into disagreeing about what counts as empty.
 */
const isSystemNameBlank = computed(() =>
  localProblems.value.some((problem) => problem.name === ADD_SYSTEM_FIELD && problem.kind === 'missing'),
)
const pressFailed = ref(false)
const summaryProblems = computed<FieldProblem[]>(() => (pressFailed.value ? localProblems.value : []))

/** Set by a press with a blank name; cleared as soon as the name is edited. */
const showNameError = computed(() => pressFailed.value && isSystemNameBlank.value)
watch(newSystemName, () => {
  pressFailed.value = false
})

const nameErrorId = `${ADD_SYSTEM_FIELD}-error`

/** The ids of the marker and the inline error while they are rendered; nothing once both are gone. */
const systemNameDescribedBy = computed(() => {
  const ids = [
    isSystemNameBlank.value ? requiredMarkerId(ADD_SYSTEM_FIELD) : undefined,
    showNameError.value ? nameErrorId : undefined,
  ].filter((id): id is string => id !== undefined)
  return ids.length > 0 ? ids.join(' ') : undefined
})

function openAddSystemModal() {
  newSystemName.value = ''
  newSystemNote.value = ''
  pressFailed.value = false
  addSystemError.value = null
  showAddSystemModal.value = true
}

function closeAddSystemModal() {
  showAddSystemModal.value = false
  newSystemName.value = ''
  newSystemNote.value = ''
  pressFailed.value = false
  addSystemError.value = null
}

/**
 * An empty name leaves the button reachable and a press on it sends
 * no request: it says what is missing with an inline field error and a validation summary,
 * and moves focus to the first missing field. isCreatingSystem keeps guarding the repeat
 * press that the disabled attribute used to cover.
 */
async function addSystem() {
  if (isCreatingSystem.value || isSuspended.value) return
  if (localProblems.value.length > 0) {
    pressFailed.value = true
    await nextTick()
    focusFirstProblem(formEl.value ?? document, localProblems.value)
    return
  }
  const participantId = props.participantId
  if (!participantId) return
  isCreatingSystem.value = true
  addSystemError.value = null
  try {
    const note = newSystemNote.value.trim()
    const system = await onboardingDataSource.createMySystem(
      participantId,
      newSystemName.value.trim(),
      note === '' ? undefined : note,
    )
    closeAddSystemModal()
    router.push({ name: 'system-detail', params: { systemId: system.id } })
  } catch {
    // The generic sentence only: a raw backend message is not copy a participant can act on.
    addSystemError.value = t('participant.profile.systemsPage.actionFailed')
  } finally {
    isCreatingSystem.value = false
  }
}
</script>

<template>
  <div data-testid="participant-systems" class="px-5 py-5 desktop:px-7 desktop:py-7 wide:px-10 wide:py-8">
    <ParticipantSuspendedBanner :participant-id="props.participantId ?? participants.soleParticipantId" />
    <div
      v-if="status === 'loading'"
      data-testid="participant-systems-loading"
      class="py-14 text-center text-[13.5px] text-ink-secondary"
    >
      {{ t('participant.profile.loading') }}
    </div>

    <ServiceUnavailable v-else-if="status === 'error'" @retry="load(props.participantId)" />

    <div
      v-else-if="status === 'not-found'"
      data-testid="participant-systems-not-found"
      class="rounded-[13px] border border-line bg-white px-6 py-8"
    >
      <h1 class="text-modal-title font-semibold text-ink">{{ t('participant.profile.notFound.title') }}</h1>
      <p class="mt-2 max-w-[52ch] text-[13.5px] leading-relaxed text-ink-secondary">
        {{ t('participant.profile.notFound.body') }}
      </p>
    </div>

    <section v-else-if="status === 'ready'" data-testid="participant-panel-systems">
      <div class="mb-[22px] flex flex-wrap items-start justify-between gap-5">
        <div>
          <h1 class="text-[26px] font-bold tracking-[-0.02em] text-ink">{{ t('participant.profile.systemsPage.title') }}</h1>
          <p class="mt-1 text-[14px] text-ink-secondary">{{ t('participant.profile.systemsPage.lead') }}</p>
        </div>
        <button
          v-if="!isSuspended"
          data-testid="add-system-button"
          class="cursor-pointer rounded-[9px] bg-accent px-4 py-2 text-[13px] font-semibold text-white transition-opacity hover:opacity-90"
          @click="openAddSystemModal"
        >
          {{ t('participant.profile.addSystem') }}
        </button>
      </div>

      <div v-if="systemsCount === 0" class="rounded-[13px] border border-line bg-white">
        <EmptyState
          data-testid="participant-systems-empty"
          :heading="t('participant.profile.empty.systemsHeading')"
          :hint="t('participant.profile.empty.systems')"
        />
      </div>
      <template v-else>
        <div class="flex flex-col gap-3">
          <div
            v-for="system in systems"
            :key="system.id"
            data-testid="participant-system-row"
            class="flex flex-col items-start gap-3 rounded-[13px] border border-line bg-surface px-5 py-4 desktop:flex-row desktop:items-center desktop:gap-4"
            :class="{ 'opacity-60': system.archived }"
          >
            <div class="min-w-0 flex-1 self-stretch desktop:self-auto" data-testid="participant-system-text">
              <div class="flex flex-wrap items-center gap-2.5">
                <span class="truncate text-[15px] font-semibold text-ink">{{ system.name }}</span>
                <StatusChip data-testid="participant-system-status" :status="system.archived ? 'Archived' : system.suspended ? 'Suspended' : 'Active'" />
              </div>
              <div
                v-if="system.note"
                data-testid="participant-system-note"
                class="mt-1 text-[13px] text-ink-secondary"
              >
                {{ system.note }}
              </div>
              <div class="mt-[5px] truncate font-mono text-[11.5px] text-ink-muted">{{ system.clientId }}</div>
            </div>
            <RouterLink
              :to="{ name: 'system-detail', params: { systemId: system.id } }"
              class="text-[13px] font-medium text-accent no-underline hover:underline"
            >
              {{ t('participant.profile.viewSystem') }} →
            </RouterLink>
          </div>
        </div>
        <p data-testid="participant-systems-footer-note" class="mt-3.5 text-[12.5px] text-ink-muted">
          {{ t('participant.profile.systemsPage.archivedNote') }}
        </p>
      </template>
    </section>

    <!-- ADD SYSTEM MODAL -->
    <div
      v-if="showAddSystemModal"
      class="fixed inset-0 z-10 flex items-center justify-center bg-sidebar/50 p-6"
      role="dialog"
      aria-modal="true"
      data-testid="add-system-modal"
      @click.self="closeAddSystemModal"
    >
      <div class="w-full max-w-[440px] overflow-hidden rounded-[16px] bg-white shadow-xl">
        <div class="px-8 pt-8">
          <h2 class="text-modal-title font-semibold text-ink">{{ t('participant.profile.addSystemModal.title') }}</h2>
          <p class="mt-2 text-[13.5px] leading-relaxed text-ink-secondary">
            {{ t('participant.profile.addSystemModal.body') }}
          </p>
        </div>

        <form ref="formEl" @submit.prevent="addSystem">
          <div data-testid="add-system-form-body" class="px-8 pb-8 pt-6">
            <div class="flex flex-col gap-2">
              <label for="system-name" class="flex items-center gap-2 text-[12.5px] font-medium text-ink">
                {{ t('participant.profile.addSystemModal.nameLabel') }}
                <RequiredMarker v-if="isSystemNameBlank" :field="ADD_SYSTEM_FIELD" />
              </label>
              <input
                id="system-name"
                v-model="newSystemName"
                type="text"
                aria-required="true"
                :aria-invalid="showNameError ? 'true' : undefined"
                :aria-describedby="systemNameDescribedBy"
                class="rounded-[9px] border border-line px-3 py-2 text-[13.5px] focus:border-accent focus:outline-none aria-invalid:border-status-rejected"
                :placeholder="t('participant.profile.addSystemModal.namePlaceholder')"
                data-testid="field-add-system-name"
                autofocus
              />
              <p
                v-if="showNameError"
                :id="nameErrorId"
                data-testid="add-system-name-error"
                class="text-[12.5px] text-status-rejected"
              >
                {{ t('common.errors.fieldRequired') }}
              </p>
            </div>

            <div class="mt-4 flex flex-col gap-2">
              <label for="system-note" class="flex items-baseline justify-between gap-2 text-[12.5px] font-medium text-ink">
                <span data-testid="add-system-note-label">{{ t('participant.profile.addSystemModal.noteLabel') }}</span>
                <span data-testid="add-system-note-optional" class="font-normal text-ink-muted">{{ t('applicant.apply.yourDetails.optional') }}</span>
              </label>
              <input
                id="system-note"
                v-model="newSystemNote"
                type="text"
                class="rounded-[9px] border border-line px-3 py-2 text-[13.5px] focus:border-accent focus:outline-none"
                :placeholder="t('participant.profile.addSystemModal.notePlaceholder')"
                data-testid="add-system-note-input"
              />
            </div>

            <ValidationSummary :problems="summaryProblems" class="mt-4" />

            <Alert v-if="addSystemError" :message="addSystemError" test-id="add-system-error" class="mt-4" />
          </div>

          <div class="flex justify-end gap-3 border-t border-line bg-canvas px-8 py-4">
            <button
              type="button"
              data-testid="add-system-cancel"
              class="cursor-pointer rounded-[9px] border border-line bg-white px-4 py-2 text-[13.5px] font-medium text-ink-secondary hover:text-ink"
              @click="closeAddSystemModal"
            >
              {{ t('participant.profile.addSystemModal.cancel') }}
            </button>
            <button
              type="submit"
              class="flex cursor-pointer items-center justify-center rounded-[9px] bg-accent px-6 py-2 text-[13.5px] font-semibold text-white transition-opacity hover:opacity-90 disabled:opacity-50"
              :disabled="isCreatingSystem"
              data-testid="add-system-submit"
            >
              {{ isCreatingSystem ? t('participant.profile.addSystemModal.submitting') : t('participant.profile.addSystemModal.submit') }}
            </button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>
