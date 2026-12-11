<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

import DocumentPreviewModal from '@/components/DocumentPreviewModal.vue'
import ParticipantDetailsGroups from '@/components/ParticipantDetailsGroups.vue'
import ParticipantStatusChip from '@/components/ParticipantStatusChip.vue'
import ParticipantSuspendedBanner from '@/components/ParticipantSuspendedBanner.vue'
import ServiceUnavailable from '@/components/ServiceUnavailable.vue'
import { useDocumentPreview } from '@/composables/useDocumentPreview'
import { onboardingDataSource } from '@/data'
import type { ParticipantProfile } from '@/data'
import { formatDate } from '@/lib/format'
import { useParticipantsStore } from '@/stores/participants'
import { ATTRIBUTE_STATUS_CHIP } from '@/lib/evidenceVocabulary'
import {
  attentionCount,
  basicsSections,
  contactRows,
  documentRows,
  evidenceRows,
  hasDocument,
  identifierRows,
  oldestEvidenceDate,
  type DocumentRow,
} from '@/views/participant/profileRows'

/**
 * Variant C ("summary strip, then tabs"), rewritten for production from
 * COMP-386/D5's throwaway prototype — NOT lifted verbatim. A persistent
 * header answers the two questions a participant actually arrives with (am I
 * active? is the register current?); the sections below are tabs, matching
 * the RequestDetailsView tab-bar precedent already in this codebase.
 *
 * Read-only: no editing (COMP-26..33), no token exchange (D4), no masking
 * mechanism (each row goes through {@link ../profileRows}'s explicit
 * row-list shape instead, so a later `masked` flag is one branch rather than
 * a re-layout). StatusChip/CheckOutcomeIcon are deliberately
 * NOT used here — they are typed to the onboarding-request lifecycle
 * (OnboardingStatus), not `Participant.Status` or the attribute-validation
 * enums this page renders; colour agreement instead comes from the shared
 * status-* theme tokens via lib/evidenceVocabulary.ts and
 * ParticipantStatusChip.
 *
 * TWO THINGS THE PAYLOAD CANNOT ANSWER, flagged rather than fabricated:
 *   - the prototype's "Register anchor" line named the ONE identifier the
 *     register keys the organisation on. `ParticipantIdentifierResp` flags the
 *     primary identifier (`primary`), but this view does not render or rank by
 *     it: the identifiers tab lists them in payload order, and the prototype's
 *     anchor copy was dropped rather than designed without a decision on how a
 *     primary identifier should look.
 *   - `LegalEntityResp.verified` is on the wire but not rendered: a bare
 *     boolean with no stated verifier or date has no participant-facing
 *     meaning, and the identifiers tab already answers "what was checked, by
 *     whom, when" per attribute via its validation-status chips. Inventing
 *     copy for it would be inventing the claim it makes.
 *
 * COMP-954 (2026-08-31 design drop): the standalone "Verification" tab is
 * gone — its evidence rows duplicated what the identifiers tab's
 * validation-status chips already say — and a read-only Documents tab takes
 * its slot, listing only the Document-typed evidence entries (the uploaded
 * files) with View/Download actions. The attention tile's "Verificatie →"
 * link now opens the identifiers tab, the closest surviving surface for "what
 * needs attention" (INFERRED — the ticket did not name this consequence of
 * dropping the verification tab).
 *
 * COMP-956: "My systems" (formerly this view's fifth tab) is promoted to its
 * own routed screen ({@link ./ParticipantSystemsView.vue}), reachable from the
 * participant sidebar rather than a tab here. This view now
 * renders exactly four tabs: Details, Documents, Identifiers,
 * Contact.
 */
const props = defineProps<{ participantId?: string }>()

const { t, te, locale } = useI18n()
const participants = useParticipantsStore()

type LoadStatus = 'loading' | 'ready' | 'not-found' | 'error'
const status = ref<LoadStatus>('loading')
const profile = ref<ParticipantProfile | undefined>()

const TABS = ['basics', 'documents', 'identifiers', 'contacts'] as const
const activeTab = ref<(typeof TABS)[number]>('basics')

async function load(participantId: string | undefined) {
  activeTab.value = 'basics'
  if (!participantId) {
    status.value = 'not-found'
    profile.value = undefined
    return
  }
  status.value = 'loading'
  try {
    const found = await onboardingDataSource.getParticipantProfile(participantId)
    profile.value = found
    status.value = found ? 'ready' : 'not-found'
  } catch {
    status.value = 'error'
  }
}

watch(() => props.participantId, load, { immediate: true })

const evidence = computed(() => (profile.value ? evidenceRows(t, te, profile.value) : []))
const attention = computed(() => (profile.value ? attentionCount(profile.value) : 0))
const oldestDate = computed(() => oldestEvidenceDate(evidence.value))

const basics = computed(() => (profile.value ? basicsSections(t, locale.value, profile.value) : []))
const contacts = computed(() => contactRows(t, profile.value?.contacts ?? []))
const identifiers = computed(() => identifierRows(t, profile.value?.identifiers ?? []))
const terms = computed(() => profile.value?.termsAndConditions)

/**
 * The Documents tab: the shared {@link documentRows} row-list (also used by the admin
 * {@link ../admin/ParticipantDetailView.vue}) — only the identifiers' Document-typed evidence plus the T&C's
 * own evidence, never the check/derivation evidence the identifiers tab's chips already cover.
 */
const documents = computed<DocumentRow[]>(() => (profile.value ? documentRows(t, te, profile.value) : []))

const {
  previewDocumentId,
  previewDocumentName,
  open: openDocumentPreview,
  close: closeDocumentPreview,
  download: downloadDocumentRow,
} = useDocumentPreview()

/** The chip geometry the identifier and T&C verdict rows share; only the colour differs, and that comes from a token map. */
const ATTRIBUTE_CHIP_SHAPE = 'shrink-0 rounded-[20px] px-[9px] py-[3px] font-mono text-[10px] font-medium uppercase'
</script>

<template>
  <div data-testid="participant-profile" class="px-5 py-5 desktop:px-7 desktop:py-7 wide:px-10 wide:py-8">
    <ParticipantSuspendedBanner :participant-id="props.participantId ?? participants.soleParticipantId" />
    <div
      v-if="status === 'loading'"
      data-testid="participant-profile-loading"
      class="py-14 text-center text-[13.5px] text-ink-secondary"
    >
      {{ t('participant.profile.loading') }}
    </div>

    <ServiceUnavailable v-else-if="status === 'error'" @retry="load(props.participantId)" />

    <div
      v-else-if="status === 'not-found'"
      data-testid="participant-profile-not-found"
      class="rounded-[13px] border border-line bg-white px-6 py-8"
    >
      <h1 class="text-modal-title font-semibold text-ink">{{ t('participant.profile.notFound.title') }}</h1>
      <p class="mt-2 max-w-[52ch] text-[13.5px] leading-relaxed text-ink-secondary">
        {{ t('participant.profile.notFound.body') }}
      </p>
    </div>

    <template v-else-if="profile">
      <!-- HEAD: the screen is named for what it shows; the organisation's own name sits in the strip below -->
      <div class="mb-[22px]">
        <h1 class="text-page-title font-bold tracking-[-0.02em] text-ink">{{ t('participant.profile.page.title') }}</h1>
        <p data-testid="participant-profile-lead" class="mt-1.5 text-[14px] text-ink-secondary">
          {{ t('participant.profile.page.lead') }}
        </p>
      </div>

      <!-- SUMMARY STRIP -->
      <section
        data-testid="participant-profile-header"
        class="mb-5 rounded-[14px] border border-line bg-white px-7 py-6"
      >
        <div class="flex flex-col gap-4 wide:flex-row wide:items-start wide:justify-between wide:gap-6">
          <div class="min-w-0">
            <div class="flex flex-wrap items-center gap-3">
              <h2 class="text-detail-title font-bold tracking-[-0.02em] text-ink">
                {{ profile.legalEntity?.primaryLegalName }}
              </h2>
              <ParticipantStatusChip
                v-if="profile.status"
                :status="profile.status"
                test-id="participant-status-chip"
              />
            </div>
            <p class="mt-[7px] max-w-[62ch] text-[13.5px] leading-relaxed text-ink-secondary">
              {{
                profile.status
                  ? t(`participant.profile.status.${profile.status}.body`, {
                      name: profile.legalEntity?.primaryLegalName ?? '',
                    })
                  : ''
              }}
            </p>
          </div>

          <div
            data-testid="participant-attention-tile"
            class="w-full rounded-[12px] px-[18px] py-[15px] wide:w-[240px] wide:shrink-0"
            :class="attention ? 'bg-status-review-soft' : 'bg-status-approved-soft'"
          >
            <div
              class="text-[13.5px] font-semibold"
              :class="attention ? 'text-status-review' : 'text-status-approved'"
            >
              {{
                attention === 0
                  ? t('participant.profile.allCurrent')
                  : attention === 1
                    ? t('participant.profile.attentionOne')
                    : t('participant.profile.attentionMany', { count: attention })
              }}
            </div>
            <div v-if="oldestDate" class="mt-[5px] font-mono text-[11px] text-ink-secondary">
              {{ t('participant.profile.verifiedOn', { date: formatDate(oldestDate, locale) }) }}
            </div>
            <button
              type="button"
              data-testid="participant-verification-link"
              class="mt-[9px] cursor-pointer text-[12.5px] font-medium underline"
              :class="attention ? 'text-status-review' : 'text-status-approved'"
              @click="activeTab = 'identifiers'"
            >
              {{ t('participant.profile.sections.identifiers') }} →
            </button>
          </div>
        </div>
      </section>

      <!-- TABS -->
      <section class="overflow-hidden rounded-[13px] border border-line bg-white">
        <div class="flex overflow-x-auto border-b border-line px-5 wide:overflow-visible" role="tablist">
          <button
            v-for="tab in TABS"
            :key="tab"
            type="button"
            role="tab"
            :aria-selected="activeTab === tab"
            :data-testid="`participant-tab-${tab}`"
            class="-mb-px mr-5 flex cursor-pointer items-center gap-[6px] border-b-2 px-1 py-[15px] text-[14.5px] last:mr-0"
            :class="
              activeTab === tab
                ? 'border-accent font-bold text-ink'
                : 'border-transparent font-medium text-ink-secondary'
            "
            @click="activeTab = tab"
          >
            {{ t(`participant.profile.sections.${tab}`) }}
            <span
              v-if="tab === 'documents'"
              class="rounded-[20px] bg-canvas px-[6px] py-px font-mono text-[10px] font-normal text-ink-faint"
              >{{ documents.length }}</span
            >
          </button>
        </div>

        <!-- Basisgegevens -->
        <div v-if="activeTab === 'basics'" data-testid="participant-panel-basics" class="flex flex-col gap-3 p-5">
          <ParticipantDetailsGroups :sections="basics" />
          <p data-testid="participant-basics-footer-note" class="mt-1 text-[12.5px] text-ink-muted">
            {{ t('participant.profile.page.detailsFootnote') }}
          </p>
        </div>

        <!-- Identifiers -->
        <div v-else-if="activeTab === 'identifiers'" data-testid="participant-panel-identifiers" class="flex flex-col gap-[10px] p-5">
          <div
            v-for="identifier in identifiers"
            :key="identifier.key"
            data-testid="participant-identifier-row"
            class="flex items-center gap-[13px] rounded-[11px] border border-line px-4 py-[14px]"
          >
            <span class="min-w-0 flex-1">
              <span data-testid="participant-identifier-scheme" class="block text-[13.5px] font-semibold text-ink">{{
                identifier.schemeName
              }}</span>
              <span v-if="identifier.description" class="block text-[12px] text-ink-secondary">{{
                identifier.description
              }}</span>
              <span class="block font-mono text-[11px] text-ink-muted">{{ identifier.uri }}</span>
            </span>
            <span data-testid="participant-identifier-value" class="shrink-0 font-mono text-[14px] text-ink">{{
              identifier.value
            }}</span>
            <span
              v-if="identifier.validationStatus"
              data-testid="participant-identifier-status"
              :class="[ATTRIBUTE_CHIP_SHAPE, ATTRIBUTE_STATUS_CHIP[identifier.validationStatus]]"
              >{{ t(`participant.profile.identifierStatus.${identifier.validationStatus}`) }}</span
            >
          </div>
          <div
            v-if="terms"
            class="flex items-center gap-[13px] rounded-[11px] border border-line px-4 py-[14px]"
          >
            <span class="min-w-0 flex-1">
              <span class="block text-[13.5px] font-semibold text-ink">{{ t('participant.profile.terms') }}</span>
              <span v-if="terms.signedAt" class="block text-[11.5px] text-ink-muted"
                >{{ t('participant.profile.fields.signedOn') }} {{ formatDate(terms.signedAt, locale) }}</span
              >
            </span>
            <span
              v-if="terms.validationStatus"
              :class="[ATTRIBUTE_CHIP_SHAPE, ATTRIBUTE_STATUS_CHIP[terms.validationStatus]]"
              >{{ t(`participant.profile.identifierStatus.${terms.validationStatus}`) }}</span
            >
          </div>
        </div>

        <!-- Documents (COMP-954): only the Document-typed evidence entries — the uploaded files themselves. -->
        <div v-else-if="activeTab === 'documents'" data-testid="participant-panel-documents">
          <p v-if="documents.length === 0" class="p-6 text-[13px] leading-relaxed text-ink-secondary">
            {{ t('participant.profile.empty.documents') }}
          </p>
          <div v-else class="flex flex-col gap-[10px] p-5">
            <div
              v-for="document in documents"
              :key="document.key"
              data-testid="document-row"
              class="flex items-center gap-[13px] rounded-[11px] border border-line px-4 py-[14px]"
            >
              <span class="min-w-0 flex-1">
                <span class="block text-[13.5px] font-semibold text-ink">{{ document.name }}</span>
                <span data-testid="document-meta" class="block text-[11px] text-ink-muted"
                  >{{ document.type }}<template
                    v-if="document.sharedAt"
                  >
                    · {{ t('participant.profile.documentsSharedOn') }} {{ formatDate(document.sharedAt, locale) }}</template
                  ></span
                >
              </span>
              <button
                v-if="hasDocument(document)"
                type="button"
                data-testid="document-view-button"
                class="shrink-0 cursor-pointer text-[12.5px] font-medium text-accent underline"
                @click="openDocumentPreview(document)"
              >
                {{ t('participant.profile.documentsView') }}
              </button>
              <button
                v-if="hasDocument(document)"
                type="button"
                data-testid="document-download-button"
                class="shrink-0 cursor-pointer text-[12.5px] font-medium text-accent underline"
                @click="downloadDocumentRow(document)"
              >
                {{ t('participant.profile.documentsDownload') }}
              </button>
            </div>
          </div>
        </div>

        <!-- Contacten -->
        <div v-else-if="activeTab === 'contacts'" data-testid="participant-panel-contacts" class="p-5">
          <p v-if="contacts.length === 0" class="max-w-[56ch] text-[13px] leading-relaxed text-ink-secondary">
            {{ t('participant.profile.empty.contacts') }}
          </p>
          <div v-else class="flex flex-col gap-[10px]">
            <div
              v-for="row in contacts"
              :key="row.key"
              class="rounded-[11px] border border-line px-4 py-[14px]"
            >
              <div class="text-[12px] font-mono uppercase tracking-[0.06em] text-ink-muted">{{ row.label }}</div>
              <div class="mt-[4px] text-[13px] text-ink">{{ row.value }}</div>
            </div>
          </div>
        </div>
      </section>
    </template>

    <DocumentPreviewModal
      v-if="previewDocumentId"
      :document-id="previewDocumentId"
      :file-name="previewDocumentName"
      @close="closeDocumentPreview"
    />
  </div>
</template>
