---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0042: Keycloakify Translation Inlining

*Date: 2026-08-20*  
*Status: Proposed*  
*Deciders: Junie, User*

## Context and Problem Statement

The `keycloakify` build process (specifically the `keycloakify build` command) analyzes the React source code to extract
custom translation messages. These messages are then injected into the FreeMarker Templates (`.ftl`) generated for the
Keycloak theme.

The tool that performs this extraction requires that the object literal passed to `withCustomTranslations` be
**statically evaluable** at build time. This means it cannot resolve imports from external files or
evaluate spread operators (`...`).

The original design separated ASR-specific translations from "gap-filling" boilerplate (required for Dutch and German
locales where Keycloakify's defaults were incomplete) into `i18n.ts` and `messageGaps.ts`, combining them via spread
operators. This triggered a warning: `WARNING: The argument of withCustomTranslations can't be statically evaluated!`.

## Considered Options

### Option 1: Inlining all translations into `i18n.ts`

- **Description**: Merge the contents of `messageGaps.ts` directly into the `withCustomTranslations` call in `i18n.ts`
  and remove the external file and spread operators.
- **Pros**:
    - Satisfies Keycloakify's static analysis requirement.
    - Eliminates the build warning.
    - Single source of truth for all custom/gap translations.
    - No additional build-time complexity.
- **Cons**:
    - Results in a large `i18n.ts` file (~250 lines).
    - Mixes brand-specific keys with generic Keycloak boilerplate gaps.

### Option 2: Pre-build code generation

- **Description**: Keep the files separate and use a script (e.g., in a `prebuild` hook) to concatenate them into a
  generated, git-ignored `i18n.gen.ts` file that Keycloakify then analyzes.
- **Pros**:
    - Preserves developer-facing separation of concerns and cleanliness.
- **Cons**:
    - Adds complexity to the build pipeline.
    - Source of truth for translations is split, but the code Keycloakify sees is generated.
    - Harder to trace translation keys back to their source if there are issues.

## Decision Outcome

**Chosen option**: **Option 1 (Inlining)**.

### Rationale

Simplicity and compliance with the toolchain (Keycloakify) take precedence over file-level cleanliness. A single
250-line file is considered manageable for the theme's localization needs, and it avoids the overhead of a custom
build-step. The user explicitly preferred a single file for management and expressed that always supplying all keys
(rather than depending on out-of-the-box partials) is acceptable.

### Consequences

- **Positive**: The Keycloakify build warning is resolved, ensuring all translations are correctly extracted into the
  theme JAR.
- **Negative**: `i18n.ts` is significantly larger and contains boilerplate keys that might eventually be provided by
  Keycloakify itself.
- **Neutral**: Maintenance of translations now happens in a single location.

## Implementation Plan

1. **Phase 1**: Inline all keys from `messageGaps.ts` into `i18n.ts` for English, Dutch, and German locales.
2. **Phase 2**: Remove `messageGaps.ts` and all related imports.
3. **Phase 3**: Update the TDR status to `Accepted` once the build is verified.

## Related Documents

- [Keycloakify i18n Documentation](https://docs.keycloakify.dev/i18n)
- [AGENTS.md](../../../../../AGENTS.md) (Context for Jira ticket COMP-403)

## Status History

| Date       | Status   | Notes                                       |
|------------|----------|---------------------------------------------|
| 2026-08-20 | Proposed | Initial proposal following fix for COMP-403 |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
