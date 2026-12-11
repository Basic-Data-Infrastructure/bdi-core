import type { AdminOnboardingRequest } from '../types'

const MINUTE_MS = 60_000
const HOUR_MS = 60 * MINUTE_MS
const DAY_MS = 24 * HOUR_MS

/** ISO timestamp the given distance before `now`. */
const ago = (now: number, days: number, hours = 0, minutes = 0): string =>
  new Date(now - days * DAY_MS - hours * HOUR_MS - minutes * MINUTE_MS).toISOString()

/**
 * A row of the mock queue: the admin view plus the one applicant-side marker
 * the mock keeps on the row, which the owner's reads surface.
 */
export type MockQueueRow = AdminOnboardingRequest & {
  /** Whether the request was filed against the caller's claimed account and waits for their answer. */
  awaitingHolderConfirmation?: boolean
}

/**
 * A `Created` request filed against the caller's own claimed account, waiting
 * for their confirmation. `n` tells several of them apart (id, organisation,
 * KvK number).
 */
export function buildAwaitingHolderRequest(n: number, now: number = Date.now()): MockQueueRow {
  const kvk = String(70000000 + n)
  const suffix = String(n).padStart(12, '0')
  return {
    id: `aaaa0000-0000-4000-8000-${suffix}`,
    status: 'Created',
    awaitingHolderConfirmation: true,
    legalName: `Holder Request ${n} B.V.`,
    applicantName: 'Someone Else',
    applicantEmail: 'holder@example.test',
    intakeCountry: 'NL',
    countryCode: 'NL',
    createdAt: ago(now, 1, 0, 0),
    updatedAt: ago(now, 1, 0, 0),
    identifiers: [
      {
        id: `bbbb0000-0000-4000-8000-${suffix}`,
        label: `KvK ${kvk}`,
        identifierUri: { scheme: { value: 'urn:iso6523:0106' }, value: kvk },
        validationStatus: 'Pending',
        evidences: [],
      },
    ],
  }
}

/**
 * A `Cancelled` request the owner of the claimed account refused: the state
 * {@link buildAwaitingHolderRequest} reaches once its owner declines it. `n`
 * tells several of them apart.
 */
export function buildHolderDeclinedRequest(n: number, now: number = Date.now()): MockQueueRow {
  return {
    ...buildAwaitingHolderRequest(n, now),
    id: `cccc0000-0000-4000-8000-${String(n).padStart(12, '0')}`,
    status: 'Cancelled',
    awaitingHolderConfirmation: false,
    cancellationReason: 'HolderDeclined',
    legalName: `Declined Holder Request ${n} B.V.`,
    updatedAt: ago(now, 0, 1, 0),
  }
}

/**
 * Onboarding-request fixtures for the mock seam (TDR-CORE-0010 Phase 1).
 *
 * Declared `satisfies AdminOnboardingRequest[]` so any drift from the generated
 * OpenAPI contract — a renamed field, a status label the backend does not
 * define (e.g. a leftover 'Rejected'), a non-existent property (e.g. a numeric
 * 'reference') — is a compile error, not a runtime surprise. Statuses use the
 * COMP-410 vocabulary verbatim (ADR-00004): NeedsReview (twice, mirroring the
 * merged Submitted/UnderReview pair), SentBack, Approved, Declined. Created,
 * InProgress has no fixture row yet.
 * The two NeedsReview rows carry identifiers/evidence so the Request-details
 * screen has documents to show before the BFF client lands.
 *
 * Timestamps are relative to `now`, not static: the requests screen hides
 * Approved rows seven days after approval, so a fixed date would silently
 * empty the Approved tab once the calendar moves on. Tests that freeze the
 * clock must call resetMockOnboardingData() *after* vi.setSystemTime so the
 * seeded dates derive from the frozen now.
 */
export function buildOnboardingRequestFixtures(now: number = Date.now()): MockQueueRow[] {
  return [
    {
      id: '11111111-1111-1111-1111-111111111111',
      status: 'NeedsReview',
      legalName: 'Acme Logistics B.V.',
      applicantName: 'Anneke de Vries',
      applicantEmail: 'anneke@acme.example',
      intakeCountry: 'NL',
      submittedAt: ago(now, 5, 2, 45),
      updatedAt: ago(now, 5, 2, 45),
      rollup: 'WAITING',
      identifiers: [
        {
          id: 'aaaa1111-0000-0000-0000-000000000001',
          label: 'KvK 68750110',
          identifierUri: { scheme: { value: 'urn:iso6523:0106' }, value: '68750110' },
          validationStatus: 'Pending',
          evidences: [
            {
              id: 'eeee1111-0000-0000-0000-000000000001',
              type: 'RegisterExtract',
              validationStatus: 'Pending',
              source: 'Automatic',
              createdAt: ago(now, 5, 2, 44),
            },
          ],
        },
      ],
    },
    {
      id: '22222222-2222-2222-2222-222222222222',
      status: 'NeedsReview',
      legalName: 'Nordwind Fracht GmbH',
      applicantName: 'Klaus Bauer',
      applicantEmail: 'klaus@nordwind.example',
      website: 'https://nordwind-fracht.example',
      intakeCountry: 'DE',
      submittedAt: ago(now, 4, 0, 30),
      updatedAt: ago(now, 3, 4, 0),
      rollup: 'ATTENTION',
      identifiers: [
        {
          id: 'aaaa2222-0000-0000-0000-000000000001',
          label: 'HRB 88221 (Amtsgericht Hamburg)',
          identifierUri: { scheme: { value: 'urn:xoev:hrb' }, value: 'HRB88221' },
          validationStatus: 'Verified',
          evidences: [
            {
              id: 'eeee2222-0000-0000-0000-000000000001',
              type: 'RegisterExtract',
              validationStatus: 'Approved',
              source: 'Automatic',
              details: {
                officialName: 'Nordwind Fracht GmbH',
                address: 'Hafenstraße 12, 20457 Hamburg',
                registrationNumber: 'HRB88221',
              },
              createdAt: ago(now, 4, 0, 29),
            },
            {
              id: 'eeee2222-0000-0000-0000-000000000002',
              type: 'Mandate',
              validationStatus: 'Pending',
              source: 'ByParticipant',
              details: { fileName: 'vollmacht.pdf', documentId: '66666666-0000-4000-8000-000000000003' },
              createdAt: ago(now, 4, 0, 20),
              createdBy: { id: 'c1a0b2c3-0000-4000-8000-0000000000a1', name: 'Klaus Bauer', resolution: 'Known' },
            },
            // The step-up behind evidenceDetails below: expiring it in the mock turns the summary to Expired.
            {
              id: 'eeee2222-0000-0000-0000-000000000004',
              type: 'EHerkenning',
              validationStatus: 'Approved',
              source: 'Automatic',
              createdAt: ago(now, 4, 0, 24),
            },
          ],
        },
      ],
      termsAndConditionsSigned: {
        id: 'cccc2222-0000-0000-0000-000000000001',
        validationStatus: 'Verified',
        evidences: [
          {
            id: 'eeee2222-0000-0000-0000-000000000003',
            type: 'TermsAndConditionsSignature',
            validationStatus: 'Approved',
            source: 'ByParticipant',
            details: { version: '2.0.0' },
            createdAt: ago(now, 4, 0, 15),
            createdBy: { id: 'c1a0b2c3-0000-4000-8000-0000000000a1', name: 'Klaus Bauer', resolution: 'Known' },
          },
        ],
      },
      evidenceDetails: {
        type: 'EHerkenning',
        matched: true,
        flagged: false,
        status: 'Approved',
        assuranceLevel: 'EH3',
        verifiedAt: ago(now, 4, 0, 24),
        details: {},
      },
    },
    {
      id: '33333333-3333-3333-3333-333333333333',
      status: 'SentBack',
      legalName: '港口物流 Harbourside NV',
      applicantName: 'Marie Dubois',
      applicantEmail: 'marie@harbourside.example',
      representativeRole: 'Operations Director',
      representativePhone: '+32 3 123 4567',
      street: 'Havenlaan',
      houseNumber: '12',
      postalCode: '2030',
      city: 'Antwerpen',
      countryCode: 'BE',
      intakeCountry: 'BE',
      submittedAt: ago(now, 1, 21, 15),
      updatedAt: ago(now, 1, 1, 40),
      lastDecidedAt: ago(now, 1, 1, 40),
      lastDecisionNote: 'Please supply a valid Chamber of Commerce extract.',
      rollup: 'WAITING',
      identifiers: [
        {
          id: 'aaaa3333-0000-0000-0000-000000000001',
          label: 'BCE 0776.123.456',
          identifierUri: { scheme: { value: 'urn:iso6523:0208' }, value: '0776123456' },
          validationStatus: 'Rejected',
          evidences: [
            {
              // A mandate the review rejected: the row the applicant must Replace
              // before the review can continue.
              id: 'eeee3333-0000-0000-0000-000000000001',
              type: 'Mandate',
              validationStatus: 'Rejected',
              source: 'ByParticipant',
              createdAt: ago(now, 2, 0, 0),
              // A colleague of the applicant uploaded the first version, so the
              // Replace below shows two versions from two different people.
              createdBy: { id: 'c1a0b2c3-0000-4000-8000-0000000000a2', name: 'Lotte Peeters', resolution: 'Known' },
            },
          ],
        },
      ],
    },
    {
      id: '44444444-4444-4444-4444-444444444444',
      status: 'Approved',
      legalName: 'Rotterdam Freight Union B.V.',
      applicantName: 'Sven Jansen',
      applicantEmail: 'sven@rfu.example',
      intakeCountry: 'NL',
      submittedAt: ago(now, 16, 4, 55),
      updatedAt: ago(now, 1, 19, 20),
      lastDecidedAt: ago(now, 1, 19, 20),
      rollup: 'GREEN',
    },
    {
      id: '55555555-5555-5555-5555-555555555555',
      status: 'Declined',
      legalName: 'Ghost Carrier Ltd',
      applicantName: 'Unknown Applicant',
      applicantEmail: 'contact@ghostcarrier.example',
      intakeCountry: 'BE',
      submittedAt: ago(now, 21, 0, 0),
      updatedAt: ago(now, 18, 2, 30),
      lastDecidedAt: ago(now, 18, 2, 30),
      lastDecisionNote: 'Legal entity could not be verified against any register.',
      rollup: 'RED',
    },
    {
      id: '66666666-6666-6666-6666-666666666666',
      status: 'Cancelled',
      legalName: 'Withdrawn Ventures B.V.',
      applicantName: 'Petra Peters',
      applicantEmail: 'petra@withdrawn.example',
      intakeCountry: 'NL',
      submittedAt: ago(now, 9, 3, 10),
      updatedAt: ago(now, 2, 6, 0),
      rollup: 'RED',
    },
    {
      // Soft-rejected (COMP-572): closed only two days ago, so the 14-day
      // look-back would still call it Recently closed — the `Archived` status
      // itself is what puts it in Archived, which is the half of the tab
      // predicate this row exists to pin.
      id: '77777777-7777-7777-7777-777777777777',
      status: 'Archived',
      legalName: 'Frostgate Terminals BV',
      applicantName: 'Ola Nowak',
      applicantEmail: 'ola@frostgate.example',
      intakeCountry: 'NL',
      submittedAt: ago(now, 3, 0, 0),
      updatedAt: ago(now, 2, 0, 0),
      lastDecidedAt: ago(now, 2, 0, 0),
      lastDecisionNote: 'Not onboarding this cycle; welcome to re-apply.',
      rollup: 'RED',
    },
    {
      // Auto-archivable by age (COMP-412): closed more than the 14-day
      // look-back ago while still carrying its own terminal status — the
      // requestQueue partition must place this in Archived without any admin
      // action and without the Archived status.
      id: '88888888-8888-8888-8888-888888888888',
      status: 'Approved',
      legalName: 'Old Harbour Traders NV',
      applicantName: 'Bram Smit',
      applicantEmail: 'bram@oldharbour.example',
      intakeCountry: 'BE',
      submittedAt: ago(now, 40, 0, 0),
      updatedAt: ago(now, 21, 0, 0),
      lastDecidedAt: ago(now, 21, 0, 0),
    },
    {
      // COMP-39's my-systems pair, parked on ids no stack hop uses: COMP-411 takes
      // 6666 for its cancelled row and COMP-412 takes 7777/8888 for its archived ones.
      id: 'f1f1f1f1-f1f1-4f1f-8f1f-f1f1f1f1f1f1',
      status: 'Approved',
      legalName: 'Logiflow',
      applicantName: 'Arda',
      applicantEmail: 'arda@example.com',
      intakeCountry: 'NL',
      submittedAt: ago(now, 10, 0, 0),
      updatedAt: ago(now, 9, 0, 0),
      lastDecidedAt: ago(now, 9, 0, 0),
      participantId: '00000000-0000-4000-8000-000000000f01',
      rollup: 'GREEN',
    },
    {
      id: 'f2f2f2f2-f2f2-4f2f-8f2f-f2f2f2f2f2f2',
      status: 'Approved',
      legalName: 'Logiflow Backup',
      applicantName: 'Arda',
      applicantEmail: 'arda@example.com',
      intakeCountry: 'NL',
      submittedAt: ago(now, 8, 0, 0),
      updatedAt: ago(now, 7, 0, 0),
      lastDecidedAt: ago(now, 7, 0, 0),
      participantId: '00000000-0000-4000-8000-000000000f01',
      rollup: 'GREEN',
    },
  ] satisfies AdminOnboardingRequest[]
}
