import type { System } from '@/data'

export type SystemStatus = 'Active' | 'Suspended' | 'Archived'

/** The little of a system a screen needs to name it and open its activity. */
export type SystemRef = { id?: string; name?: string }

const STATUS_LABEL: Record<NonNullable<System['status']>, SystemStatus> = {
  ACTIVE: 'Active',
  SUSPENDED: 'Suspended',
  ARCHIVED: 'Archived',
}

/**
 * The chip label for a system's status, as the service reports it. A system without a reported status falls back to
 * its archived and suspended flags, archived winning over suspended, so it never reads as Active by default.
 */
export function systemStatus(system: Pick<System, 'status' | 'archived' | 'suspended'>): SystemStatus {
  if (system.status) return STATUS_LABEL[system.status]
  return system.archived ? 'Archived' : system.suspended ? 'Suspended' : 'Active'
}
