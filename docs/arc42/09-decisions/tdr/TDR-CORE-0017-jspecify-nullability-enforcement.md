---
owner: CORE
lastUpdate: 2026-12-07
status: Accepted
---

# TDR-CORE-0017: JSpecify Nullability Enforcement

## Status
Accepted

## Context
To improve code quality and prevent NullPointerExceptions, we want to enforce explicit nullability declarations across the entire codebase. We have chosen JSpecify as the standard for these annotations because it is tool-agnostic and becoming the industry standard.

## Decision
We will enforce JSpecify nullability using ArchUnit with the following rules:
1. **Mandatory Declaration**: Every package in the project must have a `package-info.java` file annotated with either `@NullMarked` (indicating non-null by default) or `@NullUnmarked` (indicating unspecified nullness, used only for exceptions).
2. **JSpecify Exclusivity**: Other nullability annotations (e.g., from FindBugs, JetBrains, or Jakarta) are banned to maintain consistency.
3. **No Redundancy**: Classes should not be redundantly annotated with `@NullMarked` if the package is already marked, keeping class files cleaner.

## Consequences
- Every new package requires a `package-info.java`.
- Developers get immediate feedback via `ArchitectureTest` if they forget to declare nullability.
- Static analysis tools (like NullAway) can leverage these annotations for deeper safety checks.

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-06-29 | Accepted | Recorded as `ADR 0003` in the stray one-record `asr-service/docs/adr/` tree. |
| 2026-08-27 | Accepted | COMP-858: factual correction — moved into `asr-service/docs/ai/adrs/` and re-identified as TDR-CORE-0017 (a builder-level decision; its former tree was outside the documented layout), front-matter added. Decision unchanged. |
