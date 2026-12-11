---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# TDR-CORE-0048: Semantic Responsive Tokens for Portal Assemblies

*Date: 2026-08-27*  
*Status: Proposed*  
*Deciders: ASR frontend builders (COMP-821)*

## Context and Problem Statement

The ASR portals ship five surfaces across two portal modules and the shared
library they both compile:

1. the **public** surface (`views/public/`) — the landing/register screen, reached
   from a link that may well arrive on a phone;
2. the **applicant** surface (`views/applicant/`) — the application wizard and the
   applicant's own request list and status pages, used by the same person who
   just registered, on the same device;
3. the **participant** surface (`views/participant/` in the participant portal) —
   a participant organisation's own overview, profile and systems, used on a
   desk or a tablet and, per the 2026-09-21 design drop, on a phone;
4. the **shared components** (`bdi-core/portal-shared/src/components/`, `bdi-core/portal-shared/src/views/`)
   — compiled into both portals;
5. the **admin console** (the `asr-admin-portal` module) — an internal back-office
   tool, used by ASR staff at a desk.

The Claude Design prototypes carry a `mobileWidth` control ranging **320–430px**
(default 390) for the public and applicant frames. They carry no mobile frame for
the admin console at all. Meanwhile the code had grown two stock Tailwind
prefixes — `sm:` and `lg:` — chosen ad hoc across five class sites, one of them an
invented `lg:` pair on a participant screen that no design drop asks for. Nothing
recorded which surfaces are supposed to respond, so every design-alignment pass
re-litigated it and a stray prefix looked exactly like an intentional one.

Two questions needed settling: **which surfaces may respond**, and **at what
width**.

## Considered Options

### Option 1: Tailwind's stock breakpoint scale, used per site
- **Description**: keep `sm:` / `md:` / `lg:` and pick whichever reads best at
  each site.
- **Pros**: zero configuration; familiar to anyone who knows Tailwind.
- **Cons**: five breakpoints for an app whose design has one; none of them
  matches the prototypes' 430px ceiling; a typo'd or leftover prefix compiles to
  a valid rule at the wrong width, so it is invisible. Which surfaces are
  responsive stays unrecorded.

### Option 2: Named breakpoint tokens, stock scale removed
- **Description**: declare one named `--breakpoint-*` token per layout step the
  design specifies, in the `@theme` block of `main.css`, and drop the stock scale
  with `--breakpoint-*: initial`.
- **Pros**: each of the design's layout steps has one name and one value,
  with its provenance in a comment; a stray `md:` generates **no rule at all**,
  which the compiled-CSS specs detect; the policy has an obvious home.
- **Cons**: an unfamiliar prefix for a newcomer; a further breakpoint later
  needs an explicit token (which is the point).

### Option 3: Make every surface responsive, admin console included
- **Description**: extend the mobile contract to the admin console.
- **Pros**: uniform rule, nothing to remember.
- **Cons**: buys layout work and test surface for a phone session nobody has
  designed, asked for, or observed; the design drops give no admin mobile frame,
  so every collapse would be invented rather than specified.

## Decision Outcome

**Chosen option**: Option 2, with the reference association's current surface policy recorded below as an implementation example.

> **Core boundary.** Core's reusable rule is to express responsive layouts through named semantic tokens and to remove undocumented stock breakpoint defaults. Each portal owner chooses token values and responsive surfaces; the table below records the reference association's current portal composition, not a Core-wide screen policy.

Current reference-association surface policy:

| Surface | May carry a responsive variant? | Breakpoints |
|---|---|---|
| public (`views/public/`) | **yes** | `desktop:` |
| applicant (`views/applicant/`, incl. the wizard) | **yes** | `desktop:` |
| participant (`views/participant/`, and the topbar, sidebar and shell components) | **yes** | `desktop:` and `wide:` |
| shared components and views (`bdi-core/portal-shared/src/`) | **yes** | `desktop:` and `wide:` |
| admin console (`asr-admin-portal/`) | **no — desktop-only** | none |

- In the reference association's current assembly, a shared component's utility responds to the viewport wherever the component
  renders, so it also responds inside an admin screen. That is a property of the
  component, not a responsive admin layout, and is allowed. An admin **screen or
  admin-owned component** carrying a responsive utility is not.
- The reference association's current guard in `src/__tests__/responsiveBreakpoint.spec.ts` is a **denylist** over
  the excluded surface: it scans the association's source trees and reports any
  `desktop:` or `wide:` utility under `asr-admin-portal/`, naming the path and
  the rule. A new participant or shared folder needs no edit to it. Excluding a
  further surface is a change to this table first.
- The reference association's current portals have exactly **two** breakpoint tokens, `--breakpoint-desktop: 431px` and
  `--breakpoint-wide: 835px`, declared in
  `asr-participant-portal/src/main/webui/src/assets/main.css`. The admin portal
  carries that stylesheet byte for byte, so it declares the tokens it may not use.
  Layouts are written mobile-first: an unprefixed class is the phone layout,
  `desktop:` the tablet layout and `wide:` the full layout.
- Tailwind's stock scale is **removed** (`--breakpoint-*: initial`), so `sm:`,
  `md:`, `lg:`, `xl:` and `2xl:` generate nothing.
- **The reference association's current design-system cards are bound by the same contract.** Every
  `asr-participant-portal/src/main/webui/design-sync/*.html` links the app's real
  `src/assets/main.css` and is compiled by `@tailwindcss/vite`
  (`design-sync/vite.config.ts`), so a card written with a stock prefix paints
  nothing and renders its one-column fallback at every width — the cards are not
  frozen artefacts exempt from the token. They carry `desktop:` and `wide:` too, and
  `src/__tests__/designSyncBreakpoints.spec.ts` compiles each card's responsive
  candidates to prove it.
- **The reference association's current admin console's non-responsiveness is a decision, not an oversight.** An
  admin screen carrying a responsive utility is a defect against this record, not a
  head start on mobile support. If mobile admin is ever wanted, it arrives as its
  own design drop and its own record, superseding this table.

### Rationale

835px is where the design's Tablet frames end and the full participant shell
(sidebar beside the content) begins; the participant screens need it because
their side column and shell change layout at a width the phone-to-tablet step
does not cover.

431px, not 430px: the prototypes' `mobileWidth` control tops out at **430px**, so
430px is itself still a *mobile* canvas. Tailwind's breakpoint variants are
`min-width` queries, so the desktop layout has to begin one pixel above the
ceiling — otherwise the widest mobile artboard renders the desktop layout.

Removing the stock scale is what makes the policy enforceable rather than merely
written down. A Tailwind v4 variant whose breakpoint token is undefined emits no
rule, so the compiled-CSS specs (`src/__tests__/responsiveBreakpoint.spec.ts`,
using the helpers in `src/__tests__/tailwindCss.ts`) can prove a stray prefix
paints nothing — a class-name assertion cannot tell the two apart.

### Consequences
- **Positive**: one number in one place with its provenance; a stray responsive
  prefix is detectable by test; a design-alignment pass has a table to read
  instead of a judgement to make.
- **Negative**: `desktop:` is unfamiliar, and Tailwind documentation examples
  using `md:` do not work here as written.
- **Neutral**: container queries (`@container`, `--container-*`) are untouched by
  this decision and remain available.
- **Neutral**: frontend-only — no backend, contract or security surface changes.

## Implementation Plan

The following phases record the reference association's implementation and are examples of applying the Core token contract.

1. **Phase 1** (COMP-821): token declared, stock scale removed, the existing
   public and wizard-step-2 sites retargeted, this record written.
2. **Phase 2** (COMP-822, COMP-823): the remaining public and applicant
   responsive contracts implemented on the token.
3. **Phase 3** (COMP-824): the invented `lg:` prefixes removed from
   `views/participant/SystemDetailView.vue`, making that screen unconditionally
   its desktop arrangement.
4. **Phase 4** (COMP-846): the participant surface and shared components admitted,
   the `wide` token added, and the COMP-824 guard rewritten from an allowlist
   over public and applicant into a denylist over the admin console.

## Related Documents

- [ADR-00028: ASR portal frontend stack](../00028-asr-portal-frontend-stack.md)
- `asr-participant-portal/src/main/webui/src/assets/main.css` — the `@theme` token contract
- `asr-participant-portal/design/` — the Claude Design drops carrying `mobileWidth`
- `asr-participant-portal/src/main/webui/design-sync/` — the design-system cards, compiled
  against that same `@theme` and therefore bound by this policy

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-09-30 | Proposed | Participant surface and shared components may respond; `wide` breakpoint added; the guard becomes a denylist over the admin console (COMP-846) |
| 2026-08-27 | Accepted | Ratified three-way split recorded with the token (COMP-821) |
| 2026-08-27 | Proposed | Demoted from `ADR-00036` to the TDR tier and the ratification withdrawn — the record came out of a wayfinding session with the developer, so the builders own it, and `00036` is retired. Numbered `0048` as the next free number across refs; `0046` and `0047` are claimed in flight (COMP-856) |
| 2026-12-08 | Proposed | Renamed and scoped the record to the Core semantic-token contract; the 431px/835px values and surface policy are the reference association's current composition. |
