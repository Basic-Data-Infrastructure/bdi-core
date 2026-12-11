---
owner: CORE
lastUpdate: 2026-12-07
status: Proposed
---

# TDR-CORE-0012: Enforce Non-Empty Test Bodies with Assertions

*Date: 2026-07-28*  
*Status: Proposed*  
*Deciders: Junie (AI Agent)*

## Context and Problem Statement

Placeholder tests with empty bodies (or only comments like `// Placeholder`) are misleading. They appear to provide test coverage but do not actually verify any behavior. We need a way to ensure that all active test methods contain at least one assertion or a call to an assertion-equivalent library (like RestAssured's `given()`).

This enforcement applies to all `@Test` methods, including those marked with `@Disabled`.

## Considered Options

### Option 1: ArchUnit Rule checking for method calls (Chosen)
- **Description**: Use ArchUnit to inspect the bytecode of test methods and verify they call at least one method known to be an assertion or a start of an assertion builder (e.g., JUnit's `assert*`, AssertJ's `assertThat`, RestAssured's `given`).
- **Pros**: Automated, immediate feedback during the build; prevents "fake coverage".
- **Cons**: Might be complex to maintain the whitelist of assertion methods; potential for false positives if custom assertion helpers are used.

### Option 2: Strictly non-empty body (Bytecode check)
- **Description**: Check if the method body contains more than just a `return` instruction.
- **Pros**: Simpler to implement.
- **Cons**: Does not guarantee that an assertion is present; a method could call `System.out.println` and pass the check.

## Decision Outcome

**Chosen option**: Option 1: ArchUnit Rule checking for method calls.

### Rationale
Automated enforcement via ArchUnit is already a standard practice in this repository (see `RestArchitectureTest`). By requiring an assertion or a known assertion-starting call (like `given()`), we increase the quality of the test suite and ensure that test methods are functionally meaningful.

### Enforcement Rules
A method annotated with `@Test` must:
1. Call a method from a known assertion library:
   - `org.junit.jupiter.api.Assertions` (`assert*`)
   - `org.assertj.core.api.Assertions` (`assertThat`)
   - `io.restassured.RestAssured` (`given`)
   - `org.bdinetwork.asr.ArchitectureTest$ArchCondition` (`events.add`) - for ArchUnit tests themselves.
2. OR be annotated with `@Disabled`.

## Implementation Plan

1. **Phase 1**: Create `TDR-CORE-0012` (this document) and update the `README.md` index.
2. **Phase 2**: Implement `TestConventionTest.java` in `asr-service/src/test/java/org/bdinetwork/asr/`. This test must NOT use `ImportOption.DoNotIncludeTests.class` as it needs to analyze test classes.
3. **Phase 3**: Run the test and identify violating methods (like placeholders in `EHerkenningResourceTest`).
4. **Phase 4**: Fix violations by either implementing the test, disabling it, or removing it.

## Related Documents

- [ADR-00023 Test Strategy](../00023-test-strategy.md)
- [TDR-CORE-0011 REST Security Test Naming Convention](TDR-CORE-0011-rest-test-naming-convention.md)

## Status History

| Date | Status | Notes |
|------|--------|-------|
| 2026-07-28 | Proposed | Initial proposal (COMP-336) |

---

*TDR format based on Michael Nygard's ADR template, scoped to builder-level technical decisions.*
