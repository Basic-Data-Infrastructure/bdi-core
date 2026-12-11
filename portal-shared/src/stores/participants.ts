import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { onboardingDataSource } from '../data'
import type { ParticipantSummary } from '../data'

/**
 * How many participants the signed-in caller holds (D3/COMP-384): loaded once
 * per SPA lifetime, exactly like the auth store loads the account identity
 * once. This is the seam the single-participant bypass and the router guard
 * (`installAuthGuard`'s participant branch) both read.
 *
 * IMPORTANT: this store answers a UX question ("how many organisations does
 * this person administer, so should we show a switcher"), NOT an
 * authorisation question. An `organization:*` token already names every
 * participant the caller holds (D4/Q4) — asr-service's OwnParticipantGuard is
 * the only thing that ever decides what a caller may read. A caller with zero
 * or a stale summaries list still gets refused profile reads from the
 * backend, never granted extra ones from here.
 */
export const useParticipantsStore = defineStore('participants', () => {
  const summaries = ref<ParticipantSummary[]>([])
  const status = ref<'idle' | 'loading' | 'ready' | 'error'>('idle')

  /**
   * The in-flight load, held so concurrent callers AWAIT it rather than
   * returning early. Both ParticipantShell's `onMounted` and the router guard
   * call {@link ensureLoaded} on the same navigation, and the guard's decision
   * (single-participant bypass, or the selector) is only correct if it sees the
   * loaded list — a status check alone would let the second caller return
   * while `summaries` was still empty and route them as a zero-holder.
   */
  let inFlight: Promise<void> | undefined

  async function ensureLoaded() {
    if (status.value === 'ready') return
    if (inFlight) return inFlight
    status.value = 'loading'
    inFlight = (async () => {
      try {
        summaries.value = await onboardingDataSource.listMyParticipants()
        status.value = 'ready'
      } catch {
        status.value = 'error'
      } finally {
        // Cleared on failure too, so a later navigation retries rather than
        // being stuck on one transient error for the SPA's whole lifetime.
        inFlight = undefined
      }
    })()
    return inFlight
  }

  /** Loads the list afresh, for when the session may name participants it did not before. */
  async function reload() {
    if (inFlight) await inFlight
    status.value = 'idle'
    return ensureLoaded()
  }

  /**
   * The one participation a single-holding caller has, undefined for zero or many.
   *
   * There is deliberately no `isMultiParticipant` companion (COMP-670): the
   * Keycloak login flow resolves the organisation, so no client-side multi-org
   * affordance exists for one to drive.
   */
  const soleSummary = computed<ParticipantSummary | undefined>(() =>
    summaries.value.length === 1 ? summaries.value[0] : undefined,
  )

  /** The id of {@link soleSummary}, for the places that route on it. */
  const soleParticipantId = computed(() => soleSummary.value?.participantId)

  /**
   * Whether the participant is suspended: the one rule the suspension banner,
   * the system screens and the add/edit gates all ask. An unknown or missing id
   * is not suspended, and nothing here falls back to the sole participant —
   * a screen that is about a particular participant passes that participant's
   * id, and a screen about the caller's one participation passes
   * {@link soleParticipantId} itself.
   */
  function isSuspended(participantId: string | undefined): boolean {
    if (!participantId) return false
    return summaries.value.find((summary) => summary.participantId === participantId)?.status === 'Suspended'
  }

  return { summaries, status, ensureLoaded, reload, soleSummary, soleParticipantId, isSuspended }
})
