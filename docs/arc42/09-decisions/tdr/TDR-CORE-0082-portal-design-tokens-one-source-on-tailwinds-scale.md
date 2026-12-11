---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0082: Portal design tokens live once, as semantic roles on Tailwind's scale

*Date: 2026-10-16*  
*Status: Proposed*  
*Deciders: ASR UX designer, ASR frontend builders (COMP-1656)*

## Context and Problem Statement

The two portals styled themselves from a `@theme` block that was copied into both `main.css` files (kept equal by
`mainCssInSync.spec.ts`), and partly copied again into the PrimeVue preset and the design-sync colour card. The
values came from the Claude Design export, which had eight radii between 3 and 20px that nobody could tell apart, and
two greys too light to read as text. Most screens bypass the tokens altogether with arbitrary Tailwind values
(`text-[13px]`, `rounded-[11px]`, `p-[22px]`), so a token change does not reach them.

Most frontend code here is written by backend developers working with an AI agent, and by a designer working
directly in the Vue code. Both need rules they can follow without a frontend specialist to ask.

## Considered Options

### Option 1: Keep the token block in both `main.css` copies
- **Description**: Leave it as it was; the sync spec keeps the copies equal.
- **Pros**: No change.
- **Cons**: Every value still lives twice, and the design-sync cards and the preset copy it a third time, unguarded.

### Option 2: Plain `:root { --asr-*: … }` in portal-shared, mapped through `@theme inline`
- **Description**: The design in COMP-1656: plain CSS variables that a Keycloak SCSS theme could read too, with
  `main.css` mapping each Tailwind token onto one (`--color-accent: var(--asr-accent)`).
- **Pros**: Plain CSS, readable by anything, including the Keycloak theme.
- **Cons**: Every token gets a second name and a mapping line. Every spec and design-sync card that reads token values
  has to follow the extra hop.

### Option 3: Move the `@theme` block itself into `bdi-core/portal-shared/src/theme/tokens.css`
- **Description**: The token block moves out of `main.css` unchanged; both copies `@import` it.
- **Pros**: One name and one value per token. Both portals compile to byte-identical CSS before and after the move.
  The design-sync cards read the same file.
- **Cons**: `tokens.css` is Tailwind syntax, so the Keycloak theme cannot read it as it stands.

## Decision Outcome

**Chosen option**: Option 3, plus the authoring rules below.

### Rules

1. **A token value lives in `bdi-core/portal-shared/src/theme/tokens.css` and nowhere else.** No hex colour, px radius or
   shadow goes in a component, a card or a stylesheet. The one exception is the PrimeVue preset
   (`bdi-core/portal-shared/src/theme/asrPreset.ts`): it holds the same values by hand, pinned by `asrPreset.spec.ts`.
2. **A token is a semantic role over a Tailwind step, not a new number.** A new radius or shadow names a role and
   points at Tailwind's scale (`--radius-card: var(--radius-xl)`). Never redeclare Tailwind's own `--radius-sm`,
   `--radius-lg`, … : that silently restyles every `rounded-sm`/`rounded-lg` in the app.
3. **No arbitrary-value literals in new or touched code.** Avoid `rounded-[Npx]` (already enforced by
   `comp787Tokens.spec.ts`), `text-[Npx]`, and `p-`/`m-`/`gap-[Npx]`. Use the semantic classes instead: `rounded-card`
   and `text-meta`, a Tailwind spacing step, or a layout token through `h-(--control-h)`. If nothing fits, add a token
   to `tokens.css`, not a literal to the component.
4. **`ink-muted` is the lightest text colour** (4.5:1, WCAG AA). `ink-faint` (3:1) is only for disabled text, icons
   and other non-text marks, never for text someone has to read.
5. **`main.css` stays one per portal**, because Tailwind resolves package `@import`s from the stylesheet's own
   directory and portal-shared has no `node_modules`. For the same reason `tokens.css` may hold no package `@import`.

### Rationale

Option 3 gives a single source without renaming roughly 90 tokens, and it was provably invisible: the compiled CSS of
both portals did not change. The Keycloak theme is out of scope for now, and choosing Option 2 for it would cost every
other reader an extra hop today.

### Consequences
- **Positive**: A designer changes a value in one file, and both portals, the components and the design-sync cards
  follow. The rules give agents and backend developers a clear "don't" list for frontend work.
- **Negative**: About 670 `text-[Npx]`, 90 radius and 500 spacing literals exist today, and rule 3 does not fix them
  by itself. The Keycloak email template (`keycloak-theme/src/email/html/template.ftl`) keeps hand-copied values,
  because email clients cannot read CSS variables. Nothing guards them yet; COMP-2027 adds a sync test.
- **Neutral**: The test helper `readMainCss()` in `src/__tests__/tailwindCss.ts` inlines the import, so specs that
  splice or parse the stylesheet as text still see every token.

## Implementation Plan

1. **Phase 1** (COMP-1656): `tokens.css`, the design-sync cards generated from it, and these rules.
2. **Phase 2**: sweep the existing literals onto tokens, one subtask under COMP-1655. Then enforce rule 3 and rule 4
   with specs, the way `comp787Tokens.spec.ts` already enforces the radius rule.
3. **Phase 3** (COMP-1659, done): the Keycloak login theme reads the same tokens. Of the two ways open to it, it
   compiles through Tailwind v4 like the portals: `keycloak-theme/src/login/main.css` imports `tokens.css` and uses
   the tokens through `@apply` and utility classes, so a missing token fails its build. The earlier copy of the
   values in the theme, and the test that kept that copy in sync, are gone.

## Related Documents

- [TDR-CORE-0048](TDR-CORE-0048-frontend-responsive-layout-policy.md): the two breakpoints, which live in `tokens.css` too.
- `asr-participant-portal/design/DESIGN-FEEDBACK.md`, items 77 (radii) and 78 (greys): where this departs from the
  design export.
- `bdi-core/portal-shared/README.md`, "What is shared another way".

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-10-16 | Proposed | Initial proposal (COMP-1656) |

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`). A superseded TDR keeps its file; only its
status changes to `Superseded by TDR-NNNN`.*

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
