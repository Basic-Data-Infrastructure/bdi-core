<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import EmptyStateCard from '@/components/EmptyStateCard.vue'

/**
 * The admin Users screen: display-only, per DELTA-2026086.md §8. Users are
 * managed in Keycloak, not here (DESIGN-FEEDBACK.md #4) — this screen exists
 * only to give the nav entry somewhere real to land, rendering the design's
 * "User management is coming soon" empty state. No backing API; nothing here
 * fetches or mutates anything.
 */
const { t } = useI18n()
</script>

<template>
  <div class="px-[40px] py-[36px]">
    <h1 class="text-[26px] font-bold tracking-[-0.02em]">{{ t('users.title') }}</h1>

    <EmptyStateCard
      class="mt-8"
      data-testid="users-empty-state"
      :heading="t('users.comingSoon')"
      :body="t('users.comingSoonDetail')"
    >
      <template #icon>
        <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" aria-hidden="true">
          <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
          <circle cx="12" cy="7" r="4" />
        </svg>
      </template>
    </EmptyStateCard>
  </div>
</template>
