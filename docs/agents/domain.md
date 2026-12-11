# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

This repo deviates from the default layout: the context file and ADRs live under `docs/`, not at the root.

## Before exploring, read these

- **`bdi-core/docs/arc42/12-glossary/GLOSSARY.md`** — the condensed domain language for day-to-day AI work. On conflict or doubt, the naming authority is the full glossary at `bdi-core/docs/arc42/12-glossary/bdi-glossary.md` (see ADR-00004).
- **`docs/arc42/09-decisions/`** — the ADR directory. Read ADRs that touch the area you're about to work in. New ADRs follow `bdi-core/docs/arc42/09-decisions/ADR-TEMPLATE.md`.

If any of these files don't exist, **proceed silently**. Don't flag their absence; don't suggest creating them upfront. The producer skill (`/grill-with-docs`) creates them lazily when terms or decisions actually get resolved.

## File structure

Single-context repo, remapped paths:

```
/
├── docs/
│   ├── ai/GLOSSARY.md                 ← condensed domain language
│   └── arc42/
│       ├── 09-decisions/              ← ADRs (ADR-TEMPLATE.md convention)
│       └── 12-glossary/bdi-glossary.md ← naming authority
├── asr-service/
└── asr-participant-portal/
```

There is no `GLOSSARY-MAP.md`; `asr-service` and `asr-participant-portal` share the one context.

## Use the glossary's vocabulary

When your output names a domain concept (in an issue title, a refactor proposal, a hypothesis, a test name), use the term as defined in `bdi-core/docs/arc42/12-glossary/GLOSSARY.md`. Don't drift to synonyms the glossary explicitly avoids.

If the concept you need isn't in the glossary yet, that's a signal — either you're inventing language the project doesn't use (reconsider) or there's a real gap (note it for `/grill-with-docs`).

## Flag ADR conflicts

If your output contradicts an existing ADR, surface it explicitly rather than silently overriding:

> _Contradicts TDR-CORE-0001 (Liquibase owns schema) — but worth reopening because…_
