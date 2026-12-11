---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0010: Frontend builds screens against a contract-typed mock seam fed by a committed OpenAPI snapshot

*Date: 2026-07-16*
*Status: Proposed*
*Deciders: Hartmut Benz*

## Context and Problem Statement

The portal frontend ([ADR-00028](../00028-asr-portal-frontend-stack.md))
is built screens-first: all admin-portal views work against mock data before `asr-service`
is wired up. The risk of screens-first is silent contract drift — the UI invents its own
field names and status labels (the design prototype already shows `Declined` for
`Rejected` and a numeric "reference" that does not exist), and the later coupling step
becomes a rewrite.

`asr-service` already persists its OpenAPI spec at build time
(`quarkus.smallrye-openapi.store-schema-directory` →
`target/generated/openapi/openapi.json`). The frontend must build standalone in CI (no
backend build as a dependency).

## Considered Options

### Option 1: Committed OpenAPI snapshot + generated types; single data seam with a mock and a real implementation
- **Description**: A snapshot of `asr-service`'s `openapi.json` is committed into
  `asr-frontend` and refreshed deliberately by a script (`npm run sync-api`, copying from
  `../asr-service/target/generated/openapi/`). `openapi-typescript` generates TypeScript
  types from it at build time; `openapi-fetch` provides the typed HTTP client. All data
  access goes through one seam module (`src/data/`); the mock implementation returns
  static fixtures that must satisfy the generated types, so drift from the real contract
  is a compile error. Coupling to the backend = swapping the seam implementation to the
  `openapi-fetch` client via the BFF `/api/*` proxy; screens are untouched.
- **Pros**: drift caught at compile time; frontend CI hermetic; coupling step is small
  and mechanical; the seam doubles as the Playwright test fixture point.
- **Cons**: snapshot can lag the backend — refresh is a manual, reviewed step (the lag is
  visible in the diff of the committed spec).

### Option 2: Free-hand mock objects, types written by hand
- **Description**: Screens are built against ad-hoc TypeScript interfaces and fixtures;
  the API contract is reconciled when coupling starts.
- **Pros**: no generator setup; no dependency on the backend spec at all.
- **Cons**: guarantees a rename-and-reshape pass at coupling time; UI vocabulary drifts
  from the canonical model (violating ADR-00004 in code, not just copy).

### Option 3: Live spec dependency (frontend build fetches/builds the backend spec)
- **Description**: The frontend build resolves `openapi.json` from the `asr-service`
  build or a running instance.
- **Pros**: never stale.
- **Cons**: frontend CI no longer standalone; couples the two modules' build graphs,
  so a frontend build requires an unrelated backend build. A downstream example of
  path-scoped CI is the reference association's own asr-service CI workflow decision.

## Decision Outcome

**Chosen option**: Option 1 — committed snapshot, `openapi-typescript` +
`openapi-fetch`, single data seam with mock-first implementations.

### Rationale

Compile-time contract checking gives screens-first development the safety of
contract-first development without blocking UX iteration on a running backend. The
committed snapshot makes contract updates explicit, reviewable diffs and keeps the
frontend build hermetic.

### Consequences

- **Positive**: "couple to backend" shrinks to a seam swap; status enums and field names
  in the UI are the backend's by construction.
- **Negative**: someone must run `sync-api` after backend contract changes; a stale
  snapshot hides new fields until refreshed.
- **Neutral**: mock fixtures live behind the seam and stay useful for Playwright flows
  after coupling.

## Implementation Plan

1. **Phase 1**: commit initial `openapi.json` snapshot + `sync-api` script; wire
   `openapi-typescript` generation into the Quinoa build; define the seam interface from
   the generated types; mock implementation + fixtures.
2. **Phase 2**: build admin-portal screens on the mock seam.
3. **Phase 3**: implement the `openapi-fetch` seam against the BFF proxy; flip per
   feature; keep the mock for tests.

## Related Documents

- [ADR-00028](../00028-asr-portal-frontend-stack.md) — portal frontend stack
- [ADR-00027](../00027-frontend-auth-bff-via-quarkus-oidc.md) — BFF the real client talks through
- The reference association's asr-service CI decision (single path-scoped workflow, kept in the association's own
  repository) — downstream example of a path-scoped asr-service workflow

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-16 | Proposed | Initial proposal |
| 2026-07-18 | Proposed | Phase 3 delivered (COMP-239): `openapi-fetch` client behind the seam, mock kept for vitest, `VITE_DATA_SOURCE` override |
| 2026-08-12 | Proposed | Cons entry "snapshot can lag the backend — refresh is a manual, reviewed step" **no longer accepted** (COMP-475). It was the right trade while the frontend was screens-first and the snapshot only shaped types nobody yet depended on. [ADR-00023](../00023-test-strategy.md)'s four tiers make the stubbed frontend the *primary* proof of frontend behaviour, so the generated types become the only thing catching backend drift and a lagging snapshot silently disarms that tier. The refresh stays a deliberate step; the separate ASR build workflow in the reference association's own CI decision is an association implementation example, not a Core-wide dependency rule. `OpenApiContractSnapshotTest` fails the build when the committed snapshot is not what asr-service generates, and `sync-api` refuses a polluted or stale source instead of copying it. |
| 2026-12-08 | Proposed | Clarified that the reference association's CI workflow is an implementation example, not authority for Core build dependencies. |
