import type { ParticipantActivity, ParticipantProfile, ParticipantSummary } from '../types'

/**
 * Static fixtures for the participant own-organization profile (COMP-397),
 * mirroring what COMP-396 seeds (participant `…0f01`, promoted from request
 * `…a05`, "North Sea Logistics B.V."). Kept behind the seam (TDR-CORE-0010) so it
 * is both the vitest fixture and the Playwright fixture point, exactly like
 * {@link ../fixtures}'s onboarding-request fixtures.
 *
 * The shape is the real generated contract, NOT the earlier prototype's: an
 * identifier's own `validationStatus` is `AttributeWithEvidence.Status`
 * (Pending/Verified/Rejected) — a different enum from an evidence row's
 * `validationStatus` (Pending/Approved/Rejected/Expired). Conflating the two
 * (as the throwaway prototype fixture did) is exactly the mistake rewriting
 * for production is supposed to catch.
 */

const daysAgo = (days: number) =>
  new Date(Date.parse('2026-08-04T09:00:00Z') - days * 86_400_000).toISOString()

export const PARTICIPANT_ID = '00000000-0000-4000-8000-000000000f01'
export const SECOND_PARTICIPANT_ID = '00000000-0000-4000-8000-000000000f02'

/**
 * The common case: an admitted NL participant with an anchor KvK identifier
 * (Verified), a second LEI identifier that has lapsed (Rejected), a signed
 * T&C and two contacts. `SanctionScreening` is a deliberate evidence type with
 * NO i18n key, exercising the unmapped-type fallback (D2).
 */
export const PARTICIPANT_PROFILE_FIXTURE: ParticipantProfile = {
  participantId: PARTICIPANT_ID,
  status: 'Active',
  createdAt: daysAgo(212),
  admittedAt: daysAgo(200),
  legalEntity: {
    primaryLegalName: 'North Sea Logistics B.V.',
    street: 'Havenkade',
    houseNumber: '12',
    postalCode: '3011 AB',
    city: 'Rotterdam',
    countryCode: 'NL',
    verified: true,
    website: 'https://northsea-logistics.example',
  },
  identifiers: [
    {
      id: '00000000-0000-4000-8000-000000000b05',
      identifierUri: 'urn:iso6523:0106:49158372',
      validationStatus: 'Verified',
      evidence: [
        {
          id: 'e1',
          type: 'KvkCheck',
          validationStatus: 'Approved',
          source: 'Automatic',
          reason: 'KvK number 49158372 resolved to North Sea Logistics B.V., status active.',
          createdAt: daysAgo(12),
          updatedAt: daysAgo(12),
        },
        {
          id: 'e2',
          type: 'RegisterExtract',
          validationStatus: 'Approved',
          source: 'Automatic',
          reason: 'Handelsregister extract retrieved; registration end date not set.',
          createdAt: daysAgo(12),
          updatedAt: daysAgo(12),
        },
        {
          id: 'e3',
          type: 'OnboardingApproval',
          validationStatus: 'Approved',
          source: 'ByAdmin',
          reason:
            'Extract and eHerkenning both name North Sea Logistics B.V. Accepted as submitted.',
          createdAt: daysAgo(10),
          updatedAt: daysAgo(10),
        },
      ],
    },
    {
      id: '00000000-0000-4000-8000-000000000b06',
      identifierUri: 'urn:iso6523:0199:724500VKKSH9QOLTFR81',
      validationStatus: 'Rejected',
      evidence: [
        {
          id: 'e4',
          type: 'LeiCheck',
          validationStatus: 'Expired',
          source: 'Automatic',
          reason: 'GLEIF registration lapsed on 2026-06-30; the LEI must be renewed.',
          createdAt: daysAgo(12),
          // Deliberately the newest date in the fixture, so a min/max slip in the
          // "oldest verification" computation fails a test that only checked the
          // last row.
          updatedAt: daysAgo(3),
        },
        {
          id: 'e5',
          type: 'Mandate',
          validationStatus: 'Approved',
          source: 'ByParticipant',
          reason: 'Signed authorisation (volmacht) uploaded during the application.',
          details: { documentId: '00000000-0000-4000-8000-000000000101' },
          createdAt: daysAgo(11),
          updatedAt: daysAgo(11),
        },
        {
          // No i18n key maps this type — the unmapped-type fallback must render
          // evidence.type.unknown, never the raw constant.
          id: 'e6',
          // Not a type any i18n key maps — the open type space makes this
          // routine: any plugin can record a kind core does not enumerate.
          type: 'SanctionScreening',
          validationStatus: 'Pending',
          source: 'Automatic',
          createdAt: daysAgo(2),
          updatedAt: daysAgo(2),
        },
      ],
    },
  ],
  termsAndConditions: {
    validationStatus: 'Verified',
    signedAt: daysAgo(11),
    evidence: [
      {
        id: 'e7',
        type: 'TermsAndConditionsSignature',
        validationStatus: 'Approved',
        source: 'ByParticipant',
        reason: 'Terms & conditions v1.0.0 (nl) accepted by Arda Yilmaz.',
        details: { documentId: '66666666-0000-4000-8000-000000000002' },
        createdAt: daysAgo(11),
        updatedAt: daysAgo(11),
      },
    ],
  },
  contacts: [
    {
      contactType: 'Primary',
      fullName: 'Arda Yilmaz',
      email: 'arda@example.org',
      phone: '+31 10 1234567',
    },
    {
      contactType: 'Technical',
      fullName: 'North Sea Techniek',
      email: 'arda-tech@example.org',
      phone: '+31 10 7654321',
    },
  ],
  linkedSystems: {
    endpoints: [],
    m2mClients: [
      {
        id: '00000000-0000-4000-8000-000000000c01',
        participantId: PARTICIPANT_ID,
        name: 'Logiflow',
        clientId: 'system-00000000-0000-4000-8000-000000000c01',
        keycloakClientId: '00000000-0000-4000-8000-000000000c01',
        archived: false,
        suspended: false,
        status: 'ACTIVE',
        relationshipType: 'OWN',
        validFrom: daysAgo(5),
        createdAt: daysAgo(5),
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
      } as any,
      {
        id: '00000000-0000-4000-8000-000000000c02',
        participantId: PARTICIPANT_ID,
        name: 'Logiflow Backup',
        clientId: 'system-00000000-0000-4000-8000-000000000c02',
        keycloakClientId: '00000000-0000-4000-8000-000000000c02',
        archived: false,
        suspended: false,
        status: 'ACTIVE',
        relationshipType: 'OWN',
        validFrom: daysAgo(4),
        createdAt: daysAgo(4),
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
      } as any,
      {
        id: '00000000-0000-4000-8000-000000000c03',
        participantId: PARTICIPANT_ID,
        name: 'Logiflow Sandbox',
        clientId: 'system-00000000-0000-4000-8000-000000000c03',
        keycloakClientId: '00000000-0000-4000-8000-000000000c03',
        archived: false,
        suspended: true,
        // Suspended by the association, so the member sees Unsuspend locked, with its tooltip.
        suspendedByAssociation: true,
        status: 'SUSPENDED',
        relationshipType: 'OWN',
        validFrom: daysAgo(3),
        createdAt: daysAgo(3),
        // eslint-disable-next-line @typescript-eslint/no-explicit-any
      } as any,
    ],
  },
}

/**
 * The production-truthful variant: no writer has landed for contacts or linked
 * systems, so both are `[]` for every real participant today (D1's empty-state
 * requirement). Used as the default mock profile — the populated fixture above
 * is exercised explicitly by tests that need non-empty collections.
 */
export const PARTICIPANT_PROFILE_FIXTURE_EMPTY: ParticipantProfile = {
  ...PARTICIPANT_PROFILE_FIXTURE,
  contacts: [],
  linkedSystems: { endpoints: [], m2mClients: [] },
}

/** The second participant of the multi-holding case, with no attention items and no contacts. */
export const SECOND_PARTICIPANT_PROFILE_FIXTURE: ParticipantProfile = {
  participantId: SECOND_PARTICIPANT_ID,
  status: 'Suspended',
  createdAt: daysAgo(45),
  legalEntity: {
    primaryLegalName: 'Antwerp Freight Analytics BV',
    street: 'Havenlaan',
    houseNumber: '12',
    postalCode: '2030',
    city: 'Antwerpen',
    countryCode: 'BE',
    verified: true,
  },
  identifiers: [
    {
      id: '00000000-0000-4000-8000-000000000b07',
      identifierUri: 'urn:iso6523:0208:0899123456',
      validationStatus: 'Verified',
      evidence: [
        {
          id: 'e8',
          type: 'RegisterExtract',
          validationStatus: 'Approved',
          source: 'Automatic',
          createdAt: daysAgo(20),
          updatedAt: daysAgo(20),
        },
      ],
    },
  ],
  contacts: [],
  linkedSystems: { endpoints: [], m2mClients: [] },
}

/** Every participant the mock's default single-holding caller has. */
export const PARTICIPANT_SUMMARIES_SINGLE: ParticipantSummary[] = [
  {
    participantId: PARTICIPANT_ID,
    legalName: 'North Sea Logistics B.V.',
    status: 'Active',
    city: 'Rotterdam',
    countryCode: 'NL',
    createdAt: daysAgo(212),
  },
]

/** The multi-holding case (D3): two participants, so the selector must render. */
export const PARTICIPANT_SUMMARIES_MULTI: ParticipantSummary[] = [
  ...PARTICIPANT_SUMMARIES_SINGLE,
  {
    participantId: SECOND_PARTICIPANT_ID,
    legalName: 'Antwerp Freight Analytics BV',
    status: 'Suspended',
    city: 'Antwerpen',
    countryCode: 'BE',
    createdAt: daysAgo(45),
  },
]

export const PARTICIPANT_PROFILES_BY_ID: Record<string, ParticipantProfile> = {
  [PARTICIPANT_ID]: PARTICIPANT_PROFILE_FIXTURE,
  [SECOND_PARTICIPANT_ID]: SECOND_PARTICIPANT_PROFILE_FIXTURE,
}

/**
 * {@link SECOND_PARTICIPANT_ID}'s activity feed (COMP-977/COMP-978): it starts
 * already `Suspended` above, so its feed is seeded with the `suspended` entry
 * that put it there, newest first — exactly what the Suspended-banner facts
 * card (reason/effective date/actor) reads.
 */
export const PARTICIPANT_ACTIVITY_FIXTURE: Record<string, ParticipantActivity[]> = {
  [SECOND_PARTICIPANT_ID]: [
    {
      kind: 'suspended',
      actor: '00000000-0000-4000-8000-000000000002',
      actorName: 'Admin User',
      actorResolution: 'Known',
      occurredAt: daysAgo(30),
      reason: 'Repeated late settlement of connectivity fees.',
    },
  ],
}

/**
 * The register-wide admin listing (GET /v1/participants, COMP-598) — every
 * participant across every organization, not just what one caller holds.
 * Distinct fixture from {@link PARTICIPANT_SUMMARIES_MULTI}, which is scoped
 * to the mock's single caller; this one stands in for the whole register and
 * is what the admin Participants screen renders, oldest first (server order).
 */
export const ALL_PARTICIPANT_SUMMARIES: ParticipantSummary[] = [...PARTICIPANT_SUMMARIES_MULTI]
