<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { storeToRefs } from 'pinia'

import StatusChip from '@/components/StatusChip.vue'
import ChangesRequestedCallout from '@/components/ChangesRequestedCallout.vue'
import DocumentPreviewModal from '@/components/DocumentPreviewModal.vue'
import ServiceUnavailable from '@/components/ServiceUnavailable.vue'
import { useMyRequestsStore } from '@/stores/myRequests'
import { errorMessage } from '@/lib/errorTranslations'
import { presentationFor } from '@/lib/presentationFor'
import { isUploadedDocument } from '@/lib/wizardVerification'
import { openWizard } from '@/lib/openWizard'
import type { Evidence } from '@/data'
import { formatDate, regionName, shortRef } from '@/lib/format'

/**
 * The applicant application-status page. Owner-scoped: the request is read by
 * id through the token proxy, never an admin endpoint, and renders
 * per-lifecycle state — one card per status (badge, headline, body, the status's
 * own action, Reference/Submitted meta), the collapsed submitted details, and a
 * footer with Contact and (while still open) Cancel application, all read-only.
 *
 * A SentBack request additionally carries the reviewer's note as an amber
 * callout and a single action, "Update your application", which opens the
 * wizard: every correction and the resubmission happen there, never here.
 */
const props = defineProps<{ id: string }>()

const { t, te, locale } = useI18n()
const router = useRouter()
const store = useMyRequestsStore()
const { current, currentLoaded, currentError } = storeToRefs(store)

// Loaded during setup, not onMounted, so the first render never shows a request left in the store by another page.
store.loadOne(props.id)
watch(
  () => props.id,
  (id) => store.loadOne(id),
)

const presentation = computed(() =>
  current.value?.status
    ? presentationFor(current.value.status, 'applicant', current.value.cancellationReason)
    : undefined,
)

/** SentBack leads with the amber callout, opens the details and offers the wizard. */
const isSentBack = computed(() => current.value?.status === 'SentBack')

/** Whether the "Your submitted details" section is expanded (open in SentBack). */
const expanded = ref(false)
watch(
  current,
  (request) => {
    expanded.value = request?.status === 'SentBack'
  },
  { immediate: true },
)

const primaryIdentifier = computed(
  () => current.value?.identifiers?.find((i) => i.primary) ?? current.value?.identifiers?.[0],
)

/** The "Your submitted details" rows, all shown as text. */
const rows = computed(() => {
  const request = current.value
  return [
    { key: 'organisation', text: request?.legalName },
    { key: 'country', text: regionName(request?.countryCode ?? request?.intakeCountry, locale.value) },
    { key: 'identifier', text: primaryIdentifier.value?.label },
    { key: 'street', text: request?.street },
    { key: 'houseNumber', text: request?.houseNumber },
    { key: 'addition', text: request?.addition },
    { key: 'postalCode', text: request?.postalCode },
    { key: 'city', text: request?.city },
    { key: 'representative', text: request?.applicantName },
    { key: 'email', text: request?.applicantEmail },
  ]
})

function onUpdateApplication() {
  if (current.value) return openWizard(router, current.value)
}

/** An unfinished request leads to the wizard, where it is completed and submitted. */
const isUnfinished = computed(
  () => current.value?.status === 'Created' || current.value?.status === 'InProgress',
)

/** A declined request carries the reviewer's reason and offers to discuss it. */
const isDeclined = computed(() => current.value?.status === 'Declined')

/**
 * The statuses an applicant can still withdraw from: every open one. Mirrors
 * the backend, which refuses a cancel once a decision has been made.
 */
const isCancellable = computed(() => {
  const status = current.value?.status
  return status === 'Created' || status === 'InProgress' || status === 'NeedsReview' || status === 'SentBack'
})

/**
 * The register team has no mailbox the portal knows about, so Contact opens a
 * blank message whose subject names the application and leaves the recipient to
 * the applicant's mail client.
 */
const contactHref = computed(
  () =>
    `mailto:?subject=${encodeURIComponent(
      t('applicant.requestDetails.contactSubject', { ref: shortRef(current.value?.id ?? '') }),
    )}`,
)

const showCancelConfirm = ref(false)
const cancelling = ref(false)
const cancelDialog = ref<HTMLElement | null>(null)

async function requestCancel() {
  showCancelConfirm.value = true
  // Move the keyboard into the dialog so Escape reaches its handler.
  await nextTick()
  cancelDialog.value?.focus()
}

function dismissCancel() {
  showCancelConfirm.value = false
  store.currentError = null
}

/**
 * Confirms the withdrawal through {@link useMyRequestsStore.cancel}, which
 * records a refusal (an admin decided first, a lost connection) in
 * `currentError` and returns false, so the dialog stays open showing it. On
 * success the request is read again so the page shows its Cancelled state.
 */
async function confirmCancel() {
  cancelling.value = true
  try {
    if (await store.cancel(props.id)) {
      showCancelConfirm.value = false
      await store.loadOne(props.id)
    }
  } finally {
    cancelling.value = false
  }
}

/** A document evidence carrying the identifier's own label, for a readable row/download name. */
type DocumentRow = Evidence & { label?: string }

/**
 * `details.documentId` is where the upload response and the read-back path carry the backing
 * document id. The evidence's own id addresses the evidence row, not its document, and is never
 * a substitute: an evidence with no stored document has no `documentId`, and {@link hasDocument}
 * is what gates its preview action.
 */
const documentId = (document: Evidence): string =>
  (document.details as { documentId?: string } | undefined)?.documentId ?? ''

/** Whether this document row has a stored document id to preview at all. */
const hasDocument = (document: Evidence): boolean => documentId(document) !== ''

/**
 * Every document the applicant uploaded — mandates and register extracts —
 * listed regardless of validation status; previewable in place when a stored document backs it.
 */
const documentEvidences = computed<DocumentRow[]>(() =>
  (current.value?.identifiers ?? []).flatMap((identifier) =>
    (identifier.evidences ?? [])
      .filter(isUploadedDocument)
      .map((evidence) => ({ ...evidence, label: identifier.label })),
  ),
)

/** A document's own file name, falling back to the identifier's label if none was stored. */
function documentName(document: DocumentRow): string {
  return (document.details as { fileName?: string } | undefined)?.fileName ?? document.label ?? ''
}

const previewDocument = ref<DocumentRow | null>(null)

function openPreview(document: DocumentRow) {
  previewDocument.value = document
}

function closePreview() {
  previewDocument.value = null
}

const notFound = computed(() => currentLoaded.value && !current.value)

/**
 * Any failed load shows the full-screen Service unavailable state, including the
 * reload that follows a successful write (it clears `currentLoaded`). A failed
 * write is different: it leaves `currentLoaded` set and stays an inline message.
 */
const loadFailed = computed(() => !currentLoaded.value && currentError.value !== null)
</script>

<template>
  <section data-testid="my-request-details" class="mx-auto max-w-full px-5 py-10 desktop:max-w-content desktop:px-9">
    <nav
      data-testid="my-request-breadcrumb"
      :aria-label="t('common.breadcrumb')"
      class="flex items-center gap-2 text-[13px]"
    >
      <RouterLink to="/my-requests" data-testid="my-request-breadcrumb-list" class="text-accent">
        {{ t('applicant.requestDetails.breadcrumbList') }}
      </RouterLink>
      <template v-if="current?.legalName">
        <span aria-hidden="true" class="text-ink-secondary">/</span>
        <span data-testid="my-request-breadcrumb-current" aria-current="page" class="text-ink-secondary">
          {{ current.legalName }}
        </span>
      </template>
    </nav>

    <ServiceUnavailable v-if="loadFailed" class="mt-6" @retry="store.loadOne(props.id)" />

    <p
      v-else-if="notFound"
      data-testid="my-request-not-found"
      class="mt-6 text-[14px] text-ink-secondary"
    >
      {{ t('applicant.requestDetails.notFound') }}
    </p>

    <template v-else-if="current && presentation">
      <!-- Status card: badge + headline + body + the status's own action + meta -->
      <div
        class="mt-4 flex flex-col items-center rounded-[16px] border border-line bg-surface p-8 text-center"
        data-testid="status-card"
      >
        <div class="mb-3">
          <StatusChip :status="current.status!" />
        </div>
        <h1
          data-testid="status-headline"
          class="mb-3 text-[26px] font-bold tracking-[-0.02em] text-ink"
        >
          {{ t(presentation.headlineKey) }}
        </h1>
        <p data-testid="status-body" class="mx-auto mb-5 max-w-[56ch] text-body leading-relaxed text-ink-secondary">
          {{ t(presentation.bodyKey) }}
        </p>
        <p
          v-if="isDeclined && current.lastDecisionNote"
          data-testid="status-reason"
          class="mx-auto mb-5 max-w-[56ch] rounded-[10px] bg-canvas px-4 py-3 text-left text-[13.5px] text-ink"
        >
          <span class="block text-[12px] font-semibold uppercase tracking-wide text-ink-secondary">
            {{ t('applicant.requestDetails.reason') }}
          </span>
          {{ current.lastDecisionNote }}
        </p>

        <button
          v-if="isUnfinished"
          type="button"
          data-testid="continue-application"
          class="mb-5 rounded-[10px] bg-accent px-5 py-2 text-[14px] font-medium text-white"
          @click="onUpdateApplication"
        >
          {{ t('applicant.requestDetails.continueApplication') }}
        </button>
        <a
          v-else-if="isDeclined"
          :href="contactHref"
          data-testid="contact-register-team"
          class="mb-5 inline-block rounded-[10px] border border-line-strong bg-white px-5 py-2 text-[14px] font-medium text-ink no-underline"
        >
          {{ t('applicant.requestDetails.contact') }}
        </a>

        <div
          data-testid="facts-eyebrow"
          class="w-full border-t border-line pt-5 text-left text-[12px] font-semibold uppercase tracking-wide text-ink-secondary"
        >
          {{ t('applicant.requestDetails.meta') }}
        </div>
        <dl class="w-full text-left">
          <div class="flex justify-between py-[9px] text-[13.5px]" data-testid="meta-reference">
            <dt class="text-ink-secondary">{{ t('applicant.requestDetails.reference') }}</dt>
            <dd class="font-mono font-medium text-ink">{{ shortRef(current.id) }}</dd>
          </div>
          <div
            v-if="isUnfinished && current.createdAt"
            class="flex justify-between py-[9px] text-[13.5px]"
            data-testid="meta-started"
          >
            <dt class="text-ink-secondary">{{ t('applicant.requestDetails.started') }}</dt>
            <dd class="font-medium text-ink">{{ formatDate(current.createdAt, locale) }}</dd>
          </div>
          <div
            v-if="isUnfinished && current.updatedAt"
            class="flex justify-between py-[9px] text-[13.5px]"
            data-testid="meta-last-saved"
          >
            <dt class="text-ink-secondary">{{ t('applicant.requestDetails.lastSaved') }}</dt>
            <dd class="font-medium text-ink">{{ formatDate(current.updatedAt, locale) }}</dd>
          </div>
          <div
            v-if="current.submittedAt"
            class="flex justify-between py-[9px] text-[13.5px]"
            data-testid="meta-submitted"
          >
            <dt class="text-ink-secondary">{{ t('applicant.requestDetails.submitted') }}</dt>
            <dd class="font-medium text-ink">{{ formatDate(current.submittedAt, locale) }}</dd>
          </div>
          <div
            v-if="current.lastDecidedAt"
            class="flex justify-between py-[9px] text-[13.5px]"
            data-testid="meta-decided"
          >
            <dt class="text-ink-secondary">{{ t('applicant.requestDetails.decided') }}</dt>
            <dd class="font-medium text-ink">{{ formatDate(current.lastDecidedAt, locale) }}</dd>
          </div>
        </dl>
      </div>

      <!-- SentBack: the reviewer's note sits under the body copy that points at it. -->
      <div v-if="isSentBack" class="mt-4">
        <ChangesRequestedCallout :note="current.lastDecisionNote" />
      </div>

      <!-- "Your submitted details": collapsible, open in SentBack, read-only rows. -->
      <div
        class="mt-4 rounded-[16px] border border-line bg-surface p-6"
        data-testid="submitted-details"
        :data-open="expanded ? 'true' : 'false'"
      >
        <button
          type="button"
          data-testid="submitted-details-summary"
          class="flex w-full items-center justify-between text-left"
          :aria-expanded="expanded"
          @click="expanded = !expanded"
        >
          <span>
            <span class="block text-[15px] font-semibold text-ink">
              {{ t('applicant.requestDetails.submittedDetails.title') }}
            </span>
            <span class="mt-[2px] block text-[12.5px] text-ink-secondary">
              {{ t('applicant.requestDetails.submittedDetails.subtitle') }}
            </span>
          </span>
          <span class="text-ink-secondary" aria-hidden="true">{{ expanded ? '▾' : '▸' }}</span>
        </button>

        <dl v-show="expanded" class="mt-4 flex flex-col border-t border-line">
          <div
            v-for="row in rows"
            :key="row.key"
            class="flex flex-wrap items-center justify-between gap-4 border-b border-line py-[11px] text-[13.5px] last:border-b-0"
            :data-testid="`detail-${row.key}`"
          >
            <dt class="shrink-0 text-ink-secondary">
              {{ t(`applicant.requestDetails.fields.${row.key}`) }}
            </dt>
            <dd class="font-medium text-ink">{{ row.text || '—' }}</dd>
          </div>
        </dl>
      </div>

      <!-- Every verification document on file, previewable in place. -->
      <div v-if="documentEvidences.length > 0" class="mt-4" data-testid="request-documents">
        <div class="mb-2 text-[13px] font-semibold text-ink">
          {{ t('applicant.requestDetails.documents.title') }}
        </div>
        <ul class="flex flex-col gap-2">
          <li v-for="document in documentEvidences" :key="document.id" data-testid="request-document-row">
            <button
              v-if="hasDocument(document)"
              type="button"
              data-testid="request-document"
              class="flex items-center gap-2 rounded-row border border-line bg-surface px-3 py-2 text-meta text-accent underline underline-offset-2"
              @click="openPreview(document)"
            >
              {{ documentName(document) }}
            </button>
            <span
              v-else
              data-testid="request-document-unavailable"
              class="flex items-center gap-2 rounded-row border border-line bg-surface px-3 py-2 text-meta text-ink"
            >
              {{ documentName(document) }}
            </span>
          </li>
        </ul>
      </div>

      <p
        v-if="currentError && !showCancelConfirm"
        data-testid="my-request-action-error"
        class="mt-3 rounded-[12px] border border-status-rejected-soft bg-status-rejected-soft px-4 py-3 text-[13px] text-status-rejected"
      >
        {{ errorMessage(t, te, currentError) }}
      </p>

      <!-- The one action on a SentBack request: corrections and resubmission happen in the wizard. -->
      <div v-if="isSentBack" class="mt-4">
        <button
          type="button"
          data-testid="update-application"
          class="rounded-[10px] bg-accent px-5 py-2 text-[14px] font-medium text-white"
          @click="onUpdateApplication"
        >
          {{ t('applicant.requestDetails.updateApplication') }}
        </button>
      </div>

      <!-- Footer: the contact line on every status, and the withdraw line where cancelling is still possible. -->
      <div
        data-testid="status-footer"
        class="mt-6 flex flex-col items-center gap-2 border-t border-line pt-4 text-center text-[13px] text-ink-secondary"
      >
        <p>
          {{ t('applicant.requestDetails.footer.questions') }}
          <a
            :href="contactHref"
            data-testid="footer-contact"
            class="font-medium text-accent no-underline"
          >
            {{ t('applicant.requestDetails.contact') }}
          </a>
        </p>
        <p v-if="isCancellable">
          {{ t('applicant.requestDetails.footer.withdraw') }}
          <button
            type="button"
            data-testid="cancel-application"
            class="font-medium text-ink-secondary underline hover:text-status-rejected"
            @click="requestCancel"
          >
            {{ t('applicant.apply.card.cancel') }}
          </button>
        </p>
      </div>

      <!-- Confirm modal for "Cancel application": backdrop click and Escape both dismiss without cancelling. -->
      <div
        v-if="showCancelConfirm"
        ref="cancelDialog"
        tabindex="-1"
        data-testid="cancel-application-modal"
        class="fixed inset-0 z-20 flex items-center justify-center bg-sidebar/50 p-6 focus:outline-none"
        role="dialog"
        aria-modal="true"
        :aria-label="t('applicant.apply.card.cancelConfirm.title')"
        @keydown.esc="dismissCancel"
      >
        <div class="absolute inset-0" @click="dismissCancel"></div>
        <div class="relative w-full max-w-[420px] rounded-[16px] bg-white p-6 shadow-2xl">
          <h2 class="text-modal-title font-bold tracking-[-0.01em] text-ink">
            {{ t('applicant.apply.card.cancelConfirm.title') }}
          </h2>
          <p class="mt-2 text-[13.5px] text-ink-secondary">
            {{ t('applicant.apply.card.cancelConfirm.body') }}
          </p>
          <p
            v-if="currentError"
            data-testid="cancel-application-error"
            class="mt-3 rounded-[10px] border border-status-rejected-soft bg-status-rejected-soft px-3 py-2 text-[13px] text-status-rejected"
          >
            {{ errorMessage(t, te, currentError) }}
          </p>
          <div class="mt-5 flex gap-3">
            <button
              type="button"
              data-testid="cancel-application-dismiss"
              class="min-h-9 flex-1 rounded-control border border-line-strong px-4 py-2 text-meta leading-tight font-medium text-ink"
              @click="dismissCancel"
            >
              {{ t('applicant.apply.card.cancelConfirm.dismiss') }}
            </button>
            <button
              type="button"
              data-testid="cancel-application-confirm"
              :disabled="cancelling"
              class="min-h-9 flex-1 rounded-control bg-status-rejected px-4 py-2 text-meta leading-tight font-semibold text-white disabled:cursor-not-allowed disabled:opacity-50"
              @click="confirmCancel"
            >
              {{ t('applicant.apply.card.cancelConfirm.confirm') }}
            </button>
          </div>
        </div>
      </div>
    </template>

    <DocumentPreviewModal
      v-if="previewDocument"
      :document-id="documentId(previewDocument)"
      :file-name="documentName(previewDocument)"
      @close="closePreview"
    />
  </section>
</template>
