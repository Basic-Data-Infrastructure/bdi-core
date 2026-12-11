/**
 * The i18n key naming a participant-feed event kind (`GET /v1/participants/{id}/activities`).
 * An unrecognised kind falls back to the neutral "Activity recorded" text rather than a raw constant.
 */
const KIND_KEY: Record<string, string> = {
  suspended: 'suspended',
  reactivated: 'reactivated',
  'system-suspended': 'systemSuspended',
  'system-unsuspended': 'systemUnsuspended',
}

export function activityLabelKey(kind: string | undefined): string {
  const key = kind && Object.prototype.hasOwnProperty.call(KIND_KEY, kind) ? KIND_KEY[kind] : undefined
  return `participantDetail.activity.kind.${key ?? 'unknown'}`
}
