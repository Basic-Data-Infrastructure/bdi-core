---
owner: CORE
lastUpdate: 2026-12-08
status: Proposed
---

# ADR-00018: Build-enforced Java formatting via Spotless + an Eclipse JDT profile

## Approval Status

*Status flow: `Proposed → Accepted → Reviewed → Approved` (or `Rejected`), or `Not Required`. A superseded ADR keeps its file; only its status changes to `Superseded by NNNNN`.*

| Governance body | Status | Last update |
|---|---|---|
| Project Team | Proposed | 2026-06-24 |
| Technical Advisory Board | Pending | — |
| Steering Committee | Pending | — |
| BDI Conformance Team | Pending | — |
| BDI Framework Team | Pending | — |

## Context and Problem Statement

`asr-service` (Quarkus) has no machine-enforced Java formatting. Sources today follow IntelliJ IDEA's default formatting by convention only — there is no shared config, no apply command, and no CI gate. Contributors may use IntelliJ (primary), Eclipse, or VS Code, so formatting can drift per editor and per person, producing noisy diffs and review friction.

We want three properties:

1. A single command formats the whole module (`mvn spotless:apply`).
2. CI fails when any file is not formatted.
3. All three IDEs auto-format **identically to the build** from one shared config.

> **Formatting is not linting.** Spotless is a *formatter*: it rewrites *layout* — whitespace, indentation, line breaks, import order — to one canonical style. It does **not** judge what the code *does*: unused variables, likely bugs, null-safety, complexity, and security anti-patterns are all out of scope. Those are the job of a *linter* / static-analysis tool (Error Prone, SpotBugs, PMD, Checkstyle, SonarQube). A formatter makes code *look the same*; a linter checks that code is *well-formed*. This ADR is strictly about formatting; linting is a separate, not-yet-taken decision — see *Follow-up: linting* below.

The repository was a **monorepo** at the time, holding several components with deliberately separate builds: `asr-service` (`nl.bdi.asr`), `visibility-dashboard/backend` (`nl.bdi.cloudtower`), plus static/TS frontends and Keycloak assets. At the time of this decision there was **no parent reactor POM**, and CI was **path-scoped per subtree**. The format gate must fail CI on unformatted files without requiring unrelated component builds. As a downstream example, the association's own CI decision record describes the first asr-service workflow and its `format`-gate placeholder. Any formatting decision must fit that monorepo shape rather than assume a single application.

## Considered Options

The core board-relevant choice is the **formatting engine and the style source of truth**, because it determines IDE parity, CI feasibility, and the size of the one-time reformat.

### Option 1: `spotless-maven-plugin` driving an Eclipse JDT formatter profile (chosen)
- **Description**: Use `com.diffplug.spotless:spotless-maven-plugin` with its `<eclipse>` step pointed at a committed `eclipse-formatter.xml`. Eclipse imports the XML natively; IntelliJ achieves true parity via the *Adapter for Eclipse Code Formatter* plugin (delegates to the real Eclipse JDT engine); VS Code reads it via `java.format.settings.url`.
- **Pros**: One config consumed by all three IDEs; the Eclipse JDT formatter runs in-process and headless, so it is fast in CI; `spotless:check` binds to `verify` for a zero-wiring local gate.
- **Cons**: The Eclipse JDT engine differs from IntelliJ's native engine, so *native* IntelliJ XML import is only approximate — true parity requires the per-contributor Adapter plugin.

### Option 2: `googleJavaFormat` / `palantirJavaFormat`
- **Description**: Adopt an opinionated, fixed formatter as the Spotless step.
- **Pros**: Zero style config to maintain; deterministic.
- **Cons**: Opinionated styles (e.g. 2-space indent) diverge heavily from the current 4-space, IntelliJ-default code — maximal one-time churn — and still need a per-IDE plugin for live parity. Not consumable as a shared Eclipse/IntelliJ/VS Code config.

### Option 3: Spotless `<idea>` step
- **Description**: Let Spotless invoke IntelliJ's own formatter.
- **Cons**: Requires a local IntelliJ binary and launches a separate IDEA process per file — unusable in CI and for non-IntelliJ contributors. Rejected outright.

## Decision Outcome

**Chosen option**: Option 1 — `spotless-maven-plugin` with an Eclipse JDT profile — together with the following scoping and operational decisions that make it fit the monorepo:

- **Scope: `asr-service` first, `asr-frontend` since 2026-07-29.** Not `visibility-dashboard/backend`, not the TS frontends. The current ASR path-scoped workflow and its `format`-gate placeholder are documented in the association's own CI decision record as an association implementation example, not as authority for the Core formatting policy. `asr-frontend` then joined as the second consumer: its 18 Java files answered to no style at all, which was an omission rather than a decision. It configures the plugin in its own POM and reads *this* profile by relative path (`../asr-service/config/eclipse-formatter.xml`) with the engine version pinned to the same value — one profile, two consumers, no copy that can drift. Other modules decide whether to adopt the profile and how to gate it.
- **Config location: `asr-service/config/eclipse-formatter.xml`**, referenced via `${project.basedir}` — inside the subtree whose path-scoped CI watches it; no reactor / `${maven.multiModuleProjectDirectory}` path tricks. It stayed there when `asr-frontend` joined, because duplicating an 800-line XML that then has to be kept in sync is worse than one relative path out of the subtree.
- **Profile philosophy: clean canonical, not IntelliJ-mimicry.** The profile is *Eclipse built-in defaults with one deliberate override* — `tabulation.char=space` — at width 120, K&R braces, indent 4 (all of which already match the code). We explicitly **do not** run the laborious key-by-key tuning loop to approximate IntelliJ's engine; once we accept a one-time reformat, fighting an engine difference the Adapter plugin already resolves buys nothing. The XML is kept *complete* (all `org.eclipse.jdt.core.formatter.*` keys) so missing keys do not silently fall back to Eclipse's tab-based defaults.
- **Import order is normalised**, not preserved: `java, javax, jakarta, org, com, <others>` then `static` last (`<order>java,javax,jakarta,org,com,\#</order>`). Reshuffle churn is accepted in exchange for an explicit, documented order. Wildcard imports are forbidden (`<forbidWildcardImports/>`; one `jakarta.persistence.*` is expanded), and IntelliJ's `*`-collapse thresholds are raised to 999 to stop re-collapse drift.
- **IDE parity via the Adapter for Eclipse Code Formatter plugin** (IntelliJ), and the **Spotless eclipse formatter version is pinned** to align with the plugin's bundled engine. CI `spotless:check` is the authoritative gate; the plugin is a convenience so contributors rarely hit it.
- **Deferred reformat to protect in-flight branches.** The 177-file reformat would force a massive rebase on every open branch, so it is split off in time (see Implementation Plan).

### Amendment (2026-07-30): line breaks belong to the author, not the formatter

`join_wrapped_lines` is `false` in the profile. The formatter re-wraps a line that is too long, but it never *re-joins* lines the author already broke.

The default (`true`) discards author intent and re-flows purely by column budget, which turns a phase-grouped REST-assured chain into a blocky mash — `given().contentType(…).body("{}").when().post(…).then()` on one line, assertions packed two-per-line — because the engine has no idea that `when`/`then` are phase markers rather than ordinary selectors. That layout is unreadable exactly where readability pays most: the arrange/act/assert seam of an HTTP test. No Eclipse setting can express the grouping semantically, so the only way to keep it is to let the author's breaks stand.

The IntelliJ side states the same rule explicitly — `ij_java_keep_line_breaks = true` in the repo-root `.editorconfig`. That is already IntelliJ's default, so it is written down for the reason the Eclipse XML is kept complete: a rule the build depends on should not rest on a vendor default that can change.

It lives in `.editorconfig` rather than `.idea/codeStyles/Project.xml` because IntelliJ's code-style serialiser persists only options that *differ* from the default, so it strips `KEEP_LINE_BREAKS` from `Project.xml` on every rewrite — settings-dialog OK, style change, IDE upgrade — producing a recurring phantom diff (it also drops the file's trailing newline, ignoring this `.editorconfig`'s `insert_final_newline` for `.idea/*`). The value never actually changes; only the record of it disappears, which defeats the point of writing it down. `.editorconfig` is read by IntelliJ, takes precedence over the project scheme, and is never rewritten by the IDE.

The trade is real but small: a deliberately over-wrapped statement now stays over-wrapped instead of being tidied, so "one canonical layout per statement" weakens to "one canonical layout per line". Indentation, spacing, brace style and import order remain fully canonical — a wrapped continuation line is always re-indented to the profile's continuation depth, so an author controls *where* a chain breaks, never how far the fragment is indented.

### Rationale

Option 1 is the only one that satisfies property 3 (one config, all three IDEs) while remaining CI-viable (property 2) and low-churn against the current 4-space IntelliJ-default code. The two honest costs — the per-contributor Adapter plugin and an irreducible engine difference under *native* import — are mitigated by making the Adapter plugin the documented path and treating CI as the source of truth: a contributor without the plugin simply gets a gate failure pointing at `mvn spotless:apply`, never silently-divergent code. Scoping to `asr-service` and keeping the config inside that subtree fits its current path-scoped workflow; the association's own CI decision record is an implementation example, and each adopter owns its own CI wiring.

### Consequences
- **Positive**: One shared config across IDEs; fast headless CI gate; explicit import order and no wildcards; the config is self-contained in the `asr-service` subtree; the build stays green at every commit because the gate is armed only when the tree becomes compliant.
- **Negative**: True IntelliJ parity depends on a per-contributor plugin install and a version pin that must be kept aligned; a one-time 177-file reformat commit; `visibility-dashboard` is left ungated for now (a future installment); with `join_wrapped_lines=false` (see the amendment above) an over-wrapped statement is not tidied back up, so wrapping is reviewed by humans rather than enforced. Repo-root IntelliJ code style applies `asr-style` monorepo-wide (IntelliJ code style cannot be scoped to a subtree), so editing vis-dashboard Java in IntelliJ will nudge it toward `asr-style` on save — accepted as harmless eventual consistency, not a contract.
- **Neutral**: `visibility-dashboard` adoption and a shared pre-push hook remain separate decisions. The two-layer CI split documented by the association's CI decision record is an association workflow choice, not a Core requirement.

## Implementation Plan

1. **Plumbing commit (now), on a branch off clean `main`, build stays green**:
   - `asr-service/pom.xml`: Spotless plugin `<configuration>` only — java includes, `<eclipse>` step with pinned version + `${project.basedir}/config/eclipse-formatter.xml`, the `<importOrder>`, `removeUnusedImports`, `forbidWildcardImports`, `trimTrailingWhitespace`, `endWithNewline`. **No `<execution>` block** — `spotless:apply`/`check` are runnable on demand but nothing binds to `verify`, so the gate does not fail on still-unformatted code.
   - `asr-service/config/eclipse-formatter.xml` (the canonical profile, `name="asr-style"`).
   - Repo-root IDE files: `.editorconfig` (universal settings + `[*.java]` space/4 + `ij_java_keep_line_breaks`), `.vscode/settings.json` (`java.format.settings.url` → `asr-service/config/eclipse-formatter.xml`, profile `asr-style`), `.idea/codeStyles/Project.xml` + `codeStyleConfig.xml` (un-ignore exactly these two in `.gitignore`).
   - `asr-service/CONTRIBUTING.md`: the two commands, config location, Adapter plugin + pinned version, wildcard-threshold note.
2. **Deferred reformat commit (later)**: once in-flight branches have merged, rebase this branch onto updated `main`, run `mvn spotless:apply`, commit the reformat **together with** adding the `<execution>` `check`→`verify` binding (gate armed exactly when the tree is compliant), then add `.git-blame-ignore-revs` carrying that commit's SHA so `git blame` skips the mass reformat. Merge.
3. **CI wiring**: this ADR delivers pom + config + baseline and requires CI to fail on formatting violations. The downstream asr-service workflow in the association's CI decision record is an example of that wiring: its `format` job calls `mvn spotless:check`, initially path-scoped to `asr-service/**`.

## Compliance and Validation

- [ ] `mvn spotless:apply` is idempotent (re-run produces no changes).
- [ ] After the reformat commit, `mvn spotless:check` passes on the committed tree.
- [ ] A deliberate mis-format makes `mvn verify` fail with a Spotless violation pointing to `apply`.
- [ ] IntelliJ "Reformat Code" (Adapter plugin, pinned version) round-trips without re-dirtying files.
- [ ] Wildcard imports do not reappear after IntelliJ optimize-imports.
- [ ] VS Code format-on-save round-trips cleanly against the build.

## Follow-up: linting (separate, not-yet-taken decision)

Formatting (this ADR) and linting are complementary and both are cheap to enforce in the same path-scoped CI, so linting is a natural next installment. It is **not decided here**; the recommendation below is a starting point for that decision.

**Recommended direction**, mirroring this ADR's philosophy (build-enforced, scoped to the adopting repository, low-churn, introduced non-gating then armed once the baseline is clean). The association's CI decision record is an example of path-scoped CI; each owner chooses and maintains its own workflow:

1. **Error Prone as the primary linter.** A javac plugin that catches real bugs at compile time (null dereferences, format-string mistakes, broken `equals`/`hashCode`, mutable-static leaks) with famously low false positives and near-zero runtime cost. Optionally pair it with **NullAway** for null-safety. Best value for the effort — gate on a curated ruleset.
2. **SpotBugs + FindSecBugs as a security pass.** Bytecode analysis for bug and security patterns. Because the ASR handles authentication, tokens, and PII, a security-focused linter earns its place. Start **report-only**, then gate on high-severity findings.
3. **Skip Checkstyle for formatting.** Spotless already owns layout, so Checkstyle would overlap and add noise. Only reconsider it later for *non-format* conventions (naming, Javadoc presence) if a concrete need appears.
4. **Treat SonarQube / SonarCloud as a later "quality dashboard" decision.** It aggregates linters and adds a quality gate plus security hotspots, but brings infrastructure. Worthwhile once there is appetite for a dashboard — not the first step.

Rollout should follow the same pattern as the Spotless gate: introduce the tool non-gating, fix the baseline in a dedicated commit (with `.git-blame-ignore-revs` if it touches many files), then arm the CI gate exactly when the tree is clean. Keep configuration with the adopting repository's build; the association's ASR path-scoped workflow decision is an example only. When taken, linting warrants its own ADR.

## Related Documents

- The association's own CI decision record (in its repository) — an example of a path-scoped `format` job.
- [ADR-00002](00002-define-a-preferred-stack.md) — preferred technology stack (Spotless is a candidate addition to its build-tooling row).
- [ADR-00009](00009-layered-source-code-structure.md) — layered source structure / monorepo shape.
- Handoff: `.scratch/spotless-formatting-handoff.md` (original plan; this ADR amends its single-module and minimal-churn-mimicry assumptions).

## Status History

| Date       | Status   | Notes            |
|------------|----------|------------------|
| 2026-06-24 | Proposed | Initial proposal |
| 2026-12-08 | Proposed | Clarified that association CI records are implementation examples, not authorities for Core formatting or linting workflows. |

---

*ADR format based on Michael Nygard's template with project-specific enhancements*
